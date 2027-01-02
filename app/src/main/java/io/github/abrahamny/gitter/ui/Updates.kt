package io.github.abrahamny.gitter.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import io.github.abrahamny.gitter.core.git.Versions
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

private data class Update(val version: String, val url: String)

/** The newest versioned release with an APK, if it is newer than [installed]. */
private fun findUpdate(installed: String): Update? {
    val connection = URL("https://api.github.com/repos/abraham-ny/Gitter/releases?per_page=100")
        .openConnection() as HttpURLConnection
    connection.connectTimeout = 10_000
    connection.readTimeout = 10_000
    val releases = try {
        JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
    } finally {
        connection.disconnect()
    }
    var best: Update? = null
    for (i in 0 until releases.length()) {
        val release = releases.getJSONObject(i)
        val version = release.getString("tag_name")
        if (release.optBoolean("draft") || !Versions.isNewer(version, best?.version ?: installed)) continue
        val assets = release.getJSONArray("assets")
        for (j in 0 until assets.length()) {
            val url = assets.getJSONObject(j).getString("browser_download_url")
            if (url.startsWith("https://github.com/") && url.endsWith(".apk")) best = Update(version, url)
        }
    }
    return best
}

/** Silent on startup unless there is an update; a [manual] check always reports back. */
@Composable
fun UpdatePrompt(manual: Boolean = false, onClose: () -> Unit) {
    val context = LocalContext.current
    var update by remember { mutableStateOf<Update?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            val installed = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
            update = withContext(Dispatchers.IO) { findUpdate(installed) }
            if (update == null) message = "You're up to date ($installed)."
        } catch (e: Exception) {
            message = "Couldn't check for updates."
        }
    }
    val found = update
    if (found != null) AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Update available: ${found.version}") },
        text = {
            Text(if (found.url.endsWith("-debug.apk"))
                "This is a debug build. Installing it may require uninstalling first, which deletes private repositories."
            else "Your browser downloads the APK. Open it to install.")
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(found.url))) }
                onClose()
            }) { Text("Download") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Later") } },
    )
    else if (manual) message?.let {
        AlertDialog(onDismissRequest = onClose, text = { Text(it) },
            confirmButton = { TextButton(onClick = onClose) { Text("OK") } })
    }
}
