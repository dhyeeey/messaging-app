// Node 24, local Compose infrastructure and Mailpit. Creates two new test users per run.
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { setTimeout as delay } from "node:timers/promises";

const api = 8081;
const peerApi = Number(process.env.PEER_API_PORT ?? api);
const peerGateway = Number(process.env.PEER_GATEWAY_PORT ?? 8083);
const sockets = [];

async function request(port, path, session, body, cookie) {
  const response = await fetch("http://127.0.0.1:" + port + path, {
    method: body === undefined ? "GET" : "POST",
    headers: {
      "Content-Type": "application/json",
      ...(session && { Authorization: "Bearer " + session.accessToken }),
      ...(cookie && { Cookie: cookie }),
    },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(10000),
  });
  if (!response.ok) throw new Error(path + " " + response.status + " " + await response.text());
  if (response.status === 204) return;
  const result = await response.json();
  const header = response.headers.get("set-cookie");
  if (header) result.cookie = header.split(";")[0];
  return result;
}

async function until(check, label) {
  const deadline = Date.now() + 15000;
  do {
    const result = await check();
    if (result) return result;
    await delay(100);
  } while (Date.now() < deadline);
  throw new Error("Timeout waiting for " + label);
}

async function register() {
  const username = "test" + randomUUID().slice(0, 8);
  const email = username + "@example.test";
  const path = "/auth/register/verifications";
  const { challengeId } = await request(api, path, null, { type: "EMAIL", value: email });
  const mail = await until(async () => {
    const inbox = await request(8025, "/api/v1/messages");
    return inbox.messages.find(m => m.To.some(to => to.Address === email));
  }, "verification mail");
  const message = await request(8025, "/api/v1/message/" + mail.ID);
  const code = message.Text.match(/\b\d{6}\b/)?.[0];
  assert.ok(code);
  await request(peerApi, path + "/" + challengeId + "/confirm", null, { code });
  const password = randomUUID();
  const device = { deviceId: randomUUID() };
  const user = await request(api, "/auth/register", null, {
    username, email, emailChallengeId: challengeId, displayName: username, password, device,
  });
  const login = await request(peerApi, "/auth/login", null, { identifier: username, password, device });
  const refreshed = await request(api, "/auth/refresh", null, {}, login.cookie);
  assert.equal(refreshed.user.id, user.user.id);
  return refreshed;
}

async function connect(user, port) {
  const { ticket } = await request(peerApi, "/auth/ws-ticket", user, {});
  const ws = new WebSocket("ws://127.0.0.1:" + port + "/ws?ticket=" + encodeURIComponent(ticket));
  sockets.push(ws);
  const frames = [];
  let closed;
  ws.onclose = event => { closed = event.code; };
  ws.onmessage = event => frames.push(JSON.parse(event.data));
  const receive = type => until(() => {
    const index = frames.findIndex(frame => frame.t === type || frame.t === "error");
    if (index < 0) return;
    const [frame] = frames.splice(index, 1);
    if (frame.t === "error") throw new Error(frame.d.code);
    return frame.d;
  }, type);
  await receive("auth.ok");
  return {
    receive,
    send: (t, d) => ws.send(JSON.stringify({ v: 1, id: randomUUID(), ts: Date.now(), t, d })),
    closed: () => closed,
  };
}

try {
  const alice = await register();
  const bob = await register();
  const peer = bob.user.id;
  const direct = await request(peerApi, "/conversations/direct", alice, { userId: peer });
  const conversationId = direct.conversation.id;
  const group = await request(api, "/conversations/groups", alice, { title: "Smoke", memberIds: [peer] });
  assert.equal(group.members.length, 2);
  assert.ok((await request(peerApi, "/sync", bob)).conversations.some(c => c.id === conversationId));
  console.log("Registration, login, refresh, direct chat, group creation and sync passed");

  const a = await connect(alice, 8083);
  const b = await connect(bob, peerGateway);
  const send = { conversationId, clientMsgId: randomUUID(), type: "TEXT", body: "Test message" };
  a.send("msg.send", send);
  const ack = await a.receive("msg.ack");
  assert.equal((await b.receive("msg.new")).id, ack.messageId);
  a.send("msg.send", send);
  assert.equal((await a.receive("msg.ack")).messageId, ack.messageId);
  const path = "/conversations/" + conversationId;
  assert.equal((await request(api, path + "/messages", bob)).messages.length, 1);
  for (const kind of ["delivered", "read"]) {
    b.send("receipt." + kind, { conversationId, seq: ack.seq });
    assert.equal((await a.receive("receipt.update"))[kind + "Seq"], ack.seq);
  }
  a.send("msg.delete", { conversationId, messageId: ack.messageId });
  assert.equal((await b.receive("msg.deleted")).id, ack.messageId);
  assert.equal((await request(peerApi, path + "/messages", bob)).messages.length, 0);
  const changes = await request(api, path + "/changes?sinceEventSeq=0", bob);
  assert.ok(changes.messages.some(m => m.id === ack.messageId && m.deletedAt));
  console.log("Delivery, idempotent retry, receipts, deletion and catch-up passed");

  const burst = Array.from({ length: 8 }, () => randomUUID());
  for (const clientMsgId of burst) a.send("msg.send", { ...send, clientMsgId });
  for (const [index, id] of burst.entries()) {
    const sent = await a.receive("msg.ack");
    assert.equal(sent.clientMsgId, id);
    assert.equal(sent.seq, ack.seq + index + 1);
  }
  const history = await request(peerApi, path + "/messages", bob);
  assert.deepEqual(history.messages.map(m => m.clientMsgId), burst);
  console.log("Burst ordering and history passed");

  await request(peerApi, "/auth/logout-all", alice, {});
  await request(api, "/auth/logout-all", bob, {});
  for (const client of [a, b]) assert.equal(await until(client.closed, "revocation"), 4401);
  console.log("Session revocation passed");
} finally {
  for (const ws of sockets) ws.close();
}
