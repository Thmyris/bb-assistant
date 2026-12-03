package com.barkbark.assistant.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.barkbark.assistant.update.UpdateManager
import com.barkbark.assistant.update.UpdateManager.State

/** Whatever the update system has to say right now, as a dialog over the app. */
@Composable
fun UpdateDialogs(updates: UpdateManager) {
    val state by updates.state.collectAsStateWithLifecycle()
    val auto by updates.autoCheck.collectAsStateWithLifecycle()

    when (val s = state) {
        State.Idle -> Unit
        State.Checking -> AlertDialog(
            onDismissRequest = updates::dismiss,
            title = { Text("Checking for updates…") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = updates::dismiss) { Text("Cancel") } },
        )
        is State.Latest -> AlertDialog(
            onDismissRequest = updates::dismiss,
            title = { Text("You're up to date") },
            text = { Text("BarkBark Assistant v${s.version} is the latest version.") },
            confirmButton = { TextButton(onClick = updates::dismiss) { Text("OK") } },
        )
        is State.Failed -> AlertDialog(
            onDismissRequest = updates::dismiss,
            title = { Text("Couldn't check for updates") },
            text = { Text(s.message) },
            confirmButton = { TextButton(onClick = updates::dismiss) { Text("OK") } },
        )
        is State.Offer -> AlertDialog(
            onDismissRequest = updates::later,
            title = { Text("BarkBark Assistant ${s.release.tag}") },
            text = {
                Column {
                    Text("You have version ${updates.currentVersion}.")
                    if (s.notes.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Text("What's new", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
                            Text(notesText(s.notes), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth().clickable { updates.setAutoCheck(!auto) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = auto, onCheckedChange = updates::setAutoCheck)
                        Text("Check for updates automatically", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            // Stacked: three buttons don't fit side by side on a phone.
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = { updates.updateNow(s.release) }) { Text("Update now") }
                    TextButton(onClick = updates::later) { Text("Later") }
                    TextButton(onClick = { updates.skip(s.release.tag) }) { Text("Skip this version") }
                }
            },
        )
        is State.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Downloading ${s.tag}…") },
            text = {
                Column {
                    LinearProgressIndicator(progress = { s.fraction }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Android will ask to install it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { TextButton(onClick = updates::dismiss) { Text("Cancel") } },
        )
    }
}

/** Release notes as written in CHANGELOG.md: "## v1.2" headings, "- " bullets, **bold**. */
private fun notesText(notes: String): AnnotatedString = buildAnnotatedString {
    notes.trim().lines().forEachIndexed { i, raw ->
        if (i > 0) append('\n')
        val line = raw.trimEnd()
        when {
            line.startsWith("#") -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(line.trimStart('#', ' '))
            }
            else -> {
                val text = if (line.startsWith("- ") || line.startsWith("* ")) "• " + line.substring(2) else line
                text.split("**").forEachIndexed { j, part ->
                    if (j % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
                }
            }
        }
    }
}
