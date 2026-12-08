package com.vow.app.ui.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vow.app.ui.common.LocalVowSnackbar
import com.vow.app.ui.common.twoDigits
import com.vow.app.ui.components.TelemetryStatusPill
import com.vow.app.ui.editor.TaskEditorScreen
import com.vow.app.ui.format.InrFormat
import com.vow.app.ui.grid.GridScreen
import com.vow.app.ui.override.EmergencyOverrideScreen
import com.vow.app.ui.reward.RewardScreen
import com.vow.app.ui.shield.ShieldScreen
import com.vow.app.ui.spend.UpiSpendScreen
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.SpaceGrotesk
import com.vow.app.ui.theme.SpatialBackground
import com.vow.app.ui.friends.LeaderboardScreen
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import com.vow.app.ui.theme.VowTextStyles
import com.vow.app.ui.today.TodayScreen
import com.vow.app.upi.PaymentDraft

/** Critically damped tab cross-fade: no overshoot, no linear tween. */
private val TabSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f)

object VowRoutes {
    const val TODAY = "today"
    const val GRID = "grid"
    const val SPEND = "spend"
    const val SHIELD = "shield"
    const val EDITOR = "editor/{taskId}"
    const val REWARD = "reward/{contractId}/{dayNumber}"
    const val OVERRIDE = "override"
    const val LEADERBOARD = "leaderboard"
    const val STUDY = "study"

    fun editor(taskId: Long) = "editor/$taskId"
    fun reward(contractId: Long, dayNumber: Int) = "reward/$contractId/$dayNumber"
}

enum class VowTab(val route: String, val label: String) {
    TODAY(VowRoutes.TODAY, "TODAY"),
    GRID(VowRoutes.GRID, "30-DAY GRID"),
    SPEND(VowRoutes.SPEND, "UPI SPEND"),
    SHIELD(VowRoutes.SHIELD, "SHIELD"),
}

@Composable
fun VowApp(
    deepLinkTaskId: Long? = null,
    onDeepLinkConsumed: () -> Unit = {},
    paymentDraft: PaymentDraft? = null,
    onPaymentDraftConsumed: () -> Unit = {},
    openTodayRequest: Long? = null,
    onOpenTodayConsumed: () -> Unit = {},
) {
    val nav = rememberNavController()

    // Widget task tap: open that task's editor on top of Today.
    LaunchedEffect(deepLinkTaskId) {
        val taskId = deepLinkTaskId ?: return@LaunchedEffect
        nav.navigate(VowRoutes.editor(taskId)) { launchSingleTop = true }
        onDeepLinkConsumed()
    }

    // Lock page "close" / "Go to my tasks": always land on today's tasks, whatever tab was open.
    LaunchedEffect(openTodayRequest) {
        if (openTodayRequest == null) return@LaunchedEffect
        nav.navigateToTab(VowTab.TODAY)
        onOpenTodayConsumed()
    }

    // Payment prompt tap: the spend screen opens the form for it.
    LaunchedEffect(paymentDraft) {
        if (paymentDraft != null) nav.navigateToTab(VowTab.SPEND)
    }
    val shell: ShellViewModel = hiltViewModel()
    val telemetry by shell.telemetry.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showTabs = VowTab.entries.any { it.route == route }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { shell.onResume() }

    CompositionLocalProvider(LocalVowSnackbar provides snackbar) {
        SpatialBackground(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = T.TextPrimary,
            topBar = {
                LockTelemetryBar(telemetry, onOpenXp = {
                    if (route != VowRoutes.LEADERBOARD) nav.navigate(VowRoutes.LEADERBOARD) { launchSingleTop = true }
                })
            },
            bottomBar = { if (showTabs) VowBottomBar(route) { nav.navigateToTab(it) } },
            snackbarHost = {
                SnackbarHost(snackbar) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = T.Elevated,
                        contentColor = T.TextPrimary,
                        actionColor = T.Vermilion,
                    )
                }
            },
        ) { padding ->
            NavHost(
                navController = nav,
                startDestination = VowRoutes.TODAY,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding(),
                enterTransition = { fadeIn(TabSpring) },
                exitTransition = { fadeOut(TabSpring) },
                popEnterTransition = { fadeIn(TabSpring) },
                popExitTransition = { fadeOut(TabSpring) },
            ) {
                composable(VowRoutes.TODAY) {
                    TodayScreen(
                        onOpenTask = { nav.navigate(VowRoutes.editor(it)) },
                        onOpenShield = { nav.navigateToTab(VowTab.SHIELD) },
                        onOpenStudy = { nav.navigate(VowRoutes.STUDY) { launchSingleTop = true } },
                        onOpenReward = { c, d -> nav.navigate(VowRoutes.reward(c, d)) },
                    )
                }
                composable(VowRoutes.GRID) {
                    GridScreen(onOpenReward = { c, d -> nav.navigate(VowRoutes.reward(c, d)) })
                }
                composable(VowRoutes.SPEND) { UpiSpendScreen(paymentDraft, onPaymentDraftConsumed) }
                composable(VowRoutes.SHIELD) {
                    ShieldScreen(onOpenOverride = { nav.navigate(VowRoutes.OVERRIDE) })
                }
                composable(
                    VowRoutes.EDITOR,
                    arguments = listOf(navArgument("taskId") { type = NavType.LongType }),
                ) {
                    TaskEditorScreen(
                        onBack = { nav.popBackStack() },
                        onDayUnlocked = { c, d ->
                            nav.navigate(VowRoutes.reward(c, d)) { popUpTo(VowRoutes.TODAY) }
                        },
                    )
                }
                composable(
                    VowRoutes.REWARD,
                    arguments = listOf(
                        navArgument("contractId") { type = NavType.LongType },
                        navArgument("dayNumber") { type = NavType.IntType },
                    ),
                ) {
                    RewardScreen(onDone = { nav.popBackStack() })
                }
                composable(VowRoutes.STUDY) {
                    com.vow.app.ui.study.StudyScreen(onBack = { nav.popBackStack() })
                }
                composable(VowRoutes.LEADERBOARD) {
                    LeaderboardScreen(onBack = { nav.popBackStack() })
                }
                composable(VowRoutes.OVERRIDE) {
                    EmergencyOverrideScreen(onExit = { nav.popBackStack() })
                }
            }
        }
        }
    }
}

