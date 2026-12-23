-- Friend Match v0.2 — 0001 core schema (ARC-26).
-- Contract: docs/contracts/friend-match.md v1 (§2, §3, §6).
--
-- Additive only. Tables use text + CHECK for the frozen §2 enum literals
-- (uppercase ASCII, case-sensitive). Player identity is `auth.users(id)`
-- so fixtures that seed only auth users work; display data is resolved
-- opportunistically from `public.profiles` when present (see 0002).
--
-- Table names are the ones the contract §6 and the supabase/tests suites
-- pin down: fm_listings, fm_requests, fm_sessions, fm_series_games,
-- fm_game_attempts, game_secrets, listing_secrets.
-- Secret homes: `listing_secrets` stages a listing's pre-shared code
-- until fm_join_listing transfers it to game_secrets(session_id, 1)
-- (§6). game_secrets is per logical game (session_id, game_no); every
-- game slot needs a fresh code — codes are never copied forward.
--
-- Friends / blocks / reports / push-token tables & RPCs are ARC-20/21 and
-- intentionally not defined here; the baseline tables (blocks, reports,
-- friendly_requests, push_tokens) remain their source of truth.
-- Do NOT apply to live production from this branch without review.

-- ── Listings ────────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS public.fm_listings (
    listing_id   uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    host_id      uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    platform     text NOT NULL CHECK (platform = 'EFOOTBALL_ANDROID'),
    series_format text NOT NULL CHECK (series_format IN ('SINGLE', 'BO3', 'BO5')),
    team_type    text NOT NULL CHECK (team_type IN ('DREAM_TEAM', 'AUTHENTIC_TEAM')),
    rules        jsonb NOT NULL,
    region       text,
    language     text,
    status       text NOT NULL DEFAULT 'OPEN'
                 CHECK (status IN ('OPEN', 'CLAIMED', 'CLOSED', 'EXPIRED')),
    expires_at   timestamptz NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fm_listings_rules_shape CHECK (
        jsonb_typeof(rules) = 'object'
        AND (rules ->> 'match_length_minutes') IN ('5', '10', '15')
        AND jsonb_typeof(rules -> 'extra_time') = 'boolean'
        AND jsonb_typeof(rules -> 'penalties') = 'boolean'
        AND (rules ->> 'max_substitutions') ~ '^[0-5]$'
    )
);

-- ── Match requests ──────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS public.fm_requests (
    request_id    uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    requester_id  uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    platform      text NOT NULL CHECK (platform = 'EFOOTBALL_ANDROID'),
    series_format text NOT NULL CHECK (series_format IN ('SINGLE', 'BO3', 'BO5')),
    team_type     text NOT NULL CHECK (team_type IN ('DREAM_TEAM', 'AUTHENTIC_TEAM')),
    rules         jsonb NOT NULL,
    region        text,
    language      text,
    status        text NOT NULL DEFAULT 'OPEN'
                  CHECK (status IN ('OPEN', 'ACCEPTED', 'CANCELED', 'EXPIRED')),
    expires_at    timestamptz NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fm_requests_rules_shape CHECK (
        jsonb_typeof(rules) = 'object'
        AND (rules ->> 'match_length_minutes') IN ('5', '10', '15')
        AND jsonb_typeof(rules -> 'extra_time') = 'boolean'
        AND jsonb_typeof(rules -> 'penalties') = 'boolean'
        AND (rules ->> 'max_substitutions') ~ '^[0-5]$'
    )
);

