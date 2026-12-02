package com.thmyris.aishoppingtodo.sync

import com.thmyris.aishoppingtodo.data.ItemEntity
import com.thmyris.aishoppingtodo.data.ListEntity
import com.thmyris.aishoppingtodo.data.ListKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MergeTest {

    @Test fun `remote row we do not have is taken`() {
        assertEquals(MergeAction.TAKE_REMOTE, Merge.decide(localUpdatedAt = null, remoteUpdatedAt = 5))
    }

    @Test fun `newer remote wins`() {
        assertEquals(MergeAction.TAKE_REMOTE, Merge.decide(localUpdatedAt = 5, remoteUpdatedAt = 6))
    }

    @Test fun `same version means it is already synced`() {
        assertEquals(MergeAction.MARK_CLEAN, Merge.decide(localUpdatedAt = 5, remoteUpdatedAt = 5))
    }

    @Test fun `newer local change is kept and pushed`() {
        assertEquals(MergeAction.KEEP_LOCAL, Merge.decide(localUpdatedAt = 7, remoteUpdatedAt = 6))
    }

    @Test fun `default lists created on two phones merge without overwriting a rename`() {
        // Both phones seed "default-shopping" at updatedAt 0; one renamed it later (updatedAt 100).
        assertEquals(MergeAction.TAKE_REMOTE, Merge.decide(localUpdatedAt = 0, remoteUpdatedAt = 100))
        assertEquals(MergeAction.MARK_CLEAN, Merge.decide(localUpdatedAt = 0, remoteUpdatedAt = 0))
    }

    @Test fun `list survives a round trip through the cloud format`() {
        val list = ListEntity("a", "Groceries", ListKind.SHOPPING, createdAt = 1, updatedAt = 2, deleted = true, dirty = true)
        val back = Merge.listFromMap("a", Merge.listToMap(list))
        assertEquals(list.copy(dirty = false), back)
    }

    @Test fun `item survives a round trip through the cloud format`() {
        val item = ItemEntity("i", "a", "Milk", done = true, createdAt = 3, updatedAt = 4, deleted = false, dirty = true)
        val back = Merge.itemFromMap("i", Merge.itemToMap(item))
        assertEquals(item.copy(dirty = false), back)
    }

    @Test fun `numbers stored as other number types still read back`() {
        val map = mapOf<String, Any?>("listId" to "a", "text" to "Eggs", "done" to false, "createdAt" to 3, "updatedAt" to 4.0)
        assertEquals(4L, Merge.itemFromMap("i", map)?.updatedAt)
    }

    @Test fun `broken remote rows are skipped`() {
        assertNull(Merge.listFromMap("a", mapOf("name" to "x")))
        assertNull(Merge.itemFromMap("i", mapOf("text" to "x", "updatedAt" to 1L)))
    }
}
