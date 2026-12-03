import crypto from "node:crypto";

export const ORIGIN = (process.env.APP_ORIGIN || "https://artifyws.vercel.app").replace(/\/$/, "");
export const GOOGLE_CALLBACK = `${ORIGIN}/api/auth/google/callback`;
export const DISCORD_CALLBACK = `${ORIGIN}/api/auth/discord/callback`;

export function sendJson(res, status, body) {
  res.status(status).setHeader("Content-Type", "application/json; charset=utf-8");
  res.end(JSON.stringify(body));
}

export function cookieMap(req) {
  return Object.fromEntries((req.headers.cookie || "").split(";").map(part => {
    const index = part.indexOf("=");
    return index < 0 ? ["", ""] : [part.slice(0, index).trim(), decodeURIComponent(part.slice(index + 1).trim())];
  }).filter(([key]) => key));
}

export function setCookie(res, name, value, maxAge, httpOnly = true) {
  const pieces = [`${name}=${encodeURIComponent(value)}`, "Path=/", "SameSite=Lax", "Secure", `Max-Age=${maxAge}`];
  if (httpOnly) pieces.push("HttpOnly");
  const existing = res.getHeader("Set-Cookie");
  res.setHeader("Set-Cookie", [...(Array.isArray(existing) ? existing : existing ? [existing] : []), pieces.join("; ")]);
}

export function clearCookie(res, name) {
  const existing = res.getHeader("Set-Cookie");
  const expired = `${name}=; Path=/; SameSite=Lax; Secure; HttpOnly; Max-Age=0`;
  res.setHeader("Set-Cookie", [...(Array.isArray(existing) ? existing : existing ? [existing] : []), expired]);
}

function secret() {
  const value = process.env.AUTH_SESSION_SECRET;
  if (!value || value.length < 32) throw new Error("AUTH_SESSION_SECRET must be set to a random value of at least 32 characters.");
  return value;
}

export function sign(value) {
  const encoded = Buffer.from(JSON.stringify(value)).toString("base64url");
  const signature = crypto.createHmac("sha256", secret()).update(encoded).digest("base64url");
  return `${encoded}.${signature}`;
}

export function verify(value) {
  if (!value || typeof value !== "string") return null;
  const [encoded, signature] = value.split(".");
  if (!encoded || !signature) return null;
  const expected = crypto.createHmac("sha256", secret()).update(encoded).digest();
  let actual;
  try { actual = Buffer.from(signature, "base64url"); } catch { return null; }
  if (actual.length !== expected.length || !crypto.timingSafeEqual(actual, expected)) return null;
  try {
    const payload = JSON.parse(Buffer.from(encoded, "base64url").toString("utf8"));
    if (!payload.exp || payload.exp < Math.floor(Date.now() / 1000)) return null;
    return payload;
  } catch { return null; }
}

export function createState() {
  return crypto.randomBytes(32).toString("base64url");
}

export function requireMethod(req, res, method) {
  if (req.method === method) return true;
  res.setHeader("Allow", method);
  sendJson(res, 405, { error: "Method not allowed" });
  return false;
}

export function safeRedirect(res, path = "/") {
  res.statusCode = 302;
  res.setHeader("Location", path.startsWith("/") && !path.startsWith("//") ? path : "/");
  res.end();
}
