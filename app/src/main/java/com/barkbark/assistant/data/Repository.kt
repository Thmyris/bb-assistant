package com.barkbark.assistant.data

import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * All edits go through here. Each one is written to the phone's database at once (so the screen
 * updates and it works offline) and flagged dirty for the cloud sync to pick up.
 *
 * Writes run on [scope], not the caller's, so leaving a screen never cancels a save.
 */
class Repository(
    private val db: AppDatabase,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lists = db.lists()
    private val items = db.items()

    fun listSummaries(): Flow<List<ListSummary>> = lists.observeSummaries()
    fun list(id: String): Flow<ListEntity?> = lists.observe(id)
    fun items(listId: String): Flow<List<ItemEntity>> = items.observeForList(listId)
    fun history(listId: String): Flow<List<ItemEntity>> = items.observeHistory(listId)

    /**
     * A change's time is never earlier than the version it replaces, so an edit always wins over
     * what it edited, even if this phone's clock is behind the device that wrote that version.
     */
    private fun stamp(previous: Long): Long = maxOf(now(), previous + 1)

    /** First start only: one shopping list and one to-do list. Fixed ids, so two phones that
     *  both create them merge into the same two lists instead of making copies. */
    suspend fun seedDefaultsIfEmpty() {
        if (lists.countAll() > 0) return
        lists.upsert(ListEntity(DEFAULT_SHOPPING_ID, "Shopping", ListKind.SHOPPING, createdAt = 0, updatedAt = 0))
        lists.upsert(ListEntity(DEFAULT_TODO_ID, "To-do", ListKind.TODO, createdAt = 1, updatedAt = 0))
    }

    fun addList(name: String, kind: String): String {
        val id = UUID.randomUUID().toString()
        scope.launch {
            val t = now()
            lists.upsert(ListEntity(id, name.trim(), kind, createdAt = t, updatedAt = t))
        }
        return id
    }

    fun renameList(id: String, name: String): Job = scope.launch {
        val list = lists.get(id) ?: return@launch
        lists.upsert(list.copy(name = name.trim(), updatedAt = stamp(list.updatedAt), dirty = true))
    }

    /** Deletes the list and everything on it. */
    fun deleteList(id: String): Job = scope.launch {
        db.withTransaction {
            val list = lists.get(id) ?: return@withTransaction
            lists.upsert(list.copy(deleted = true, updatedAt = stamp(list.updatedAt), dirty = true))
            items.upsertAll(items.getForList(id).map {
                it.copy(deleted = true, updatedAt = stamp(it.updatedAt), dirty = true)
            })
        }
    }

    fun addItem(listId: String, text: String): Job = scope.launch {
        val t = now()
        items.upsert(
            ItemEntity(UUID.randomUUID().toString(), listId, text.trim(), done = false, createdAt = t, updatedAt = t)
        )
    }

    fun setDone(id: String, done: Boolean): Job = editItem(id) { it.copy(done = done) }

    fun setText(id: String, text: String): Job = editItem(id) { it.copy(text = text.trim()) }

    fun deleteItem(id: String): Job = editItem(id) { it.copy(deleted = true) }

    fun restoreItem(id: String): Job = editItem(id) { it.copy(deleted = false) }

    fun clearDone(listId: String): Job = scope.launch {
        db.withTransaction {
            items.upsertAll(items.getForList(listId).filter { it.done }.map {
                it.copy(deleted = true, updatedAt = stamp(it.updatedAt), dirty = true)
            })
        }
    }

    private fun editItem(id: String, change: (ItemEntity) -> ItemEntity): Job = scope.launch {
        db.withTransaction {
            val item = items.get(id) ?: return@withTransaction
            items.upsert(change(item).copy(updatedAt = stamp(item.updatedAt), dirty = true))
        }
    }

    companion object {
        const val DEFAULT_SHOPPING_ID = "default-shopping"
        const val DEFAULT_TODO_ID = "default-todo"
    }
}
