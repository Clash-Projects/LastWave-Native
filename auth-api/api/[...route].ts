import type { VercelRequest, VercelResponse } from "@vercel/node";
import { neon } from "@neondatabase/serverless";
import bcrypt from "bcryptjs";
import { createHash, createHmac, randomBytes, randomInt } from "node:crypto";
import { SignJWT, jwtVerify } from "jose";
import { Resend } from "resend";

const json = (res: VercelResponse, status: number, body: unknown) =>
  res.status(status).setHeader("Cache-Control", "no-store").json(body);
const sha = (value: string) => createHash("sha256").update(value).digest("hex");
const required = (name: string) => {
  const value = process.env[name];
  if (!value) throw new Error(`Server configuration missing: ${name}`);
  return value;
};
const db = () => neon(required("DATABASE_URL"));
const secret = () => new TextEncoder().encode(required("JWT_SECRET"));
const normalEmail = (value: unknown) => typeof value === "string" ? value.trim().toLowerCase() : "";
const validEmail = (value: string) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value);
const codeHash = (code: string) => createHmac("sha256", required("JWT_SECRET")).update(code).digest("hex");
const randomToken = (bytes = 32) => randomBytes(bytes).toString("base64url");

function ipOf(req: VercelRequest) {
  const forwarded = req.headers["x-forwarded-for"];
  return (Array.isArray(forwarded) ? forwarded[0] : forwarded?.split(",")[0])?.trim() || "unknown";
}

async function rateLimit(key: string, max: number, windowMinutes: number) {
  const sql = db();
  const rows = await sql`
    INSERT INTO artify_rate_limits (rate_key, window_started_at, attempts)
    VALUES (${key}, now(), 1)
    ON CONFLICT (rate_key) DO UPDATE SET
      attempts = CASE
        WHEN artify_rate_limits.window_started_at < now() - (${windowMinutes} * interval '1 minute') THEN 1
        ELSE artify_rate_limits.attempts + 1
      END,
      window_started_at = CASE
        WHEN artify_rate_limits.window_started_at < now() - (${windowMinutes} * interval '1 minute') THEN now()
        ELSE artify_rate_limits.window_started_at
      END
    RETURNING attempts
  `;
  return Number(rows[0]?.attempts ?? max + 1) <= max;
}

async function issueSession(user: { id: string; email: string; display_name?: string | null }) {
  return new SignJWT({ email: user.email, name: user.display_name ?? null })
    .setProtectedHeader({ alg: "HS256" })
    .setSubject(user.id)
    .setIssuer("artify-auth")
    .setAudience("artify-app")
    .setIssuedAt()
    .setExpirationTime("30d")
    .sign(secret());
}

async function authenticatedUser(req: VercelRequest) {
  const header = req.headers.authorization ?? "";
  const token = header.startsWith("Bearer ") ? header.slice(7) : "";
  if (!token) throw new Error("UNAUTHORIZED");
  const { payload } = await jwtVerify(token, secret(), {
    issuer: "artify-auth",
    audience: "artify-app",
  });
  if (!payload.sub) throw new Error("UNAUTHORIZED");
  const rows = await db()`SELECT id, email, display_name FROM artify_users WHERE id = ${payload.sub} LIMIT 1`;
  if (!rows[0]) throw new Error("UNAUTHORIZED");
  return rows[0] as { id: string; email: string; display_name: string | null };
}

async function sendVerification(email: string, code: string) {
  const resend = new Resend(required("RESEND_API_KEY"));
  const from = required("EMAIL_FROM");
  const result = await resend.emails.send({
    from,
    to: email,
    subject: "Your Artify verification code",
    html: `<div style="font-family:Arial,sans-serif;max-width:480px;margin:auto;color:#171717"><h2>Verify your Artify account</h2><p>Enter this code in Artify to finish creating your account:</p><div style="font-size:32px;font-weight:700;letter-spacing:8px;padding:18px 0">${code}</div><p>This code expires in 10 minutes and can only be used once.</p><p>If you did not request this, you can ignore this email.</p></div>`,
  });
  if (result.error) throw new Error("Could not send verification email");
}

