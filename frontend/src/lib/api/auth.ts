import { currentDevice } from "@/lib/device";
import { api } from "./client";
import {
  AuthResponseSchema,
  ChallengeResponseSchema,
  MeSchema,
  SessionViewSchema,
  WsTicketSchema,
} from "./types";

export interface RegisterStartInput {
  username?: string;
  email?: string;
  phone?: string;
  displayName: string;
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

  registerStart: (input: RegisterStartInput) =>
    api("/auth/register/start", { method: "POST", auth: false, body: input, schema: ChallengeResponseSchema }),

  registerVerify: (challengeId: string, code: string) =>
    api("/auth/register/verify", {
      method: "POST",
      auth: false,
      body: { challengeId, code, device: currentDevice() },
      schema: AuthResponseSchema,
    }),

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
