package com.vow.app.ui.shield

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import com.vow.app.lock.DistractingApps
import com.vow.app.lock.LockPolicy
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.ViewModel
import com.vow.app.lock.LockEngineService
import com.vow.app.lock.LockHealthLog
import com.vow.app.lock.LockHealthReport
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import androidx.lifecycle.viewModelScope
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.db.entity.ThirtyDayContractEntity
import com.vow.app.data.repository.ActiveDay
import com.vow.app.data.repository.JsonLists
import com.vow.app.data.repository.LockRepository
import com.vow.app.data.repository.UpiExpenseRepository
import kotlinx.coroutines.flow.map
import com.vow.app.lock.ProtectionChecker
import com.vow.app.lock.ProtectionStatus
import com.vow.app.ui.common.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class ContractForm(
    val goal: String,
    val lockWindowStart: Int,
    val lockWindowEnd: Int,
    val packages: String,
    val domains: String,
) {
    val packageList: List<String> get() = packages.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val domainList: List<String> get() = domains.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val isValid: Boolean get() = goal.isNotBlank()

    companion object {
        val DEFAULT = ContractForm(
            goal = "",
            lockWindowStart = 6 * 60,
            lockWindowEnd = 23 * 60,
            packages = "",
            domains = "",
        )
    }
}

/** One app the picker offers: from [DistractingApps], or a game found on this phone. */
data class AppChoice(
    val packageName: String,
    val label: String,
    val kind: DistractingApps.Kind,
    val installed: Boolean,
)

data class ShieldUiState(
    val loading: Boolean = true,
    val active: ActiveDay? = null,
    val form: ContractForm = ContractForm.DEFAULT,
) {
    val contract: ThirtyDayContractEntity? get() = active?.contract
    val frozen: Boolean get() = contract?.isFrozen == true
    val contractComplete: Boolean
        get() = frozen && active?.days?.all { it.status == DayStatus.UNLOCKED || it.status == DayStatus.SCARRED } == true

    /** The form is editable for a new contract, an unarmed one, or after a finished contract. */
    val editingNew: Boolean get() = contract == null || contractComplete
    val editable: Boolean get() = editingNew || !frozen
    val overrideAvailable: Boolean get() = frozen && active?.plan?.status == DayStatus.ARMED
}