async function emailRegister(req: VercelRequest, res: VercelResponse) {
  const email = normalEmail(req.body?.email);
  const password = req.body?.password;
  if (!validEmail(email) || typeof password !== "string" || password.length < 10 || password.length > 128)
    return json(res, 400, { error: "Enter a valid email and a password of at least 10 characters." });
  if (!(await rateLimit(`register:${sha(email)}:${ipOf(req)}`, 4, 30)))
    return json(res, 429, { error: "Too many attempts. Please try again later." });
  const sql = db();
  const existing = await sql`SELECT id FROM artify_users WHERE email = ${email} LIMIT 1`;
  if (existing.length) return json(res, 409, { error: "An Artify account already exists for this email. Please log in." });
  const passwordHash = await bcrypt.hash(password, 12);
  const code = String(randomInt(100000, 1000000));
  await sql`
    INSERT INTO artify_email_verifications (email, password_hash, code_hash, expires_at, attempts)
    VALUES (${email}, ${passwordHash}, ${codeHash(code)}, now() + interval '10 minutes', 0)
    ON CONFLICT (email) DO UPDATE SET
      password_hash = EXCLUDED.password_hash,
      code_hash = EXCLUDED.code_hash,
      expires_at = EXCLUDED.expires_at,
      attempts = 0,
      created_at = now()
  `;
  try {
    await sendVerification(email, code);
  } catch (error) {
    await sql`DELETE FROM artify_email_verifications WHERE email = ${email}`;
    throw error;
  }
  return json(res, 200, { message: "Verification code sent. It expires in 10 minutes." });
}

async function emailVerify(req: VercelRequest, res: VercelResponse) {
  const email = normalEmail(req.body?.email);
  const code = typeof req.body?.code === "string" ? req.body.code.trim() : "";
  if (!validEmail(email) || !/^\d{6}$/.test(code)) return json(res, 400, { error: "Enter your email and six-digit code." });
  if (!(await rateLimit(`verify:${sha(email)}:${ipOf(req)}`, 8, 15)))
    return json(res, 429, { error: "Too many verification attempts. Try again later." });
  const sql = db();
  const rows = await sql`
    UPDATE artify_email_verifications
    SET attempts = attempts + 1
    WHERE email = ${email} AND expires_at > now() AND attempts < 8
    RETURNING password_hash, code_hash
  `;
  const pending = rows[0] as { password_hash: string; code_hash: string } | undefined;
  if (!pending || pending.code_hash !== codeHash(code))
    return json(res, 400, { error: "The code is invalid or expired. Request a new code." });
  const inserted = await sql`
    INSERT INTO artify_users (email, password_hash, email_verified)
    VALUES (${email}, ${pending.password_hash}, true)
    ON CONFLICT (email) DO NOTHING
    RETURNING id, email, display_name
  `;
  await sql`DELETE FROM artify_email_verifications WHERE email = ${email}`;
  const user = inserted[0] as { id: string; email: string; display_name: string | null } | undefined;
  if (!user) return json(res, 409, { error: "An account already exists. Please log in." });
  return json(res, 201, { token: await issueSession(user), user });
}

async function emailLogin(req: VercelRequest, res: VercelResponse) {
  const email = normalEmail(req.body?.email);
  const password = req.body?.password;
  if (!validEmail(email) || typeof password !== "string")
    return json(res, 400, { error: "Enter your email and password." });
  if (!(await rateLimit(`login:${sha(email)}:${ipOf(req)}`, 8, 15)))
    return json(res, 429, { error: "Too many login attempts. Try again later." });
  const rows = await db()`SELECT id, email, password_hash, display_name FROM artify_users WHERE email = ${email} AND email_verified = true LIMIT 1`;
  const user = rows[0] as { id: string; email: string; password_hash: string | null; display_name: string | null } | undefined;
  if (!user?.password_hash || !(await bcrypt.compare(password, user.password_hash)))
    return json(res, 401, { error: "Incorrect email or password." });
  return json(res, 200, { token: await issueSession(user), user: { id: user.id, email: user.email, display_name: user.display_name } });
}

