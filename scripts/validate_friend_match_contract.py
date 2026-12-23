#!/usr/bin/env python3
"""Validate the frozen Friend Match contract, remote-config defaults, and migrations."""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CONTRACT_PATH = ROOT / "docs/contracts/friend-match.md"
CONFIG_PATH = ROOT / "app/src/main/res/raw/friend_match_remote_config_defaults.json"
KOTLIN_PATH = ROOT / "app/src/main/java/com/arc/app/core/config/FriendMatchRemoteConfigKeys.kt"

ERROR_CODES = {
    "ROOM_FULL",
    "ROOM_EXPIRED",
    "PLATFORM_MISMATCH",
    "BLOCKED",
    "ALREADY_IN_SESSION",
    "REQUEST_TAKEN",
    "INVALID_CODE",
    "NOT_PARTICIPANT",
    "CODE_NOT_SHARED",
    "INVALID_STATE",
    "INVALID_GAME",
    "RATE_LIMITED",
}
TASK_ISSUES = [
    "ARC-23", "ARC-26", "ARC-19", "ARC-24", "ARC-22", "ARC-20",
    "ARC-21", "ARC-25", "ARC-29", "ARC-27", "ARC-28", "ARC-32",
    "ARC-34", "ARC-30", "ARC-31", "ARC-33", "ARC-40", "ARC-37",
    "ARC-36", "ARC-42", "ARC-41", "ARC-38", "ARC-35", "ARC-39",
]
REMOTE_KEYS = {
    "friend_match_efootball_android_package_id": "EFOOTBALL_ANDROID_PACKAGE_ID",
    "friend_match_overlay_kill_switch": "OVERLAY_KILL_SWITCH",
    "friend_match_series_enabled": "SERIES_ENABLED",
    "friend_match_overlay_enabled": "OVERLAY_ENABLED",
}
REMOTE_DEFAULTS = {
    "friend_match_efootball_android_package_id": ("DEFAULT_EFOOTBALL_ANDROID_PACKAGE_ID", "\"\""),
    "friend_match_overlay_kill_switch": ("DEFAULT_OVERLAY_KILL_SWITCH", "true"),
    "friend_match_series_enabled": ("DEFAULT_SERIES_ENABLED", "false"),
    "friend_match_overlay_enabled": ("DEFAULT_OVERLAY_ENABLED", "false"),
}
RPC_NAMES = {
    "fm_list_rooms", "fm_create_listing", "fm_extend_listing", "fm_close_listing",
    "fm_join_listing", "fm_create_request", "fm_list_requests", "fm_accept_request", "fm_cancel_request",
    "fm_get_session", "fm_set_ready", "fm_set_join_method", "fm_set_game_code",
    "fm_get_game_code", "fm_mark_in_room", "fm_start_game", "fm_send_in_game_reminder",
    "fm_remove_participant", "fm_leave_session", "fm_close_session", "fm_submit_result",
    "fm_confirm_result", "fm_dispute_result", "fm_resolve_dispute", "fm_start_next_game",
    "fm_get_my_history", "fm_get_my_stats", "fm_get_head_to_head", "fm_list_friends",
    "fm_list_friend_requests", "fm_send_friend_request", "fm_cancel_friend_request",
    "fm_respond_friend_request", "fm_remove_friend", "fm_block_user", "fm_unblock_user",
    "fm_report_user", "fm_register_push_token", "fm_deactivate_push_token",
}
SECRET_PATTERNS = [
    re.compile(r"-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----", re.IGNORECASE),
    re.compile(r"\bAKIA[0-9A-Z]{16}\b"),
    re.compile(r"\bgh[pousr]_[A-Za-z0-9_]{30,}\b"),
    re.compile(r"\bgithub_pat_[A-Za-z0-9_]{30,}\b"),
    re.compile(r"\bAIza[0-9A-Za-z_-]{35}\b"),
    re.compile(r"\bxox[baprs]-[A-Za-z0-9-]{10,}\b"),
    re.compile(
        r"(?i)(?:SUPABASE_SERVICE_ROLE_KEY|SUPABASE_ACCESS_TOKEN|SUPABASE_DB_PASSWORD|"
        r"SERVICE_ROLE_KEY|AWS_SECRET_ACCESS_KEY|FIREBASE_PRIVATE_KEY|FIREBASE_SERVER_KEY|"
        r"FCM_SERVER_KEY)\s*[:=]\s*['\"]?[A-Za-z0-9_./+=-]{16,}"
    ),
]
SENSITIVE_FILE_NAMES = {"credentials.json", "service-account.json"}
SENSITIVE_FILE_NAME_PATTERN = re.compile(r"(?i)^\.env(?:\..*)?$")
SENSITIVE_SUFFIXES = {".pem", ".p12", ".pfx", ".key", ".jks", ".keystore"}


