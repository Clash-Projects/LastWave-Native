import { createState, setCookie, safeRedirect, GOOGLE_CALLBACK } from "../_lib/auth.js";

export default function handler(req, res) {
  if (req.method !== "GET") return res.status(405).end("Method not allowed");
  const clientId = process.env.GOOGLE_WEB_CLIENT_ID;
  if (!clientId) return res.status(503).send("Google sign-in is not configured.");
  const state = createState();
  setCookie(res, "artify_oauth_state", state, 600);
  const params = new URLSearchParams({
    client_id: clientId,
    redirect_uri: GOOGLE_CALLBACK,
    response_type: "code",
    scope: "openid email profile",
    state,
    prompt: "select_account"
  });
  return safeRedirect(res, `https://accounts.google.com/o/oauth2/v2/auth?${params.toString()}`);
}
