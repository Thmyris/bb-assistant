package com.barkbark.assistant.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.barkbark.assistant.App
import com.barkbark.assistant.R
import com.barkbark.assistant.data.ItemEntity
import com.barkbark.assistant.data.ListKind
import com.barkbark.assistant.data.Suggestions
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemsScreen(app: App, listId: String, onBack: () -> Unit) {
    val repo = app.repository
    val syncStatus by app.sync.status.collectAsStateWithLifecycle()
    var showAccount by rememberSaveable { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }
    val list by repo.list(listId).collectAsStateWithLifecycle(initialValue = null)
    val all by repo.items(listId).collectAsStateWithLifecycle(initialValue = emptyList())
    val history by repo.history(listId).collectAsStateWithLifecycle(initialValue = emptyList())
    val open = all.filter { !it.done }
    val done = all.filter { it.done }.sortedByDescending { it.updatedAt }

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showDone by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ItemEntity?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var deletingList by remember { mutableStateOf(false) }

    // Another device deleted this list: go back.
    val current = list
    if (current != null && current.deleted) LaunchedEffect(Unit) { onBack() }
    val isTodo = current?.kind == ListKind.TODO

    fun say(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message, duration = SnackbarDuration.Short)
        }
    }

    val voiceOn by app.voice.enabled.collectAsStateWithLifecycle()
    var heard by remember { mutableStateOf<List<String>?>(null) }
    val kindNow by rememberUpdatedState(current?.kind ?: ListKind.SHOPPING)
    val voice = rememberVoiceInput(
        app.voice,
        listKind = { kindNow },
        onItems = { heard = it },
        onMessage = ::say,
    )

    fun delete(item: ItemEntity) {
        repo.deleteItem(item.id)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar("Deleted \"${item.text}\"", "Undo", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) repo.restoreItem(item.id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painterResource(R.drawable.paw_badge),
                            contentDescription = null,
                            modifier = Modifier.padding(end = 10.dp).size(28.dp),
                        )
                        Text(current?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    AccountButton(syncStatus, onClick = { showAccount = true })
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More")
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Clear done") },
                                enabled = done.isNotEmpty(),
                                onClick = { menu = false; repo.clearDone(listId) },
                            )
                            DropdownMenuItem(text = { Text("Rename list") }, onClick = { menu = false; renaming = true })
                            DropdownMenuItem(text = { Text("Delete list") }, onClick = { menu = false; deletingList = true })
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            AddBar(
                placeholder = if (isTodo) "Add a task" else "Add an item",
                suggest = { Suggestions.forInput(history, it) },
                onAdd = { repo.addItem(listId, it) },
                voice = voice.takeIf { voiceOn },
            )
        },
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
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (all.isEmpty()) {
                    item {
                        Text(
                            "Nothing here yet. Add something below.\nTap an item to tick it, hold it to edit.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }
                // The key includes the version: the row's swipe state is saved per key, so an item
                // brought back by Undo would otherwise return still swiped away and delete itself again.
                items(open, key = { rowKey(it) }) { item ->
                    ItemRow(
                        item = item,
                        onToggle = { repo.setDone(item.id, it) },
                        onEdit = { editing = item },
                        onDelete = { delete(item) },
                    )
                }
                if (done.isNotEmpty()) {
                    item(key = "done-header") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showDone = !showDone }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                "Done (${done.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                if (showDone) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                contentDescription = if (showDone) "Hide done" else "Show done",
                            )
                        }
                    }
                    if (showDone) {
                        items(done, key = { rowKey(it) }) { item ->
                            ItemRow(
                                item = item,
                                onToggle = { repo.setDone(item.id, it) },
                                onEdit = { editing = item },
                                onDelete = { delete(item) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAccount) {
        AccountSheet(syncStatus, app.updates, app.voice, onDismiss = { showAccount = false })
    }
    heard?.let { list ->
        VoiceConfirmDialog(
            heard = list,
            onAdd = { picked ->
                heard = null
                picked.filter { it.isNotBlank() }.forEach { repo.addItem(listId, it) }
                if (picked.size > 1) say("Added ${picked.size} items.")
            },
            onCancel = { heard = null },
        )
    }
    editing?.let { item ->
        TextDialog(
            title = "Edit",
            initial = item.text,
            confirmLabel = "Save",
            onConfirm = { repo.setText(item.id, it); editing = null },
            onDismiss = { editing = null },
        )
    }
    if (renaming && current != null) {
        TextDialog(
            title = "Rename list",
            initial = current.name,
            confirmLabel = "Save",
            onConfirm = { repo.renameList(listId, it); renaming = false },
            onDismiss = { renaming = false },
        )
    }
    if (deletingList && current != null) {
        ConfirmDialog(
            title = "Delete \"${current.name}\"?",
            text = "The list and everything on it will be gone.",
            confirmLabel = "Delete",
            onConfirm = { deletingList = false; repo.deleteList(listId); onBack() },
            onDismiss = { deletingList = false },
        )
    }
}

private fun rowKey(item: ItemEntity) = "${item.id}@${item.updatedAt}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemRow(item: ItemEntity, onToggle: (Boolean) -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    LaunchedEffect(state.currentValue) {
        if (state.currentValue != SwipeToDismissBoxValue.Settled) onDelete()
    }
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart)
                    Arrangement.End else Arrangement.Start,
            ) {
                Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) {
        Surface {
            // Tap anywhere on the row ticks it; hold it to edit.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(onLongClickLabel = "Edit", onLongClick = onEdit) { onToggle(!item.done) }
                    .padding(start = 4.dp, end = 16.dp),
            ) {
                Checkbox(checked = item.done, onCheckedChange = onToggle)
                Text(
                    item.text,
                    style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (item.done) TextDecoration.LineThrough else null,
                    color = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 14.dp),
                )
            }
        }
    }
}

/** The add field, pinned above the keyboard: type, Enter, keep typing. Tapping a suggestion adds it. */
@Composable
private fun AddBar(
    placeholder: String,
    suggest: (String) -> List<String>,
    onAdd: (String) -> Unit,
    voice: VoiceInput?,
) {
    var text by rememberSaveable { mutableStateOf("") }
    fun add(item: String) {
        if (item.isNotBlank()) {
            onAdd(item)
            text = ""
        }
    }
    val suggestions = suggest(text)
    // A plain background instead of a Surface: a Surface clips, and the held mic draws above the bar.
    Box(Modifier.background(MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp))) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.navigationBarsPadding().imePadding()) {
            if (suggestions.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    items(suggestions, key = { it }) { s ->
                        SuggestionChip(onClick = { add(s) }, label = { Text(s) })
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            ) {
                if (voice != null && voice.isRecording) RecordingStrip(voice, Modifier.weight(1f))
                else OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = {
                        Text(if (voice?.phase == VoicePhase.Sending) "Your home PC is listening…" else placeholder)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(onSend = { add(text) }),
                    modifier = Modifier.weight(1f),
                )
                if (voice != null && text.isBlank()) MicButton(voice)
                else IconButton(onClick = { add(text) }, enabled = text.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Add")
                }
            }
        }
        }
    }
}
