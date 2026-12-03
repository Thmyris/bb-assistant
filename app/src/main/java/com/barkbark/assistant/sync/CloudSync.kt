package com.barkbark.assistant.sync

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.barkbark.assistant.data.AppDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap

/**
 * Two-way sync between the phone's database and Firestore, under users/{uid}/lists and
 * users/{uid}/items.
 *
 * - The phone's database stays the source of what the screen shows, so the app works offline.
 * - Firestore listeners bring in changes from other devices; [Merge.decide] picks the newer side.
 * - Rows flagged dirty are uploaded; each is marked clean once the server has it.
 * - Firestore keeps unsent writes on the phone and sends them when back online.
 */
class CloudSync(
    context: Context,
    private val db: AppDatabase,
    private val scope: CoroutineScope,
) {
    data class Status(
        /** False when the app was built without google-services.json. */
        val configured: Boolean,
        val email: String? = null,
        val online: Boolean = false,
        /** Changes on the phone the cloud doesn't have yet. */
        val pending: Int = 0,
        val error: String? = null,
    )

    val configured = FirebaseApp.getApps(context).isNotEmpty()
    private val _status = MutableStateFlow(Status(configured))
    val status: StateFlow<Status> = _status.asStateFlow()

    private val prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val mergeLock = Mutex()
    private val inFlight = ConcurrentHashMap<String, Long>()
    @Volatile private var uid: String? = null
    private var job: Job? = null

    fun start() {
        if (!configured) return
        scope.launch {
            db.items().observePendingCount().collect { n -> _status.update { it.copy(pending = n) } }
        }
        FirebaseAuth.getInstance().addAuthStateListener { auth -> onUser(auth.currentUser) }
    }

    private fun onUser(user: FirebaseUser?) {
        if (user?.uid == uid) return
        job?.cancel()
        uid = user?.uid
        _status.update { it.copy(email = user?.email, online = false, error = null) }
        if (user != null) job = scope.launch { run(user.uid) }
    }

    private suspend fun run(uid: String) {
        inFlight.clear()
        val userDoc = FirebaseFirestore.getInstance().collection("users").document(uid)
        val listsRef = userDoc.collection("lists")
        val itemsRef = userDoc.collection("items")

        // First sync with this account: offer everything on the phone to it.
        if (prefs.getString(KEY_LAST_UID, null) != uid) {
            db.lists().markAllDirty()
            db.items().markAllDirty()
            prefs.edit().putString(KEY_LAST_UID, uid).apply()
        }

        val listsReady = CompletableDeferred<Unit>()
        val itemsReady = CompletableDeferred<Unit>()
        val registrations = listOf(
            listen(listsRef, listsReady) { docs -> mergeLists(docs) },
            listen(itemsRef, itemsReady) { docs -> mergeItems(docs) },
        )
        try {
            // Merge what the cloud has before uploading, so an old copy on this phone
            // can't overwrite newer changes made elsewhere.
            listsReady.await()
            itemsReady.await()
            coroutineScope {
                launch {
                    db.lists().observeDirty().collect { rows ->
                        rows.forEach { push(listsRef, "l:", it.id, it.updatedAt, Merge.listToMap(it)) { id, t -> db.lists().markClean(id, t) } }
                    }
                }
                launch {
                    db.items().observeDirty().collect { rows ->
                        rows.forEach { push(itemsRef, "i:", it.id, it.updatedAt, Merge.itemToMap(it)) { id, t -> db.items().markClean(id, t) } }
                    }
                }
                awaitCancellation()
            }
        } finally {
            registrations.forEach { it.remove() }
        }
    }

    /**
     * Pull to sync: reconnect, fetch everything from the server and merge it, then wait until the
     * server has this phone's changes. Returns a short message for the user.
     */
    suspend fun syncNow(): String {
        if (!configured) return "Cloud sync isn't set up in this build."
        val user = uid ?: return "Not signed in. Lists are only on this phone."
        val fs = FirebaseFirestore.getInstance()
        val userDoc = fs.collection("users").document(user)
        return try {
            withTimeout(SYNC_NOW_TIMEOUT_MS) {
                fs.enableNetwork().await()
                val lists = userDoc.collection("lists").get(Source.SERVER).await()
                val items = userDoc.collection("items").get(Source.SERVER).await()
                mergeLock.withLock {
                    mergeLists(serverDocs(lists))
                    mergeItems(serverDocs(items))
                }
                fs.waitForPendingWrites().await()
            }
            _status.update { it.copy(online = true, error = null) }
            "All synced."
        } catch (_: TimeoutCancellationException) {
            OFFLINE
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) OFFLINE else fail(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(e)
        }
    }

    private fun serverDocs(snap: QuerySnapshot): List<Pair<String, Map<String, Any?>>> =
        snap.documents.filter { !it.metadata.hasPendingWrites() }.map { it.id to (it.data ?: emptyMap()) }

    private fun listen(
        ref: CollectionReference,
        ready: CompletableDeferred<Unit>,
        merge: suspend (List<Pair<String, Map<String, Any?>>>) -> Unit,
    ): ListenerRegistration = ref.addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
        if (err != null) {
            fail(err)
            return@addSnapshotListener
        }
        if (snap == null) return@addSnapshotListener
        _status.update { it.copy(online = !snap.metadata.isFromCache, error = null) }
        val docs = changedDocs(snap)
        scope.launch {
            if (docs.isNotEmpty()) mergeLock.withLock { merge(docs) }
            ready.complete(Unit)
        }
    }

    /** Added or changed documents, minus our own writes still on their way to the server. */
    private fun changedDocs(snap: QuerySnapshot): List<Pair<String, Map<String, Any?>>> =
        snap.documentChanges
            .filter { it.type != DocumentChange.Type.REMOVED && !it.document.metadata.hasPendingWrites() }
            .map { it.document.id to it.document.data }

    private suspend fun mergeLists(docs: List<Pair<String, Map<String, Any?>>>) = db.withTransaction {
        val dao = db.lists()
        for ((id, data) in docs) {
            val remote = Merge.listFromMap(id, data) ?: continue
            val local = dao.get(id)
            when (Merge.decide(local?.updatedAt, remote.updatedAt)) {
                MergeAction.TAKE_REMOTE -> dao.upsert(remote)
                MergeAction.MARK_CLEAN -> if (local!!.dirty) dao.markClean(id, local.updatedAt)
                MergeAction.KEEP_LOCAL -> if (!local!!.dirty) dao.upsert(local.copy(dirty = true))
            }
        }
    }

    private suspend fun mergeItems(docs: List<Pair<String, Map<String, Any?>>>) = db.withTransaction {
        val dao = db.items()
        for ((id, data) in docs) {
            val remote = Merge.itemFromMap(id, data) ?: continue
            val local = dao.get(id)
            when (Merge.decide(local?.updatedAt, remote.updatedAt)) {
                MergeAction.TAKE_REMOTE -> dao.upsert(remote)
                MergeAction.MARK_CLEAN -> if (local!!.dirty) dao.markClean(id, local.updatedAt)
                MergeAction.KEEP_LOCAL -> if (!local!!.dirty) dao.upsert(local.copy(dirty = true))
            }
        }
    }

    /** Uploads one row version once; marks it clean when the server confirms. */
    private fun push(
        ref: CollectionReference,
        prefix: String,
        id: String,
        updatedAt: Long,
        data: Map<String, Any>,
        markClean: suspend (String, Long) -> Unit,
    ) {
        val key = prefix + id
        if (inFlight[key] == updatedAt) return
        inFlight[key] = updatedAt
        ref.document(id).set(data).addOnCompleteListener { task ->
            inFlight.remove(key, updatedAt)
            if (task.isSuccessful) scope.launch { markClean(id, updatedAt) }
            else task.exception?.let { fail(it) }
        }
    }

    private fun fail(e: Exception): String {
        Log.w(TAG, "Sync error", e)
        val message = when ((e as? FirebaseFirestoreException)?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "The cloud refused access. Check the Firestore rules (see README)."
            FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                "Your sign-in has run out. Sign out, then sign in again."
            FirebaseFirestoreException.Code.NOT_FOUND ->
                "No Firestore database found. Create one in Firebase (see README)."
            else -> e.message ?: "Sync failed."
        }
        _status.update { it.copy(error = message) }
        return message
    }

    private companion object {
        const val TAG = "CloudSync"
        const val SYNC_NOW_TIMEOUT_MS = 15_000L
        const val OFFLINE = "Offline. Changes are saved and will sync later."
        const val KEY_LAST_UID = "lastUid"
    }
}
