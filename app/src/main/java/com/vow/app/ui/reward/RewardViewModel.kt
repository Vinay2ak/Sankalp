package com.vow.app.ui.reward

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vow.app.data.db.entity.DailyPlanEntity
import com.vow.app.data.db.entity.FutureBriefingEntity
import com.vow.app.data.repository.LockRepository
import com.vow.app.data.repository.UpiExpenseRepository
import com.vow.app.domain.BriefingService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

data class RewardUiState(
    val loading: Boolean = true,
    val plan: DailyPlanEntity? = null,
    val briefing: FutureBriefingEntity? = null,
    val priorities: List<String> = emptyList(),
    val totalXp: Int = 0,
    val todaySpendPaise: Long = 0,
    /** Minutes of leisure left today: the lock re-arms with tomorrow's day at midnight. */
    val leisureMinutesLeft: Long = 0,
    val briefingFailed: Boolean = false,
)

@HiltViewModel
class RewardViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val lock: LockRepository,
    upi: UpiExpenseRepository,
    private val briefings: BriefingService,
    private val clock: Clock,
) : ViewModel() {

    private val contractId: Long = checkNotNull(savedState.get<Long>("contractId"))
    private val dayNumber: Int = checkNotNull(savedState.get<Int>("dayNumber"))

    private val zone = clock.zone
    private val today = LocalDate.now(clock)
    private val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
    private val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    private val briefingFailed = MutableStateFlow(false)

    private val minuteTicker = flow {
        while (true) {
            val now = ZonedDateTime.now(clock)
            emit(Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay(zone)).toMinutes())
            delay(30_000)
        }
    }

    val state: StateFlow<RewardUiState> = combine(
        lock.observeDay(contractId, dayNumber),
        lock.observeBriefing(contractId, dayNumber),
        lock.observeTotalXp(contractId),
        upi.observeDayDebitTotal(dayStart, dayEnd),
        combine(minuteTicker, briefingFailed) { m, f -> m to f },
    ) { plan, briefing, xp, spend, (leisure, failed) ->
        RewardUiState(
            loading = false,
            plan = plan,
            briefing = briefing,
            priorities = briefing?.let(lock::decodePriorities).orEmpty(),
            totalXp = xp,
            todaySpendPaise = spend,
            leisureMinutesLeft = leisure,
            briefingFailed = failed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RewardUiState())

    init {
        viewModelScope.launch {
            if (lock.observeBriefing(contractId, dayNumber).first() == null) regenerate()
        }
    }

    fun regenerate() {
        viewModelScope.launch {
            try {
                briefings.generateAndSave(contractId, dayNumber)
                briefingFailed.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                briefingFailed.value = true
            }
        }
    }
}
