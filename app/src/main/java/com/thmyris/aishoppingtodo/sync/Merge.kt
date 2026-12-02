package com.thmyris.aishoppingtodo.sync

import com.thmyris.aishoppingtodo.data.ItemEntity
import com.thmyris.aishoppingtodo.data.ListEntity
import com.thmyris.aishoppingtodo.data.ListKind

enum class MergeAction {
    /** The cloud has a newer version (or one we don't have): store it on the phone. */
    TAKE_REMOTE,

    /** Same version on both sides: nothing to upload. */
    MARK_CLEAN,

    /** The phone's version is newer: keep it and upload it. */
    KEEP_LOCAL,
}

/** Last-write-wins merge by updatedAt, plus the Firestore document format. No Android code. */
object Merge {
    fun decide(localUpdatedAt: Long?, remoteUpdatedAt: Long): MergeAction = when {
        localUpdatedAt == null || remoteUpdatedAt > localUpdatedAt -> MergeAction.TAKE_REMOTE
        remoteUpdatedAt == localUpdatedAt -> MergeAction.MARK_CLEAN
        else -> MergeAction.KEEP_LOCAL
    }

    fun listToMap(l: ListEntity): Map<String, Any> = mapOf(
        "name" to l.name,
        "kind" to l.kind,
        "createdAt" to l.createdAt,
        "updatedAt" to l.updatedAt,
        "deleted" to l.deleted,
    )

    fun itemToMap(i: ItemEntity): Map<String, Any> = mapOf(
        "listId" to i.listId,
        "text" to i.text,
        "done" to i.done,
        "createdAt" to i.createdAt,
        "updatedAt" to i.updatedAt,
        "deleted" to i.deleted,
    )

    /** Null when the document lacks what we need (never written by this app). */
    fun listFromMap(id: String, m: Map<String, Any?>): ListEntity? {
        val updatedAt = m.long("updatedAt") ?: return null
        return ListEntity(
            id = id,
            name = m["name"] as? String ?: "",
            kind = m["kind"] as? String ?: ListKind.SHOPPING,
            createdAt = m.long("createdAt") ?: 0,
            updatedAt = updatedAt,
            deleted = m["deleted"] as? Boolean ?: false,
            dirty = false,
        )
    }

    fun itemFromMap(id: String, m: Map<String, Any?>): ItemEntity? {
        val updatedAt = m.long("updatedAt") ?: return null
        val listId = m["listId"] as? String ?: return null
        return ItemEntity(
            id = id,
            listId = listId,
            text = m["text"] as? String ?: "",
            done = m["done"] as? Boolean ?: false,
            createdAt = m.long("createdAt") ?: 0,
            updatedAt = updatedAt,
            deleted = m["deleted"] as? Boolean ?: false,
            dirty = false,
        )
    }

    private fun Map<String, Any?>.long(key: String): Long? = (this[key] as? Number)?.toLong()
}
