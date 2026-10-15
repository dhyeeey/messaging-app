import { z } from "zod";

// Mirrors of the backend DTOs. Ids are UUID strings, timestamps ISO-8601 UTC strings.

export const UserViewSchema = z.object({
  id: z.string(),
  username: z.string().nullable(),
  displayName: z.string(),
  avatarUrl: z.string().nullable(),
});
export type UserView = z.infer<typeof UserViewSchema>;

export const AuthResponseSchema = z.object({
  accessToken: z.string(),
  tokenType: z.string(),
  expiresAt: z.string(),
  sessionId: z.string(),
  user: UserViewSchema,
});
export type AuthResponse = z.infer<typeof AuthResponseSchema>;

export const ChallengeResponseSchema = z.object({
  challengeId: z.string(),
  expiresAt: z.string(),
});
export type ChallengeResponse = z.infer<typeof ChallengeResponseSchema>;

export const MeSchema = z.object({
  id: z.string(),
  username: z.string().nullable(),
  displayName: z.string(),
  avatarUrl: z.string().nullable(),
  email: z.string().nullable(),
  phone: z.string().nullable(),
});
export type Me = z.infer<typeof MeSchema>;

export const SessionViewSchema = z.object({
  id: z.string(),
  deviceId: z.string(),
  deviceName: z.string().nullable(),
  platform: z.string(),
  createdAt: z.string(),
  lastUsedAt: z.string().nullable(),
  current: z.boolean(),
});
export type SessionView = z.infer<typeof SessionViewSchema>;

export const WsTicketSchema = z.object({ ticket: z.string(), expiresAt: z.string() });

export const MessageTypeSchema = z.enum(["TEXT", "IMAGE", "VIDEO", "AUDIO", "FILE", "SYSTEM"]).or(z.string());

export const MessageSchema = z.object({
  id: z.string(),
  conversationId: z.string(),
  seq: z.number(),
  modSeq: z.number(),
  senderId: z.string(),
  clientMsgId: z.string().nullable(),
  type: MessageTypeSchema,
  body: z.string().nullable(),
  payload: z.record(z.string(), z.unknown()).nullable(),
  replyToMessageId: z.string().nullable(),
  forwardedFromConversationId: z.string().nullable().optional(),
  forwardedFromMessageId: z.string().nullable().optional(),
  sentAt: z.string(),
  editedAt: z.string().nullable(),
  deletedAt: z.string().nullable(),
});
export type Message = z.infer<typeof MessageSchema>;

/** Newest visible message, trimmed for the chat list (D52). */
export const LastMessagePreviewSchema = z.object({
  id: z.string(),
  seq: z.number(),
  senderId: z.string(),
  type: MessageTypeSchema,
  text: z.string().nullable(),
  payload: z.record(z.string(), z.unknown()).nullable(),
  sentAt: z.string(),
  edited: z.boolean(),
  deleted: z.boolean(),
});
export type LastMessagePreview = z.infer<typeof LastMessagePreviewSchema>;

export const ConversationSchema = z.object({
  id: z.string(),
  type: z.string(),
  title: z.string().nullable(),
  peerUserId: z.string().nullable(),
  lastSeq: z.number(),
  lastEventSeq: z.number(),
  lastMessageId: z.string().nullable(),
  lastMessageAt: z.string().nullable(),
  lastSenderId: z.string().nullable(),
  createdAt: z.string(),
  updatedAt: z.string(),
  myRole: z.string(),
  active: z.boolean(),
  joinedSeq: z.number(),
  leftSeq: z.number().nullable(),
  lastReadSeq: z.number(),
  lastDeliveredSeq: z.number(),
  unreadCount: z.number(),
  mutedUntil: z.string().nullable(),
  lastMessagePreview: LastMessagePreviewSchema.nullable().optional(),
});
export type Conversation = z.infer<typeof ConversationSchema>;

export const ConversationPageSchema = z.object({
  conversations: z.array(ConversationSchema),
  nextCursor: z.string().nullable(),
});
export type ConversationPage = z.infer<typeof ConversationPageSchema>;

export const MemberSchema = z.object({
  userId: z.string(),
  role: z.string(),
  joinedAt: z.string(),
});
export type Member = z.infer<typeof MemberSchema>;

export const ConversationDetailSchema = z.object({
  conversation: ConversationSchema,
  members: z.array(MemberSchema),
});
export type ConversationDetail = z.infer<typeof ConversationDetailSchema>;

export const HistoryPageSchema = z.object({
  messages: z.array(MessageSchema),
  hasMore: z.boolean(),
});
export type HistoryPage = z.infer<typeof HistoryPageSchema>;

export const ChangesPageSchema = z.object({
  messages: z.array(MessageSchema),
  hasMore: z.boolean(),
  nextSinceEventSeq: z.number(),
});
export type ChangesPage = z.infer<typeof ChangesPageSchema>;

export const SyncPageSchema = z.object({
  conversations: z.array(ConversationSchema),
  hasMore: z.boolean(),
  nextSince: z.string(),
  nextAfterId: z.string().nullable(),
  serverTime: z.string(),
});
export type SyncPage = z.infer<typeof SyncPageSchema>;

/** payload of SYSTEM messages (contracts messages/system-payload.v1). */
export const SystemPayloadSchema = z.object({
  event: z.string(),
  actorId: z.string(),
  userIds: z.array(z.string()).optional(),
  title: z.string().optional(),
  newOwnerId: z.string().optional(),
});
export type SystemPayload = z.infer<typeof SystemPayloadSchema>;
