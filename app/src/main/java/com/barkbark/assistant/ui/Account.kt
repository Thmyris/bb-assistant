package com.barkbark.assistant.ui

import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.barkbark.assistant.sync.CloudSync
import com.barkbark.assistant.sync.GoogleSignIn
import kotlinx.coroutines.launch

/** versionName from app/build.gradle.kts, the one place the version is written. */
private fun appVersion(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"

private val SyncedGreen = Color(0xFF43A047)
private val WaitingAmber = Color(0xFFF9A825)

private fun statusText(s: CloudSync.Status): String = when {
    !s.configured -> "Cloud sync isn't set up in this build. Lists are only on this phone."
    s.email == null -> "Not signed in. Lists are only on this phone."
    s.error != null -> s.error
    !s.online -> "Offline. Changes are saved and will sync later."
    s.pending > 0 -> "Syncing…"
    else -> "All synced."
}

private fun statusColor(s: CloudSync.Status): Color? = when {
    !s.configured || s.email == null -> null
    s.error != null -> Color.Red
    !s.online || s.pending > 0 -> WaitingAmber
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
fun AccountSheet(status: CloudSync.Status, onDismiss: () -> Unit) {
    val activity = LocalActivity.current
    val context = LocalContext.current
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
            Spacer(Modifier.height(24.dp))
            Text(
                "BarkBark Assistant v${appVersion(context)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