-- ── Sessions ────────────────────────────────────────────────────────────────
-- Exactly one of listing_id / request_id is non-null. `expires_at` is the
-- current stage deadline (READY_CHECK 5m, CODE_EXCHANGE 15m, IN_GAME
-- 15m, RESULT_PENDING 5m, NEXT_GAME_READY 5m); read/action paths enforce
-- it even when the 0004 sweep has not run (§6). Terminal sessions keep
-- expires_at as the deadline they finished under; expiry enforcement
-- only fires on nonterminal statuses.
CREATE TABLE IF NOT EXISTS public.fm_sessions (
    session_id        uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id        uuid REFERENCES public.fm_listings(listing_id) ON DELETE CASCADE,
    request_id        uuid REFERENCES public.fm_requests(request_id) ON DELETE CASCADE,
    host_id           uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    joiner_id         uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    platform          text NOT NULL CHECK (platform = 'EFOOTBALL_ANDROID'),
    series_format     text NOT NULL CHECK (series_format IN ('SINGLE', 'BO3', 'BO5')),
    team_type         text NOT NULL CHECK (team_type IN ('DREAM_TEAM', 'AUTHENTIC_TEAM')),
    rules             jsonb NOT NULL,
    status            text NOT NULL DEFAULT 'READY_CHECK' CHECK (status IN (
        'READY_CHECK', 'CODE_EXCHANGE', 'IN_GAME', 'RESULT_PENDING', 'DISPUTED',
        'NEXT_GAME_READY', 'COMPLETED', 'CANCELED', 'EXPIRED')),
    host_ready        boolean NOT NULL DEFAULT false,
    joiner_ready      boolean NOT NULL DEFAULT false,
    host_next_ready   boolean NOT NULL DEFAULT false,
    joiner_next_ready boolean NOT NULL DEFAULT false,
    join_method       text CHECK (join_method IN ('OVERLAY', 'MANUAL')),
    joiner_in_room    boolean NOT NULL DEFAULT false,
    current_game_no   smallint NOT NULL DEFAULT 1 CHECK (current_game_no >= 1),
    max_games         smallint NOT NULL CHECK (max_games IN (1, 3, 5)),
    wins_needed       smallint NOT NULL CHECK (wins_needed IN (1, 2, 3)),
    host_series_wins   integer NOT NULL DEFAULT 0 CHECK (host_series_wins >= 0),
    joiner_series_wins integer NOT NULL DEFAULT 0 CHECK (joiner_series_wins >= 0),
    expires_at        timestamptz NOT NULL,
    completed_at      timestamptz,
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fm_sessions_one_origin CHECK (
        (listing_id IS NOT NULL AND request_id IS NULL)
        OR (listing_id IS NULL AND request_id IS NOT NULL)),
    CONSTRAINT fm_sessions_distinct_participants CHECK (host_id <> joiner_id),
    CONSTRAINT fm_sessions_format_consistency CHECK (
        (series_format = 'SINGLE' AND max_games = 1 AND wins_needed = 1)
        OR (series_format = 'BO3' AND max_games = 3 AND wins_needed = 2)
        OR (series_format = 'BO5' AND max_games = 5 AND wins_needed = 3)),
    CONSTRAINT fm_sessions_rules_shape CHECK (
        jsonb_typeof(rules) = 'object'
        AND (rules ->> 'match_length_minutes') IN ('5', '10', '15')
        AND jsonb_typeof(rules -> 'extra_time') = 'boolean'
        AND jsonb_typeof(rules -> 'penalties') = 'boolean'
        AND (rules ->> 'max_substitutions') ~ '^[0-5]$'
    ),
    CONSTRAINT fm_sessions_game_no_bound CHECK (current_game_no <= max_games)
);

-- One active session per user (host and joiner tracked separately).
-- RPCs also check this first and translate a unique_violation race into
-- ALREADY_IN_SESSION / REQUEST_TAKEN; this index is the last guard.
CREATE UNIQUE INDEX IF NOT EXISTS fm_sessions_one_active_host
    ON public.fm_sessions (host_id)
    WHERE status NOT IN ('COMPLETED', 'CANCELED', 'EXPIRED');
CREATE UNIQUE INDEX IF NOT EXISTS fm_sessions_one_active_joiner
    ON public.fm_sessions (joiner_id)
    WHERE status NOT IN ('COMPLETED', 'CANCELED', 'EXPIRED');
-- One session per claimed listing / accepted request.
CREATE UNIQUE INDEX IF NOT EXISTS fm_sessions_one_per_listing
    ON public.fm_sessions (listing_id) WHERE listing_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS fm_sessions_one_per_request
    ON public.fm_sessions (request_id) WHERE request_id IS NOT NULL;

