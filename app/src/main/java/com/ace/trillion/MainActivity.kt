package com.ace.trillion

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import java.util.Locale

const val TARGET: Long = 1_000_000_000_000L

private val Bg = Color(0xFF050B18)
private val Panel = Color(0xFF0A1730)
private val PanelEdge = Color(0xFF14335E)
private val Cyan = Color(0xFF35E0FF)
private val CyanDim = Color(0xFF3C8FB0)
private val Gold = Color(0xFFF4C95D)
private val TextLight = Color(0xFFEAF4FF)
private val TextDim = Color(0xFF8FB3D9)
private val BarTrack = Color(0xFF12294A)

data class CounterState(
    val running: Boolean = false,
    val base: Long = 0L,
    val anchorWall: Long = 0L,
    val anchorElapsed: Long = 0L,
    val bootCount: Int = -1
)

object CounterMath {
    private const val MAX_SANE_GAP_MS = 100L * 365L * 24L * 3600L * 1000L

    fun gapMs(state: CounterState, nowWall: Long, nowElapsed: Long, bootNow: Int): Long {
        if (!state.running) return 0L
        return if (state.bootCount >= 0 && bootNow == state.bootCount && nowElapsed >= state.anchorElapsed) {
            nowElapsed - state.anchorElapsed
        } else {
            val w = nowWall - state.anchorWall
            if (w <= 0L) 0L else minOf(w, MAX_SANE_GAP_MS)
        }
    }

    fun resolve(state: CounterState, nowWall: Long, nowElapsed: Long, bootNow: Int): Long {
        if (!state.running) return state.base.coerceIn(0L, TARGET)
        val add = gapMs(state, nowWall, nowElapsed, bootNow) / 1000L
        return (state.base + add).coerceIn(0L, TARGET)
    }
}

class CounterStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("trillion_prefs", Context.MODE_PRIVATE)

    fun bootCount(): Int {
        return try {
            Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)
        } catch (e: Exception) {
            -1
        }
    }

    fun load(): CounterState {
        val nowW = System.currentTimeMillis()
        val nowE = SystemClock.elapsedRealtime()
        val boot = bootCount()
        if (!prefs.contains("initialized")) {
            val fresh = CounterState(false, 0L, nowW, nowE, boot)
            save(fresh)
            return fresh
        }
        return CounterState(
            running = prefs.getBoolean("running", false),
            base = prefs.getLong("base", 0L),
            anchorWall = prefs.getLong("anchor_wall", nowW),
            anchorElapsed = prefs.getLong("anchor_elapsed", nowE),
            bootCount = prefs.getInt("boot_count", boot)
        )
    }

    fun save(state: CounterState) {
        prefs.edit()
            .putBoolean("initialized", true)
            .putBoolean("running", state.running)
            .putLong("base", state.base)
            .putLong("anchor_wall", state.anchorWall)
            .putLong("anchor_elapsed", state.anchorElapsed)
            .putInt("boot_count", state.bootCount)
            .commit()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TrillionScreen() }
    }
}

