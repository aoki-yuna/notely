package io.github.aokiyuna.notely

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.aokiyuna.notely.ui.EditorScreen
import io.github.aokiyuna.notely.ui.NotesScreen
import io.github.aokiyuna.notely.ui.NotesViewModel
import io.github.aokiyuna.notely.ui.theme.NotelyTheme
import io.github.aokiyuna.notely.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = (application as NotelyApp).container.repository
        setContent {
            val prefs = remember { getSharedPreferences("settings", Context.MODE_PRIVATE) }
            var themeMode by remember {
                mutableStateOf(
                    runCatching {
                        ThemeMode.valueOf(prefs.getString("theme", ThemeMode.SYSTEM.name)!!)
                    }.getOrDefault(ThemeMode.SYSTEM),
                )
            }
            NotelyTheme(themeMode) {
                val viewModel: NotesViewModel = viewModel(
                    factory = NotesViewModel.factory(repository),
                )
                NotesApp(
                    viewModel = viewModel,
                    themeMode = themeMode,
                    onThemeModeChange = { mode ->
                        themeMode = mode
                        prefs.edit().putString("theme", mode.name).apply()
                    },
                )
            }
        }
    }
}

@Composable
private fun NotesApp(
    viewModel: NotesViewModel,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editingId by remember { mutableLongStateOf(-1L) } // -1 = list, 0 = new

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = viewModel.exportJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray())
                    }
                }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()?.readText().orEmpty()
                }
                if (json.isNotBlank()) viewModel.importJson(json)
            }
        }
    }

    if (editingId >= 0L) {
        EditorScreen(
            viewModel = viewModel,
            noteId = editingId,
            onBack = { editingId = -1L },
        )
    } else {
        NotesScreen(
            viewModel = viewModel,
            themeMode = themeMode,
            onThemeModeChange = onThemeModeChange,
            onOpenNote = { editingId = it },
            onNewNote = { editingId = 0L },
            onExport = { exportLauncher.launch("notely-backup.json") },
            onImport = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
        )
    }
}
