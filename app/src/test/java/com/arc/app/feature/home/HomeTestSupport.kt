package com.arc.app.feature.home

import android.graphics.Bitmap
import com.arc.app.feature.auth.data.AuthRepository
import com.arc.app.feature.auth.domain.AuthResult
import com.arc.app.feature.home.data.HomeRpcClient
import com.arc.app.feature.home.data.HomeRpcError
import com.arc.app.feature.home.data.HomeRpcResult
import com.arc.app.feature.home.data.cache.HomeFeedCache
import com.arc.app.feature.home.domain.model.HomeFeed
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Shared fixtures for the ARC-53 Home suite: the fake `home_*` wire client,
 * an auth fake that can flip the session, an in-memory feed cache, and the
 * screenshot evidence writer used by the 412dp parity render.
 *
 * The wire fixtures speak the real `{"ok": ...}` envelopes decoded by
 * [com.arc.app.feature.home.data.decodeHomeEnvelope], so the repository tests
 * exercise production decoding rather than hand-built domain objects.
 */
internal object HomeWire {

    /** `home_user_summary` body with the caller's profile and badges. */
    fun summary(
        userId: String = "u1",
        displayName: String = "Alex",
        username: String = "alex",
        unreadChat: Int = 3,
    ): String = """
        {"ok":true,"data":{
          "profile":{"user_id":"$userId","display_name":"$displayName","username":"$username",
                     "avatar_url":null,"platform":"ps5","region":"eu"},
          "unread_notifications":0,"unread_chat":$unreadChat,"active_session_count":0,
          "series_played":4,"series_won":3}}
    """.trimIndent()

    /** `home_resume_card` body: `data: null` means nothing to resume. */
    const val RESUME_NONE: String = """{"ok":true,"data":null}"""

    /** `home_resume_card` body with an active session. */
    const val RESUME_ACTIVE: String = """
        {"ok":true,"data":{"session_id":"s1","status":"active","role":"host","platform":"ps5",
          "series_format":"bo3","team_type":"1v1","current_game_no":2,"max_games":3,
          "host_series_wins":1,"joiner_series_wins":0,"expires_at":null,
          "opponent":{"user_id":"u2","display_name":"Ninja"}}}
    """

    /** `home_room_highlights`: one open room hosted by someone else. */
    const val HIGHLIGHTS: String = """
        {"ok":true,"data":[{"listing_id":"l1","host":{"user_id":"u2","display_name":"Ninja"},
          "platform":"ps5","series_format":"bo3","team_type":"1v1","region":"eu",
          "language":"en","match_length_minutes":6,"expires_at":null,"created_at":null}]}
    """

    /** `home_featured_tournaments`: the ARC-49 seed SEF card. */
    const val FEATURED: String = """
        {"ok":true,"data":[{"tournament_id":"sef-championship-2026",
          "name":"SEF eFootball Championship 2026","description":"Play . Compete . Enjoy",
          "organizer":"Sade Esport Federation","format":"1v1","max_participants":128,
          "starts_at":"Dec 20 - 31, 2026","prize_pool":5000,"status":"open",
          "registration_open":true,"participant_count":128,"created_at":null}]}
    """

    /** `home_live_now`: the three approved rail matches. */
    const val LIVE: String = """
        {"ok":true,"data":[
          {"match_id":"rangers-united","player_a":{"user_id":"a","display_name":"Rangers"},
           "player_b":{"user_id":"b","display_name":"United"},"score_a":1,"score_b":0,
           "minute":32,"status":"ready"},
          {"match_id":"ninja-shroud","player_a":{"user_id":"c","display_name":"Ninja"},
           "player_b":{"user_id":"d","display_name":"Shroud"},"score_a":2,"score_b":1,
           "minute":68,"status":"ready"},
          {"match_id":"tenz-s1mple","player_a":{"user_id":"e","display_name":"TenZ"},
           "player_b":{"user_id":"f","display_name":"s1mple"},"score_a":0,"score_b":0,
           "minute":12,"status":"ready"}]}
    """

