package com.patronhubdevs.videosphere.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.patronhubdevs.videosphere.core.playback.ProgressStore
import com.patronhubdevs.videosphere.core.playback.SourceResolver
import com.patronhubdevs.videosphere.core.playback.SubtitleFinder
import com.patronhubdevs.videosphere.core.repository.LibraryRepository
import com.patronhubdevs.videosphere.core.repository.SettingsRepository
import com.patronhubdevs.videosphere.core.repository.UserDataRepository
import com.patronhubdevs.videosphere.core.repository.VaultRepository
import com.patronhubdevs.videosphere.data.db.AppDatabase
import com.patronhubdevs.videosphere.data.db.UserDao
import com.patronhubdevs.videosphere.data.repo.LibraryRepositoryImpl
import com.patronhubdevs.videosphere.data.repo.RoomProgressStore
import com.patronhubdevs.videosphere.data.repo.SettingsRepositoryImpl
import com.patronhubdevs.videosphere.data.repo.SourceResolverImpl
import com.patronhubdevs.videosphere.data.repo.SubtitleFinderImpl
import com.patronhubdevs.videosphere.data.repo.UserDataRepositoryImpl
import com.patronhubdevs.videosphere.data.scan.AndroidStoragePermission
import com.patronhubdevs.videosphere.data.scan.MediaStoreScanner
import com.patronhubdevs.videosphere.data.scan.MetadataReader
import com.patronhubdevs.videosphere.data.scan.PlatformMetadataReader
import com.patronhubdevs.videosphere.data.scan.SafScanner
import com.patronhubdevs.videosphere.data.scan.StoragePermission
import com.patronhubdevs.videosphere.data.thumb.ThumbnailLoader
import com.patronhubdevs.videosphere.data.vault.VaultKeyManager
import com.patronhubdevs.videosphere.data.vault.VaultRepositoryImpl
import com.patronhubdevs.videosphere.engine.LibVlcPlayerEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class ApplicationScope
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class MainScope

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton @ApplicationScope
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Long-lived main-thread scope for playback; engine calls must happen on the main thread. */
    @Provides @Singleton @MainScope
    fun mainScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Provides @Singleton
    fun database(@ApplicationContext c: Context): AppDatabase =
        // No destructive migration: user data (favourites, playlists, vault index) must never be silently dropped.
        Room.databaseBuilder(c, AppDatabase::class.java, AppDatabase.NAME).build()

    @Provides fun userDao(db: AppDatabase): UserDao = db.userDao()

    @Provides @Singleton
    fun dataStore(@ApplicationContext c: Context, @ApplicationScope s: CoroutineScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = s) { c.preferencesDataStoreFile("settings") }

    @Provides @Singleton
    fun settings(store: DataStore<Preferences>, @ApplicationScope s: CoroutineScope): SettingsRepository =
        SettingsRepositoryImpl(store, s)

    @Provides @Singleton
    fun storagePermission(@ApplicationContext c: Context): StoragePermission = AndroidStoragePermission(c)

    @Provides @Singleton
    fun safScanner(@ApplicationContext c: Context) = SafScanner(c.contentResolver)

    @Provides @Singleton
    fun metadata(@ApplicationContext c: Context): MetadataReader = PlatformMetadataReader(c)

    @Provides @Singleton
    fun library(
        @ApplicationContext c: Context, db: AppDatabase, perm: StoragePermission, saf: SafScanner, meta: MetadataReader,
    ): LibraryRepository =
        LibraryRepositoryImpl(db, c.contentResolver, perm, MediaStoreScanner(c.contentResolver), saf, meta)

    @Provides @Singleton
    fun userData(dao: UserDao): UserDataRepository = UserDataRepositoryImpl(dao)

    @Provides @Singleton
    fun progress(dao: UserDao): ProgressStore = RoomProgressStore(dao)

    @Provides @Singleton
    fun vaultKeys(@ApplicationContext c: Context) = VaultKeyManager(c)

    @Provides @Singleton
    fun vaultImpl(@ApplicationContext c: Context, dao: UserDao, keys: VaultKeyManager, auth: com.patronhubdevs.videosphere.core.auth.AuthManager) =
        VaultRepositoryImpl(c, dao, keys).also { repo ->
            repo.onDestroyed = { auth.resetAll() }
            // Count/offset-only proxy-fd diagnostics, debug builds only (see DEVICE_TEST_VAULT.md).
            if (com.patronhubdevs.videosphere.BuildConfig.DEBUG) repo.diagnosticsSink = { android.util.Log.d("VaultProxy", it) }
        }

    @Provides fun vault(impl: VaultRepositoryImpl): VaultRepository = impl

    @Provides @Singleton
    fun authManager(@ApplicationContext c: Context, keys: VaultKeyManager) =
        com.patronhubdevs.videosphere.core.auth.AuthManager(
            com.patronhubdevs.videosphere.data.auth.VaultQuickUnlockOps(keys),
            com.patronhubdevs.videosphere.data.auth.SharedPrefsAuthStore(c),
        )

    @Provides @Singleton
    fun subtitleImpl(@ApplicationContext c: Context, dao: UserDao, saf: SafScanner) = SubtitleFinderImpl(c, dao, saf)

    @Provides fun subtitles(impl: SubtitleFinderImpl): SubtitleFinder = impl

    @Provides @Singleton
    fun resolver(@ApplicationContext c: Context, vault: VaultRepositoryImpl): SourceResolver =
        SourceResolverImpl(c.contentResolver, vault)

    @Provides @Singleton
    fun thumbnails(@ApplicationContext c: Context) = ThumbnailLoader(c)

    @Provides @Singleton
    fun engine(@ApplicationContext c: Context) = LibVlcPlayerEngine(c)
}
