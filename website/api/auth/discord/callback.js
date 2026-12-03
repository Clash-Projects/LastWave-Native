import { cookieMap, clearCookie, setCookie, sign, safeRedirect, DISCORD_CALLBACK } from "../../_lib/auth.js";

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
    const clientId = process.env.DISCORD_CLIENT_ID;
    const clientSecret = process.env.DISCORD_CLIENT_SECRET;
    if (!clientId || !clientSecret) throw new Error("Discord OAuth credentials are not configured.");

    const tokenResponse = await fetch("https://discord.com/api/oauth2/token", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({
        client_id: clientId,
        client_secret: clientSecret,
        grant_type: "authorization_code",
        code: String(code),
        redirect_uri: DISCORD_CALLBACK
      })
    });
    const tokens = await tokenResponse.json();
    if (!tokenResponse.ok || !tokens.access_token) throw new Error("Discord token exchange failed.");

    const userResponse = await fetch("https://discord.com/api/users/@me", {
      headers: { Authorization: `Bearer ${tokens.access_token}` }
    });
    const profile = await userResponse.json();
    if (!userResponse.ok || !profile.id) throw new Error("Discord profile lookup failed.");

    const user = {
      provider: "discord",
      providerId: profile.id,
      email: profile.email || null,
      name: profile.global_name || profile.username,
      picture: profile.avatar ? `https://cdn.discordapp.com/avatars/${profile.id}/${profile.avatar}.png` : null
    };
    setCookie(res, "artify_session", sign({ user, exp: Math.floor(Date.now() / 1000) + 60 * 60 * 24 * 14 }), 60 * 60 * 24 * 14);
    return safeRedirect(res, "/?auth=success");
  } catch (err) {
    console.error("Discord OAuth callback failed:", err.message);
    return safeRedirect(res, "/?auth=failed");
  }
}
