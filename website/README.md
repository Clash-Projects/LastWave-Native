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
