package com.quillandcell.den128.domain

/** The order of the library. */
enum class LibrarySort(val label: String) {
    TITLE("A–Z"), RECENT("Recently played"), MOST_PLAYED("Most played"), ADDED("Recently added");

    /** What sorting needs to know about a game. */
    data class Key(val title: String, val favorite: Boolean, val lastPlayedAt: Long?, val playTimeSec: Long, val addedAt: Long)

    fun <T> sort(games: List<T>, key: (T) -> Key): List<T> {
        val byTitle = compareBy(String.CASE_INSENSITIVE_ORDER) { p: Pair<T, Key> -> p.second.title }
        val order = when (this) {
            TITLE -> compareByDescending<Pair<T, Key>> { it.second.favorite }   // favorites stay on top
            RECENT -> compareByDescending { it.second.lastPlayedAt ?: 0L }
            MOST_PLAYED -> compareByDescending { it.second.playTimeSec }
            ADDED -> compareByDescending { it.second.addedAt }
        }.then(byTitle)
        return games.map { it to key(it) }.sortedWith(order).map { it.first }
    }

    companion object {
        /** Every word of the search has to appear somewhere in the title. */
        fun matches(title: String, query: String): Boolean =
            query.trim().split(Regex("""\s+""")).all { title.contains(it, ignoreCase = true) }
    }
}
