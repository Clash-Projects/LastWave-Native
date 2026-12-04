import { cookieMap, verify, sendJson, requireMethod } from "../_lib/auth.js";

export default function handler(req, res) {
  if (!requireMethod(req, res, "GET")) return;
  try {
    const session = verify(cookieMap(req).artify_session);
    if (!session?.user) return sendJson(res, 200, { authenticated: false, user: null });
    return sendJson(res, 200, { authenticated: true, user: session.user });
  } catch {
    return sendJson(res, 200, { authenticated: false, user: null });
  }
}
