package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun MainScreen(onOpen: (String) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.systemBarsPadding().imePadding()) {
            Box(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                if (tab == 0) Explorer(onOpen)
                else Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 96.dp)) {
                    if (tab == 1) Repositories(onOpen) else Settings()
                }
            }
            // Translucent floating bar; content scrolls underneath it.
            Surface(
                Modifier.align(Alignment.BottomCenter).padding(12.dp),
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
                shadowElevation = 0.dp,
            ) {
                Row(Modifier.padding(6.dp)) {
                    listOf("Files", "Workspaces", "Settings").forEachIndexed { i, label ->
                        Surface(
                            shape = RoundedCornerShape(26.dp),
                            color = if (tab == i) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                        ) {
                            Column(Modifier.clickable { tab = i }.padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                if (i < 2) FolderIcon(repo = i == 1) else Text("⚙", style = MaterialTheme.typography.titleMedium)
                                Text(label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