    /** `home_recent_activity` with every bucket empty. */
    const val ACTIVITY_EMPTY: String =
        """{"ok":true,"data":{"notifications":[],"friendlies":[],"sessions":[]}}"""

    /** `home_recent_activity` with one friendly result. */
    const val ACTIVITY_ONE: String = """
        {"ok":true,"data":{"notifications":[],
          "friendlies":[{"match_id":"f1","opponent":{"user_id":"u2","display_name":"Ninja"},
             "status":"completed","result":"2-0","created_at":null}],
          "sessions":[]}}
    """

    /** `{"ok":false}` error envelope carrying a stable server error code. */
    fun serverError(code: String, retryable: Boolean = true): String =
        """{"ok":false,"error":{"code":"$code","message":"nope","retryable":$retryable}}"""
}

/** Controllable [AuthRepository]: flip the session from a test. */
internal class FakeAuthRepository(
    initial: SessionStatus = SessionStatus.NotAuthenticated(),
) : AuthRepository {

    private val status = MutableStateFlow(initial)
    override val sessionStatus: StateFlow<SessionStatus> = status

    /** No-op auth calls: this fake only drives session transitions. */
    override suspend fun signUp(email: String, password: String): AuthResult<Unit> =
        AuthResult.Failure(com.arc.app.feature.auth.domain.AuthError.Network)

    override suspend fun signIn(email: String, password: String): AuthResult<Unit> =
        AuthResult.Failure(com.arc.app.feature.auth.domain.AuthError.Network)

    override suspend fun resendConfirmation(email: String): AuthResult<Unit> =
        AuthResult.Failure(com.arc.app.feature.auth.domain.AuthError.Network)

    override suspend fun signOut(): AuthResult<Unit> = AuthResult.Success(Unit)

    fun authenticate(userId: String) {
        status.value = SessionStatus.Authenticated(HomeSessions.session(userId))
    }

    /** Flip the session to signed-out (distinct from [AuthRepository.signOut]). */
    fun simulateSignOut() {
        status.value = SessionStatus.NotAuthenticated()
    }
}

/** Builds a real supabase-kt [UserSession] so `session.user?.id` resolves. */
internal object HomeSessions {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun session(userId: String): UserSession = json.decodeFromString(
        UserSession.serializer(),
        """{"access_token":"at","token_type":"bearer","expires_in":3600,"refresh_token":"rt",
            "user":{"id":"$userId","aud":"authenticated","role":"authenticated",
            "email":"a@b.c","phone":"","email_confirmed_at":"2026-01-01T00:00:00Z",
            "phone_confirmed_at":null,"factors":[],"created_at":"2026-01-01T00:00:00Z",
            "updated_at":"2026-01-01T00:00:00Z","app_metadata":{},"user_metadata":{},
            "identities":[]}}""",
    )
}

/**
 * Fake `home_*` client. Serves the ARC-49 seed envelopes by default; a test
 * overrides individual functions with [failWith] / [bodyFor], and [callCounts]
 * proves single-flight dedupe.
 */
internal class FakeHomeRpcClient : HomeRpcClient {

    val callCounts = ConcurrentHashMap<String, AtomicInteger>()
    val overrides = ConcurrentHashMap<String, HomeRpcResult>()
    var delayMs: Long = 0

    override suspend fun rpc(function: String): HomeRpcResult {
        callCounts.computeIfAbsent(function) { AtomicInteger(0) }.incrementAndGet()
        if (delayMs > 0) delay(delayMs)
        overrides[function]?.let { return it }
        return HomeRpcResult.Success(seedBody(function))
    }

    private fun seedBody(function: String): String = when (function) {
        "home_user_summary" -> HomeWire.summary()
        "home_resume_card" -> HomeWire.RESUME_NONE
        "home_room_highlights" -> HomeWire.HIGHLIGHTS
        "home_featured_tournaments" -> HomeWire.FEATURED
        "home_live_now" -> HomeWire.LIVE
        "home_recent_activity" -> HomeWire.ACTIVITY_ONE
        else -> error("unexpected home RPC: $function")
    }

    fun failWith(function: String, error: HomeRpcError) {
        overrides[function] = HomeRpcResult.Failure(error)
    }

