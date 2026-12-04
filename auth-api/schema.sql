-- Run once against the NEW Artify authentication Neon database.
CREATE TABLE IF NOT EXISTS artify_users (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  email text NOT NULL UNIQUE,
  password_hash text,
  discord_id text UNIQUE,
  display_name text,
  email_verified boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT artify_user_has_login CHECK (password_hash IS NOT NULL OR discord_id IS NOT NULL)
);

CREATE TABLE IF NOT EXISTS artify_email_verifications (
  email text PRIMARY KEY,
  password_hash text NOT NULL,
  code_hash text NOT NULL,
  expires_at timestamptz NOT NULL,
  attempts integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS artify_oauth_states (
  state_hash text PRIMARY KEY,
  expires_at timestamptz NOT NULL
);

CREATE TABLE IF NOT EXISTS artify_oauth_codes (
  code_hash text PRIMARY KEY,
  user_id uuid NOT NULL REFERENCES artify_users(id) ON DELETE CASCADE,
  expires_at timestamptz NOT NULL
);

CREATE TABLE IF NOT EXISTS artify_rate_limits (
  rate_key text PRIMARY KEY,
  window_started_at timestamptz NOT NULL,
  attempts integer NOT NULL DEFAULT 1
);

CREATE INDEX IF NOT EXISTS artify_email_verifications_expiry_idx
  ON artify_email_verifications(expires_at);
CREATE INDEX IF NOT EXISTS artify_oauth_codes_expiry_idx
  ON artify_oauth_codes(expires_at);