@HiltViewModel
class ShieldViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val lock: LockRepository,
    private val protectionChecker: ProtectionChecker,
    private val healthLog: LockHealthLog,
    upi: UpiExpenseRepository,
) : ViewModel() {

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private val _protection = MutableStateFlow(protectionChecker.check())
    val protection: StateFlow<ProtectionStatus> = _protection

    private val _health = MutableStateFlow(healthLog.report())
    val health: StateFlow<LockHealthReport> = _health

    /** Launchable apps the user can put on the block list, common distractions first. */
    private val _apps = MutableStateFlow<List<AppChoice>>(emptyList())
    val apps: StateFlow<List<AppChoice>> = _apps

    init {
        viewModelScope.launch(Dispatchers.IO) { _apps.value = loadBlockableApps() }
        // Keep the test's progress and verdict live while Shield is open.
        viewModelScope.launch {
            while (true) {
                delay(30_000L)
                _health.value = healthLog.report()
            }
        }
    }

    /** Starts the 24-hour Lock Health Check: the engine must stay alive the whole time. */
    fun startHealthTest() {
        healthLog.startTest()
        LockEngineService.start(appContext)
        _health.value = healthLog.report()
        viewModelScope.launch {
            _messages.send("Lock Health Check started. Use your phone normally for 24 hours, restarts included.")
        }
    }

    fun endHealthTest() {
        healthLog.endTest()
        _health.value = healthLog.report()
    }

    /** Timestamp of the most recent UPI capture, as a live health signal for the listener. */
    val lastCaptureAt: StateFlow<Long?> = upi.observeRecent(1)
        .map { it.firstOrNull()?.timestamp }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Grants change in system Settings, so re-read them whenever Shield resumes. */
    fun refreshProtection() {
        _protection.value = protectionChecker.check()
        // A killed engine during the test is restarted here, which records the gap.
        if (healthLog.testStartedAt.value != null && !healthLog.report().aliveNow) {
            LockEngineService.start(appContext)
        }
        _health.value = healthLog.report()
    }

    /** Unsaved edits; null means "show what is stored". */
    private val draft = MutableStateFlow<ContractForm?>(null)

    val state: StateFlow<ShieldUiState> = combine(lock.observeActiveDay(), draft) { active, edit ->
        val stored = active?.contract
        val finished = stored?.isFrozen == true &&
            active?.days?.all { it.status == DayStatus.UNLOCKED || it.status == DayStatus.SCARRED } == true
        val base = if (stored == null || finished) ContractForm.DEFAULT else stored.toForm()
        ShieldUiState(loading = false, active = active, form = edit ?: base)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShieldUiState())

    fun edit(transform: (ContractForm) -> ContractForm) {
        if (!state.value.editable) return
        draft.value = transform(state.value.form)
    }

    /**
     * Adds or removes one app from the block list. On an existing unarmed draft the change is
     * saved at once, so the list never silently stays empty.
     */
    fun toggleApp(packageName: String) {
        val s = state.value
        if (s.frozen && !s.editingNew) {
            if (packageName in s.form.packageList) releaseFromFrozen(packageName) else addToFrozen(packageName)
            return
        }
        if (!s.editable) return
        val list = s.form.packageList.toMutableList()
        if (!list.remove(packageName)) list.add(packageName)
        val updated = s.form.copy(packages = list.joinToString("\n"))
        draft.value = updated
        if (!s.editingNew) save(quiet = true, form = updated)
    }

    /** An armed contract can always get stricter: adding an app is allowed any time. */
    private fun addToFrozen(packageName: String) {
        val contract = state.value.contract ?: return
        viewModelScope.launch {
            try {
                lock.addBlockedApps(contract.id, listOf(packageName))
            } catch (t: Throwable) {
                _messages.send(t.userMessage())
            }
        }
    }

    /**
     * Releasing an app is allowed only while today is not being enforced: once today's tasks
     * are done (day unlocked), or outside the lock window. Mid-day, it would undo the lock.
     */
    private fun releaseFromFrozen(packageName: String) {
        val s = state.value
        val contract = s.contract ?: return
        viewModelScope.launch {
            val minute = LocalTime.now().let { it.hour * 60 + it.minute }
            val unfinished = s.active?.plan?.id?.let { lock.hasUnfinishedTasks(it) } ?: false
            if (!LockPolicy.canReleaseApps(s.active?.plan?.status, contract.lockWindowStart, contract.lockWindowEnd, minute, unfinished)) {
                _messages.send("Finish today's tasks first. Blocked apps can be released once today unlocks.")
                return@launch
            }
            try {
                lock.removeBlockedApps(contract.id, listOf(packageName))
                _messages.send("${DistractingApps.find(packageName)?.label ?: packageName} released.")
            } catch (t: Throwable) {
                _messages.send(t.userMessage())
            }
        }
    }

    /**
     * Only distracting apps: the curated [DistractingApps] list (installed or not), plus any
     * game on this phone that the list does not name. Installed ones come first.
     */
    private fun loadBlockableApps(): List<AppChoice> {
        val pm = appContext.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchable = pm.queryIntentActivities(launcher, 0)
            .associate { it.activityInfo.packageName to it.activityInfo.applicationInfo }
        val curated = DistractingApps.ALL.map { e ->
            AppChoice(e.packageName, e.label, e.kind, installed = e.packageName in launchable)
        }
        val curatedPackages = DistractingApps.ALL.map { it.packageName }.toSet()
        val games = launchable
            .filter { (pkg, info) ->
                pkg !in curatedPackages &&
                    pkg != appContext.packageName &&
                    pkg !in LockPolicy.SAFETY_PACKAGES &&
                    info.category == ApplicationInfo.CATEGORY_GAME
            }
            .map { (pkg, info) -> AppChoice(pkg, pm.getApplicationLabel(info).toString(), DistractingApps.Kind.GAMES, true) }
        return (curated + games).sortedWith(
            compareBy<AppChoice> { it.kind.ordinal }.thenByDescending { it.installed }.thenBy { it.label.lowercase() },
        )
    }

    fun save() = save(quiet = false, form = state.value.form)

    private fun save(quiet: Boolean, form: ContractForm) {
        val s = state.value
        if (!form.isValid) return
        viewModelScope.launch {
            try {
                if (s.editingNew) {
                    lock.createContract(
                        goal = form.goal,
                        startDate = LocalDate.now(),
                        lockWindowStart = form.lockWindowStart,
                        lockWindowEnd = form.lockWindowEnd,
                        restrictedPackages = form.packageList,
                        restrictedDomains = form.domainList,
                    )
                    _messages.send("Contract created. Plan Day 1 on Today, then arm it.")
                } else {
                    val contract = s.contract ?: return@launch
                    lock.updateContractConfig(
                        contractId = contract.id,
                        goal = form.goal,
                        lockWindowStart = form.lockWindowStart,
                        lockWindowEnd = form.lockWindowEnd,
                        restrictedPackages = form.packageList,
                        restrictedDomains = form.domainList,
                    )
                    if (!quiet) _messages.send("Contract saved.")
                }
                // A quiet save keeps the draft, so quick taps build on each other.
                if (!quiet) draft.value = null
            } catch (t: Throwable) {
                _messages.send(t.userMessage())
            }
        }
    }

    fun deleteContract() {
        val contract = state.value.contract ?: return
        viewModelScope.launch {
            try {
                lock.deleteContract(contract.id)
                draft.value = null
                _messages.send("Contract deleted.")
            } catch (t: Throwable) {
                _messages.send(t.userMessage())
            }
        }
    }

    private fun ThirtyDayContractEntity.toForm() = ContractForm(
        goal = goal,
        lockWindowStart = lockWindowStart,
        lockWindowEnd = lockWindowEnd,
        packages = JsonLists.decode(restrictedPackagesJson).joinToString("\n"),
        domains = JsonLists.decode(restrictedDomainsJson).joinToString("\n"),
    )
}