    fun bodyFor(function: String, body: String) {
        overrides[function] = HomeRpcResult.Success(body)
    }

    fun calls(function: String): Int = callCounts[function]?.get() ?: 0
}

/** In-memory [HomeFeedCache] that records evictions. */
internal class FakeHomeFeedCache : HomeFeedCache {

    val store = mutableMapOf<String, HomeFeed>()
    var evictAllCount = 0

    override suspend fun read(userId: String): HomeFeed? = store[userId]

    override suspend fun write(userId: String, feed: HomeFeed) {
        store[userId] = feed
    }

    override suspend fun evict(userId: String) {
        store.remove(userId)
    }

    override suspend fun evictAll() {
        evictAllCount++
        store.clear()
    }
}

/**
 * Writes the ARC-53 parity render to disk. The primary target is the
 * repo-relative evidence path required by the ticket
 * (`app/reports/home-screenshots/home_412dp.png`) so the Operator can paste
 * the committed PNG inline; a build-dir copy is written too so the Gradle
 * artifact always carries the same bytes.
 */
internal object HomeScreenshotEvidence {

    const val FILE_NAME = "home_412dp.png"
    const val REPO_RELATIVE_PATH = "app/reports/home-screenshots/$FILE_NAME"

    /** Repo root: cwd is the `app` module during JVM tests, so walk up to settings.gradle.kts. */
    fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        // Fall back to the module's parent so the evidence path stays stable.
        return File(System.getProperty("user.dir")).absoluteFile.parentFile
            ?: File(System.getProperty("user.dir")).absoluteFile
    }

    /** Writes [bitmap] as a PNG to every evidence target and returns the files. */
    fun write(bitmap: Bitmap): List<File> = writeNamed(bitmap, FILE_NAME)

    /**
     * ARC-62: writes [bitmap] under [fileName] to the same evidence targets as
     * [write] (the Gradle `home.screenshotDir` build copy plus the committed
     * repo-relative `app/reports/home-screenshots/` artifact), and returns them.
     */
    fun writeNamed(bitmap: Bitmap, fileName: String): List<File> {
        val targets = buildList {
            System.getProperty("home.screenshotDir")
                ?.takeIf { it.isNotBlank() }
                ?.let { add(File(it, fileName)) }
            add(File(repoRoot(), "app/reports/home-screenshots/$fileName"))
        }
        return targets.map { target ->
            target.parentFile?.mkdirs()
            FileOutputStream(target).use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, output)) {
                    "failed to encode ${target.path}"
                }
            }
            target
        }
    }

    /**
     * ARC-64: appends one row to the DEC-004v2 fold matrix evidence next to the
     * per-size PNGs, so the measured fold budget ships with the screenshots.
     */
    fun writeMatrixRow(fileName: String, row: String) {
        val targets = buildList {
            System.getProperty("home.screenshotDir")
                ?.takeIf { it.isNotBlank() }
                ?.let { add(File(it, fileName)) }
            add(File(repoRoot(), "app/reports/home-screenshots/$fileName"))
        }
        targets.forEach { target ->
            target.parentFile?.mkdirs()
            target.writeText(row + "\n")
        }
    }

    private const val PNG_QUALITY = 100
}

/**
 * DEC-004v2 responsive oracle (ARC-62), re-baselined by DEC-008 (ARC-85) — the test-side
 * mirror of the frozen contract in `docs/contracts/home-ui.md` (ARC-59) §2/§3/§6 as amended
 * by DEC-008 (hero crop + tightened vertical rhythm).
 *
 * This object deliberately does NOT call any production `HomeMetrics` type:
 * ARC-60/61 own the production metrics API, and this oracle must stay valid
 * whichever shape they ship. Instead it recomputes the contract formulas
 * from the *measured* available height/width (§7: "assert formulas against
 * measured `availableHeight` and `WindowSizeClass` (±2dp)"), so the same
 * expectations hold against any DEC-004v2 + DEC-008-faithful implementation.
 *
 * In Robolectric the `safeDrawing` insets are 0dp, so the measured available
 * height is the full window height. On device the same formulas run on the
 * inset-adjusted height (DEC §6 tabulates that world with illustrative
 * 48dp status + 28dp gesture insets); [HomeResponsiveContractTest] pins that
 * table against these formulas.
 */