-- ── Logical game slots ──────────────────────────────────────────────────────
-- One row per logical (session_id, game_no). Retries are separate
-- fm_game_attempts rows; a void attempt consumes no logical slot (§3).
CREATE TABLE IF NOT EXISTS public.fm_series_games (
    session_id uuid NOT NULL REFERENCES public.fm_sessions(session_id) ON DELETE CASCADE,
    game_no    smallint NOT NULL CHECK (game_no >= 1),
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (session_id, game_no)
);

-- ── Attempts ────────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS public.fm_game_attempts (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id   uuid NOT NULL REFERENCES public.fm_sessions(session_id) ON DELETE CASCADE,
    game_no      smallint NOT NULL CHECK (game_no >= 1),
    attempt_no   smallint NOT NULL CHECK (attempt_no >= 1),
    status       text NOT NULL DEFAULT 'READY' CHECK (status IN (
        'READY', 'IN_PROGRESS', 'RESULT_PENDING', 'DISPUTED', 'CONFIRMED', 'VOID')),
    host_score   smallint CHECK (host_score BETWEEN 0 AND 99),
    joiner_score smallint CHECK (joiner_score BETWEEN 0 AND 99),
    submitted_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
    confirmed_at timestamptz,
    voided_at    timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fm_game_attempts_unique_attempt
        UNIQUE (session_id, game_no, attempt_no)
);
-- At most one nonterminal attempt per logical game slot (§3).
CREATE UNIQUE INDEX IF NOT EXISTS fm_game_attempts_one_open
    ON public.fm_game_attempts (session_id, game_no)
    WHERE status IN ('READY', 'IN_PROGRESS', 'RESULT_PENDING', 'DISPUTED');

-- ── Secrets ─────────────────────────────────────────────────────────────────
-- Per-game host code. Never directly selectable by client roles (§1, §6);
-- the only read path is fm_get_game_code (0002). Password is optional,
-- 1–64 printable bytes, no control characters, preserved exactly.
CREATE TABLE IF NOT EXISTS public.game_secrets (
    session_id uuid NOT NULL REFERENCES public.fm_sessions(session_id) ON DELETE CASCADE,
    game_no    smallint NOT NULL CHECK (game_no >= 1),
    code       text NOT NULL CHECK (code ~ '^[0-9]{8}$'),
    password   text CHECK (
        password IS NULL
        OR (char_length(password) BETWEEN 1 AND 64
            AND password !~ '[[:cntrl:]]')),
    set_by     uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (session_id, game_no)
);
-- Staging home for a listing's pre-shared code, until join transfers it.
CREATE TABLE IF NOT EXISTS public.listing_secrets (
    listing_id uuid PRIMARY KEY
               REFERENCES public.fm_listings(listing_id) ON DELETE CASCADE,
    code       text NOT NULL CHECK (code ~ '^[0-9]{8}$'),
    password   text CHECK (
        password IS NULL
        OR (char_length(password) BETWEEN 1 AND 64
            AND password !~ '[[:cntrl:]]')),
    created_at timestamptz NOT NULL DEFAULT now()
);

-- ── Idempotency / reveal audit / disputes ──────────────────────────────────
-- Scope is (auth.uid(), rpc_name, key) (§1). Only successful results are
-- stored; a replayed success returns the stored payload verbatim.
CREATE TABLE IF NOT EXISTS public.fm_idempotency_keys (
    user_id       uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    rpc_name      text NOT NULL,
    idempotency_key uuid NOT NULL,
    result        jsonb NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, rpc_name, idempotency_key)
);
-- One row per distinct fm_get_game_code reveal attempt (audit + rate
-- limit + same-attempt idempotency, §4). Distinct attempts in a short
-- window are rate-limited in 0002.
CREATE TABLE IF NOT EXISTS public.fm_code_reveal_audits (
    attempt_id uuid NOT NULL,
    user_id    uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    session_id uuid NOT NULL REFERENCES public.fm_sessions(session_id) ON DELETE CASCADE,
    game_no    smallint NOT NULL CHECK (game_no >= 1),
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, attempt_id)
);
CREATE INDEX IF NOT EXISTS fm_code_reveal_audits_window
    ON public.fm_code_reveal_audits (user_id, session_id, game_no, created_at DESC);
