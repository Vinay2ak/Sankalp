package com.vow.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowTextStyles

enum class VowButtonKind { Primary, Positive, Secondary, Warning }

/** Flat, square-shouldered button. Labels are mono caps, like a panel switch. */
@Composable
fun VowButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: VowButtonKind = VowButtonKind.Primary,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(T.ControlRadius)
    val (fill, border, label) = when {
        !enabled -> Triple(T.Elevated, T.HairlineBorder, T.TextMuted)
        kind == VowButtonKind.Primary -> Triple(T.Accent, T.Accent, T.Canvas)
        kind == VowButtonKind.Positive -> Triple(T.Emerald, T.Emerald, T.Canvas)
        kind == VowButtonKind.Warning -> Triple(Color.Transparent, T.Amber, T.Amber)
        else -> Triple(Color.Transparent, T.ActiveBorder, T.TextPrimary)
    }
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .background(fill, shape)
            .border(T.Hairline, border, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = T.Space.lg, vertical = T.Space.md),
        contentAlignment = Alignment.Center,
    ) {
        Text(text.uppercase(), style = VowTextStyles.telemetry, color = label, textAlign = TextAlign.Center)
    }
}

/** Labelled single- or multi-line input on a hairline field. */
@Composable
fun VowTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    enabled: Boolean = true,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(T.ControlRadius)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(T.Space.xs)) {
        Text(label.uppercase(), style = VowTextStyles.telemetry, color = T.TextSecondary)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            minLines = minLines,
            textStyle = textStyle.copy(color = if (enabled) T.TextPrimary else T.TextSecondary),
            cursorBrush = SolidColor(T.Vermilion),
            keyboardOptions = keyboardOptions,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(T.Canvas, shape)
                        .border(T.Hairline, if (focused) T.ActiveBorder else T.HairlineBorder, shape)
                        .padding(horizontal = T.Space.md, vertical = T.Space.md),
                ) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(placeholder, style = textStyle, color = T.TextMuted)
                    }
                    inner()
                }
            },
        )
    }
}

/** − value + stepper for integers, with a mono readout. */
@Composable
fun NumberStepper(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    step: Int,
    modifier: Modifier = Modifier,
    format: (Int) -> String = { it.toString() },
    enabled: Boolean = true,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(T.Space.xs)) {
        Text(label.uppercase(), style = VowTextStyles.telemetry, color = T.TextSecondary)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .border(T.Hairline, T.HairlineBorder, RoundedCornerShape(T.ControlRadius))
                .semantics(mergeDescendants = true) {
                    contentDescription = label
                    stateDescription = format(value)
                },
        ) {
            StepperKey("−", enabled && value - step >= range.first) { onValueChange((value - step).coerceIn(range)) }
            Text(
                format(value),
                style = VowTextStyles.telemetry.copy(color = T.TextPrimary),
                textAlign = TextAlign.Center,
                modifier = Modifier.width(88.dp),
            )
            StepperKey("+", enabled && value + step <= range.last) { onValueChange((value + step).coerceIn(range)) }
        }
    }
}

@Composable
private fun StepperKey(glyph: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, style = MaterialTheme.typography.titleLarge, color = if (enabled) T.TextPrimary else T.TextMuted)
    }
}

/** Square hardware toggle: [ ON ] / [ OFF ]. */
@Composable
fun VowToggleRow(
    label: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
            .padding(vertical = T.Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
        }
        Spacer(Modifier.width(T.Space.md))
        val color = if (checked) T.Emerald else T.TextSecondary
        Box(
            Modifier
                .border(T.Hairline, color, RoundedCornerShape(4.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(if (checked) "ON" else "OFF", style = VowTextStyles.telemetry, color = color)
        }
    }
}

/** Mono section caption with a trailing hairline rule. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color = T.TextSecondary) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = VowTextStyles.telemetry, color = color)
        Spacer(Modifier.width(T.Space.sm))
        Box(
            Modifier
                .weight(1f)
                .height(T.Hairline)
                .background(T.HairlineBorder),
        )
    }
}

/** "12 / 45" meter row used by proof gates. */
@Composable
fun GateMeter(
    label: String,
    current: Int,
    required: Int,
    unit: String,
    modifier: Modifier = Modifier,
    optional: Boolean = false,
) {
    val met = current >= required
    // An optional meter never shows red: falling short of it blocks nothing.
    val color = if (met) T.Emerald else if (optional) T.TextSecondary else T.Vermilion
    val target = if (required <= 0) 1f else (current.toFloat() / required).coerceIn(0f, 1f)
    val fraction by animateFloatAsState(
        targetValue = target,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f),
        label = "gateMeter",
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(T.Space.xs)) {
        Row(Modifier.fillMaxWidth()) {
            Text(
                label.uppercase() + if (optional) " · OPTIONAL" else "",
                style = VowTextStyles.telemetry,
                color = T.TextSecondary,
                modifier = Modifier.weight(1f),
            )
            Text("$current/$required $unit", style = VowTextStyles.telemetry, color = color)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(T.Elevated),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(3.dp)
                    .background(color),
            )
        }
    }
}

fun formatMinuteOfDay(minute: Int): String =
    "%02d:%02d".format(minute / 60, minute % 60)
