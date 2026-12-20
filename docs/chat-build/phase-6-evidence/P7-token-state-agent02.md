# Phase 7 Token-Table Live State — Agent 02

**Task:** ALK-15 · Phase 7 plan T3 / P4  
**Environment:** Supabase connector, project ref `krqhbunzsyzooghthhwt` (`eArena`)  
**Method:** SELECT-only SQL through the Supabase connector; no secrets retrieved or included.  
**Evidence timestamp:** 2026-12-20 (UTC)

## Category 1 — Live schema and row-count facts

### `push_tokens`

**Query (exact):**

```sql
SELECT table_schema, table_name, column_name, data_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'public'
  AND table_name IN ('push_tokens', 'notifications', 'profiles')
ORDER BY table_name, ordinal_position;
```

**Result:** `public.push_tokens` exists. Columns:

| Column | Type | Nullable | Default |
|---|---|---:|---|
| `user_id` | uuid | NO | none |
| `token` | text | NO | none |
| `platform` | text | NO | `'android'::text` |
| `created_at` | timestamp with time zone | NO | `now()` |

The same result lists `push_tokens_pkey` as a composite primary key on (`user_id`, `token`), plus FK `push_tokens_user_id_fkey` on `user_id`; the exact constraint query is in Category 2.

### `notifications`

The same information-schema query confirms `public.notifications` exists, with columns:

- `id` uuid NOT NULL DEFAULT `gen_random_uuid()`
- `user_id` uuid NOT NULL
- `type` text NOT NULL
- `title` text NOT NULL
- `body` text NOT NULL DEFAULT `''::text`
- `data` jsonb NOT NULL DEFAULT `'{}'::jsonb`
- `read_at` timestamp with time zone nullable
- `created_at` timestamp with time zone NOT NULL DEFAULT `now()`

**Exact row-count query:**

```sql
SELECT 'push_tokens' AS table_name, count(*)::bigint AS row_count
FROM public.push_tokens
UNION ALL
SELECT 'notifications', count(*)::bigint
FROM public.notifications;
```

**Result at query time:** `push_tokens` = 0 rows; `notifications` = 0 rows. These are point-in-time counts, not guarantees about later writes.

### RLS enabled

**Query (exact):**

```sql
SELECT c.relname AS table_name, c.relrowsecurity AS rls_enabled
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public'
  AND c.relname IN ('push_tokens', 'notifications', 'profiles')
ORDER BY c.relname;
```

**Result:** RLS is enabled (`true`) for all three tables: `notifications`, `profiles`, and `push_tokens`.

## Category 2 — RLS policy evidence and token upsert/delete posture

**Query (exact):**

```sql
SELECT schemaname, tablename, policyname, permissive, roles, cmd, qual, with_check
FROM pg_policies
WHERE schemaname = 'public'
  AND tablename IN ('push_tokens', 'notifications', 'profiles')
ORDER BY tablename, policyname;
```

**Observed `push_tokens` policies (all PERMISSIVE, role `{authenticated}`):**

| Policy | Command | `qual` | `with_check` |
|---|---|---|---|
| `push_tokens_select_own` | SELECT | `(user_id = auth.uid())` | NULL |
| `push_tokens_insert_own` | INSERT | NULL | `(user_id = auth.uid())` |
| `push_tokens_update_own` | UPDATE | `(user_id = auth.uid())` | `(user_id = auth.uid())` |
| `push_tokens_delete_own` | DELETE | `(user_id = auth.uid())` | NULL |

**Read-only constraint query (exact):**

```sql
SELECT tc.table_name, tc.constraint_name, tc.constraint_type, kcu.column_name
FROM information_schema.table_constraints tc
LEFT JOIN information_schema.key_column_usage kcu
  ON tc.constraint_catalog = kcu.constraint_catalog
 AND tc.constraint_schema = kcu.constraint_schema
 AND tc.table_name = kcu.table_name
 AND tc.constraint_name = kcu.constraint_name
WHERE tc.table_schema = 'public'
  AND tc.table_name = 'push_tokens'
ORDER BY tc.constraint_name, kcu.ordinal_position;
```

**Result:** `push_tokens_pkey` is a PRIMARY KEY on both `user_id` and `token`; `push_tokens_user_id_fkey` is a FOREIGN KEY on `user_id`. (The catalog also lists not-null checks and token/platform checks.)

**Policy interpretation:** Authenticated users have SELECT, INSERT, UPDATE, and DELETE policy predicates scoped to `user_id = auth.uid()` (INSERT uses the equivalent `WITH CHECK`). The composite primary key supplies a conflict target. Therefore, observed RLS permits self-owned token upsert/update and deletion, subject to ordinary authenticated session and database constraints. This is a policy/schema assessment only; no write was attempted.

## Category 3 — Notifications/profile facts and documentation reconciliation

From the same information-schema query in Category 1, `profiles.notifications_private` exists as `boolean NOT NULL DEFAULT true`.

Observed policies from the `pg_policies` query:

- `notifications_select_own`: authenticated SELECT, `qual = (user_id = auth.uid())`.
- `notifications_update_own`: authenticated UPDATE, both `qual` and `with_check` are `(user_id = auth.uid())`.
- The query returned no authenticated INSERT policy for `notifications`.
- `profiles` has `profiles_insert_self` with `with_check = (id = auth.uid())`; `profiles_update_self` with both conditions `(id = auth.uid())`; and authenticated `profiles_select_all` with `qual = true`.

**Documentation conflict resolution (fact vs interpretation):** live catalog evidence confirms the `push_tokens` table exists, contrary to the statement “No device-token table” at `docs/chat-build/audit-0.md:68`; the preceding `audit-0.md:61–64` statement that it exists is consistent with live state. `docs/07-database.md:115`, `docs/09-chat-architecture.md:46,139`, and `docs/06-architecture.md:115` also identify `push_tokens` for device tokens. `docs/09-chat-architecture.md:46` describes chat pushes as a product choice without a notification row; live `notifications` exists but currently has zero rows. This current row count alone cannot prove whether chat ever inserted notifications; however, live `pg_policies` has no authenticated INSERT policy for `notifications`.

## Category 4 — Verdict, boundaries, and limitations

**Verdict:** `push_tokens` is the verified FCM token home for the Phase 7 client lifecycle. The live schema has a (`user_id`, `token`) primary key and authenticated self-owned SELECT/INSERT/UPDATE/DELETE RLS policies, so a self-owned upsert-on-login and delete-on-logout are policy-compatible. `notifications` is a separate table (present, currently empty, with no authenticated INSERT policy in the observed policy set). `profiles.notifications_private` exists and defaults to `true`.

**Queries denied:** none.  
**Limitations:** only live catalog/schema/policy metadata and counts were queried. No data rows or secrets were read; no DML, DDL, migration, or policy changes were made. A zero count is only true at query time and does not establish historical behavior.
