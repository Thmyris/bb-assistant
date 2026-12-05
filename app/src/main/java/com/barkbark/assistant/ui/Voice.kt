package com.barkbark.assistant.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.barkbark.assistant.voice.Recorder
import com.barkbark.assistant.voice.VoiceClient
import com.barkbark.assistant.voice.VoiceSettings
import com.barkbark.assistant.voice.wav
import kotlinx.coroutines.Dispatchers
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

enum class VoicePhase { Idle, Listening, Sending }

/**
 * Hold the mic, talk, let go: the recording goes to the home PC, which sends back the items.
 * [onItems] gets them for the "These items?" check; [onMessage] gets what went wrong.
 */
class VoiceInput(
    private val settings: VoiceSettings,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val hasPermission: () -> Boolean,
    private val askPermission: () -> Unit,
    private val listKind: () -> String,
    private val onItems: (List<String>) -> Unit,
    private val onMessage: (String) -> Unit,
) {
    var phase by mutableStateOf(VoicePhase.Idle)
        private set
    private val recorder = Recorder()

    fun press() {
        if (phase != VoicePhase.Idle) return
        if (!hasPermission()) { askPermission(); return }
        if (settings.client() == null) { onMessage("Add the home PC's address on the account sheet first."); return }
        if (recorder.start(scope)) phase = VoicePhase.Listening
        else onMessage("Couldn't use the microphone.")
    }

    fun release() {
        if (phase != VoicePhase.Listening) return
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

    /** The screen went away mid-recording: let go of the microphone. */
    fun dispose() {
        if (recorder.isRecording) scope.launch { recorder.stop() }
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

/** Hold to talk. Accent while listening, a spinner while the PC works on it. */
@Composable
fun MicButton(voice: VoiceInput) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .pointerInput(voice) {
                detectTapGestures(onPress = {
                    voice.press()
                    tryAwaitRelease()
                    voice.release()
                })
            },
    ) {
        when (voice.phase) {
            VoicePhase.Sending -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            else -> Icon(
                MicIcon,
                contentDescription = "Hold to talk",
                tint = if (voice.phase == VoicePhase.Listening) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(if (voice.phase == VoicePhase.Listening) 30.dp else 24.dp),
            )
        }
    }
}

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
