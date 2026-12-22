package com.arc.app.feature.championleague.domain

/**
 * Generates the Arc Champion League league-phase schedule.
 *
 * Structure (notebook spec2026-12-17, mimics the UCL league stage):
 * -36 players sorted by seed →4 pots of9 (seeds1–9,10–18,19–27,28–36).
 * - Every player faces exactly2 opponents from EACH pot (own included) =8 matches.
 * - No pairing repeats.
 * - Matches are coloured into matchdays so a player plays at most once per day.
 *
 * Graph construction (deterministic):
 * - Within each pot: three triangles on index groups (0,1,2)(3,4,5)(6,7,8)
 *   → each player2 in-pot opponents (9 edges per pot).
 * - Each pot pair (X,Y), X above Y: edges (X_k ↔ Y_k) and (X_k ↔ Y_{k+1 mod9})
 *   → each side degree2 (18 edges per pair).
 * Totals:4×9 +6×18 =144 matches; per player2+3×2 =8 opponents ✓.
 *
 * Matchdays: exact edge-colouring of the (line-graph) constraint with8 colours
 * via deterministic DSatur backtracking; falls back to 9 colours only if forced
 * (schedule is flexible per product decision).
 */
object LeagueFixtureGenerator {

    const val PLAYER_COUNT =36
    const val POT_SIZE =9
    const val POT_COUNT =4
    const val MATCHES_PER_PLAYER =8
    const val OPPONENTS_PER_POT =2
    const val LEAGUE_MATCHES =144

    /** Pot number1..4 for a player by seed order. */
    fun potOf(seedOrder: Int): Int {
        require(seedOrder in 1..PLAYER_COUNT) { "seedOrder out of range: $seedOrder" }
        return (seedOrder -1) / POT_SIZE +1
    }

    fun generate(players: List<LeaguePlayer>): LeagueSchedule {
        require(players.size == PLAYER_COUNT) { "expected$PLAYER_COUNT players, got ${players.size}" }
        require(players.map { it.seedOrder }.toSet() == (1..PLAYER_COUNT).toSet()) {
            "seedOrder must be a permutation of1..$PLAYER_COUNT"
        }
        val sorted = players.sortedBy { it.seedOrder }
        val edges = buildEdges(sorted)
        require(edges.size == LEAGUE_MATCHES) { "edge count ${edges.size} != $LEAGUE_MATCHES" }

        val colors = colorEdges(edges)
        val fixtures = edges.mapIndexed { i, (u, v) ->
            LeagueFixture(
                matchday = colors[i] +1,
                homeId = sorted[minOf(u, v)].id,
                awayId = sorted[maxOf(u, v)].id,
            )
        }.sortedWith(compareBy({ it.matchday }, { it.homeId }, { it.awayId }))

        return LeagueSchedule(fixtures = fixtures, matchdays = colors.maxOrNull()!! +1)
    }
    private fun buildEdges(sorted: List<LeaguePlayer>): List<Pair<Int, Int>> {
        val edges = LinkedHashSet<Pair<Int, Int>>()
        fun add(a: Int, b: Int) {
            require(a != b) { "self pairing" }
            edges += if (a < b) a to b else b to a
        }
        // Within-pot triangles by seed index groups.
        for (pot in 0 until POT_COUNT) {
            val base = pot * POT_SIZE
            for (group in 0 until 3) {
                val i = base + group *3
                add(i, i +1)
                add(i +1, i +2)
                add(i +2, i)
            }
        }
        // Cross-pot: each pair gets shifts {0,1} on the9-slot circle.
        for (potX in 0 until POT_COUNT) {
            for (potY in potX +1 until POT_COUNT) {
                val bx = potX * POT_SIZE
                val by = potY * POT_SIZE
                for (k in 0 until POT_SIZE) {
                    add(bx + k, by + k) // shift0
                    add(bx + k, by + (k +1) % POT_SIZE) // shift1
                }
            }
        }
        return edges.toList()
    }

    /**
     * Edge colouring: each colour = one matchday; edges sharing a player must
     * differ. Deterministic DSatur backtracking on the line graph (n=144),
     * bounded so it can never hang: prefers8 matchdays, falls back to 9.
     */
    private fun colorEdges(edges: List<Pair<Int, Int>>): IntArray {
        val n = edges.size
        val incident = Array(PLAYER_COUNT) { mutableListOf<Int>() }
        edges.forEachIndexed { i, (u, v) ->
            incident[u] += i
            incident[v] += i
        }
        val adj = Array(n) { IntArray(16) { -1 } } // neighbour lists (degree ≤14)
        val adjSize = IntArray(n)
        // Each player's incident edges form a clique; edge ids are unique per
        // player, so a plain a != b pass suffices.
        for (list in incident) {
            for (a in list) {
                for (b in list) {
                    if (a != b) adj[a][adjSize[a]++] = b
                }
            }
        }

        return tryColors(n, adj, adjSize, maxColors =8, budget =3_000_000)
            ?: tryColors(n, adj, adjSize, maxColors =9, budget =3_000_000)
            ?: error("fixture edge-colouring failed")
    }

    private fun tryColors(
        n: Int,
        adj: Array<IntArray>,
        adjSize: IntArray,
        maxColors: Int,
        budget: Int,
    ): IntArray? {
        val colors = IntArray(n) { -1 }
        val used = BooleanArray(maxColors)
        var visited =0

        fun saturation(v: Int): Int {
            val found = BooleanArray(maxColors)
            var s =0
            for (j in 0 until adjSize[v]) {
                val c = colors[adj[v][j]]
                if (c >=0 && !found[c]) {
                    found[c] = true
                    s++
                }
            }
            return s
        }

        fun search(colored: Int): Boolean {
            if (colored == n) return true
            if (++visited > budget) return false
            var best = -1
            var bestSat = -1
            var bestDeg = -1
            for (v in 0 until n) {
                if (colors[v] >=0) continue
                val sat = saturation(v)
                val deg = adjSize[v]
                if (sat > bestSat || (sat == bestSat && deg > bestDeg)) {
                    best = v
                    bestSat = sat
                    bestDeg = deg
                }
            }
            val v = best
            used.fill(false)
            for (j in 0 until adjSize[v]) {
                val c = colors[adj[v][j]]
                if (c >=0) used[c] = true
            }
            for (c in 0 until maxColors) {
                if (used[c]) continue
                colors[v] = c
                if (search(colored +1)) return true
                colors[v] = -1
            }
            return false
        }

        return if (search(0)) colors else null
    }
}
