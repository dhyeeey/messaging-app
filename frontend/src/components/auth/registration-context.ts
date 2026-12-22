import { createContext } from "react";
import type { AuthResponse } from "@/lib/api/types";

// Only the registration handoff can opt a newly authenticated session into phone setup.
export const RegistrationContext = createContext<(session: AuthResponse) => void>(() => {
  throw new Error("Registration requires the auth layout.");
});
