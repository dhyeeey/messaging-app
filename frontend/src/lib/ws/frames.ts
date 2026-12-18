import { z } from "zod";
import { MessageSchema } from "@/lib/api/types";

// WebSocket frames (contracts schemas/ws, docs/architecture/09-websocket-protocol.md).

export const PROTOCOL_VERSION = 1;

export const AuthOkSchema = z.object({ userId: z.string(), deviceId: z.string(), connId: z.string() });

export const MsgAckSchema = z.object({
  frameId: z.string(),
  clientMsgId: z.string(),
  conversationId: z.string(),
  messageId: z.string(),
  seq: z.number(),
  sentAt: z.string(),
});
export type MsgAck = z.infer<typeof MsgAckSchema>;

export const ReceiptUpdateSchema = z.object({
  conversationId: z.string(),
  userId: z.string(),
  deliveredSeq: z.number(),
  readSeq: z.number(),
});
export type ReceiptUpdate = z.infer<typeof ReceiptUpdateSchema>;

export const ErrorFrameSchema = z.object({
  code: z.string(),
  message: z.string().optional(),
  frameId: z.string().optional(),
  clientMsgId: z.string().optional(),
  conversationId: z.string().optional(),
});
export type ErrorFrame = z.infer<typeof ErrorFrameSchema>;

export type ServerFrame =
  | { t: "auth.ok"; d: z.infer<typeof AuthOkSchema> }
  | { t: "msg.ack"; d: MsgAck }
  | { t: "msg.new"; d: z.infer<typeof MessageSchema> }
  | { t: "msg.deleted"; d: z.infer<typeof MessageSchema> }
  | { t: "receipt.update"; d: ReceiptUpdate }
  | { t: "error"; d: ErrorFrame }
  | { t: "resync"; d: Record<string, never> }
  | { t: "pong"; d: Record<string, never> };

const payloadSchemas = {
  "auth.ok": AuthOkSchema,
  "msg.ack": MsgAckSchema,
  "msg.new": MessageSchema,
  "msg.deleted": MessageSchema,
  "receipt.update": ReceiptUpdateSchema,
  error: ErrorFrameSchema,
  resync: z.object({}),
  pong: z.object({}),
} as const;

const EnvelopeSchema = z.object({ v: z.number(), t: z.string(), id: z.string(), ts: z.number(), d: z.unknown() });

/** Parses a server frame; unknown types or invalid payloads return null and are ignored. */
export function parseServerFrame(raw: string): ServerFrame | null {
  let json: unknown;
  try {
    json = JSON.parse(raw);
  } catch {
    return null;
  }
  const envelope = EnvelopeSchema.safeParse(json);
  if (!envelope.success || envelope.data.v !== PROTOCOL_VERSION) {
    return null;
  }
  const schema = payloadSchemas[envelope.data.t as keyof typeof payloadSchemas];
  if (!schema) {
    return null;
  }
  const payload = schema.safeParse(envelope.data.d ?? {});
  return payload.success ? ({ t: envelope.data.t, d: payload.data } as ServerFrame) : null;
}

export interface MsgSendPayload {
  clientMsgId: string;
  conversationId: string;
  type: "TEXT";
  body: string;
  replyToMessageId?: string;
}

export interface MsgDeletePayload {
  conversationId: string;
  messageId: string;
}

export interface ReceiptPayload {
  conversationId: string;
  seq: number;
}

export type ClientFrame =
  | { t: "msg.send"; d: MsgSendPayload }
  | { t: "msg.delete"; d: MsgDeletePayload }
  | { t: "receipt.delivered"; d: ReceiptPayload }
  | { t: "receipt.read"; d: ReceiptPayload }
  | { t: "ping"; d: Record<string, never> };