async function discordStart(req: VercelRequest, res: VercelResponse) {
  if (!(await rateLimit(`discord:${ipOf(req)}`, 12, 15)))
    return json(res, 429, { error: "Too many attempts. Try again later." });
  const state = randomToken(32);
  await db()`INSERT INTO artify_oauth_states (state_hash, expires_at) VALUES (${sha(state)}, now() + interval '10 minutes')`;
  const params = new URLSearchParams({
    client_id: required("DISCORD_CLIENT_ID"),
    redirect_uri: required("DISCORD_REDIRECT_URI"),
    response_type: "code",
    scope: "identify email",
    state,
    prompt: "consent",
  });
  return json(res, 200, { authorization_url: `https://discord.com/oauth2/authorize?${params.toString()}` });
}

async function discordCallback(req: VercelRequest, res: VercelResponse) {
  const oauthCode = typeof req.query.code === "string" ? req.query.code : "";
  const state = typeof req.query.state === "string" ? req.query.state : "";
  if (!oauthCode || !state) return json(res, 400, { error: "Missing Discord authorization details." });
  const sql = db();
  const states = await sql`DELETE FROM artify_oauth_states WHERE state_hash = ${sha(state)} AND expires_at > now() RETURNING state_hash`;
  if (!states.length) return json(res, 400, { error: "Discord sign-in expired. Please try again." });

  const tokenResponse = await fetch("https://discord.com/api/oauth2/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      client_id: required("DISCORD_CLIENT_ID"),
      client_secret: required("DISCORD_CLIENT_SECRET"),
      grant_type: "authorization_code",
      code: oauthCode,
      redirect_uri: required("DISCORD_REDIRECT_URI"),
    }),
  });
  if (!tokenResponse.ok) throw new Error("Discord token exchange failed");
  const tokenData = await tokenResponse.json() as { access_token: string };
  const profileResponse = await fetch("https://discord.com/api/users/@me", {
    headers: { Authorization: `Bearer ${tokenData.access_token}` },
  });
  if (!profileResponse.ok) throw new Error("Could not retrieve Discord account");
  const profile = await profileResponse.json() as { id: string; username: string; global_name?: string | null; email?: string | null; verified?: boolean };
  const email = normalEmail(profile.email);
  if (!profile.verified || !validEmail(email))
    return json(res, 403, { error: "Your Discord account must have a verified email address." });

  let users = await sql`SELECT id, email, display_name FROM artify_users WHERE discord_id = ${profile.id} LIMIT 1`;
  if (!users.length) {
    const byEmail = await sql`SELECT id, email, display_name, discord_id FROM artify_users WHERE email = ${email} LIMIT 1`;
    if (byEmail.length) {
      if ((byEmail[0] as { discord_id: string | null }).discord_id)
        return json(res, 409, { error: "This email is already linked to another Discord account." });
      users = await sql`
        UPDATE artify_users SET discord_id = ${profile.id}, email_verified = true,
          display_name = ${profile.global_name || profile.username}, updated_at = now()
        WHERE id = ${(byEmail[0] as { id: string }).id}
        RETURNING id, email, display_name
      `;
    } else {
      users = await sql`
        INSERT INTO artify_users (email, discord_id, display_name, email_verified)
        VALUES (${email}, ${profile.id}, ${profile.global_name || profile.username}, true)
        RETURNING id, email, display_name
      `;
    }
  }
  const user = users[0] as { id: string; email: string; display_name: string | null };
  const oneTimeCode = randomToken(32);
  await sql`INSERT INTO artify_oauth_codes (code_hash, user_id, expires_at) VALUES (${sha(oneTimeCode)}, ${user.id}, now() + interval '3 minutes')`;
  const deepLink = new URL(required("APP_DEEP_LINK"));
  deepLink.searchParams.set("code", oneTimeCode);
  return res.status(302).setHeader("Cache-Control", "no-store").setHeader("Location", deepLink.toString()).end();
}

