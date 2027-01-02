package io.github.abrahamny.gitter.ui

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** App-wide options. Compose state, so changes show immediately. */
object Prefs {
    private var store: SharedPreferences? = null
    var theme by mutableIntStateOf(0); private set
    var splitDiff by mutableStateOf(false); private set
    var publicDefault by mutableStateOf(false); private set
    var deletePatches by mutableStateOf(false); private set
    var signCommits by mutableStateOf(false); private set
    var confirmExit by mutableStateOf(true); private set
    var checkUpdates by mutableStateOf(true); private set
    var recents by mutableStateOf(emptyList<String>()); private set

    fun init(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        store = prefs
        theme = prefs.getInt("theme", 0)
        splitDiff = prefs.getBoolean("split", false)
        publicDefault = prefs.getBoolean("public", false)
        deletePatches = prefs.getBoolean("deletePatches", false)
        signCommits = prefs.getBoolean("sign", false)
        confirmExit = prefs.getBoolean("confirmExit", true)
        checkUpdates = prefs.getBoolean("updates", true)
        recents = prefs.getString("recents", "").orEmpty().split('\n').filter { it.isNotEmpty() }
    }

    fun chooseTheme(value: Int) { theme = value; store?.edit()?.putInt("theme", value)?.apply() }
    fun chooseSplitDiff(value: Boolean) { splitDiff = value; put("split", value) }
    fun choosePublicDefault(value: Boolean) { publicDefault = value; put("public", value) }
    fun chooseDeletePatches(value: Boolean) { deletePatches = value; put("deletePatches", value) }
    fun chooseSignCommits(value: Boolean) { signCommits = value; put("sign", value) }
    fun chooseConfirmExit(value: Boolean) { confirmExit = value; put("confirmExit", value) }
    fun chooseCheckUpdates(value: Boolean) { checkUpdates = value; put("updates", value) }
    fun opened(repo: String) = saveRecents(listOf(repo) + (recents - repo))
    fun forgetRecent(repo: String) = saveRecents(recents - repo)
    private fun saveRecents(list: List<String>) {
        recents = list.take(20)
        store?.edit()?.putString("recents", recents.joinToString("\n"))?.apply()
    }
    private fun put(key: String, value: Boolean) { store?.edit()?.putBoolean(key, value)?.apply() }
}

@Composable
private fun Option(label: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) = ListItem(
    headlineContent = { Text(label) },
    supportingContent = { Text(detail) },
    trailingContent = { Checkbox(checked, onChange) },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettings() {
    val context = LocalContext.current
    val ssh = remember { SshStore(context) }
    var hosts by remember { mutableStateOf(ssh.hosts()) }
    Text("Appearance", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("System", "Light", "Dark").forEachIndexed { i, label ->
            FilterChip(Prefs.theme == i, { Prefs.chooseTheme(i) }, label = { Text(label) })
        }
    }
    Text("Behaviour", style = MaterialTheme.typography.titleMedium)
    Option("Delete patch files after applying", "Only after the patch applied successfully.",
        Prefs.deletePatches, Prefs::chooseDeletePatches)
    Option("Sign commits", "Uses the SSH key above. Add it to your host as a signing key too.",
        Prefs.signCommits, Prefs::chooseSignCommits)
    Option("Confirm before exit", "Ask when Back would close Gitter.", Prefs.confirmExit, Prefs::chooseConfirmExit)
    Option("Check for updates", "Asks GitHub for a newer release when Gitter starts.",
        Prefs.checkUpdates, Prefs::chooseCheckUpdates)
    var checking by remember { mutableStateOf(false) }
    TextButton(onClick = { checking = true }) { Text("Check for updates now") }
    if (checking) UpdatePrompt(manual = true) { checking = false }
    Option("Split diffs by default", "Show old and new side by side.", Prefs.splitDiff, Prefs::chooseSplitDiff)
    Option("Save to the public folder by default", "For new and cloned repositories.",
        Prefs.publicDefault, Prefs::choosePublicDefault)
    if (hosts.isNotEmpty()) Text("Trusted SSH servers", style = MaterialTheme.typography.titleMedium)
    hosts.forEach { host ->
        ListItem(headlineContent = { Text(host) }, trailingContent = {
            TextButton(onClick = { ssh.forget(host); hosts = ssh.hosts() }) { Text("Forget") }
        })
    }
    Text("About", style = MaterialTheme.typography.titleMedium)
    val build = remember {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        "Gitter ${info.versionName}, build $code"
    }
    Text(build, Modifier.padding(bottom = 16.dp))
}
