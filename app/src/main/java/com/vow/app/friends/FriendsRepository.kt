package com.vow.app.friends

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.vow.app.data.repository.LockRepository
import com.vow.app.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

sealed interface CircleState {
    /** No google-services.json in this build: the owner has not connected Firebase yet. */
    data object NotConfigured : CircleState
    data object NotJoined : CircleState
    data class Joined(val nickname: String, val code: String) : CircleState
}

data class BoardEntry(
    val uid: String,
    val nickname: String,
    val weekXp: Int,
    val totalXp: Int,
    val streak: Int,
    val day: Int,
    val doneToday: Boolean,
    val isMe: Boolean,
)

class CircleException(message: String) : Exception(message)

/**
 * The opt-in Friends Circle. Only [SharedStats] plus a nickname and friend code ever leave the
 * phone; nothing is sent until the user joins, and leaving deletes their profile.
 *
 * Firestore layout (rules in /firestore.rules):
 * - `profiles/{uid}`: nickname, code, weekId, weekXp, totalXp, streak, day, doneToday, updatedAt
 * - `profiles/{uid}/friends/{friendUid}`: since
 * - `codes/{CODE}`: uid
 */
@Singleton
class FriendsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val lock: LockRepository,
    private val clock: Clock,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences("friends_circle", Context.MODE_PRIVATE)

    private val configured: Boolean by lazy {
        FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
    }
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val db by lazy { FirebaseFirestore.getInstance() }

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<CircleState> = _state

    private fun readState(): CircleState {
        if (!configured) return CircleState.NotConfigured
        val nick = prefs.getString(KEY_NICK, null)
        val code = prefs.getString(KEY_CODE, null)
        return if (prefs.getBoolean(KEY_JOINED, false) && nick != null && code != null) {
            CircleState.Joined(nick, code)
        } else {
            CircleState.NotJoined
        }
    }

    /** Called once from the Application: republishes the shared numbers whenever they change. */
    @OptIn(FlowPreview::class)
    fun startSync() {
        if (!configured) return
        scope.launch {
            combine(_state, lock.observeActiveDay().filterNotNull()) { st, active -> st to active }
                .debounce(1_500)
                .collect { (st, active) ->
                    if (st !is CircleState.Joined) return@collect
                    val stats = FriendStats.compute(active.days, active.plan.dayNumber, clock.instant(), clock.zone)
                    try {
                        publish(st, stats)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Publish failed; will retry on the next change", e)
                    }
                }
        }
    }

    private suspend fun uid(): String {
        auth.currentUser?.let { return it.uid }
        return auth.signInAnonymously().await().user?.uid ?: throw CircleException("Could not sign in. Check your internet.")
    }

    private suspend fun publish(me: CircleState.Joined, stats: SharedStats) {
        val uid = uid()
        db.collection(PROFILES).document(uid).set(
            mapOf(
                "nickname" to me.nickname,
                "code" to me.code,
                "weekId" to stats.weekId,
                "weekXp" to stats.weekXp,
                "totalXp" to stats.totalXp,
                "streak" to stats.streak,
                "day" to stats.day,
                "doneToday" to stats.doneToday,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        ).await()
    }

    /** Joins with a nickname: signs in anonymously, reserves a unique friend code, publishes. */
    suspend fun join(rawNickname: String) {
        if (!configured) throw CircleException("Friends Circle isn't set up in this build yet.")
        val nickname = FriendStats.cleanNickname(rawNickname) ?: throw CircleException("Pick a name of 2 to 20 characters.")
        val uid = uid()
        val existing = prefs.getString(KEY_CODE, null)
        val code = existing ?: reserveCode(uid)
        prefs.edit().putString(KEY_NICK, nickname).putString(KEY_CODE, code).putBoolean(KEY_JOINED, true).apply()
        val joined = CircleState.Joined(nickname, code)
        _state.value = joined
        // Publish right away instead of waiting for the next change.
        val active = lock.observeActiveDay().first()
        val stats = if (active != null) {
            FriendStats.compute(active.days, active.plan.dayNumber, clock.instant(), clock.zone)
        } else {
            SharedStats(FriendStats.weekId(LocalDate.now(clock)), 0, 0, 0, 0, false)
        }
        publish(joined, stats)
    }

    private suspend fun reserveCode(uid: String): String {
        repeat(8) {
            val code = FriendStats.newCode()
            val ref = db.collection(CODES).document(code)
            val taken = db.runTransaction { tx ->
                if (tx.get(ref).exists()) {
                    true
                } else {
                    tx.set(ref, mapOf("uid" to uid))
                    false
                }
            }.await()
            if (!taken) return code
        }
        throw CircleException("Could not create a friend code. Try again.")
    }

    /** Adds a friend by their code; the link is made both ways, so they see you too. */
    suspend fun addFriend(rawCode: String): String {
        val code = FriendStats.normalizeCode(rawCode)
        if (code.length != 6) throw CircleException("A friend code has 6 letters and numbers, like SNK-7Q2M4K.")
        val me = uid()
        val doc = db.collection(CODES).document(code).get().await()
        val friend = doc.getString("uid") ?: throw CircleException("No one has the code ${FriendStats.display(code)}.")
        if (friend == me) throw CircleException("That's your own code.")
        val since = mapOf("since" to FieldValue.serverTimestamp())
        db.batch()
            .set(db.collection(PROFILES).document(me).collection(FRIENDS).document(friend), since)
            .set(db.collection(PROFILES).document(friend).collection(FRIENDS).document(me), since)
            .commit()
            .await()
        val name = db.collection(PROFILES).document(friend).get().await().getString("nickname")
        return name ?: "Friend"
    }

    /** Live board: me plus every friend, this week's XP first. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeBoard(): Flow<List<BoardEntry>> {
        val joined = _state.value as? CircleState.Joined ?: return flowOf(emptyList())
        return callbackFlow {
            val me = uid()
            val reg = db.collection(PROFILES).document(me).collection(FRIENDS)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        Log.w(TAG, "Friends listener failed", err)
                        return@addSnapshotListener
                    }
                    trySend(me to (snap?.documents?.map { it.id }.orEmpty()))
                }
            awaitClose { reg.remove() }
        }.flatMapLatest { (me, friendIds) ->
            profilesFlow(listOf(me) + friendIds).map { rows -> toBoard(rows, me, joined) }
        }
    }

    private fun profilesFlow(ids: List<String>): Flow<List<Map<String, Any?>>> = callbackFlow {
        val chunks = ids.distinct().chunked(30)
        val latest = Array<List<Map<String, Any?>>>(chunks.size) { emptyList() }
        val regs: List<ListenerRegistration> = chunks.mapIndexed { i, chunk ->
            db.collection(PROFILES).whereIn(FieldPath.documentId(), chunk)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        Log.w(TAG, "Profiles listener failed", err)
                        return@addSnapshotListener
                    }
                    latest[i] = snap?.documents?.map { d -> d.data.orEmpty() + ("uid" to d.id) }.orEmpty()
                    trySend(latest.flatMap { it })
                }
        }
        awaitClose { regs.forEach { it.remove() } }
    }

    private fun toBoard(rows: List<Map<String, Any?>>, me: String, joined: CircleState.Joined): List<BoardEntry> {
        val thisWeek = FriendStats.weekId(LocalDate.now(clock))
        fun Map<String, Any?>.int(k: String) = (this[k] as? Number)?.toInt() ?: 0
        val entries = rows.map { r ->
            val uid = r["uid"] as String
            val current = r["weekId"] == thisWeek
            BoardEntry(
                uid = uid,
                nickname = (r["nickname"] as? String) ?: if (uid == me) joined.nickname else "Friend",
                weekXp = if (current) r.int("weekXp") else 0,
                totalXp = r.int("totalXp"),
                streak = r.int("streak"),
                day = r.int("day"),
                doneToday = (r["doneToday"] as? Boolean) == true && current,
                isMe = uid == me,
            )
        }
        val withMe = if (entries.any { it.isMe }) entries else entries + BoardEntry(me, joined.nickname, 0, 0, 0, 0, false, true)
        return withMe.sortedWith(compareByDescending<BoardEntry> { it.weekXp }.thenByDescending { it.streak }.thenBy { it.nickname })
    }

    /** Leaves: deletes the profile and code, so friends no longer see you. */
    suspend fun leave() {
        val joined = _state.value as? CircleState.Joined
        try {
            val uid = auth.currentUser?.uid
            if (uid != null) {
                db.collection(PROFILES).document(uid).delete().await()
                if (joined != null) db.collection(CODES).document(joined.code).delete().await()
            }
        } finally {
            prefs.edit().clear().apply()
            _state.value = CircleState.NotJoined
        }
    }

    private companion object {
        const val TAG = "FriendsCircle"
        const val PROFILES = "profiles"
        const val FRIENDS = "friends"
        const val CODES = "codes"
        const val KEY_JOINED = "joined"
        const val KEY_NICK = "nickname"
        const val KEY_CODE = "code"
    }
}
