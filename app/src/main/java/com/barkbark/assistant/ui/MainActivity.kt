package com.barkbark.assistant.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.barkbark.assistant.App

class MainActivity : ComponentActivity() {
    private val app get() = application as App

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Tests (debug builds only): adb shell am start ... --es update_api http://127.0.0.1:PORT
        // points the update check at a stand-in for GitHub; an empty value points it back.
        intent?.getStringExtra(EXTRA_UPDATE_API)?.let { app.updates.setApiOverride(it) }
        // Light status/navigation bar icons always: the app is dark even when the phone is in light mode.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            AppTheme {
                var openListId by rememberSaveable { mutableStateOf<String?>(null) }
                val listId = openListId
                if (listId == null) {
                    ListsScreen(app = app, onOpen = { openListId = it })
                } else {
                    BackHandler { openListId = null }
                    ItemsScreen(repo = app.repository, listId = listId, onBack = { openListId = null })
                }
                UpdateDialogs(app.updates)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.updates.onAppVisible()
    }

    private companion object {
        const val EXTRA_UPDATE_API = "update_api"
    }
}
