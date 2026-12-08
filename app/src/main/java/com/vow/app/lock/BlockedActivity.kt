package com.vow.app.lock

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vow.app.MainActivity
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.ui.components.VowButton
import com.vow.app.ui.theme.ObsidianSignalTheme
import com.vow.app.ui.theme.SpatialBackground
import androidx.compose.ui.graphics.Brush
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowTextStyles
import dagger.hilt.android.AndroidEntryPoint
import java.time.LocalTime
import javax.inject.Inject

/**
 * Shown in place of a blocked app: a card with a line picked for this moment ([QuoteEngine]),
 * in English or Hinglish, plus two ways out: go to today's tasks, or go home. The close button
 * opens today's tasks; Back goes home. Neither ever returns to the blocked app. Closes once
 * the day unlocks.
 */
@AndroidEntryPoint
class BlockedActivity : ComponentActivity() {

    @Inject lateinit var cache: LockStateCache

    private val blockedLabel = mutableStateOf("This app")
    private val blockedPackage = mutableStateOf("")
    private val rotation = mutableIntStateOf(0)
    private val lang = mutableStateOf(QuoteEngine.Lang.HINGLISH)

    private val prefs by lazy { getSharedPreferences("lock_quotes", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        val canvas = T.Canvas.toArgb()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(canvas),
            navigationBarStyle = SystemBarStyle.dark(canvas),
        )
        super.onCreate(savedInstanceState)
        lang.value = runCatching { QuoteEngine.Lang.valueOf(prefs.getString(KEY_LANG, null) ?: "") }
            .getOrDefault(QuoteEngine.Lang.HINGLISH)
        readIntent(intent)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })

        setContent {
            ObsidianSignalTheme {
                val snapshot by cache.snapshot.collectAsStateWithLifecycle()
                val released = snapshot.loaded && snapshot.dayStatus != DayStatus.ARMED
                LaunchedEffect(released) { if (released) finish() }

                val quote = QuoteEngine.pick(
                    QuoteEngine.Context(
                        appLabel = blockedLabel.value,
                        appPackage = blockedPackage.value,
                        hour = LocalTime.now().hour,
                        dayNumber = snapshot.dayNumber.coerceAtLeast(1),
                        tasksLeft = snapshot.remainingTasks.size,
                        goal = snapshot.goal,
                    ),
                    rotation.intValue,
                )
                QuoteCard(
                    quote = quote,
                    lang = lang.value,
                    status = statusLine(snapshot),
                    onLang = ::setLang,
                    onAnother = { rotation.intValue += 1 },
                    onTasks = ::openTasks,
                    onHome = ::goHome,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    /** Each time the page opens, the next line in the rotation is shown. */
    private fun readIntent(intent: Intent?) {
        blockedLabel.value = intent?.getStringExtra(EXTRA_LABEL) ?: "This app"
        blockedPackage.value = intent?.getStringExtra(EXTRA_PACKAGE).orEmpty()
        val next = prefs.getInt(KEY_ROTATION, 0) + 1
        prefs.edit().putInt(KEY_ROTATION, next).apply()
        rotation.intValue = next
    }

    private fun setLang(value: QuoteEngine.Lang) {
        lang.value = value
        prefs.edit().putString(KEY_LANG, value.name).apply()
    }

    private fun statusLine(s: LockSnapshot): String {
        val left = s.remainingTasks.size
        val tasks = if (left == 0) "TASKS DONE" else "$left TASK${if (left == 1) "" else "S"} LEFT"
        return "${blockedLabel.value.uppercase()} LOCKED · DAY ${s.dayNumber.toString().padStart(2, '0')}/30 · $tasks"
    }

    private fun openTasks() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_TODAY, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        private const val EXTRA_LABEL = "blocked_label"
        private const val EXTRA_PACKAGE = "blocked_package"
        private const val KEY_ROTATION = "rotation"
        private const val KEY_LANG = "lang"

        fun intent(context: Context, label: String, packageName: String): Intent =
            Intent(context, BlockedActivity::class.java)
                .putExtra(EXTRA_LABEL, label)
                .putExtra(EXTRA_PACKAGE, packageName)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION,
                )
    }
}

@Composable
private fun QuoteCard(
    quote: QuoteEngine.Quote,
    lang: QuoteEngine.Lang,
    status: String,
    onLang: (QuoteEngine.Lang) -> Unit,
    onAnother: () -> Unit,
    onTasks: () -> Unit,
    onHome: () -> Unit,
) {
    SpatialBackground(Modifier.fillMaxSize()) {
    Box(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = T.Space.lg, vertical = T.Space.xxl),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(T.GlassFillRaised, RoundedCornerShape(30.dp))
                .border(T.Hairline, Brush.verticalGradient(listOf(T.GlassEdgeTop, T.GlassEdge)), RoundedCornerShape(30.dp))
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(T.Space.md),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(
                    Modifier
                        .size(40.dp)
                        .border(T.Hairline, T.ActiveBorder, RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClickLabel = "Close and open my tasks", onClick = onTasks),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✕", color = T.TextPrimary, fontSize = 20.sp)
                }
            }

            AnimatedContent(
                targetState = quote to lang,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "quote",
            ) { (q, l) ->
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(T.Space.md),
                ) {
                    Box(
                        Modifier
                            .size(120.dp)
                            .background(T.Elevated, CircleShape)
                            .border(T.Hairline, T.HairlineBorder, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(q.emoji, fontSize = 56.sp)
                    }
                    val line = q.line(l)
                    Text(
                        line.title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = T.TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        line.body,
                        style = MaterialTheme.typography.bodyLarge,
                        color = T.TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Text(status, style = VowTextStyles.sourceTag, color = T.Vermilion, textAlign = TextAlign.Center)

            Row(
                Modifier
                    .background(T.Canvas, RoundedCornerShape(50))
                    .border(T.Hairline, T.HairlineBorder, RoundedCornerShape(50))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LangPill("English", lang == QuoteEngine.Lang.ENGLISH) { onLang(QuoteEngine.Lang.ENGLISH) }
                LangPill("Hinglish", lang == QuoteEngine.Lang.HINGLISH) { onLang(QuoteEngine.Lang.HINGLISH) }
            }

            VowButton("Go to my tasks", onClick = onTasks, modifier = Modifier.fillMaxWidth())

            Row(horizontalArrangement = Arrangement.spacedBy(T.Space.lg)) {
                Text(
                    "↻ Another line",
                    color = T.TextSecondary,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .clickable(role = Role.Button, onClick = onAnother)
                        .padding(T.Space.sm),
                )
                Text(
                    "Home screen",
                    color = T.TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .clickable(role = Role.Button, onClick = onHome)
                        .padding(T.Space.sm),
                )
            }
        }
    }
    }
}

@Composable
private fun LangPill(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) T.Canvas else T.TextSecondary,
        modifier = Modifier
            .background(if (selected) T.TextPrimary else T.Canvas, RoundedCornerShape(50))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
