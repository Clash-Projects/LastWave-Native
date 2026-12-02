# ListenBrainz history import

Bulk backfills use the official authenticated user-export archive. They do not
crawl `/listens` through an account's history. No network work starts until the
user taps the import action.

The documented `/1/user-export` API uses pending/processing/available states.
The currently published server implementation uses `/1/export/`,
`/1/export/list`, and waiting/in_progress/completed states. The client tries the
documented route first and switches to the source-backed route only on 404/405.
It reuses an existing job on 409 (or the source API's already-requested 400).
Archive availability is checked by the server; the client does not assume a
fixed retention period. A missing or expired saved archive is recreated once.

The export worker writes `user.json`, `listens/YYYY/M.jsonl`, and unrelated
feedback/pinned-recording entries. Only the listens files feed local statistics.
Each JSONL row carries `listened_at` (seconds, potentially fractional) and
`track_metadata`; duration is optional in additional_info. Original dates,
artist/title/album and known durations are retained. The archive is streamed
without extraction, in batches of 250 listens. One line is capped at 1 MiB.
Stable source/account/time/track event IDs make a restarted download idempotent.
Malformed JSON pauses the import; missing metadata is counted and reported.

The export route and identifier are saved before polling. Polls wait 15 seconds
and stop after ten background minutes, leaving a Resume action. Cancellation
also closes a response being downloaded. HTTP 429 Retry-After is persisted so
repeated taps cannot immediately bypass the requested pause. Clearing local
history cancels the import, then clears its checkpoint and both local-stat tables.

Primary references inspected:

- https://listenbrainz.readthedocs.io/en/latest/users/api/core.html
- https://github.com/metabrainz/listenbrainz-server/blob/master/listenbrainz/webserver/views/export_api.py
- https://github.com/metabrainz/listenbrainz-server/blob/master/listenbrainz/background/export.py
- https://github.com/metabrainz/listenbrainz-server/blob/master/listenbrainz/tests/integration/test_export.py
