package com.barkbark.assistant.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.barkbark.assistant.App
import com.barkbark.assistant.R
import com.barkbark.assistant.data.ListKind
import com.barkbark.assistant.data.ListSummary
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListsScreen(app: App, onOpen: (String) -> Unit) {
    val repo = app.repository
    val lists by repo.listSummaries().collectAsStateWithLifecycle(initialValue = emptyList())
    var showNew by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<ListSummary?>(null) }
    var deleting by remember { mutableStateOf<ListSummary?>(null) }
    val syncStatus by app.sync.status.collectAsStateWithLifecycle()
    var showAccount by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var syncing by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    Image(
                        painterResource(R.drawable.paw_badge),
                        contentDescription = null,
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp).size(32.dp),
                    )
                },
                title = { Text("My lists") },
                actions = { AccountButton(syncStatus, onClick = { showAccount = true }) },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNew = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New list") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = syncing,
            onRefresh = {
                syncing = true
                scope.launch {
                    val message = app.sync.syncNow()
                    syncing = false
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(message, duration = SnackbarDuration.Short)
                }
            },
            modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp),
            ) {
                items(lists, key = { it.list.id }) { summary ->
                    ListRow(
                        summary = summary,
                        onClick = { onOpen(summary.list.id) },
                        onRename = { renaming = summary },
                        onDelete = { deleting = summary },
                    )
                }
            }
        }
    }

    if (showAccount) {
        AccountSheet(syncStatus, app.updates, app.voice, onDismiss = { showAccount = false })
    }
    if (showNew) {
        NewListDialog(
            onCreate = { name, kind ->
                showNew = false
                onOpen(repo.addList(name, kind))
            },
            onDismiss = { showNew = false },
        )
    }
    renaming?.let { s ->
        TextDialog(
            title = "Rename list",
            initial = s.list.name,
            confirmLabel = "Save",
            onConfirm = { repo.renameList(s.list.id, it); renaming = null },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { s ->
        ConfirmDialog(
            title = "Delete \"${s.list.name}\"?",
            text = "The list and everything on it will be gone.",
            confirmLabel = "Delete",
            onConfirm = { repo.deleteList(s.list.id); deleting = null },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun ListRow(summary: ListSummary, onClick: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val list = summary.list
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            Icon(
                if (list.kind == ListKind.TODO) Icons.Filled.CheckCircle else Icons.Filled.ShoppingCart,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        supportingContent = {
            Text(if (summary.openCount == 0) "Nothing left" else "${summary.openCount} left")
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                }
            }
        },
    ) {
        Text(list.name)
    }
}
