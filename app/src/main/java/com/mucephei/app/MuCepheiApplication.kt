package com.mucephei.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.mucephei.app.data.db.AppDatabase
import com.mucephei.app.data.repository.NoteRepository
import com.mucephei.app.sync.P2pSyncEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MuCepheiApplication : Application(), ImageLoaderFactory {

    val database by lazy { AppDatabase.getDatabase(this) }
    val repository by lazy { NoteRepository(this, database.noteDao()) }
    val p2pSyncEngine by lazy { P2pSyncEngine(database.noteDao(), repository.mediaDirectory, context = this) }
    val backupEngine by lazy { com.mucephei.app.sync.backup.BackupEngine(this, database, repository.mediaDirectory) }

    /**
     * Opened once the launch-time restore and repair steps below are done. The Link API's ContentProvider waits on it,
     * because a provider is created before this class's onCreate and must not touch the database before that work.
     */
    val linkReady = java.util.concurrent.CountDownLatch(1)

    /** Things that were repaired automatically at launch (shown in the crash-recovery dialog). */
    @Volatile
    var startupFixes: List<String> = emptyList()
        private set

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizePercent(0.05)
                    .build()
            }
            .crossfade(true)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        // Before anything opens the database or the browser: notice a bad last session, apply staged restores,
        // and do the safe automatic repairs.
        com.mucephei.app.sync.backup.CrashGuard.install(this)
        com.mucephei.app.sync.backup.PendingRestore.applyIfAny(this)
        startupFixes = com.mucephei.app.sync.backup.CrashGuard.autoRepair(this)
        // Adult-site block list: reads the saved list and refreshes it weekly, on its own background thread.
        com.mucephei.app.safety.AdultHostFilter.init(this)
        // Restore and repair are finished: linked apps may now talk to the Link API.
        linkReady.countDown()
        // Asynchronously warm up database and Coil image loader on Dispatchers.IO
        CoroutineScope(Dispatchers.IO).launch {
            try {
                database.openHelper.writableDatabase
                com.mucephei.app.sync.backup.DatabaseDoctor.importSalvageIfAny(this@MuCepheiApplication, database)?.let { startupFixes = startupFixes + it }
                coil.Coil.imageLoader(this@MuCepheiApplication)
                com.mucephei.app.ai.RemoteAi.apply(this@MuCepheiApplication)
                repository.onNoteSaved = { note -> com.mucephei.app.ai.InterestAutoTagger.onNoteSaved(this@MuCepheiApplication, note) }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
