package com.vow.app.ui.study

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class StudyTab(val label: String) { Resolve("Resolve"), Focus("Focus"), Move("Move"), Cohort("Cohort") }

enum class SessionPhase { Idle, Focus, Break, Proof, Done }

enum class ProofStep { Capture, Extracting, Quiz, Failed, Passed }

/** Prototype state for the Study OS. In-memory only; nothing here touches the lock contract. */
class StudyViewModel : ViewModel() {

    // ── Resolve ─────────────────────────────────────────────────────────
    var tab by mutableStateOf(StudyTab.Resolve)
    var subject by mutableStateOf(Subjects.first())
    var startMin by mutableIntStateOf(8 * 60)
    var endMin by mutableIntStateOf(12 * 60)
    var rhythm by mutableStateOf(Rhythm.Standard)
    var xp by mutableIntStateOf(180)
    var phoneLock by mutableStateOf(true)
    var laptopSync by mutableStateOf(true)
    val week = mutableStateListOf<Int>().apply { addAll(SampleWeek) }

    val slices: List<Slice> get() = Slicer.slice(startMin, endMin, rhythm)
    val tier: Tier get() = Tier.of(xp)

    // ── Focus session ───────────────────────────────────────────────────
    var phase by mutableStateOf(SessionPhase.Idle)
    var cycle by mutableIntStateOf(0)
    var remainingSec by mutableIntStateOf(0)
    var breakChecks by mutableStateOf(setOf<Int>())
    var gamePlayedThisBreak by mutableStateOf(false)
    var lastGameResult by mutableStateOf<GameResult?>(null)
    var easeIntensity by mutableStateOf(false)
    private var easeNextBreak = false
    var bonusXp by mutableIntStateOf(0)
    var focusedMinutes by mutableIntStateOf(0)
    var sportMinutesToday by mutableIntStateOf(45)
    private var ticker: Job? = null

    val totalCycles: Int get() = Slicer.cycles(slices)
    val currentFocusSlice: Slice? get() = slices.filter { !it.isBreak }.getOrNull(cycle)

    /** Game tier: the XP tier, eased down one step if the student asked for it. */
    val gameTier: Tier get() = if (easeIntensity && tier != Tier.Initiate) Tier.entries[tier.ordinal - 1] else tier

    fun startSession() {
        if (totalCycles == 0) return
        cycle = 0
        focusedMinutes = 0
        bonusXp = 0
        proofStep = ProofStep.Capture
        beginFocus()
        tab = StudyTab.Focus
    }

    private fun beginFocus() {
        phase = SessionPhase.Focus
        remainingSec = rhythm.focusMin * 60
        runTicker()
    }

    private fun beginBreak() {
        phase = SessionPhase.Break
        remainingSec = rhythm.breakMin * 60
        breakChecks = emptySet()
        gamePlayedThisBreak = false
        lastGameResult = null
        if (easeNextBreak) {
            easeIntensity = true
            easeNextBreak = false
        }
        runTicker()
    }

    private fun runTicker() {
        ticker?.cancel()
        ticker = viewModelScope.launch {
            while (remainingSec > 0) {
                delay(1_000)
                remainingSec--
            }
            onPhaseTimeUp()
        }
    }

    private fun onPhaseTimeUp() {
        when (phase) {
            SessionPhase.Focus -> {
                focusedMinutes += rhythm.focusMin
                if (cycle + 1 >= totalCycles) {
                    phase = SessionPhase.Proof
                } else {
                    beginBreak()
                }
            }
            SessionPhase.Break -> nextCycle()
            else -> Unit
        }
    }

    /** Testing aid: jump to the end of the current focus block. */
    fun fastForward() {
        if (phase != SessionPhase.Focus) return
        ticker?.cancel()
        remainingSec = 0
        onPhaseTimeUp()
    }

    fun nextCycle() {
        ticker?.cancel()
        cycle++
        beginFocus()
    }

    fun toggleBreakCheck(i: Int) {
        breakChecks = if (i in breakChecks) breakChecks - i else breakChecks + i
    }

