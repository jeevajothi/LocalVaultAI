package com.localvault.ai

import android.app.Application
import com.localvault.ai.data.index.FileSearchDatabase
import com.localvault.ai.data.llm.LocalLlmManager
import com.localvault.ai.data.llm.OfflineAssistantRouter
import com.localvault.ai.data.preferences.PreferencesStore
import com.localvault.ai.data.storage.FileRepository

class LocalVaultApp : Application() {
    lateinit var fileRepository: FileRepository
        private set
    lateinit var searchDatabase: FileSearchDatabase
        private set
    lateinit var preferencesStore: PreferencesStore
        private set
    lateinit var llmManager: LocalLlmManager
        private set
    lateinit var offlineRouter: OfflineAssistantRouter
        private set

    override fun onCreate() {
        super.onCreate()
        fileRepository = FileRepository(this)
        searchDatabase = FileSearchDatabase(this, fileRepository)
        preferencesStore = PreferencesStore(this)
        llmManager = LocalLlmManager(this, fileRepository)
        offlineRouter = OfflineAssistantRouter(fileRepository, searchDatabase)
    }

    override fun onTerminate() {
        llmManager.close()
        searchDatabase.close()
        super.onTerminate()
    }
}
