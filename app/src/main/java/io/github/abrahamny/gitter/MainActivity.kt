package io.github.abrahamny.gitter

import android.os.Bundle
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.abrahamny.gitter.ui.RepoScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.abrahamny.gitter.ui.GitterTheme
import io.github.abrahamny.gitter.ui.MainScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        io.github.abrahamny.gitter.ui.Prefs.init(this)
        enableEdgeToEdge()
        if (android.os.Build.VERSION.SDK_INT >= 33 && savedInstanceState == null)
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        setContent { GitterTheme { var repo by rememberSaveable { mutableStateOf<String?>(null) }
            val open = repo
            LaunchedEffect(open) { if (open != null) io.github.abrahamny.gitter.ui.Prefs.opened(open) }
            var startup by rememberSaveable { mutableStateOf(io.github.abrahamny.gitter.ui.Prefs.checkUpdates) }
            if (startup) io.github.abrahamny.gitter.ui.UpdatePrompt { startup = false }
            if (open == null) MainScreen(onOpen = { repo = it })
            else RepoScreen(open, onClose = { repo = null }, onOpen = { repo = it })
        } }
    }
}
