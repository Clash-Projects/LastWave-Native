import { cookieMap, clearCookie, setCookie, sign, safeRedirect, sendJson, GOOGLE_CALLBACK } from "../../_lib/auth.js";

export default async function handler(req, res) {
  if (req.method !== "GET") return res.status(405).end("Method not allowed");
  const cookies = cookieMap(req);
  const { code, state, error } = req.query || {};
  clearCookie(res, "artify_oauth_state");
  if (error) return safeRedirect(res, "/?auth=cancelled");
  if (!code || !state || !cookies.artify_oauth_state || state !== cookies.artify_oauth_state) {
    return safeRedirect(res, "/?auth=invalid_state");
  }

  try {
    const clientId = process.env.GOOGLE_WEB_CLIENT_ID;
    const clientSecret = process.env.GOOGLE_CLIENT_SECRET;
    if (!clientId || !clientSecret) throw new Error("Google OAuth credentials are not configured.");

    const tokenResponse = await fetch("https://oauth2.googleapis.com/token", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({
        code: String(code),
        client_id: clientId,
        client_secret: clientSecret,
        redirect_uri: GOOGLE_CALLBACK,
        grant_type: "authorization_code"
      })
    });
    const tokens = await tokenResponse.json();
    if (!tokenResponse.ok || !tokens.id_token) throw new Error("Google token exchange failed.");

    const verifyResponse = await fetch(`https://oauth2.googleapis.com/tokeninfo?id_token=${encodeURIComponent(tokens.id_token)}`);
    const identity = await verifyResponse.json();
    const issuerOk = ["accounts.google.com", "https://accounts.google.com"].includes(identity.iss);
    if (!verifyResponse.ok || identity.aud !== clientId || !issuerOk || Number(identity.exp) <= Date.now() / 1000 || identity.email_verified !== "true") {
      throw new Error("Google identity token validation failed.");
    }

    const user = {
      provider: "google",
      providerId: identity.sub,
      email: identity.email,
      name: identity.name || identity.email,
      picture: identity.picture || null
    };
    setCookie(res, "artify_session", sign({ user, exp: Math.floor(Date.now() / 1000) + 60 * 60 * 24 * 14 }), 60 * 60 * 24 * 14);
    return safeRedirect(res, "/?auth=success");
  } catch (err) {
    console.error("Google OAuth callback failed:", err.message);
    return safeRedirect(res, "/?auth=failed");
  }
}
