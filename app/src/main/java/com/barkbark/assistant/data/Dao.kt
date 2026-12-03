package com.barkbark.assistant.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ListDao {
    @Query(
        """
        SELECT l.*, (SELECT COUNT(*) FROM items i
                     WHERE i.listId = l.id AND i.deleted = 0 AND i.done = 0) AS openCount
        FROM lists l WHERE l.deleted = 0 ORDER BY l.createdAt, l.name
        """
    )
    fun observeSummaries(): Flow<List<ListSummary>>

    @Query("SELECT * FROM lists WHERE id = :id")
    fun observe(id: String): Flow<ListEntity?>

    @Query("SELECT * FROM lists WHERE id = :id")
    suspend fun get(id: String): ListEntity?

    @Upsert
    suspend fun upsert(list: ListEntity)

    @Query("SELECT * FROM lists WHERE dirty = 1")
    fun observeDirty(): Flow<List<ListEntity>>

    /** Marks the row synced, unless it changed again since that version was sent. */
    @Query("UPDATE lists SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markClean(id: String, updatedAt: Long)

    @Query("UPDATE lists SET dirty = 1")
    suspend fun markAllDirty()

    @Query("SELECT COUNT(*) FROM lists")
    suspend fun countAll(): Int
}

@Dao
interface ItemDao {
    @Query("SELECT * FROM items WHERE listId = :listId AND deleted = 0 ORDER BY createdAt DESC")
    fun observeForList(listId: String): Flow<List<ItemEntity>>

    /** Every item the list ever had, deleted ones too: the history for suggestions. */
    @Query("SELECT * FROM items WHERE listId = :listId")
    fun observeHistory(listId: String): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE listId = :listId AND deleted = 0")
    suspend fun getForList(listId: String): List<ItemEntity>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun get(id: String): ItemEntity?

    @Upsert
    suspend fun upsert(item: ItemEntity)

    @Upsert
    suspend fun upsertAll(items: List<ItemEntity>)

    @Query("SELECT * FROM items WHERE dirty = 1")
    fun observeDirty(): Flow<List<ItemEntity>>

    @Query("UPDATE items SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markClean(id: String, updatedAt: Long)

    @Query("UPDATE items SET dirty = 1")
    suspend fun markAllDirty()

    @Query("SELECT (SELECT COUNT(*) FROM items WHERE dirty = 1) + (SELECT COUNT(*) FROM lists WHERE dirty = 1)")
    fun observePendingCount(): Flow<Int>
}