-- Dispute records are private to the other participant and moderators
-- (no client read path in this PR); fm_dispute_result writes them,
-- fm_resolve_dispute (service-only) resolves them.
CREATE TABLE IF NOT EXISTS public.fm_disputes (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id    uuid NOT NULL REFERENCES public.fm_sessions(session_id) ON DELETE CASCADE,
    game_no       smallint NOT NULL CHECK (game_no >= 1),
    attempt_id    uuid NOT NULL REFERENCES public.fm_game_attempts(id) ON DELETE CASCADE,
    disputed_by   uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    reason        text NOT NULL CHECK (char_length(reason) BETWEEN 1 AND 500),
    resolution    text CHECK (resolution IN (
        'ACCEPT_PROPOSED_RESULT', 'SET_FINAL_SCORE', 'VOID_ATTEMPT')),
    resolved_by   uuid REFERENCES auth.users(id) ON DELETE SET NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    resolved_at   timestamptz
);
CREATE INDEX IF NOT EXISTS fm_disputes_session_game
    ON public.fm_disputes (session_id, game_no, created_at DESC);

-- ── Indexes: board / participant / game / lookup ────────────────────────────
CREATE INDEX IF NOT EXISTS fm_listings_board
    ON public.fm_listings (status, platform, series_format, team_type, expires_at);
CREATE INDEX IF NOT EXISTS fm_listings_keyset
    ON public.fm_listings (created_at DESC, listing_id DESC);
CREATE INDEX IF NOT EXISTS fm_listings_host
    ON public.fm_listings (host_id, created_at DESC);
CREATE INDEX IF NOT EXISTS fm_requests_board
    ON public.fm_requests (status, platform, series_format, team_type, expires_at);
CREATE INDEX IF NOT EXISTS fm_requests_keyset
    ON public.fm_requests (created_at DESC, request_id DESC);
CREATE INDEX IF NOT EXISTS fm_requests_requester
    ON public.fm_requests (requester_id, created_at DESC);
CREATE INDEX IF NOT EXISTS fm_sessions_host_status
    ON public.fm_sessions (host_id, status);
CREATE INDEX IF NOT EXISTS fm_sessions_joiner_status
    ON public.fm_sessions (joiner_id, status);
CREATE INDEX IF NOT EXISTS fm_sessions_expiry
    ON public.fm_sessions (expires_at)
    WHERE status NOT IN ('COMPLETED', 'CANCELED', 'EXPIRED');
CREATE INDEX IF NOT EXISTS fm_game_attempts_session_game
    ON public.fm_game_attempts (session_id, game_no, attempt_no DESC);

-- ── Row Level Security (policies & grants land in 0004) ────────────────────
-- Enabled now so no client-role access is possible between migrations;
-- all reads/writes go through SECURITY DEFINER RPCs (owner bypasses RLS).
ALTER TABLE public.fm_listings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_series_games ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_game_attempts ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.game_secrets ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.listing_secrets ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_idempotency_keys ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_code_reveal_audits ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_disputes ENABLE ROW LEVEL SECURITY;

-- Secret tables: zero client access from the first migration (§1, §6).
REVOKE ALL ON public.game_secrets FROM PUBLIC, anon, authenticated;
REVOKE ALL ON public.listing_secrets FROM PUBLIC, anon, authenticated;
REVOKE ALL ON public.fm_idempotency_keys FROM PUBLIC, anon, authenticated;
REVOKE ALL ON public.fm_code_reveal_audits FROM PUBLIC, anon, authenticated;
REVOKE ALL ON public.fm_disputes FROM PUBLIC, anon, authenticated;