def fail(message: str) -> None:
    print(f"FAIL: {message}", file=sys.stderr)
    raise SystemExit(1)


def read_utf8(path: Path) -> str:
    try:
        return path.read_text(encoding="utf-8")
    except OSError as exc:
        fail(f"cannot read {path.relative_to(ROOT)}: {exc}")


def validate_contract() -> None:
    text = read_utf8(CONTRACT_PATH)
    required_sections = [
        "## 1. Wire conventions and authorization",
        "## 2. Frozen enum values",
        "## 3. DTOs",
        "## 4. RPC signatures",
        "## 5. Stable error codes",
        "## 6. State transitions and timeouts",
        "## 7. Deep links and navigation",
        "## 8. Overlay state/action contract",
        "## 9. Remote-config key contract",
        "## 11. Linear task-to-issue mapping",
    ]
    required_sections.append("### Frozen Android and Supabase file boundaries")
    for section in required_sections:
        if section not in text:
            fail(f"contract missing section: {section}")

    error_section = text.split("## 5. Stable error codes", 1)[1].split("## 6.", 1)[0]
    found_errors = set(re.findall(r"`([A-Z][A-Z_]+)`", error_section))
    if found_errors != ERROR_CODES:
        fail(f"error-code set mismatch; missing={sorted(ERROR_CODES - found_errors)}, extra={sorted(found_errors - ERROR_CODES)}")

    mapping_rows = re.findall(r"^\|\s*(\d+)\s*\|\s*(ARC-\d+)\s*\|", text, flags=re.MULTILINE)
    expected_rows = [(str(index), issue) for index, issue in enumerate(TASK_ISSUES, start=1)]
    if mapping_rows != expected_rows:
        fail(f"task-to-issue map mismatch: got {mapping_rows!r}")

    missing_rpcs = sorted(name for name in RPC_NAMES if f"{name}(" not in text)
    if missing_rpcs:
        fail(f"RPC signatures missing from contract: {', '.join(missing_rpcs)}")

    for marker in (
        "arc://friend-match/rooms",
        "arc://friend-match/listings/{listing_id}",
        "arc://friend-match/requests/{request_id}",
        "arc://friend-match/sessions/{session_id}",
        "OverlaySurface",
        "OverlayPanel",
        "app/src/main/java/com/arc/app/feature/friendmatch/ui/",
        "app/src/main/java/com/arc/app/feature/friendmatch/service/",
        "app/src/test/java/com/arc/app/feature/friendmatch/",
        "supabase/migrations/<14-digit-timestamp>_friend_match_<slice>.sql",
        "supabase/functions/friend-match-notifications/index.ts",
        "supabase/tests/friend_match_rls.sql",
    ):
        if marker not in text:
            fail(f"contract missing required route/state marker: {marker}")


