package io.github.abrahamny.gitter.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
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
    val context = LocalContext.current
    var leaving by remember { mutableStateOf(false) }
    // Declared before the content, so a screen's own Back handling comes first.
    BackHandler(enabled = Prefs.confirmExit) { leaving = true }
    if (leaving) ExitDialog({ leaving = false }) { (context as? Activity)?.finish() }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.systemBarsPadding().imePadding()) {
            Box(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                if (tab == 0) Explorer(onOpen)
                else Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 96.dp)) {
                    when (tab) {
                        1 -> Recents(onOpen)
                        2 -> Repositories(onOpen)
                        else -> Settings()
                    }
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
                    listOf("Files", "Recents", "Workspaces", "Settings").forEachIndexed { i, label ->
                        Surface(
                            shape = RoundedCornerShape(26.dp),
                            color = if (tab == i) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                        ) {
                            Column(Modifier.clickable { tab = i }.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                when (i) {
                                    0 -> FolderIcon(repo = false)
                                    1 -> ClockIcon()
                                    2 -> FolderIcon(repo = true)
                                    else -> CogIcon()
                                }
                                Text(label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CogIcon() {
    val body = MaterialTheme.colorScheme.secondary
    val hub = MaterialTheme.colorScheme.surface
    Canvas(Modifier.size(28.dp, 22.dp)) {
        val u = size.height / 22
        repeat(8) { i ->
            rotate(i * 45f) {
                drawRoundRect(body, Offset(center.x - 2.5f * u, 0f), Size(5 * u, 6 * u), CornerRadius(1.5f * u))
            }
        }
        drawCircle(body, 8 * u)
        drawCircle(hub, 3.5f * u)
    }
}

@Composable
private fun ClockIcon() {
    val color = MaterialTheme.colorScheme.tertiary
    val hands = MaterialTheme.colorScheme.surface
    Canvas(Modifier.size(28.dp, 22.dp)) {
        val u = size.height / 22
        drawCircle(color, 11 * u)
        drawLine(hands, center, Offset(center.x, center.y - 7 * u), 2 * u)
        drawLine(hands, center, Offset(center.x + 5 * u, center.y), 2 * u)
    }
}

@Composable
private fun ExitDialog(onStay: () -> Unit, onExit: () -> Unit) {
    var never by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text("Exit Gitter?") },
        text = {
            Row(Modifier.fillMaxWidth().clickable { never = !never }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(never, { never = it })
                Text("Don't show this again")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (never) Prefs.chooseConfirmExit(false)
                onExit()
            }) { Text("Exit") }
        },
        dismissButton = { TextButton(onClick = onStay) { Text("Cancel") } },
    )
}
