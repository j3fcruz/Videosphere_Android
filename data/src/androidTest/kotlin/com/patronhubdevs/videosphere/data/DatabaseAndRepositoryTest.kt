package com.patronhubdevs.videosphere.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.videosphere.core.model.HiddenKind
import com.patronhubdevs.videosphere.core.model.LibraryQuery
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.model.SortDirection
import com.patronhubdevs.videosphere.core.model.SortField
import com.patronhubdevs.videosphere.core.model.SortOrder
import com.patronhubdevs.videosphere.core.model.Video
import com.patronhubdevs.videosphere.core.playback.QueueItem
import com.patronhubdevs.videosphere.data.db.AppDatabase
import com.patronhubdevs.videosphere.data.db.toEntity
import com.patronhubdevs.videosphere.data.repo.LibraryRepositoryImpl
import com.patronhubdevs.videosphere.data.repo.RoomProgressStore
import com.patronhubdevs.videosphere.data.repo.UserDataRepositoryImpl
import com.patronhubdevs.videosphere.data.scan.MediaStoreScanner
import com.patronhubdevs.videosphere.data.scan.MetadataReader
import com.patronhubdevs.videosphere.data.scan.SafScanner
import com.patronhubdevs.videosphere.data.scan.StoragePermission
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseAndRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var user: UserDataRepositoryImpl
    private var clock = 1_000L

    private class FakePermission(var granted: Boolean) : StoragePermission {
        override fun hasVideoAccess() = granted
        override fun isPartialAccess() = false
        override fun requiredPermissions() = emptyArray<String>()
    }

    private fun video(n: Int, folder: String = "ms:1", size: Long = n * 10L, dur: Long = n * 1000L, date: Long = n.toLong()) = Video(
        "content://media/external/video/media/$n", "Video $n.mp4", folder, "Folder $folder", size, dur, date, 640, 360, "video/mp4", MediaOrigin.MEDIA_STORE,
    )

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        user = UserDataRepositoryImpl(db.userDao()) { clock++ }
    }

    @After fun tearDown() = db.close()

    private fun repo(perm: StoragePermission) = LibraryRepositoryImpl(
        db, ApplicationProvider.getApplicationContext<Context>().contentResolver, perm,
        MediaStoreScanner(ApplicationProvider.getApplicationContext<Context>().contentResolver),
        SafScanner(ApplicationProvider.getApplicationContext<Context>().contentResolver), MetadataReader { null },
    )

    @Test fun sortAndSearch() = runBlocking {
        db.videoDao().upsert(listOf(video(1), video(2), video(3)).map { it.toEntity() })
        val r = repo(FakePermission(true))
        assertEquals(listOf("Video 3.mp4", "Video 2.mp4", "Video 1.mp4"), r.observeVideos(LibraryQuery()).first().map { it.displayName })
        assertEquals(listOf("Video 1.mp4"), r.observeVideos(LibraryQuery(sort = SortOrder(SortField.SIZE, SortDirection.ASC))).first().take(1).map { it.displayName })
        assertEquals(listOf("Video 2.mp4"), r.observeVideos(LibraryQuery(search = "ideo 2")).first().map { it.displayName })
    }

    @Test fun hiddenFolderAndVideoAreExcludedUntilExplicitlyOpened() = runBlocking {
        db.videoDao().upsert(listOf(video(1, "ms:1"), video(2, "ms:2"), video(3, "ms:1")).map { it.toEntity() })
        val r = repo(FakePermission(true))
        user.hide("ms:2", HiddenKind.FOLDER, "Folder 2")
        user.hide(video(3).uri, HiddenKind.VIDEO, "Video 3")
        assertEquals(listOf("Video 1.mp4"), r.observeVideos(LibraryQuery()).first().map { it.displayName })
        assertEquals(1, r.observeRecentlyAdded(10).first().size)
        assertEquals(listOf("Video 2.mp4"), r.observeVideos(LibraryQuery(folderKey = "ms:2", includeHidden = true)).first().map { it.displayName })
        user.unhide("ms:2")
        assertEquals(2, r.observeVideos(LibraryQuery()).first().size)
    }

    @Test fun foldersAggregate() = runBlocking {
        db.videoDao().upsert(listOf(video(1, "ms:1"), video(2, "ms:1"), video(3, "ms:2")).map { it.toEntity() })
        val folders = repo(FakePermission(true)).observeFolders().first()
        assertEquals(mapOf("ms:1" to 2, "ms:2" to 1), folders.associate { it.key to it.videoCount })
    }

    @Test fun favoritesToggleAndJoin() = runBlocking {
        db.videoDao().upsert(listOf(video(1), video(2)).map { it.toEntity() })
        user.setFavorite(video(2).uri, true)
        assertEquals(setOf(video(2).uri), user.observeFavoriteUris().first())
        assertEquals(listOf("Video 2.mp4"), user.observeFavorites().first().map { it.displayName })
        user.setFavorite(video(2).uri, false)
        assertTrue(user.observeFavorites().first().isEmpty())
    }

    @Test fun playlistsOrderingDuplicatesAndDelete() = runBlocking {
        db.videoDao().upsert(listOf(video(1), video(2), video(3)).map { it.toEntity() })
        val id = user.createPlaylist("  Weekend ")
        assertEquals("Weekend", user.observePlaylists().first().single().name)
        user.addToPlaylist(id, video(3).uri); user.addToPlaylist(id, video(1).uri); user.addToPlaylist(id, video(3).uri) // duplicate ignored
        assertEquals(listOf("Video 3.mp4", "Video 1.mp4"), user.observePlaylistVideos(id).first().map { it.displayName })
        assertEquals(2, user.observePlaylists().first().single().itemCount)
        user.removeFromPlaylist(id, video(3).uri)
        assertEquals(listOf("Video 1.mp4"), user.observePlaylistVideos(id).first().map { it.displayName })
        user.deletePlaylist(id)
        assertTrue(user.observePlaylists().first().isEmpty())
        try { user.createPlaylist("  "); org.junit.Assert.fail() } catch (_: IllegalArgumentException) {}
    }

    @Test fun historyResumeContinueWatchingAndVaultNeverRecorded() = runBlocking {
        val store = RoomProgressStore(db.userDao()) { clock++ }
        val item = QueueItem("u1", "One", MediaOrigin.MEDIA_STORE)
        store.record(item, 30_000, 100_000, false)
        assertEquals(30_000L, store.savedPosition("u1"))
        assertEquals(listOf("u1"), user.observeContinueWatching().first().map { it.uri })
        store.record(item, 0, 100_000, true)
        assertNull("completed items have no resume position", store.savedPosition("u1"))
        assertTrue(user.observeContinueWatching().first().isEmpty())
        assertEquals(1, user.observeHistory().first().size)
        store.record(QueueItem("vault:abc", "secret", MediaOrigin.VAULT), 10, 100, false)
        assertEquals("vault playback must never be written to history", 1, user.observeHistory().first().size)
        user.clearHistory()
        assertTrue(user.observeHistory().first().isEmpty())
    }

    @Test fun replaceMediaStoreRemovesStaleRowsAndKeepsSafRows() = runBlocking {
        val saf = video(9).copy(uri = "content://tree/doc9", origin = MediaOrigin.SAF, folderKey = "saf:x")
        db.videoDao().upsert(listOf(video(1).toEntity(), saf.toEntity("root")))
        db.videoDao().replaceMediaStore(listOf(video(2).toEntity()))
        val all = repo(FakePermission(true)).observeVideos(LibraryQuery()).first().map { it.uri }.toSet()
        assertEquals(setOf(video(2).uri, saf.uri), all)
    }

    @Test fun permissionDeniedIsReportedAndStaleMediaStoreRowsAreDropped() = runBlocking {
        db.videoDao().upsert(listOf(video(1).toEntity()))
        val result = repo(FakePermission(false)).refresh()
        assertTrue(result.permissionDenied)
        assertEquals(0, result.videoCount)
    }

    @Test fun failedMetadataIsNotRetriedForever() = runBlocking {
        val saf = video(5).copy(origin = MediaOrigin.SAF, durationMs = 0)
        db.videoDao().upsert(listOf(saf.toEntity("root")))
        val r = repo(FakePermission(true))
        assertEquals("unreadable file leaves the queue", 0, r.enrichMetadata())
        assertEquals(0L, r.getVideo(saf.uri)!!.durationMs)
        assertFalse(r.getVideo(saf.uri)!!.durationMs < 0)
    }
}