@Composable
fun TrillionScreen() {
    val context = LocalContext.current
    val store = remember { CounterStore(context) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val startState = remember { store.load() }
    var state by remember { mutableStateOf(startState) }
    var seconds by remember {
        mutableStateOf(
            CounterMath.resolve(
                startState,
                System.currentTimeMillis(),
                SystemClock.elapsedRealtime(),
                store.bootCount()
            )
        )
    }
    var catchUpText by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }

    fun reanchor(announceCatchUp: Boolean) {
        val nowW = System.currentTimeMillis()
        val nowE = SystemClock.elapsedRealtime()
        val boot = store.bootCount()
        val s = state
        if (!s.running) {
            seconds = s.base.coerceIn(0L, TARGET)
            return
        }
        val resolved = CounterMath.resolve(s, nowW, nowE, boot)
        val gap = CounterMath.gapMs(s, nowW, nowE, boot)
        if (announceCatchUp && gap >= 60_000L && resolved > s.base) {
            catchUpText = "Caught up +${formatInt(resolved - s.base)} while away (${shortSpan(gap)})"
        }
        val next = s.copy(base = resolved, anchorWall = nowW, anchorElapsed = nowE, bootCount = boot)
        state = next
        store.save(next)
        seconds = resolved
    }

    LaunchedEffect(Unit) {
        reanchor(true)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> reanchor(false)
                Lifecycle.Event.ON_START -> reanchor(true)
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.running, state.base, state.anchorWall, state.anchorElapsed) {
        if (!state.running) {
            seconds = state.base.coerceIn(0L, TARGET)
            return@LaunchedEffect
        }
        while (true) {
            val s = state
            seconds = CounterMath.resolve(
                s,
                System.currentTimeMillis(),
                SystemClock.elapsedRealtime(),
                store.bootCount()
            )
            delay(40)
        }
    }

    fun toggleRun() {
        val nowW = System.currentTimeMillis()
        val nowE = SystemClock.elapsedRealtime()
        val boot = store.bootCount()
        val s = state
        val next = if (s.running) {
            val resolved = CounterMath.resolve(s, nowW, nowE, boot)
            seconds = resolved
            s.copy(running = false, base = resolved, anchorWall = nowW, anchorElapsed = nowE, bootCount = boot)
        } else {
            s.copy(running = true, anchorWall = nowW, anchorElapsed = nowE, bootCount = boot)
        }
        if (next.running) catchUpText = null
        state = next
        store.save(next)
    }

    fun doReset() {
        val nowW = System.currentTimeMillis()
        val nowE = SystemClock.elapsedRealtime()
        val next = CounterState(false, 0L, nowW, nowE, store.bootCount())
        state = next
        store.save(next)
        seconds = 0L
        catchUpText = null
    }

    val shown = seconds.coerceIn(0L, TARGET)
    val fraction = (shown.toDouble() / TARGET.toDouble()).toFloat()
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "glow"
    )
    val glow = if (state.running) pulse else 0.35f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .systemBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "TRILLION COUNTER",
                    color = Cyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.5.sp
                )
                Text(
                    text = if (state.running) "● RUNNING" else "❚❚ PAUSED",
                    color = if (state.running) Cyan else Gold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp
                )
            }
            Spacer(Modifier.height(14.dp))
            SystemPanel(modifier = Modifier.fillMaxWidth(), glow = glow) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "SECONDS COUNTED · 1 PER SECOND",
                        color = TextDim,
                        fontSize = 11.sp,
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(10.dp))
                    val numStr = formatInt(shown)
                    val numSize = when {
                        numStr.length <= 6 -> 56.sp
                        numStr.length <= 10 -> 44.sp
                        numStr.length <= 13 -> 36.sp
                        else -> 28.sp
                    }
                    Text(
                        text = numStr,
                        color = TextLight,
                        fontSize = numSize,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${compact(shown)} of 1 trillion",
                        color = Cyan,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(16.dp))
                    ProgressBar(fraction = fraction, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(percentText(shown), color = TextDim, fontSize = 12.sp)
                        Text("100%", color = TextDim, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "ETA ${etaText(shown)}",
                        color = Gold,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            val banner = catchUpText
            if (banner != null) {
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Gold.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                        .background(Gold.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = banner,
                        color = Gold,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { toggleRun() },
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.running) Panel else Cyan,
                        contentColor = if (state.running) Cyan else Bg
                    ),
                    border = BorderStroke(1.5.dp, Cyan)
                ) {
                    Text(
                        text = if (state.running) "PAUSE" else "START",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                OutlinedButton(
                    onClick = { showReset = true },
                    modifier = Modifier
                        .width(110.dp)
                        .height(58.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextLight),
                    border = BorderStroke(1.5.dp, PanelEdge)
                ) {
                    Text(
                        text = "RESET",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "continues while phone is off (catches up)",
                color = TextDim,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
            Text(
                text = "⚙ SETTINGS",
                color = CyanDim,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp,
                modifier = Modifier
                    .clickable { showSettings = true }
                    .padding(8.dp)
            )
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = Panel,
            titleContentColor = Cyan,
            textContentColor = TextLight,
            title = { Text("Settings", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "Continues while the phone is off — it can't tick while powered off, so it catches up from the clock the moment you open it.",
                        fontSize = 14.sp,
                        color = TextLight
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "The number is computed from the clock at 1 per second, never from a ticking timer, so it stays exact over long runs and never drifts.",
                        fontSize = 14.sp,
                        color = TextDim
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "It uses the device's monotonic clock while it's on and the wall clock after a reboot, so changing the time by hand can't corrupt the count.",
                        fontSize = 14.sp,
                        color = TextDim
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Version 1.0 · 1,000,000,000,000 seconds = about 31,688 years",
                        fontSize = 12.sp,
                        color = Gold
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) {
                    Text("CLOSE", color = Cyan, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showReset) {
        AlertDialog(
            onDismissRequest = { showReset = false },
            containerColor = Panel,
            titleContentColor = Gold,
            textContentColor = TextLight,
            title = { Text("Reset to 0?", fontWeight = FontWeight.Bold) },
            text = { Text("The count starts over from 0 and stops.", fontSize = 14.sp) },
            dismissButton = {
                TextButton(onClick = { showReset = false }) {
                    Text("CANCEL", color = TextDim, fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showReset = false
                    doReset()
                }) {
                    Text("RESET", color = Gold, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun SystemPanel(
    glow: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .background(Panel, RoundedCornerShape(6.dp))
            .border(1.dp, PanelEdge, RoundedCornerShape(6.dp))
    ) {
        content()
        Canvas(modifier = Modifier.matchParentSize()) {
            val len = 22.dp.toPx()
            val sw = 2.5.dp.toPx()
            val c = Cyan.copy(alpha = 0.55f + 0.45f * glow)
            val w = size.width
            val h = size.height
            drawLine(c, Offset(0f, 0f), Offset(len, 0f), strokeWidth = sw, cap = StrokeCap.Square)
            drawLine(c, Offset(0f, 0f), Offset(0f, len), strokeWidth = sw, cap = StrokeCap.Square)
            drawLine(c, Offset(w, 0f), Offset(w - len, 0f), strokeWidth = sw, cap = StrokeCap.Square)
            drawLine(c, Offset(w, 0f), Offset(w, len), strokeWidth = sw, cap = StrokeCap.Square)
            drawLine(c, Offset(0f, h), Offset(len, h), strokeWidth = sw, cap = StrokeCap.Square)
            drawLine(c, Offset(0f, h), Offset(0f, h - len), strokeWidth = sw, cap = StrokeCap.Square)
            drawLine(c, Offset(w, h), Offset(w - len, h), strokeWidth = sw, cap = StrokeCap.Square)
            drawLine(c, Offset(w, h), Offset(w, h - len), strokeWidth = sw, cap = StrokeCap.Square)
        }
    }
}

@Composable
private fun ProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.height(12.dp)) {
        val h = size.height
        val w = size.width
        val r = CornerRadius(h / 2f, h / 2f)
        drawRoundRect(color = BarTrack, cornerRadius = r, size = Size(w, h))
        val f = fraction.coerceIn(0f, 1f)
        if (f > 0f) {
            val fw = (w * f).coerceAtLeast(h)
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(CyanDim, Cyan)),
                cornerRadius = r,
                size = Size(fw.coerceAtMost(w), h)
            )
        }
        drawRoundRect(
            color = PanelEdge,
            cornerRadius = r,
            size = Size(w, h),
            style = Stroke(1.dp.toPx())
        )
    }
}

fun formatInt(n: Long): String = String.format(Locale.US, "%,d", n)

fun compact(n: Long): String {
    if (n < 1000L) return n.toString()
    val units = listOf(
        "K" to 1_000L,
        "M" to 1_000_000L,
        "B" to 1_000_000_000L,
        "T" to 1_000_000_000_000L
    )
    var suffix = "K"
    var div = 1_000L
    for (u in units) {
        if (n >= u.second) {
            suffix = u.first
            div = u.second
        }
    }
    val v = n.toDouble() / div.toDouble()
    val s = when {
        v >= 100.0 -> String.format(Locale.US, "%.0f", v)
        v >= 10.0 -> String.format(Locale.US, "%.1f", v)
        else -> String.format(Locale.US, "%.2f", v)
    }
    return "$s$suffix"
}

fun percentText(n: Long): String {
    if (n <= 0L) return "0%"
    val pct = n.toDouble() / 10_000_000_000.0
    val raw = when {
        pct >= 1.0 -> String.format(Locale.US, "%.4f", pct)
        pct >= 0.0001 -> String.format(Locale.US, "%.6f", pct)
        else -> String.format(Locale.US, "%.10f", pct)
    }
    var trimmed = raw
    if (trimmed.contains('.')) {
        trimmed = trimmed.trimEnd('0').trimEnd('.')
    }
    return "$trimmed%"
}

fun etaText(n: Long): String {
    val rem = TARGET - n.coerceIn(0L, TARGET)
    if (rem <= 0L) return "complete"
    val years = rem / 31_557_600L
    val days = (rem % 31_557_600L) / 86_400L
    val hours = (rem % 86_400L) / 3600L
    val mins = (rem % 3600L) / 60L
    val secs = rem % 60L
    return when {
        years > 0L -> "${formatInt(years)} y ${formatInt(days)} d"
        days > 0L -> "$days d $hours h"
        hours > 0L -> "$hours h $mins m"
        mins > 0L -> "$mins m $secs s"
        else -> "$secs s"
    }
}

fun shortSpan(ms: Long): String {
    val total = ms / 1000L
    val d = total / 86_400L
    val h = (total % 86_400L) / 3600L
    val m = (total % 3600L) / 60L
    val s = total % 60L
    return when {
        d > 0L -> "${d}d ${h}h"
        h > 0L -> "${h}h ${m}m"
        m > 0L -> "${m}m"
        else -> "${s}s"
    }
}
