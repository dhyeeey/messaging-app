import { expect, test, type Page } from "@playwright/test";

// HTTP fixtures keep browser tests deterministic. BackendIT exercises real OTP delivery via Mailpit.
async function service(page: Page, signedIn = false) {
  const requests: { path: string; body: Record<string, string> }[] = [];
  const account = { id: "user", displayName: "Test", username: "test_user", avatarUrl: null,
    email: "signup@example.test", phone: null as string | null };
  const session = { accessToken: "test-token", tokenType: "Bearer", expiresAt: "2099-01-01T00:00:00Z",
    sessionId: "session", user: account };
  let pending = "";
  let sequence = 0;
  await page.route("**/conversations?*", (route) =>
    route.fulfill({ json: { conversations: [], nextCursor: null } }));
  await page.route("**/chats", (route) => route.fulfill({ contentType: "text/html", body: "Chat list" }));
  await page.route("**/auth/**", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    const body = request.postDataJSON() ?? {};
    requests.push({ path, body });
    const send = (json: unknown, status = 200) => route.fulfill({ status, json });
    if (path === "/auth/login" || path === "/auth/password/forgot") {
      if (body.identifier === "missing") {
        return send({ code: "ACCOUNT_NOT_FOUND", detail: "No account found with that username." }, 404);
      }
      if (path === "/auth/login") return send({ code: "INCORRECT_PASSWORD", detail: "Incorrect password." }, 401);
    }
    if (path === "/auth/password/reset") {
      if (body.code === "999999") return send({ code: "CODE_EXPIRED", detail: "Code expired." }, 400);
      return route.fulfill({ status: 204 });
    }
    if (path === "/auth/refresh") return signedIn ? send(session) : send({}, 401);
    if (path === "/auth/register/username") return send(body.username !== "taken");
    if (path === "/auth/register") {
      signedIn = true;
      return send(session);
    }
    if (path === "/auth/me") return send(account);
    if (path === "/auth/ws-ticket") return send({}, 503);
    if (path === "/auth/identities/phone" && request.method() === "DELETE") {
      account.phone = null;
      return send({});
    }
    if (path.endsWith("/confirm") || path === "/auth/identities/verify") {
      const sms = path === "/auth/identities/verify";
      if (body.code !== (sms ? "654321" : "123456")) return send({ detail: "Invalid code" }, 400);
      if (sms) account.phone = pending;
      return send({});
    }
    if (path === "/auth/identities/phone") pending = body.phone;
    const now = await page.evaluate(() => Date.now());
    return send({ challengeId: String(++sequence), expiresAt: new Date(now + 600000).toISOString() });
  });
  return requests;
}

const button = (page: Page, name: string) => page.getByRole("button", { name, exact: true });
const code = (page: Page) => page.getByLabel("Verification code", { exact: true });

async function register(page: Page) {
  await page.goto("/register");
  await page.getByLabel("Email address").fill("signup@example.test");
  await button(page, "Continue").click();
  await code(page).fill("123456");
  await page.getByLabel("Display name").fill("Test");
  await page.getByLabel("Username", { exact: true }).fill("taken");
  await page.getByRole("button", { name: "@taken_01" }).click();
  await expect(page.getByText("Username available")).toBeVisible();
  await page.getByLabel("Password", { exact: true }).fill("Example passphrase 123");
  await button(page, "Create account").click();
  await expect(page.getByText("Account created")).toBeVisible();
}

test("signup sends only the confirmed email and allows immediate skip", async ({ page }) => {
  const requests = await service(page);
  await register(page);
  expect(requests.find((r) => r.path === "/auth/register")?.body).toEqual({
    username: "taken_01", displayName: "Test", password: "Example passphrase 123",
    email: "signup@example.test", emailChallengeId: "1", device: expect.any(Object),
  });
  await button(page, "Skip for now").click();
  await expect(page).toHaveURL(/\/chats$/);
  expect(requests.some((r) => r.path.includes("identities"))).toBe(false);
});

test("mobile phone verification uses a new challenge and recovers from an incorrect code", async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 540 });
  await page.emulateMedia({ reducedMotion: "reduce", colorScheme: "dark" });
  const requests = await service(page);
  await register(page);
  await page.getByRole("button", { name: /Country code/ }).click();
  await page.getByLabel("Search countries").fill("United States");
  await button(page, "United States +1").click();
  await page.getByLabel("Phone number", { exact: true }).fill("4155550123");
  await button(page, "Send verification code").click();
  await code(page).fill("123456");
  await expect(page.getByText("Invalid code")).toBeVisible();
  await code(page).fill("654321");
  await expect(page).toHaveURL(/\/chats$/);
  expect(requests.find((r) => r.path === "/auth/identities/phone")?.body.phone).toBe("+14155550123");
  expect(requests.filter((r) => r.path === "/auth/identities/verify").map((r) => r.body.challengeId)).toEqual(["2", "2"]);
});