    fun onGameFinished(result: GameResult) {
        if (gamePlayedThisBreak) return
        gamePlayedThisBreak = true
        lastGameResult = result
        bonusXp += Slicer.BREAK_GAME_XP
        // Applies from the next break, so this round's badge stays honest.
        if (result.accuracy < 0.5f) easeNextBreak = true
    }

    fun quitSession() {
        ticker?.cancel()
        phase = SessionPhase.Idle
        tab = StudyTab.Resolve
    }

    // ── Proof of work ───────────────────────────────────────────────────
    var proofStep by mutableStateOf(ProofStep.Capture)
    var proofImage by mutableStateOf<String?>(null)
    var answers by mutableStateOf(mapOf<Int, Int>())
    val proofTopic: ProofTopic get() = proofTopicFor(subject)
    var awardedXp by mutableIntStateOf(0)

    fun onProofCaptured(label: String) {
        proofImage = label
        proofStep = ProofStep.Extracting
        answers = emptyMap()
        viewModelScope.launch {
            delay(1_600)
            proofStep = ProofStep.Quiz
        }
    }

    fun answer(q: Int, option: Int) {
        answers = answers + (q to option)
    }

    fun submitQuiz() {
        val correct = proofTopic.questions.withIndex().count { (i, q) -> answers[i] == q.answer }
        if (correct >= 2) {
            awardedXp = focusedMinutes + bonusXp
            xp += awardedXp
            week[week.lastIndex] = week.last() + focusedMinutes
            proofStep = ProofStep.Passed
            phase = SessionPhase.Done
        } else {
            proofStep = ProofStep.Failed
        }
    }

    fun retryProof() {
        proofStep = ProofStep.Capture
        proofImage = null
        answers = emptyMap()
    }

    fun finishDay() {
        phase = SessionPhase.Idle
        tab = StudyTab.Resolve
    }

    // ── Move ────────────────────────────────────────────────────────────
    val steps = 6_420
    val leisureMinutes: Int get() = steps / 250 + sportMinutesToday / 3
    val freezeShields: Int get() = sportMinutesToday / 30

    var deskTimer by mutableStateOf<Int?>(null)
    var deskRemaining by mutableIntStateOf(0)
    private var deskJob: Job? = null

    fun startDeskReset(index: Int, minutes: Int) {
        deskJob?.cancel()
        deskTimer = index
        deskRemaining = minutes * 60
        deskJob = viewModelScope.launch {
            while (deskRemaining > 0) {
                delay(1_000)
                deskRemaining--
            }
            deskTimer = null
        }
    }

    fun stopDeskReset() {
        deskJob?.cancel()
        deskTimer = null
    }

    var bagLockSquad by mutableStateOf(false)
    var bagLockRunning by mutableStateOf(false)
    var bagLockElapsed by mutableIntStateOf(0)
    var peakWindowOpen by mutableStateOf(false)
    private var bagJob: Job? = null

    fun startBagLock() {
        bagLockRunning = true
        bagLockElapsed = 0
        peakWindowOpen = false
        bagJob?.cancel()
        bagJob = viewModelScope.launch {
            while (true) {
                delay(1_000)
                bagLockElapsed++
            }
        }
    }

    /** Ends the workout. The prototype credits at least 45 minutes so the flow can be tested. */
    fun finishBagLock() {
        bagJob?.cancel()
        bagLockRunning = false
        val minutes = maxOf(45, bagLockElapsed / 60)
        sportMinutesToday += minutes
        val discipline = if (bagLockSquad) minutes * 2 else minutes
        xp += discipline / 3
        peakWindowOpen = true
    }

    /** Post-Workout Peak Brain Window: start a session on the hardest subject right now. */
    fun launchPeakSession() {
        peakWindowOpen = false
        subject = HardestSubject
        val now = java.util.Calendar.getInstance().let {
            it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE)
        }
        rhythm = Rhythm.Standard
        startMin = now
        // Inside the 60-minute window: two 30m cycles with one 5m break.
        endMin = (now + 65).coerceAtMost(23 * 60 + 59)
        startSession()
    }

    override fun onCleared() {
        ticker?.cancel()
        deskJob?.cancel()
        bagJob?.cancel()
    }
}

data class GameResult(val game: String, val accuracy: Float, val detail: String)
