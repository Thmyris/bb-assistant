package com.barkbark.assistant.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.barkbark.assistant.voice.Recorder
import com.barkbark.assistant.voice.Slide
import com.barkbark.assistant.voice.VoiceClient
import com.barkbark.assistant.voice.VoiceSettings
import com.barkbark.assistant.voice.clock
import com.barkbark.assistant.voice.slideAction
import com.barkbark.assistant.voice.wav
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Material "mic" glyph (Apache 2.0), drawn here so the app needs only the core icon set. */
val MicIcon: ImageVector by lazy {
    ImageVector.Builder("Mic", 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(
            "M12,14c1.66,0 2.99,-1.34 2.99,-3L15,5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3z" +
                "M17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11L5,11c0,3.41 2.72,6.23 6,6.72L11,21h2v-3.28" +
                "c3.28,-0.48 6,-3.3 6,-6.72h-1.7z"
        ),
        fill = SolidColor(Color.Black),
    ).build()
}

/**
 * Idle; Holding: the finger is on the mic, recording; Locked: slid up, recording hands-free until
 * Send or the bin; Sending: the home PC is working on it.
 */
enum class VoicePhase { Idle, Holding, Locked, Sending }

/** Slide the held mic this far up to lock the recording, this far left to throw it away. */
val LOCK_DISTANCE = 80.dp
val CANCEL_DISTANCE = 120.dp

/**
 * Hold the mic and talk, the way messengers do it: let go to send, slide left to throw it away,
 * slide up to lock it and decide later. The recording goes to the home PC, which sends back the
 * items. [onItems] gets them for the "These items?" check; [onMessage] gets what went wrong.
 */
class VoiceInput(
    private val settings: VoiceSettings,
    private val scope: CoroutineScope,
    private val hasPermission: () -> Boolean,
    private val askPermission: () -> Unit,
    private val listKind: () -> String,
    private val onItems: (List<String>) -> Unit,
    private val onMessage: (String) -> Unit,
) {
    var phase by mutableStateOf(VoicePhase.Idle)
        private set

    /** How far the held finger has moved left/up from where it pressed, in px (0 or less). */
    var dragX by mutableFloatStateOf(0f)
        private set
    var dragY by mutableFloatStateOf(0f)
        private set

    var elapsedMs by mutableLongStateOf(0L)
        private set
    var level by mutableFloatStateOf(0f)
        private set

    /** Loudness every 100 ms since the recording started, oldest first, for the waveform. */
    val levels = mutableStateListOf<Float>()

    val isRecording get() = phase == VoicePhase.Holding || phase == VoicePhase.Locked

    private val recorder = Recorder()
    private var ticker: Job? = null

    /** Starts recording. False if it couldn't (no permission, no address, mic busy). */
    fun press(): Boolean {
        if (phase != VoicePhase.Idle || recorder.isRecording) return false
        if (!hasPermission()) { askPermission(); return false }
        if (settings.client() == null) { onMessage("Add the home PC's address on the account sheet first."); return false }
        if (!recorder.start(scope)) { onMessage("Couldn't use the microphone."); return false }
        dragX = 0f; dragY = 0f; elapsedMs = 0L; level = 0f
        levels.clear()
        phase = VoicePhase.Holding
        val started = SystemClock.elapsedRealtime()
        ticker = scope.launch {
            var tick = 0
            var loudest = 0f
            while (isActive && isRecording) {
                elapsedMs = SystemClock.elapsedRealtime() - started
                level = recorder.level
                loudest = maxOf(loudest, level)
                if (++tick % 2 == 0) { levels.add(loudest); loudest = 0f; if (levels.size > 600) levels.removeAt(0) }
                if (recorder.isFull) { send(); break }
                delay(50)
            }
        }
        return true
    }

    /** The held finger moved by (dx, dy) px from where it pressed. */
    fun drag(dx: Float, dy: Float) {
        if (phase != VoicePhase.Holding) return
        dragX = dx.coerceAtMost(0f)
        dragY = dy.coerceAtMost(0f)
    }

    /** Keep recording without holding the mic. */
    fun lock() {
        if (phase != VoicePhase.Holding) return
        phase = VoicePhase.Locked
        dragX = 0f; dragY = 0f
    }

    /** Throw the recording away. */
    fun cancel() {
        if (!isRecording) return
        stopTicker()
        phase = VoicePhase.Idle
        scope.launch { recorder.stop() }
    }

    /** Stop and send the recording to the home PC. */
    fun send() {
        if (!isRecording) return
        stopTicker()
        phase = VoicePhase.Sending
        scope.launch {
            val pcm = recorder.stop()
            if (pcm.size < Recorder.MIN_BYTES) {
                phase = VoicePhase.Idle
                onMessage("Hold the mic while you talk.")
                return@launch
            }
            val client = settings.client()
            val reply = withContext(Dispatchers.IO) { client?.items(wav(pcm), listKind()) }
            phase = VoicePhase.Idle
            when (reply) {
                is VoiceClient.Reply.Items -> onItems(reply.items)
                is VoiceClient.Reply.Problem -> onMessage(reply.message)
                else -> onMessage("Add the home PC's address on the account sheet first.")
            }
        }
    }

    // send() may run inside the ticker (the minute is up); cancelling it there just ends it.
    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
        dragX = 0f; dragY = 0f
    }

    /** The screen went away mid-recording: let go of the microphone. Its scope is gone, so use another. */
    fun dispose() {
        ticker?.cancel()
        if (recorder.isRecording) CoroutineScope(Dispatchers.IO).launch { recorder.stop() }
    }
}

