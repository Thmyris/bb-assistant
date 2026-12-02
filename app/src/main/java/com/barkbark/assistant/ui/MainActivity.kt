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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light status/navigation bar icons always: the app is dark even when the phone is in light mode.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val app = application as App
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
            }
        }
    }
}
