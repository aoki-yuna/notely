package dev.aokiyuna.notes

import android.app.Application
import android.content.Context
import dev.aokiyuna.notes.data.AppDatabase
import dev.aokiyuna.notes.data.NoteRepository

/** Manual dependency container; the graph is small enough not to need a DI framework. */
class AppContainer(context: Context) {
    val repository = NoteRepository(AppDatabase.get(context).noteDao())
}

class AokiNotesApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
