import { createState, setCookie, safeRedirect, DISCORD_CALLBACK } from "../_lib/auth.js";

export default function handler(req, res) {
  if (req.method !== "GET") return res.status(405).end("Method not allowed");
  const clientId = process.env.DISCORD_CLIENT_ID;
  if (!clientId) return res.status(503).send("Discord sign-in is not configured.");
  const state = createState();
  setCookie(res, "artify_oauth_state", state, 600);
  const params = new URLSearchParams({
    client_id: clientId,
    redirect_uri: DISCORD_CALLBACK,
    response_type: "code",
    scope: "identify email",
    state
  });
  return safeRedirect(res, `https://discord.com/oauth2/authorize?${params.toString()}`);
}
