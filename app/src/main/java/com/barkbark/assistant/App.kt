package com.barkbark.assistant

import android.app.Application
import com.barkbark.assistant.data.AppDatabase
import com.barkbark.assistant.data.Repository
import com.barkbark.assistant.sync.CloudSync
import com.barkbark.assistant.update.UpdateManager
import com.barkbark.assistant.voice.VoiceSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var db: AppDatabase
        private set
    lateinit var repository: Repository
        private set
    lateinit var sync: CloudSync
        private set
    lateinit var updates: UpdateManager
        private set
    lateinit var voice: VoiceSettings
        private set

    override fun onCreate() {
        super.onCreate()
        db = AppDatabase.open(this)
        repository = Repository(db, appScope)
        sync = CloudSync(this, db, appScope)
        updates = UpdateManager(this, appScope)
        voice = VoiceSettings(this)
        appScope.launch {
            repository.seedDefaultsIfEmpty()
            sync.start()
        }
    }
}