@Composable
fun rememberVoiceInput(
    settings: VoiceSettings,
    listKind: () -> String,
    onItems: (List<String>) -> Unit,
    onMessage: (String) -> Unit,
): VoiceInput {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onMessage(if (granted) "Now hold the mic and talk." else "Voice input needs the microphone.")
    }
    val input = remember {
        VoiceInput(
            settings, scope,
            hasPermission = {
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            },
            askPermission = { launcher.launch(Manifest.permission.RECORD_AUDIO) },
            listKind = listKind, onItems = onItems, onMessage = onMessage,
        )
    }
    DisposableEffect(input) { onDispose { input.dispose() } }
    return input
}

/**
 * The mic next to the add field. Hold to talk: a big circle follows the finger and swells with the
 * voice, a lock waits above it. Once locked it turns into Send. A spinner while the PC works.
 * It draws outside its 48 dp, so its parents must not clip.
 */
@Composable
fun MicButton(voice: VoiceInput) {
    val haptic = LocalHapticFeedback.current
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            // The mic sits in the right edge's back-swipe strip; sliding left from it must stay ours.
            .systemGestureExclusion()
            .semantics { contentDescription = if (voice.phase == VoicePhase.Locked) "Send" else "Hold to talk" }
            .pointerInput(voice) {
                val lockPx = LOCK_DISTANCE.toPx()
                val cancelPx = CANCEL_DISTANCE.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    if (voice.phase == VoicePhase.Locked) {
                        if (waitForUpOrCancellation() != null) voice.send()
                        return@awaitEachGesture
                    }
                    if (!voice.press()) return@awaitEachGesture
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    try {
                        while (voice.phase == VoicePhase.Holding) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) { voice.send(); break }
                            change.consume()
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            voice.drag(dx, dy)
                            when (slideAction(dx, dy, lockPx, cancelPx)) {
                                Slide.Lock -> { voice.lock(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                                Slide.Cancel -> { voice.cancel(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                                Slide.None -> Unit
                            }
                        }
                    } finally {
                        // The gesture was cut off (the button went away): don't leave the mic open.
                        if (voice.phase == VoicePhase.Holding) voice.cancel()
                    }
                }
            },
    ) {
        when (voice.phase) {
            VoicePhase.Sending -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            VoicePhase.Idle -> Icon(MicIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            VoicePhase.Locked -> Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).background(accent, CircleShape),
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = onAccent, modifier = Modifier.size(22.dp))
            }
            VoicePhase.Holding -> {
                LockHint(voice)
                val swell by animateFloatAsState(voice.level, tween(90), label = "swell")
                // The halo grows with the voice; the circle follows the finger.
                Box(
                    Modifier
                        .requiredSize(76.dp)
                        .graphicsLayer {
                            translationX = voice.dragX; translationY = voice.dragY
                            val s = 1f + swell * 0.5f
                            scaleX = s; scaleY = s
                        }
                        .background(accent.copy(alpha = 0.25f), CircleShape)
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .requiredSize(76.dp)
                        .graphicsLayer { translationX = voice.dragX; translationY = voice.dragY }
                        .background(accent, CircleShape),
                ) {
                    Icon(MicIcon, contentDescription = null, tint = onAccent, modifier = Modifier.size(32.dp))
                }
            }
        }
    }
}

/** The pill above the held mic: a lock and an arrow inviting you to slide up. */
@Composable
private fun LockHint(voice: VoiceInput) {
    val lockPx = with(LocalDensity.current) { LOCK_DISTANCE.toPx() }
    val progress = (-voice.dragY / lockPx).coerceIn(0f, 1f)
    val bob by rememberInfiniteTransition(label = "bob").animateFloat(
        0f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "bob",
    )
    val pill = MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .requiredSize(44.dp, 92.dp)
            .graphicsLayer { translationY = -(150.dp.toPx()) + progress * 20.dp.toPx() }
            .shadow(4.dp, RoundedCornerShape(22.dp))
            .background(pill, RoundedCornerShape(22.dp))
            .padding(vertical = 10.dp),
    ) {
        Icon(
            Icons.Filled.Lock,
            contentDescription = null,
            tint = if (progress > 0.6f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp + 6.dp * progress),
        )
        Spacer(Modifier.height(6.dp))
        Icon(
            Icons.Filled.KeyboardArrowUp,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer { translationY = -bob * 6.dp.toPx(); alpha = 1f - progress },
        )
    }
}

