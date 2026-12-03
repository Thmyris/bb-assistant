package com.barkbark.assistant.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.barkbark.assistant.sync.CloudSync
import com.barkbark.assistant.sync.GoogleSignIn
import com.barkbark.assistant.update.UpdateManager
import kotlinx.coroutines.launch

private val SyncedGreen = Color(0xFF43A047)
private val OfflineGrey = Color(0xFF9E9E9E)
private val ProblemAmber = Color(0xFFF9A825)

private fun statusText(s: CloudSync.Status): String = when {
    !s.configured -> "Cloud sync isn't set up in this build. Lists are only on this phone."
    s.email == null -> "Not signed in. Lists are only on this phone."
    s.error != null -> s.error
    !s.online -> "Offline. Changes are saved and will sync later."
    s.pending > 0 -> "Syncing…"
    else -> "All synced."
}

/** The dot: green in sync, grey offline, amber when something needs you (e.g. sign in again). */
private fun statusColor(s: CloudSync.Status): Color? = when {
    !s.configured || s.email == null -> null
    s.error != null -> ProblemAmber
    !s.online -> OfflineGrey
    else -> SyncedGreen
}

/** Account icon for the top bar, with a dot for the sync state. */
@Composable
fun AccountButton(status: CloudSync.Status, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        val dot = statusColor(status)
        BadgedBox(badge = { if (dot != null) Badge(containerColor = dot) }) {
            Icon(Icons.Filled.AccountCircle, contentDescription = "Account and sync")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSheet(status: CloudSync.Status, updates: UpdateManager, onDismiss: () -> Unit) {
    val activity = LocalActivity.current
    val context = LocalContext.current
    val autoCheck by updates.autoCheck.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
        ) {
            Text("Cloud sync", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            if (status.email != null) {
                Text("Signed in as ${status.email}", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(4.dp))
            }
            Text(statusText(status), color = MaterialTheme.colorScheme.onSurfaceVariant)
            message?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(16.dp))
            when {
                !status.configured -> Unit
                status.email == null -> Button(
                    enabled = !busy && activity != null,
                    onClick = {
                        busy = true
                        message = null
                        scope.launch {
                            message = GoogleSignIn.signIn(activity!!)
                            busy = false
                        }
                    },
                ) { Text(if (busy) "Signing in…" else "Sign in with Google") }
                else -> OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            GoogleSignIn.signOut(context)
                            busy = false
                        }
                    },
                ) { Text("Sign out") }
            }
            if (status.email != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Signing out keeps your lists on this phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))
            Text("BarkBark Assistant v${updates.currentVersion}", style = MaterialTheme.typography.titleMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { updates.setAutoCheck(!autoCheck) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Check for updates automatically", Modifier.weight(1f))
                Switch(checked = autoCheck, onCheckedChange = updates::setAutoCheck)
            }
            OutlinedButton(onClick = updates::checkNow) { Text("Check for updates") }
        }
    }
}