test("email edits require a new code and preserve the profile draft", async ({ page }) => {
  const requests = await service(page);
  await page.goto("/register");
  await page.getByLabel("Email address").fill("first@example.test");
  await button(page, "Continue").click();
  await code(page).fill("123456");
  await page.getByLabel("Display name").fill("Draft");
  await button(page, "Change email").click();
  await page.getByLabel("Email address").fill("second@example.test");
  await button(page, "Continue").click();
  await code(page).fill("123456");
  await expect(page.getByLabel("Display name")).toHaveValue("Draft");
  expect(requests.filter((r) => r.path.endsWith("/confirm")).map((r) => r.path)).toEqual([
    "/auth/register/verifications/1/confirm", "/auth/register/verifications/2/confirm",
  ]);
});

test("an existing account can add and remove a verified number in Settings", async ({ page }) => {
  await service(page, true);
  await page.goto("/settings");
  await page.getByRole("button", { name: /^Account/ }).click();
  await button(page, "Add phone number").click();
  await page.getByLabel("Phone number", { exact: true }).fill("+14155550124");
  await button(page, "Send verification code").click();
  await code(page).fill("654321");
  await expect(page.getByText("Phone number verified and saved.")).toBeVisible();
  await button(page, "Remove").click();
  await button(page, "Remove phone number").click();
  await expect(button(page, "Add phone number")).toBeVisible();
});

test("resend replaces the challenge and a pending phone can still be skipped", async ({ page }) => {
  await page.clock.install();
  const requests = await service(page);
  await register(page);
  await page.getByLabel("Phone number", { exact: true }).fill("+14155550123");
  await button(page, "Send verification code").click();
  await expect(page.getByRole("button", { name: /^Resend code in/ })).toBeDisabled();
  await page.clock.fastForward(31_000);
  await button(page, "Resend code").click();
  await expect(page.getByRole("button", { name: /^Resend code in/ })).toBeDisabled();
  await code(page).fill("000000");
  await expect(page.getByText("Invalid code")).toBeVisible();
  expect(requests.find((r) => r.path === "/auth/identities/verify")?.body.challengeId).toBe("3");
  await button(page, "Skip for now").click();
  await expect(page).toHaveURL(/\/chats$/);
});

test("login distinguishes unknown accounts from wrong passwords", async ({ page }) => {
  await service(page);
  await page.goto("/login");
  await page.getByLabel("Username or email").fill("missing");
  await page.getByLabel("Password", { exact: true }).fill("wrong");
  await button(page, "Log in").click();
  await expect(page.getByText("No account found with that username.")).toBeVisible();
  await page.getByLabel("Username or email").fill("test_user");
  await button(page, "Log in").click();
  await expect(page.getByText("Incorrect password.")).toBeVisible();
});

test("password recovery waits for a password and explicit confirmation", async ({ page }) => {
  const requests = await service(page);
  await page.goto("/forgot-password");
  await page.getByLabel("Username or email").fill("missing");
  await expect(button(page, "Send code")).toBeDisabled();
  await page.getByLabel("Password", { exact: true }).fill("New example passphrase");
  expect(requests.some((r) => r.path === "/auth/password/forgot")).toBe(false);
  await button(page, "Send code").click();
  await expect(page.getByText("No account found with that username.")).toBeVisible();
  await expect(code(page)).toHaveCount(0);
  await page.getByLabel("Username or email").fill("signup@example.test");
  await button(page, "Send code").click();
  await code(page).fill("123456");
  expect(requests.filter((r) => r.path === "/auth/password/forgot").at(-1)?.body)
    .toEqual({ identifier: "signup@example.test" });
  expect(requests.some((r) => r.path === "/auth/password/reset")).toBe(false);
  await button(page, "Change password").click();
  await expect(page.getByText(/Password updated/)).toBeVisible();
  expect(requests.find((r) => r.path === "/auth/password/reset")?.body)
    .toEqual({ challengeId: "1", code: "123456", newPassword: "New example passphrase" });
});

test("idle expiry blocks submission and resend keeps the password", async ({ page }) => {
  await page.clock.install();
  const requests = await service(page);
  await page.goto("/forgot-password");
  await page.getByLabel("Username or email").fill("test_user");
  await page.getByLabel("Password", { exact: true }).fill("New example passphrase");
  await button(page, "Send code").click();
  await code(page).fill("123456");
  await expect(page.getByRole("timer")).toBeVisible();
  await page.clock.fastForward(610_000);
  await expect(page.getByText(/Code expired/)).toBeVisible();
  await expect(button(page, "Change password")).toBeDisabled();
  await button(page, "Resend code").click();
  await expect(code(page)).toHaveValue("");
  await code(page).fill("123456");
  await button(page, "Change password").click();
  await expect(page.getByText(/Password updated/)).toBeVisible();
  expect(requests.find((r) => r.path === "/auth/password/reset")?.body)
    .toMatchObject({ challengeId: "2", newPassword: "New example passphrase" });
});

test("settings also requests the code after password choice and honors server expiry", async ({ page }) => {
  const requests = await service(page, true);
  await page.goto("/settings");
  await page.getByRole("button", { name: /^Account/ }).click();
  await button(page, "Change password").click();
  await page.getByLabel("Password", { exact: true }).fill("New example passphrase");
  expect(requests.some((r) => r.path === "/auth/password/forgot")).toBe(false);
  await button(page, "Send code").click();
  await code(page).fill("999999");
  await button(page, "Change password").click();
  await expect(page.getByText(/Code expired/)).toBeVisible();
  await expect(button(page, "Change password")).toBeDisabled();
});
