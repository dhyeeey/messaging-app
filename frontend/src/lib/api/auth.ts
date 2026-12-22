import { z } from "zod";
import { currentDevice } from "@/lib/device";
import { api } from "./client";
import {
  AuthResponseSchema,
  ChallengeResponseSchema,
  MeSchema,
  SessionViewSchema,
  WsTicketSchema,
} from "./types";

export type IdentityType = "EMAIL" | "PHONE";

/** Challenge ids are confirmed sign-up codes for the same email / phone (D62). */
export interface RegisterInput {
  displayName: string;
  username: string;
  email: string;
  emailChallengeId: string;
  phone?: string;
  phoneChallengeId?: string;
  password: string;
}

export const authApi = {
  login: (identifier: string, password: string) =>
    api("/auth/login", {
      method: "POST",
      auth: false,
      body: { identifier, password, device: currentDevice() },
      schema: AuthResponseSchema,
    }),

  registerVerification: (type: IdentityType, value: string) =>
    api("/auth/register/verifications", {
      method: "POST",
      auth: false,
      body: { type, value },
      schema: ChallengeResponseSchema,
    }),

  confirmRegisterCode: (challengeId: string, code: string) =>
    api(`/auth/register/verifications/${challengeId}/confirm`, { method: "POST", auth: false, body: { code } }),

  usernameAvailable: (username: string, emailChallengeId: string) =>
    api("/auth/register/username", {
      method: "POST", auth: false, body: { username, emailChallengeId }, schema: z.boolean(),
    }),

  updateProfile: (displayName: string, username: string) =>
    api("/auth/profile", { method: "POST", body: { displayName, username } }),

  removePhone: () => api("/auth/identities/phone", { method: "DELETE" }),

  register: (input: RegisterInput) =>
    api("/auth/register", {
      method: "POST",
      auth: false,
      body: { ...input, device: currentDevice() },
      schema: AuthResponseSchema,
    }),

  addEmail: (email: string) =>
    api("/auth/identities/email", { method: "POST", body: { email }, schema: ChallengeResponseSchema }),
  addPhone: (phone: string) =>
    api("/auth/identities/phone", { method: "POST", body: { phone }, schema: ChallengeResponseSchema }),
  verifyIdentity: (challengeId: string, code: string) =>
    api("/auth/identities/verify", { method: "POST", body: { challengeId, code } }),

  forgotPassword: (identifier: string) =>
    api("/auth/password/forgot", {
      method: "POST",
      auth: false,
      body: { identifier },
      schema: ChallengeResponseSchema,
    }),

  resetPassword: (challengeId: string, code: string, newPassword: string) =>
    api("/auth/password/reset", { method: "POST", auth: false, body: { challengeId, code, newPassword } }),

  logout: () => api("/auth/logout", { method: "POST" }),
  logoutAll: () => api("/auth/logout-all", { method: "POST" }),

  me: () => api("/auth/me", { schema: MeSchema }),
  sessions: () => api("/auth/sessions", { schema: SessionViewSchema.array() }),
  revokeSession: (sessionId: string) => api(`/auth/sessions/${sessionId}`, { method: "DELETE" }),

  wsTicket: () => api("/auth/ws-ticket", { method: "POST", schema: WsTicketSchema }),
};
