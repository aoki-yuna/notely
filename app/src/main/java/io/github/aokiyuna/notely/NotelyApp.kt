package io.github.aokiyuna.notely

import android.app.Application
import android.content.Context
import io.github.aokiyuna.notely.data.AppDatabase
import io.github.aokiyuna.notely.data.NoteRepository

/** Manual dependency container; the graph is small enough not to need a DI framework. */
class AppContainer(context: Context) {
    val repository = NoteRepository(AppDatabase.get(context).noteDao())
}

class NotelyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
