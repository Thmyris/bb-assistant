package com.thmyris.aishoppingtodo.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** What a list holds; only changes its icon and wording. */
object ListKind {
    const val SHOPPING = "shopping"
    const val TODO = "todo"
}

/**
 * Every row carries [updatedAt] (when it last changed, in ms) for last-write-wins sync,
 * [deleted] as a tombstone so a delete reaches other devices, and [dirty] while the change
 * has not reached the cloud yet.
 */
@Entity(tableName = "lists")
data class ListEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    val dirty: Boolean = true,
)

@Entity(tableName = "items", indices = [Index("listId")])
data class ItemEntity(
    @PrimaryKey val id: String,
    val listId: String,
    val text: String,
    val done: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    val dirty: Boolean = true,
)

data class ListSummary(
    @Embedded val list: ListEntity,
    val openCount: Int,
)