/**
 * Takes the add field's place while recording: a red dot and the time, then "‹ Slide to cancel"
 * that follows the finger, or once locked, the bin and the voice's waveform.
 */
@Composable
fun RecordingStrip(voice: VoiceInput, modifier: Modifier = Modifier) {
    val locked = voice.phase == VoicePhase.Locked
    val blink by rememberInfiniteTransition(label = "blink").animateFloat(
        1f, 0.2f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "blink",
    )
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.height(56.dp)) {
        if (locked) {
            IconButton(onClick = voice::cancel) {
                Icon(Icons.Filled.Delete, contentDescription = "Throw away", tint = MaterialTheme.colorScheme.error)
            }
        } else {
            Spacer(Modifier.width(8.dp))
        }
        Box(
            Modifier
                .size(10.dp)
                .graphicsLayer { alpha = blink }
                .background(RecordingRed, CircleShape)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            clock(voice.elapsedMs),
            style = MaterialTheme.typography.bodyLarge.merge(TextStyle(fontFeatureSettings = "tnum")),
        )
        Spacer(Modifier.width(12.dp))
        if (locked) {
            Waveform(voice.levels, MaterialTheme.colorScheme.primary, Modifier.weight(1f).height(32.dp))
            Spacer(Modifier.width(8.dp))
        } else {
            val cancelPx = with(LocalDensity.current) { CANCEL_DISTANCE.toPx() }
            val progress = (-voice.dragX / cancelPx).coerceIn(0f, 1f)
            // Room on the right for the big mic circle, which overhangs the button.
            Box(contentAlignment = Alignment.CenterEnd, modifier = Modifier.weight(1f).padding(end = 28.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.graphicsLayer { translationX = voice.dragX; alpha = 1f - progress },
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("Slide to cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Bars for the loudness, newest on the right, scrolling left as you talk. */
@Composable
private fun Waveform(levels: List<Float>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val bar = 3.dp.toPx()
        val step = bar + 2.dp.toPx()
        val fits = (size.width / step).toInt()
        val shown = levels.takeLast(fits)
        shown.forEachIndexed { i, l ->
            val h = maxOf(bar, l * size.height)
            val x = size.width - (shown.size - i) * step
            drawRoundRect(color, Offset(x, (size.height - h) / 2), Size(bar, h), CornerRadius(bar / 2))
        }
    }
}

private val RecordingRed = Color(0xFFE53935)

/**
 * "These items?" after speaking. Adds them by itself after 3 s; touching the dialog stops that so
 * you can check them: tap one to fix it, ✕ to drop it, then Add.
 */
@Composable
fun VoiceConfirmDialog(heard: List<String>, onAdd: (List<String>) -> Unit, onCancel: () -> Unit) {
    val items = remember { mutableStateListOf(*heard.toTypedArray()) }
    var held by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableIntStateOf(-1) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(held) {
        if (held) return@LaunchedEffect
        progress.animateTo(0f, tween(AUTO_ADD_MS, easing = LinearEasing))
        onAdd(items.toList())
    }
    // Any touch on the title or the list stops the countdown.
    val holdOnTouch = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) { awaitPointerEvent(PointerEventPass.Initial); held = true }
        }
    }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("These items?", Modifier.fillMaxWidth().then(holdOnTouch)) },
        text = {
            Column(holdOnTouch) {
                items.forEachIndexed { index, text ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { held = true; editingIndex = index }
                                .padding(vertical = 10.dp),
                        )
                        IconButton(onClick = { held = true; items.removeAt(index) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove")
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (!held) {
                    LinearProgressIndicator(progress = { progress.value }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Adding in a moment. Touch to check first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        "Tap an item to fix it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = items.isNotEmpty(), onClick = { onAdd(items.toList()) }) {
                Text(if (items.size > 1) "Add ${items.size}" else "Add")
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )

    if (editingIndex in items.indices) {
        TextDialog(
            title = "Fix item",
            initial = items[editingIndex],
            confirmLabel = "Save",
            onConfirm = { items[editingIndex] = it.trim(); editingIndex = -1 },
            onDismiss = { editingIndex = -1 },
        )
    }
}

const val AUTO_ADD_MS = 3_000