internal object Dec004v2 {

    /** DEC-004v2 design baseline: safeDrawing-adjusted height of 412x915 (§1). */
    const val DESIGN_BASELINE_HEIGHT_DP = 840f

    /** Elastic-hero factor (§2). */
    const val HERO_FACTOR = 0.35f

    const val SCALE_MIN = 0.85f
    const val SCALE_MAX = 1.0f

    // ── DEC-008 (ARC-85) hero crop ─────────────────────────────────────────
    // Owner red box: the hero card inflated to its 320dp cap while its copy block was shorter,
    // painting an empty navy band under the player's waist. DEC-008 ends the card ~16dp below
    // the lower of the "Register Now" CTA bottom and the figure's waist.
    //
    // The copy block is pinned by CI data, not by guesswork: constraining the card to 229dp
    // starved the Column's last child (the 48dp CTA) to exactly 14dp, so the content budget was
    // 229 - 20 - 14 = 195dp, the stack above the CTA was 195 - 14 = 181dp, and the frozen
    // copy block is 181 + 48 = 229dp. Hence the cropped card = 20*s + 229 + 16*s = 265dp at
    // s = 1: a 55dp crop of the retired band. The crop is subtracted from BOTH the scale-driven
    // target and the band so the hero stays scale-driven (no hardcoded rendered hero dp).
    const val HERO_COPY_STACK_DP = 229f
    const val HERO_PAD_TOP_DP = 20f
    const val HERO_PAD_BOTTOM_DP = 16f

    /** The copy bound the card hugs (265dp at s=1) and the crop it implies (320 - 265 = 55). */
    const val HERO_COPY_BOUND_DP = HERO_COPY_STACK_DP + HERO_PAD_TOP_DP + HERO_PAD_BOTTOM_DP
    const val HERO_CROP_DP = 320f - HERO_COPY_BOUND_DP

    /**
     * D4 growth cap on the card. Kept [HERO_CAP_GUARD_DP] above the copy bound on purpose: the
     * hero can never be capped below its own copy block, so the CTA is neither starved (the
     * 14dp regression CI caught) nor clipped (DEC-004v2 §4.5 / DEC-006 D2).
     */
    const val HERO_CAP_GUARD_DP = 16f
    const val HERO_MAX_DP = HERO_COPY_BOUND_DP + HERO_CAP_GUARD_DP

    /** Compact-width hero band after the crop (§2/DEC-008): `160..(320-55)`. */
    const val HERO_MIN_COMPACT_DP = 160f

    /** Medium/expanded-width hero band floor (§2/§5/DEC-008): `280-55`; ceiling shared. */
    const val HERO_MIN_TABLET_DP = 280f - HERO_CROP_DP

    /** Width at/above which the centered <=600dp tablet column applies (§5). */
    const val TABLET_MIN_WIDTH_DP = 600f
    const val TABLET_MAX_CONTENT_WIDTH_DP = 600f

    /**
     * Frozen baselines at s = 1.0 (§3.1) and fixed horizontal metrics (§3.2).
     * DEC-008 rebaselines the SECTION gap only: `24dp -> 16dp` (owner directive
     * "item 12dp / section 16dp"). ItemGap, featured, rail, quick tile, the chip row and
     * every §3.2 horizontal metric are untouched.
     */
    const val SECTION_GAP_BASE_DP = 16f
    const val ITEM_GAP_BASE_DP = 12f
    const val FEATURED_BASE_DP = 152f
    const val RAIL_TARGET_BASE_DP = 136f

    /** Realized rail height never drops below this intrinsic floor (§3.1/§6). */
    const val RAIL_REALIZED_MIN_DP = 130f
    const val QUICK_TILE_BASE_DP = 72f
    const val RAIL_CARD_WIDTH_DP = 268f

