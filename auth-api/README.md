# Artify Authentication API

API-only Vercel Functions project. It does not serve a user-facing website.

## Endpoints

- `GET /api/health`
- `POST /api/auth/email/register` — creates a pending signup and emails a six-digit code
- `POST /api/auth/email/verify` — consumes the one-time code and creates the account
- `POST /api/auth/email/login`
- `GET /api/auth/discord/start` — returns Discord authorization URL
- `GET /api/auth/discord/callback` — server-side token exchange, then redirects to the app deep link with a short-lived one-time code
- `POST /api/auth/discord/exchange` — consumes that code and returns an Artify session
- `GET /api/auth/me`
- `POST /api/auth/password/change`

## Database

Create a new Neon project/database named `artify-auth` in the Singapore (`sin1`) region for the app's India-first audience. Run `schema.sql` once using the Neon SQL Editor. Use the pooled connection string as `DATABASE_URL`.

## Vercel environment variables

Set these on the API-only Vercel project:

- `DATABASE_URL`
- `JWT_SECRET` — generate a unique random secret (32+ bytes)
- `RESEND_API_KEY`
- `EMAIL_FROM` — a sender identity verified by Resend
- `DISCORD_CLIENT_ID`
- `DISCORD_CLIENT_SECRET`
- `DISCORD_REDIRECT_URI` — exact URL: `https://YOUR-API-DOMAIN/api/auth/discord/callback`
- `APP_DEEP_LINK` — `artify://auth-callback`

Never put server secrets in Android BuildConfig, source code, or APK resources.

## Security notes

Passwords are hashed with bcrypt cost 12. Verification codes are HMAC-hashed in the database, expire after ten minutes, and are one-time use. Discord state and app exchange codes are random, hashed, expiring, and one-time use. JWTs are signed server-side. Database-backed rate limits protect signup, verification, login, and OAuth start.

The Android app still needs its client-side screens, API client, secure token storage, and callback handling wired to these endpoints before users can sign in.
