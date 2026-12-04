import { clearCookie, sendJson, requireMethod } from "../_lib/auth.js";

export default function handler(req, res) {
  if (!requireMethod(req, res, "POST")) return;
  clearCookie(res, "artify_session");
  return sendJson(res, 200, { success: true });
}
