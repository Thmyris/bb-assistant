package com.barkbark.assistant.data

/**
 * What to suggest while typing a new item: things put on this list before (deleted and cleared
 * rows are kept for sync, so they are the history), minus what's on the list right now.
 */
object Suggestions {
    /**
     * Items whose text starts with [typed], or has a word that does. Ones that start with it come
     * first, then the ones added most often, then the most recent. Spelled as last written.
     */
    fun forInput(history: List<ItemEntity>, typed: String, limit: Int = 6): List<String> {
        val q = key(typed)
        if (q.isEmpty()) return emptyList()
        val onList = history.filter { !it.deleted && !it.done }.mapTo(HashSet()) { key(it.text) }
        return history
            .groupBy { key(it.text) }
            .filter { (k, _) -> k.isNotEmpty() && k != q && k !in onList && matches(k, q) }
            .map { (k, rows) ->
                Past(rows.maxBy { it.updatedAt }.text.trim(), k.startsWith(q), rows.size, rows.maxOf { it.updatedAt })
            }
            .sortedWith(compareByDescending<Past> { it.prefix }.thenByDescending { it.uses }.thenByDescending { it.last })
            .take(limit)
            .map { it.text }
    }

    private class Past(val text: String, val prefix: Boolean, val uses: Int, val last: Long)

    private fun key(text: String) = text.trim().lowercase()

    private fun matches(k: String, q: String) = k.startsWith(q) || k.split(' ').any { it.startsWith(q) }
}