private fun NavHostController.navigateToTab(tab: VowTab) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Persistent instrument strip: wordmark, contract day, lock state, Discipline XP. */
@Composable
private fun LockTelemetryBar(state: TelemetryUiState, onOpenXp: () -> Unit) {
    Column(Modifier.statusBarsPadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = T.Space.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(T.Space.md),
        ) {
            Text(
                "SANKALP",
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = SpaceGrotesk, letterSpacing = 2.sp),
                color = T.TextPrimary,
            )
            when {
                !state.hasContract -> Text("NO CONTRACT", style = VowTextStyles.telemetry, color = T.TextSecondary)
                state.planning -> Text("PLANNING", style = VowTextStyles.telemetry, color = T.TextSecondary)
                else -> Text(
                    "D${state.dayNumber.twoDigits()}/30" + if (state.overdue) " · OVERDUE" else "",
                    style = VowTextStyles.telemetry,
                    color = if (state.overdue) T.Vermilion else T.TextSecondary,
                )
            }
            Spacer(Modifier.weight(1f))
            // The lock state lives on Today and in the notification; the bar keeps only XP.
            if (state.hasContract) XpChip(state.totalXp, onClick = onOpenXp)
        }
    }
}

/**
 * Discipline XP as a small piece of glass: a blue-to-mint lit pill with a spark, the number
 * in bold mono that springs up when XP is earned.
 */
@Composable
private fun XpChip(totalXp: Int, onClick: () -> Unit) {
    val shown by animateIntAsState(
        targetValue = totalXp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "xp",
    )
    val pill = RoundedCornerShape(50)
    Row(
        Modifier
            .clip(pill)
            .background(Brush.horizontalGradient(listOf(T.AccentWash, T.EmeraldWash)), pill)
            .border(T.Hairline, Brush.verticalGradient(listOf(T.GlassEdgeTop, T.GlassEdge)), pill)
            .clickable(role = Role.Button, onClickLabel = "Open leaderboard", onClick = onClick)
            .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(22.dp)
                .background(Brush.linearGradient(listOf(T.Accent, T.Emerald)), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("✦", color = T.Canvas, style = MaterialTheme.typography.labelMedium)
        }
        Text(
            InrFormat.groupIndian(shown.toLong()),
            style = VowTextStyles.telemetry.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 0.sp),
            color = T.TextPrimary,
        )
        Text("XP", style = VowTextStyles.telemetry.copy(fontSize = 11.sp), color = T.Emerald)
    }
}

/**
 * Floating glass pill: four tabs; the selected one fills with the accent and springs in.
 * Sits above the navigation bar with a gap, so the room's light shows around it.
 */
@Composable
private fun VowBottomBar(currentRoute: String?, onSelect: (VowTab) -> Unit) {
    val pill = RoundedCornerShape(50)
    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = T.Space.lg, vertical = T.Space.sm),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(60.dp)
                .clip(pill)
                .background(T.GlassFillRaised, pill)
                .border(T.Hairline, Brush.verticalGradient(listOf(T.GlassEdgeTop, T.GlassEdge)), pill)
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            VowTab.entries.forEach { tab ->
                val selected = tab.route == currentRoute
                val fill by animateColorAsState(
                    targetValue = if (selected) T.Accent else Color.Transparent,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = 420f),
                    label = "tabFill",
                )
                val labelColor by animateColorAsState(
                    targetValue = if (selected) T.Canvas else T.TextSecondary,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f),
                    label = "tabLabel",
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(pill)
                        .background(fill, pill)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(tab) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        tab.label,
                        style = VowTextStyles.telemetry.copy(fontSize = 10.sp),
                        color = labelColor,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