    // ── DEC-005 (v1.2.4+): the orange 88x88 "All" tile is REMOVED ───────────
    // The chips row is a fixed-height 48dp grey-pill rail that STARTS with the
    // Tournaments pill, default filter state is NONE (no chip selected), and no
    // orange 88x88 tile exists anywhere. EX-3 (All tile) stays historical for
    // v1.2.3 and is never re-litigated here.
    const val CHIP_ROW_HEIGHT_DP = 48f
    const val RETIRED_ALL_TILE_TAG = "home_category_all"
    const val RETIRED_ALL_TILE_CD = "All categories"
    const val RETIRED_ALL_TILE_LABEL = "All"

    /** DEC-005 §2 frozen chips-row order; the first entry leads the row. */
    val CHIP_LABELS: List<String> = listOf("Tournaments", "Friendlies", "Teams", "Rankings", "Favorites")

    /**
     * Section blocks that make up the primary fold (DEC §4: sections 1-6). Greeting keeps the
     * ARC-64 EMPIRICAL 62dp calibration (Sora 28/34 + Inter 15/22 line boxes plus the block's
     * own 6dp bottom padding as Robolectric measures it) -- DEC-008 does not touch the greeting
     * block, so re-deriving it would de-calibrate the reported contract fold for no reason.
     * The hero pager dot BOX stays the frozen 48x28 target, while the dots ROW is
     * 28 + 2 x 2dp vertical padding = 32dp under DEC-008 (was 36dp).
     */
    const val GREETING_BLOCK_DP = 62f
    const val SEARCH_ROW_DP = 48f
    const val HERO_DOTS_DP = 28f
    const val HERO_DOTS_ROW_DP = 32f
    const val SECTION_HEADER_DP = 48f

    /** Fixed horizontal metrics — never scaled by s (§3.2, zero tolerance). */
    const val HORIZONTAL_PADDING_DP = 16f
    const val HORIZONTAL_ITEM_GAP_DP = 12f

    /** Fixed chrome heights (§3.1). */
    const val TOP_BAR_HEIGHT_DP = 56f
    const val BOTTOM_BAR_HEIGHT_DP = 80f

    /** Hard accessibility floors (§4) — absolute, no tolerance below. */
    const val TOUCH_TARGET_MIN_DP = 48f
    const val BODY_TEXT_MIN_SP = 13f
    const val LABEL_TEXT_MIN_SP = 12f

    /** DEC §7 spacing tolerance for formula asserts. */
    const val TOLERANCE_DP = 2f

    /** One matrix row's scaled metrics, computed from measured available size. */
    data class Scaled(
        val availableHeightDp: Float,
        val widthDp: Float,
        val isTabletWidth: Boolean,
        val scale: Float,
        val heroDp: Float,
        /** DEC-008 realized card height: the cropped target, never shorter than its copy. */
        val heroRealizedDp: Float,
        /** DEC-008 owner red box: dp between the hero card's bottom edge and its CTA bottom. */
        val heroTailDp: Float,
        val sectionGapDp: Float,
        val itemGapVerticalDp: Float,
        val featuredDp: Float,
        val railTargetDp: Float,
        val quickTileDp: Float,
        val contentLeftDp: Float,
        val contentWidthDp: Float,
    )

    private fun clamp(value: Float, min: Float, max: Float): Float =
        if (value < min) min else if (value > max) max else value