async function discordExchange(req: VercelRequest, res: VercelResponse) {
  const code = typeof req.body?.code === "string" ? req.body.code : "";
  if (code.length < 20 || code.length > 200) return json(res, 400, { error: "Invalid sign-in code." });
  const sql = db();
  const rows = await sql`
    DELETE FROM artify_oauth_codes WHERE code_hash = ${sha(code)} AND expires_at > now()
    RETURNING user_id
  `;
  if (!rows.length) return json(res, 401, { error: "Discord sign-in code expired or already used." });
  const users = await sql`SELECT id, email, display_name FROM artify_users WHERE id = ${rows[0].user_id} LIMIT 1`;
  if (!users.length) return json(res, 401, { error: "Artify account not found." });
  const user = users[0] as { id: string; email: string; display_name: string | null };
  return json(res, 200, { token: await issueSession(user), user });
}

async function changePassword(req: VercelRequest, res: VercelResponse) {
  const user = await authenticatedUser(req);
  const current = req.body?.current_password;
  const next = req.body?.new_password;
  if (typeof current !== "string" || typeof next !== "string" || next.length < 10 || next.length > 128)
    return json(res, 400, { error: "Enter your current password and a new password of at least 10 characters." });
  const rows = await db()`SELECT password_hash FROM artify_users WHERE id = ${user.id} LIMIT 1`;
  const hash = (rows[0] as { password_hash: string | null } | undefined)?.password_hash;
  if (!hash || !(await bcrypt.compare(current, hash))) return json(res, 401, { error: "Current password is incorrect." });
  const newHash = await bcrypt.hash(next, 12);
  await db()`UPDATE artify_users SET password_hash = ${newHash}, updated_at = now() WHERE id = ${user.id}`;
  return json(res, 200, { message: "Password updated." });
}

export default async function handler(req: VercelRequest, res: VercelResponse) {
  res.setHeader("X-Content-Type-Options", "nosniff");
  res.setHeader("Referrer-Policy", "no-referrer");
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Headers", "Authorization, Content-Type");
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  if (req.method === "OPTIONS") return res.status(204).end();

  const route = (req.url ?? "").split("?")[0].replace(/^\/api\/?/, "");
  try {
    if (route === "health" && req.method === "GET") {
      await db()`SELECT 1`;
      return json(res, 200, { ok: true, service: "artify-auth-api" });
    }
    if (route === "auth/email/register" && req.method === "POST") return await emailRegister(req, res);
    if (route === "auth/email/verify" && req.method === "POST") return await emailVerify(req, res);
    if (route === "auth/email/login" && req.method === "POST") return await emailLogin(req, res);
    if (route === "auth/discord/start" && req.method === "GET") return await discordStart(req, res);
    if (route === "auth/discord/callback" && req.method === "GET") return await discordCallback(req, res);
    if (route === "auth/discord/exchange" && req.method === "POST") return await discordExchange(req, res);
    if (route === "auth/password/change" && req.method === "POST") return await changePassword(req, res);
    if (route === "auth/me" && req.method === "GET") {
      const user = await authenticatedUser(req);
      return json(res, 200, { user });
    }
    return json(res, 404, { error: "Endpoint not found." });
  } catch (error) {
    if (error instanceof Error && error.message === "UNAUTHORIZED")
      return json(res, 401, { error: "Please sign in again." });
    console.error("Artify auth API error:", error instanceof Error ? error.message : "unknown");
    return json(res, 500, { error: "Something went wrong. Please try again." });
  }
}
