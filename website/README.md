# Artify Web Companion

This directory contains the web companion for the Artify Android application.

## Development

```bash
cd website
npm install
npm run dev
```

## Production build

```bash
npm run build
```

## Current implementation boundary

The first web UI milestone provides a responsive Artify shell with Home, Search, Library, Discover, Stats, Settings, a player control surface, and Google/Discord sign-in entry points. Sample catalogue entries are presentation-only. Real account authentication, catalogue/search APIs, playback streaming, user-library sync, downloads, and listening statistics must be connected to trusted backend/API services in subsequent implementation work. OAuth client secrets must never be placed in this directory or shipped to browsers.

The Android app remains the source of truth for its existing playback, local storage, downloads, and settings. The web client will use web-compatible services and will not modify Android user data.

## OAuth backend setup

The Vercel serverless handlers live in `api/` and must be deployed with the Vercel project **Root Directory** set to `website`. The static Vite app and the API handlers are then served from the same origin.

Configure these Vercel Environment Variables for Preview and Production as appropriate:

- `GOOGLE_WEB_CLIENT_ID` — Google OAuth Web client ID (public identifier).
- `GOOGLE_CLIENT_SECRET` — Google OAuth client secret (**server-only secret**).
- `DISCORD_CLIENT_ID` — Discord application client ID (public identifier).
- `DISCORD_CLIENT_SECRET` — Discord OAuth client secret (**server-only secret**).
- `AUTH_SESSION_SECRET` — a randomly generated secret with at least 32 characters.
- `APP_ORIGIN` — `https://artifyws.vercel.app`.

Register these exact OAuth redirect URIs with the providers:

- Google: `https://artifyws.vercel.app/api/auth/google/callback`
- Discord: `https://artifyws.vercel.app/api/auth/discord/callback`

The browser is redirected to `/api/auth/google` or `/api/auth/discord`. The callbacks validate the OAuth state, exchange the authorization code on the server, and issue a signed, HttpOnly session cookie. The session endpoints are `GET /api/auth/me` and `POST /api/auth/logout`.

**Important:** do not put either provider's client secret or `AUTH_SESSION_SECRET` in GitHub Actions Variables, Vite variables, source files, or the Android app. Public client IDs can be ordinary variables; client secrets belong in Vercel's encrypted Environment Variables. OAuth routes are not usable until those server-side values and provider redirect URIs are configured. This milestone does not yet connect the Android sign-in screen or persist user accounts in a database.