    /**
     * DEC-004v2 §1–§3 formulas for a measured available size as amended by DEC-008:
     * the hero target is the elastic 35% target minus the scaled [HERO_CROP_DP], clamped
     * into the cropped band. Tablet width (>=600dp) pins s = 1.0 and the (cropped) max
     * band, and centers a <=600dp content column (§5); compact width derives s/hero from
     * available height only.
     */
    fun scale(availableHeightDp: Float, widthDp: Float): Scaled {
        val tablet = widthDp >= TABLET_MIN_WIDTH_DP
        val s = if (tablet) SCALE_MAX else clamp(availableHeightDp / DESIGN_BASELINE_HEIGHT_DP, SCALE_MIN, SCALE_MAX)
        val heroMin = if (tablet) HERO_MIN_TABLET_DP else HERO_MIN_COMPACT_DP
        val hero = clamp(availableHeightDp * HERO_FACTOR - HERO_CROP_DP * s, heroMin, HERO_COPY_BOUND_DP)
        val heroRealized = clamp(HERO_COPY_STACK_DP + (HERO_PAD_TOP_DP + HERO_PAD_BOTTOM_DP) * s, hero, HERO_MAX_DP)
        val contentWidth = if (tablet) TABLET_MAX_CONTENT_WIDTH_DP else widthDp
        return Scaled(
            availableHeightDp = availableHeightDp,
            widthDp = widthDp,
            isTabletWidth = tablet,
            scale = s,
            heroDp = hero,
            heroRealizedDp = heroRealized,
            // == HERO_PAD_BOTTOM_DP * s: the card ends ~16dp below the CTA (the red box).
            heroTailDp = heroRealized - (HERO_PAD_TOP_DP * s + HERO_COPY_STACK_DP),
            sectionGapDp = SECTION_GAP_BASE_DP * s,
            itemGapVerticalDp = ITEM_GAP_BASE_DP * s,
            featuredDp = FEATURED_BASE_DP * s,
            railTargetDp = RAIL_TARGET_BASE_DP * s,
            quickTileDp = maxOf(QUICK_TILE_BASE_DP * s, TOUCH_TARGET_MIN_DP),
            contentLeftDp = (widthDp - contentWidth) / 2f,
            contentWidthDp = contentWidth,
        )
    }

    /**
     * DEC §4 "primary fit-to-viewport fold" budget: the feed viewport is the
     * available height minus the pinned bottom bar.
     */
    fun foldViewportDp(availableHeightDp: Float): Float = availableHeightDp - BOTTOM_BAR_HEIGHT_DP

    /**
     * Contract-computed height of the primary fold (sections 1-6: top bar,
     * greeting, search + filter, hero, chips, Featured header + card) under
     * the §2/§3.1 scaled metrics. Comparing this with the measured featured
     * card bottom proves the layout implements DEC-004v2 faithfully; the fit
     * verdict then follows from the contract's own arithmetic.
     */
    fun foldContentDp(scaled: Scaled): Float {
        val gap = scaled.sectionGapDp
        val featured = maxOf(FEATURED_BASE_DP * scaled.scale, FEATURED_BASE_DP * SCALE_MIN)
        return TOP_BAR_HEIGHT_DP + gap +
            GREETING_BLOCK_DP + gap +
            SEARCH_ROW_DP + gap +
            scaled.heroRealizedDp + HERO_DOTS_ROW_DP + gap +
            CHIP_ROW_HEIGHT_DP + gap +
            SECTION_HEADER_DP + scaled.itemGapVerticalDp + featured
    }

    /** True when the contract's own metrics put the whole fold above the bar. */
    fun foldFits(scaled: Scaled): Boolean =
        foldContentDp(scaled) <= foldViewportDp(scaled.availableHeightDp) + TOLERANCE_DP

    /** Operator-facing DEC §6 row label for a measured window. */
    fun rowLabel(widthDp: Float, heightDp: Float): String =
        "${widthDp.toInt()}x${heightDp.toInt()}"

    /**
     * Primary-fold budget for one matrix size (ARC-64), measured on the real
     * layout. Only the **D1** finding is pinned.
     *
     * History: the ARC-64 first pass pinned a hero-CTA clip (D2), an unreachable
     * feed tail (D3) and a hero-height overshoot (D4). All three are fixed in
     * production — `#63` grows the hero with `heightIn(min)` so its frozen copy
     * always fits and attaches the §4 scroll fallback unconditionally, and `#64`
     * capped that growth. DEC-008 moves the band to the cropped copy bound and keeps the cap
     * 16dp above it (`heightIn(min = heroHeight, max = heroHeightMax)` = `[.., 281]`) so the card
     * hugs its copy (`265dp` at s = 1) instead of trailing a dead navy tail, and so no font-metric
     * variance in the copy block can starve the CTA (CI saw a `44dp` CTA at a 4dp guard).
     * They are therefore asserted directly (no clip, no stranded tail, hero
     * inside `[heroHeight, heroHeightMax]`) instead of pinned: a regression fails at once.
     *
     * What remains is D1: on compact heights DEC §4's "zero-swipe on the primary
     * fold" is unsatisfiable, because the fold's mandated floors (top bar,
     * greeting, search, hero, pager dots, chips row, section header + featured
     * card) already exceed the space above the pinned bar. Scroll there is the
     * expected, contract-permitted outcome; the fold overflow is pinned per size
     * so any `ui/` reflow that changes it is caught and re-baselined
     * deliberately.
     */
    data class FoldBudget(
        /** dp of the primary fold (featured card bottom) below the fold viewport; ≤0 = fits. */
        val overflowDp: Float,
    )

