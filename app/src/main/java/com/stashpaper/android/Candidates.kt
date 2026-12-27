package com.stashpaper.android

class Page(val count: Int, val ids: List<String>)

/**
 * Image ids for the next set, in the query's order, without repeats: first ones never
 * shown, then (once the pool runs out) a fresh cycle that leaves [current] for last.
 */
class Candidates(
    private val seen: Set<String>,
    private val current: Set<String>,
    private var seed: Int,
    private val newSeed: () -> Int,
    private val fetch: (seed: Int, page: Int) -> Page,
) {
    /** Whether the pool ran out and a new cycle began. */
    var wrapped = false
        private set
    val finalSeed get() = seed

    fun ids(): Sequence<String> = sequence {
        val used = HashSet<String>()
        yieldAll(pass(used) { it !in seen })
        wrapped = true
        seed = newSeed()
        yieldAll(pass(used) { it !in current })
        yieldAll(pass(used) { true })
    }

    private fun pass(used: MutableSet<String>, wanted: (String) -> Boolean) = sequence {
        var page = 1
        var fetched = 0
        while (true) {
            val result = fetch(seed, page++)
            for (id in result.ids) if (wanted(id) && used.add(id)) yield(id)
            fetched += result.ids.size
            if (result.ids.isEmpty() || fetched >= result.count) break
        }
    }
}

/** The downloaded files and which one is up. */
data class Deck(val files: List<String>, val index: Int) {
    fun next(shuffle: (List<String>) -> List<String> = { it.shuffled() }): Deck {
        if (files.size < 2) return copy(index = 0)
        if (index + 1 < files.size) return copy(index = index + 1)
        val again = shuffle(files)
        // Don't show the same picture twice in a row across the reshuffle
        return Deck(if (again.first() == files[index]) again.drop(1) + again.first() else again, 0)
    }
}
