package io.github.abrahamny.gitter.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onOpen: (String) -> Unit, model: WorkspaceViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        it?.let(model::open)
    }
    Scaffold(topBar = { TopAppBar(title = { Text("Gitter") }) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (val s = state) {
                FolderState.None -> Text("Open a folder to see whether it holds a Git repository.")
                FolderState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                is FolderState.Plain -> Details(s.name, "No repository at this folder's root")
                is FolderState.Repository -> Details(s.name, s.head)
                is FolderState.Failed -> Text(s.message, color = MaterialTheme.colorScheme.error)
            }
            Button(onClick = { picker.launch(null) }) { Text("Open folder") }
            HorizontalDivider()
            Repositories(onOpen)
        }
    }
}

@Composable
private fun Details(name: String, detail: String) = Column {
    Text(name, style = MaterialTheme.typography.headlineSmall)
    Text(detail, color = MaterialTheme.colorScheme.secondary)
}