    /**
     * Pinned per-size fold overflow — **DEC-008 (ARC-85) re-baseline** of the ARC-64 numbers,
     * Robolectric 0dp-inset windows, ±[TOLERANCE_DP]. `null` disables the pin for a size, which
     * makes the suite REPORT the measurement instead of asserting it.
     *
     * These are anchored on MEASURED CI data, not on a re-derived model: run 52131491320 rendered
     * the hero at the then-capped 229dp and reported the fold overflow per size (412x915 = -65,
     * 412x960 = -110, 360x800 = +43, 393x873 = -22, 673x841 = -1, and 360x640 / 800x1280 = the
     * ARC-64 anchors shifted by the same `-(320-229) - 5*(24-16)*s - 4` = +190 / -441). DEC-008
     * then raises only the hero card, from 229dp to its copy bound `229 + 36 * s`, so each pin is
     * that measured value plus `heroRealizedDp - 229`. Run 52133883999 then confirmed six of the
     * seven pins exactly and reported `360x640 = 226.0` against a derived `220.6` — that row's
     * 229-card anchor had never been measured (it was extrapolated from the ARC-64 +319), so the
     * pin below takes the measured value:
     *
     * | row | ARC-64 | 229-card measured | **DEC-008 pin** | s | hero realized |
     * | --- | ---: | ---: | ---: | ---: | ---: |
     * | 360x640  | +319  | +195.4 | **+226**  | 0.850 | 259.6 |
     * | 360x800  | +177  | +43   | **+77.3**  | 0.952 | 263.3 |
     * | 393x873  | +112  | -22   | **+14**    | 1.000 | 265.0 |
     * | 412x915  | +70   | -65   | **-29**    | 1.000 | 265.0 |
     * | 412x960  | +25   | -110  | **-74**    | 1.000 | 265.0 |
     * | 673x841  | +133  | -1    | **+35**    | 1.000 | 265.0 |
     * | 800x1280 | -306  | -441  | **-405**   | 1.000 | 265.0 |
     *
     * Honest consequence of the crop: the fold shrinks by ~99dp per row. The primary fold (hero +
     * dots + chips + Featured header + Featured card) now FITS above the pinned bar at 412x915
     * (-29), 412x960 (-74) and on tablet (-405); at 360x640 / 360x800 it still overflows, and at
     * 393x873 (+14) / 673x841 (+35) it overflows only by the last few dp of the Featured card
     * itself — everything above it (hero, dots, chips, Featured header) is on screen, which is what
     * the owner's "no big gap" ask requires. The DEC-006 D1 behaviour (scroll with every §4 floor
     * intact) therefore still applies to those four rows, and the full feed still needs the scroll
     * fallback at every phone size.
     */
    var PINNED: Map<String, FoldBudget> = mapOf(
        "360x640" to FoldBudget(overflowDp = 226f),
        "360x800" to FoldBudget(overflowDp = 77.3f),
        "393x873" to FoldBudget(overflowDp = 14f),
        "412x915" to FoldBudget(overflowDp = -29f),
        "412x960" to FoldBudget(overflowDp = -74f),
        "673x841" to FoldBudget(overflowDp = 35f),
        // Tablet row: the fold fits with 405dp to spare, i.e. zero-swipe holds (DEC-006 §2).
        "800x1280" to FoldBudget(overflowDp = -405f),
    )

    fun pinnedFor(widthDp: Float, heightDp: Float): FoldBudget? = PINNED[rowLabel(widthDp, heightDp)]
}
