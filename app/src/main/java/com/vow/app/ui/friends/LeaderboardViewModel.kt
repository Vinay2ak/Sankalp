package com.vow.app.ui.friends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vow.app.data.repository.LockRepository
import com.vow.app.friends.BoardEntry
import com.vow.app.friends.CircleException
import com.vow.app.friends.CircleState
import com.vow.app.friends.FriendStats
import com.vow.app.friends.FriendsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LeaderboardUiState(
    val circle: CircleState = CircleState.NotJoined,
    val totalXp: Int = 0,
    val board: List<BoardEntry> = emptyList(),
    val busy: Boolean = false,
) {
    val level: FriendStats.LevelProgress get() = FriendStats.level(totalXp)
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LeaderboardViewModel @Inject constructor(
    private val friends: FriendsRepository,
    lock: LockRepository,
) : ViewModel() {

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private val busy = MutableStateFlow(false)

    private val totalXp: Flow<Int> = lock.observeActiveDay().map { a -> a?.days?.sumOf { it.xpAwarded } ?: 0 }

    private val board: Flow<List<BoardEntry>> = friends.state.flatMapLatest { st ->
        if (st is CircleState.Joined) {
            friends.observeBoard().catch { emit(emptyList()) }
        } else {
            flowOf(emptyList())
        }
    }

    val state: StateFlow<LeaderboardUiState> = combine(friends.state, totalXp, board, busy) { c, xp, b, w ->
        LeaderboardUiState(circle = c, totalXp = xp, board = b, busy = w)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LeaderboardUiState())

    fun join(nickname: String) = run { friends.join(nickname) }

    fun addFriend(code: String) = run {
        val name = friends.addFriend(code)
        _messages.send("$name added to your circle.")
    }

    fun leave() = run {
        friends.leave()
        _messages.send("You left the Friends Circle. Your profile was deleted.")
    }

    private fun run(block: suspend () -> Unit) {
        if (busy.value) return
        viewModelScope.launch {
            busy.value = true
            try {
                block()
            } catch (e: CircleException) {
                _messages.send(e.message ?: "Something went wrong.")
            } catch (e: Exception) {
                _messages.send("Couldn't reach the Friends Circle. Check your internet and try again.")
            } finally {
                busy.value = false
            }
        }
    }
}
