package com.mucephei.app.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.room.Room
import com.mucephei.app.data.db.AppDatabase
import com.mucephei.app.data.repository.NoteRepository
import com.mucephei.app.sync.P2pSyncEngine
import com.mucephei.app.sync.backup.BackupEngine
import com.mucephei.app.sync.internet.InternetLink
import com.mucephei.app.sync.internet.InternetLinkHolder
import java.io.File

/**
 * Real (but empty) services for @Preview functions, so screens that need a repository or a sync engine have
 * something to hold. Everything sits on an in-memory Room database and the cache folder: nothing touches the
 * person's notes, and nothing is written outside the cache. Only meant to be called from previews.
 *
 * The database is only opened when a query runs; a preview that merely shows a screen never opens it. In the
 * Android Studio preview pane (which has no real SQLite) a screen that queries on start may still not draw: run
 * its preview on a device or emulator with "Deploy Preview" instead.
 */
internal object PreviewFakes {

    @Composable
    fun database(): AppDatabase {
        val appContext = LocalContext.current.applicationContext
        return remember {
            Room.inMemoryDatabaseBuilder(appContext, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        }
    }

    @Composable
    fun repository(): NoteRepository {
        val appContext = LocalContext.current.applicationContext
        val db = database()
        return remember(db) { NoteRepository(appContext, db.noteDao()) }
    }

    @Composable
    fun p2pEngine(): P2pSyncEngine {
        val appContext = LocalContext.current.applicationContext
        val db = database()
        return remember(db) {
            P2pSyncEngine(db.noteDao(), File(appContext.cacheDir, "preview_media"), context = appContext)
        }
    }

    @Composable
    fun backupEngine(): BackupEngine {
        val appContext = LocalContext.current.applicationContext
        val db = database()
        return remember(db) { BackupEngine(appContext, db, File(appContext.cacheDir, "preview_media")) }
    }

    @Composable
    fun internetLink(engine: P2pSyncEngine): InternetLink {
        val appContext = LocalContext.current.applicationContext
        return remember(engine) { InternetLinkHolder.get(appContext, engine) }
    }
}
