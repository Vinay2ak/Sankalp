package com.vow.app.ui.study

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vow.app.ui.components.VowButton
import com.vow.app.ui.components.VowButtonKind
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowTextStyles
import kotlinx.coroutines.delay
import kotlin.random.Random

// ── Matrix Recall Grid ──────────────────────────────────────────────────

data class MatrixSpec(val size: Int, val targets: Int, val decoy: Boolean, val ordered: Boolean, val memorizeMs: Long, val rule: String)

fun matrixSpec(tier: Tier) = when (tier) {
    Tier.Initiate -> MatrixSpec(3, 4, decoy = false, ordered = false, memorizeMs = 2_500, rule = "3×3 · 4 tiles · 2.5s")
    Tier.Seeker -> MatrixSpec(4, 6, decoy = true, ordered = false, memorizeMs = 2_000, rule = "4×4 · 6 tiles + 1 decoy · 2.0s")
    Tier.Acharya -> MatrixSpec(5, 7, decoy = false, ordered = true, memorizeMs = 2_000, rule = "5×5 · 7 tiles in exact order · 2.0s")
}

private const val MATRIX_TRIALS = 3

@Composable
fun MatrixRecallGame(tier: Tier, onFinished: (GameResult) -> Unit) {
    val spec = matrixSpec(tier)
    var trial by remember { mutableIntStateOf(0) }
    var showing by remember { mutableStateOf(true) }
    var correctTotal by remember { mutableIntStateOf(0) }
    var possibleTotal by remember { mutableIntStateOf(0) }
    var tapped by remember(trial) { mutableStateOf(listOf<Int>()) }
    var mistake by remember(trial) { mutableStateOf<Int?>(null) }
    val layout = remember(trial) {
        val cells = (0 until spec.size * spec.size).shuffled(Random(System.nanoTime()))
        val targets = cells.take(spec.targets)
        val decoy = if (spec.decoy) cells[spec.targets] else null
        targets to decoy
    }
    val (targets, decoy) = layout

    LaunchedEffect(trial) {
        showing = true
        delay(spec.memorizeMs)
        showing = false
    }

    fun endTrial(correct: Int) {
        correctTotal += correct
        possibleTotal += spec.targets
        if (trial + 1 >= MATRIX_TRIALS) {
            val acc = (correctTotal.toFloat() / possibleTotal).coerceIn(0f, 1f)
            onFinished(GameResult("Matrix Recall", acc, "$correctTotal / $possibleTotal tiles"))
        } else {
            trial++
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(T.Space.sm)) {
        Text(
            if (showing) "MEMORIZE · GRID ${trial + 1} OF $MATRIX_TRIALS" else if (spec.ordered) "TAP IN ORDER" else "TAP THE TILES",
            style = VowTextStyles.telemetry,
            color = if (showing) T.Amber else T.Emerald,
        )
        if (spec.decoy && showing) {
            Text("Ignore the outlined decoy tile.", style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (r in 0 until spec.size) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in 0 until spec.size) {
                        val cell = r * spec.size + c
                        val orderIndex = targets.indexOf(cell)
                        val isTarget = orderIndex >= 0
                        val isTapped = cell in tapped
                        val fill = when {
                            showing && isTarget -> T.Accent
                            !showing && isTapped && isTarget -> T.Emerald
                            mistake == cell -> T.Vermilion
                            else -> T.Elevated
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .background(fill, RoundedCornerShape(10.dp))
                                .border(
                                    if (showing && cell == decoy) 2.dp else 1.dp,
                                    if (showing && cell == decoy) T.Amber else T.HairlineBorder,
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable(enabled = !showing && !isTapped && mistake == null, role = Role.Button) {
                                    val expected = if (spec.ordered) targets.getOrNull(tapped.size) else null
                                    val ok = if (spec.ordered) cell == expected else isTarget
                                    if (ok) {
                                        tapped = tapped + cell
                                        if (tapped.size == spec.targets) endTrial(spec.targets)
                                    } else {
                                        mistake = cell
                                        endTrial(tapped.size)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (showing && spec.ordered && isTarget) {
                                Text("${orderIndex + 1}", style = VowTextStyles.telemetry, color = T.Canvas)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ── Stroop Focus Switch ─────────────────────────────────────────────────

/** Functional colours, allowed inside the Stroop game only. */
private val StroopInks = listOf(
    "RED" to Color(0xFFE5484D),
    "GREEN" to Color(0xFF30A46C),
    "BLUE" to Color(0xFF3B8BF6),
    "YELLOW" to Color(0xFFF5C400),
)

private enum class StroopRule(val label: String) { Ink("TAP INK COLOUR"), Word("TAP WORD MEANING") }

private data class StroopPrompt(val word: Int, val ink: Int, val rule: StroopRule, val circle: Boolean, val dx: Float, val dy: Float) {
    val answer: Int get() = if (rule == StroopRule.Ink) ink else word
}

data class StroopSpec(val reactionMs: Long, val flips: Boolean, val shapeRule: Boolean, val rule: String)

fun stroopSpec(tier: Tier) = when (tier) {
    Tier.Initiate -> StroopSpec(3_000, flips = false, shapeRule = false, rule = "Match the ink colour · 3.0s each")
    Tier.Seeker -> StroopSpec(2_000, flips = true, shapeRule = false, rule = "Rule flips every 3–4 prompts · 2.0s each")
    Tier.Acharya -> StroopSpec(1_700, flips = false, shapeRule = true, rule = "Circle = ink, square = word · moving · 1.7s")
}

private const val STROOP_SECONDS = 45

@Composable
fun StroopSwitchGame(tier: Tier, onFinished: (GameResult) -> Unit) {
    val spec = stroopSpec(tier)
    val rnd = remember { Random(System.nanoTime()) }
    var secondsLeft by remember { mutableIntStateOf(STROOP_SECONDS) }
    var correct by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    var rule by remember { mutableStateOf(StroopRule.Ink) }
    var untilFlip by remember { mutableIntStateOf(3 + rnd.nextInt(2)) }
    var promptId by remember { mutableIntStateOf(0) }
    var flash by remember { mutableStateOf<Boolean?>(null) }
    var reactLeft by remember { mutableFloatStateOf(1f) }
    var done by remember { mutableStateOf(false) }

    fun newPrompt(): StroopPrompt {
        val word = rnd.nextInt(StroopInks.size)
        var ink = rnd.nextInt(StroopInks.size)
        if (ink == word) ink = (ink + 1 + rnd.nextInt(StroopInks.size - 1)) % StroopInks.size
        val circle = rnd.nextBoolean()
        val r = when {
            spec.shapeRule -> if (circle) StroopRule.Ink else StroopRule.Word
            else -> rule
        }
        return StroopPrompt(word, ink, r, circle, rnd.nextFloat() * 2 - 1, rnd.nextFloat() * 2 - 1)
    }

    var prompt by remember { mutableStateOf(newPrompt()) }

    fun advance(hit: Boolean) {
        total++
        if (hit) correct++
        flash = hit
        if (spec.flips) {
            untilFlip--
            if (untilFlip <= 0) {
                rule = if (rule == StroopRule.Ink) StroopRule.Word else StroopRule.Ink
                untilFlip = 3 + rnd.nextInt(2)
            }
        }
        prompt = newPrompt()
        promptId++
    }

    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(1_000)
            secondsLeft--
        }
        done = true
        val acc = if (total == 0) 0f else correct.toFloat() / total
        onFinished(GameResult("Stroop Focus Switch", acc, "$correct / $total correct"))
    }
    LaunchedEffect(promptId, done) {
        if (done) return@LaunchedEffect
        val steps = 20
        for (i in steps downTo 0) {
            reactLeft = i / steps.toFloat()
            delay(spec.reactionMs / steps)
        }
        advance(false)
    }

    Column(verticalArrangement = Arrangement.spacedBy(T.Space.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(prompt.rule.label, style = VowTextStyles.telemetry, color = T.Emerald, modifier = Modifier.weight(1f))
            Text("${secondsLeft}s · $correct/$total", style = VowTextStyles.telemetry, color = T.TextSecondary)
        }
        Box(Modifier.fillMaxWidth().height(3.dp).background(T.Elevated)) {
            Box(Modifier.fillMaxWidth(reactLeft).height(3.dp).background(if (flash == false) T.Vermilion else T.Accent))
        }
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .background(T.Surface, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val (wordName, _) = StroopInks[prompt.word]
            val ink = StroopInks[prompt.ink].second
            val moveX = if (spec.shapeRule) (maxWidth / 3) * prompt.dx else 0.dp
            val moveY = if (spec.shapeRule) 30.dp * prompt.dy else 0.dp
            val shape: Shape = if (prompt.circle) CircleShape else RoundedCornerShape(6.dp)
            Box(
                Modifier
                    .offset(moveX, moveY)
                    .then(
                        if (spec.shapeRule) Modifier.size(width = 128.dp, height = 72.dp).border(2.dp, T.TextSecondary, shape) else Modifier,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(wordName, color = ink, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StroopInks.chunked(2).forEachIndexed { row, pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pair.forEachIndexed { col, (name, color) ->
                        val index = row * 2 + col
                        Row(
                            Modifier
                                .weight(1f)
                                .background(T.Elevated, RoundedCornerShape(12.dp))
                                .clickable(enabled = !done, role = Role.Button) { advance(index == prompt.answer) }
                                .padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(12.dp).background(color, CircleShape))
                            Text("  $name", style = VowTextStyles.telemetry, color = T.TextPrimary)
                        }
                    }
                }
            }
        }
    }
}

/** The Focus Spark arena: choose one game, play one capped round, see the result. */
@Composable
fun FocusSparkArena(
    tier: Tier,
    baseTier: Tier,
    ease: Boolean,
    onEaseChange: (Boolean) -> Unit,
    played: Boolean,
    result: GameResult?,
    onFinished: (GameResult) -> Unit,
) {
    var game by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(T.Space.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("PHASE 2 · FOCUS SPARK (OPTIONAL)", style = VowTextStyles.telemetry, color = T.TextSecondary, modifier = Modifier.weight(1f))
            Text(
                "LV ${tier.levelNumber} · ${tier.label.uppercase()}",
                style = VowTextStyles.sourceTag,
                color = T.Accent,
                modifier = Modifier.background(T.AccentWash, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        when {
            played && result != null -> {
                Text(
                    "${result.game} · ${(result.accuracy * 100).toInt()}% accuracy · ${result.detail}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("+${Slicer.BREAK_GAME_XP} XP bonus · Replay locked until the next break", style = VowTextStyles.telemetry, color = T.Emerald)
                if (result.accuracy < 0.5f) {
                    Text(
                        "Accuracy under 50%. Ease Intensity is now on for the next break.",
                        style = MaterialTheme.typography.bodySmall,
                        color = T.Amber,
                    )
                }
            }
            game == "matrix" -> {
                Text(matrixSpec(tier).rule, style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
                MatrixRecallGame(tier, onFinished)
            }
            game == "stroop" -> {
                Text(stroopSpec(tier).rule, style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
                StroopSwitchGame(tier, onFinished)
            }
            else -> {
                Text(
                    "One 90-second round, then it locks. A calm alternative to opening reels.",
                    style = MaterialTheme.typography.bodySmall,
                    color = T.TextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
                    VowButton("Matrix Recall", onClick = { game = "matrix" }, kind = VowButtonKind.Secondary, modifier = Modifier.weight(1f))
                    VowButton("Stroop Switch", onClick = { game = "stroop" }, kind = VowButtonKind.Secondary, modifier = Modifier.weight(1f))
                }
                if (baseTier != Tier.Initiate || ease) {
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Switch) { onEaseChange(!ease) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Ease Intensity", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(if (ease) "[ ON ]" else "[ OFF ]", style = VowTextStyles.telemetry, color = if (ease) T.Emerald else T.TextSecondary)
                    }
                }
            }
        }
    }
}
