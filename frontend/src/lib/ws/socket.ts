import { authApi } from "@/lib/api/auth";
import { ApiError } from "@/lib/api/client";
import { PROTOCOL_VERSION, parseServerFrame, type ClientFrame, type ServerFrame } from "./frames";

export type SocketState = "connecting" | "open" | "closed";

export interface ChatSocketHandlers {
  onFrame: (frame: ServerFrame) => void;
  /** After every successful (re)connect, once auth.ok arrived. */
  onOpen: (connId: string) => void;
  onStateChange: (state: SocketState) => void;
  /** The session is gone (revoked or the ticket could not be issued with a valid session). */
  onSessionRevoked: () => void;
}

const CONFIGURED_WS_URL = process.env.NEXT_PUBLIC_WS_URL;

/**
 * Local dev talks to ws-gateway on :8083. Next does not proxy WebSockets, so same-origin `/ws` on
 * :3000 never connects. Behind ingress (not localhost), same-origin `/ws` is correct (D50).
 */
function websocketUrl(): string {
    if (CONFIGURED_WS_URL) {
        return CONFIGURED_WS_URL;
    }
    if (typeof window === "undefined") {
        return "ws://localhost:8083/ws";
    }
    const host = window.location.hostname;
    if (host === "localhost" || host === "127.0.0.1") {
        return "ws://localhost:8083/ws";
    }
    const protocol = window.location.protocol === "https:" ? "wss:" : "ws:";
    return `${protocol}//${window.location.host}/ws`;
}

const PING_INTERVAL_MS = 25_000;
const BACKOFF_BASE_MS = 500;
const BACKOFF_MAX_MS = 30_000;

const CLOSE_SESSION_REVOKED = 4401;
const CLOSE_SERVICE_RESTART = 1012;

/**
 * One WebSocket per tab. Connects with a one-time ticket (D35, D48), pings every 25 s, and reconnects with
 * exponential backoff and full jitter. Close 4401 means the session was revoked: no reconnect.
 */
export class ChatSocket {
  private socket: WebSocket | null = null;
  private state: SocketState = "closed";
  private stopped = true;
  private attempt = 0;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private pingTimer: ReturnType<typeof setInterval> | null = null;
  private frameCounter = 0;
  /** Bumped by stop(); a connect that started before it must not open a socket. */
  private generation = 0;

  constructor(private readonly handlers: ChatSocketHandlers) {}

  start(): void {
    if (!this.stopped) {
      return;
    }
    this.stopped = false;
    void this.connect();
  }

  stop(): void {
    this.stopped = true;
    this.generation += 1;
    this.clearTimers();
    const socket = this.socket;
    this.socket = null;
    socket?.close(1000, "client closed");
    this.setState("closed");
  }

  get isOpen(): boolean {
    return this.state === "open";
  }

  /** Sends a frame; returns false when not connected (the caller keeps it and retries after onOpen). */
  send(frame: ClientFrame, id = this.nextFrameId()): boolean {
    if (!this.socket || this.state !== "open") {
      return false;
    }
    this.socket.send(JSON.stringify({ v: PROTOCOL_VERSION, t: frame.t, id, ts: Date.now(), d: frame.d }));
    return true;
  }

  /** Reconnects right away (e.g. the browser came back online). */
  reconnectNow(): void {
    if (this.stopped || this.state !== "closed") {
      return;
    }
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    void this.connect();
  }

  private nextFrameId(): string {
    this.frameCounter += 1;
    return `f-${Date.now().toString(36)}-${this.frameCounter}`;
  }

  private async connect(): Promise<void> {
    const generation = this.generation;
    this.setState("connecting");
    let ticket: string;
    try {
      ticket = (await authApi.wsTicket()).ticket;
    } catch (error) {
      if (generation !== this.generation) {
        return;
      }
      if (error instanceof ApiError && error.status === 401) {
        this.stopped = true;
        this.setState("closed");
        this.handlers.onSessionRevoked();
        return;
      }
      this.scheduleReconnect();
      return;
    }
    if (this.stopped || generation !== this.generation) {
      return;
    }

    const socket = new WebSocket(`${websocketUrl()}?ticket=${encodeURIComponent(ticket)}`);
    this.socket = socket;

    socket.onmessage = (event) => {
      if (typeof event.data !== "string") {
        return;
      }
      const frame = parseServerFrame(event.data);
      if (!frame) {
        return;
      }
      if (frame.t === "auth.ok") {
        this.attempt = 0;
        this.setState("open");
        this.startPing();
        this.handlers.onOpen(frame.d.connId);
        return;
      }
      this.handlers.onFrame(frame);
    };

    socket.onclose = (event) => {
      if (this.socket !== socket) {
        return;
      }
      this.socket = null;
      this.clearTimers();
      this.setState("closed");
      if (this.stopped) {
        return;
      }
      if (event.code === CLOSE_SESSION_REVOKED) {
        this.stopped = true;
        this.handlers.onSessionRevoked();
        return;
      }
      if (event.code === CLOSE_SERVICE_RESTART) {
        this.attempt = 0;
        void this.connect();
        return;
      }
      this.scheduleReconnect();
    };
  }

  private scheduleReconnect(): void {
    if (this.stopped) {
      return;
    }
    this.setState("closed");
    const ceiling = Math.min(BACKOFF_MAX_MS, BACKOFF_BASE_MS * 2 ** this.attempt);
    this.attempt += 1;
    const delay = Math.random() * ceiling;
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      void this.connect();
    }, delay);
  }

  private startPing(): void {
    this.pingTimer = setInterval(() => this.send({ t: "ping", d: {} }), PING_INTERVAL_MS);
  }

  private clearTimers(): void {
    if (this.pingTimer) {
      clearInterval(this.pingTimer);
      this.pingTimer = null;
    }
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
  }

  private setState(state: SocketState): void {
    if (this.state !== state) {
      this.state = state;
      this.handlers.onStateChange(state);
    }
  }
}