def validate_remote_config() -> None:
    try:
        values = json.loads(read_utf8(CONFIG_PATH))
    except json.JSONDecodeError as exc:
        fail(f"remote-config defaults are invalid JSON: {exc}")
    if not isinstance(values, dict) or set(values) != set(REMOTE_KEYS):
        fail(f"remote-config key set mismatch: expected {sorted(REMOTE_KEYS)}, got {sorted(values) if isinstance(values, dict) else type(values).__name__}")

    package_id = values["friend_match_efootball_android_package_id"]
    if not isinstance(package_id, str):
        fail("eFootball package ID default must be a string")
    if package_id and not re.fullmatch(r"[a-z][a-z0-9_]*(?:\.[a-z][a-z0-9_]*)+", package_id):
        fail("non-empty eFootball package ID must be a valid lowercase Android package name")
    for key in ("friend_match_overlay_kill_switch", "friend_match_series_enabled", "friend_match_overlay_enabled"):
        if type(values[key]) is not bool:
            fail(f"{key} must be a JSON boolean")
    if values["friend_match_overlay_kill_switch"] is not True:
        fail("overlay kill switch default must fail closed (true)")
    if values["friend_match_series_enabled"] is not False or values["friend_match_overlay_enabled"] is not False:
        fail("series and overlay feature flags must default off")
    if package_id != "":
        fail("package ID must remain blank until the product owner verifies it")

    kotlin = read_utf8(KOTLIN_PATH)
    for key, constant in REMOTE_KEYS.items():
        pattern = rf'const val {re.escape(constant)}\s*=\s*"{re.escape(key)}"'
        if not re.search(pattern, kotlin):
            fail(f"Kotlin remote-config constant {constant} does not match JSON key {key}")
    for key, (constant, literal) in REMOTE_DEFAULTS.items():
        pattern = rf"const val {re.escape(constant)}\s*=\s*{re.escape(literal)}(?:\s|$)"
        if not re.search(pattern, kotlin):
            fail(f"Kotlin safe default {constant} does not match JSON value for {key}")


def validate_migration_order() -> None:
    migration_dir = ROOT / "supabase/migrations"
    migrations = sorted(migration_dir.glob("*.sql"))
    versions: list[str] = []
    pattern = re.compile(r"^(\d{14})_[a-z0-9][a-z0-9_-]*\.sql$")
    for migration in migrations:
        match = pattern.fullmatch(migration.name)
        if not match:
            fail(f"migration filename lacks a unique 14-digit timestamp prefix: {migration.name}")
        versions.append(match.group(1))
    if len(versions) != len(set(versions)):
        fail("duplicate migration timestamp/version prefix found")
    if versions != sorted(versions):
        fail("migration filenames are not ordered by timestamp")


def validate_changed_lines(base: str | None) -> None:
    if not base:
        candidates = [CONTRACT_PATH, CONFIG_PATH, KOTLIN_PATH]
        text = "\n".join(read_utf8(path) for path in candidates)
        changed_paths = [path.relative_to(ROOT).as_posix() for path in candidates]
    else:
        try:
            changed_paths = subprocess.check_output(
                ["git", "diff", "--name-only", "--diff-filter=ACMR", f"{base}...HEAD"],
                cwd=ROOT,
                text=True,
                stderr=subprocess.PIPE,
            ).splitlines()
            diff = subprocess.check_output(
                ["git", "diff", "--no-ext-diff", "--unified=0", f"{base}...HEAD", "--"],
                cwd=ROOT,
                text=True,
                stderr=subprocess.PIPE,
            )
        except subprocess.CalledProcessError as exc:
            fail(f"cannot inspect changed lines against {base}: {exc.stderr.strip()}")
        text = "\n".join(line[1:] for line in diff.splitlines() if line.startswith("+") and not line.startswith("+++"))

    for path in changed_paths:
        name = Path(path).name.lower()
        suffix = Path(path).suffix.lower()
        if name in SENSITIVE_FILE_NAMES or SENSITIVE_FILE_NAME_PATTERN.fullmatch(name) or suffix in SENSITIVE_SUFFIXES:
            fail(f"sensitive credential-like file added/changed: {path}")
    for pattern in SECRET_PATTERNS:
        if pattern.search(text):
            fail(f"secret-like value detected in added lines (pattern: {pattern.pattern})")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", help="base SHA for added-line secret scanning")
    args = parser.parse_args()

    validate_contract()
    validate_remote_config()
    validate_migration_order()
    validate_changed_lines(args.base)
    print("Friend Match contract, remote-config defaults, migration order, and changed-line scan: PASS")


if __name__ == "__main__":
    main()
