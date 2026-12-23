package app.zuri.android.engine.sync.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import app.zuri.android.core.common.Clock
import app.zuri.android.data.local.db.ZuriDatabase
import app.zuri.android.data.remote.ClerkAuth
import app.zuri.android.data.remote.CloudAccountStore
import app.zuri.android.data.remote.CloudApi
import app.zuri.android.domain.cloud.CloudAccount
import app.zuri.android.domain.cloud.CloudMedia
import app.zuri.android.domain.cloud.CloudSync
import app.zuri.android.engine.sync.AvatarStore
import app.zuri.android.engine.sync.CloudAccountImpl
import app.zuri.android.engine.sync.CloudMediaStore
import app.zuri.android.engine.sync.CloudSyncImpl
import app.zuri.android.engine.sync.FeedApplier
import app.zuri.android.engine.sync.SyncPrefs
import app.zuri.android.engine.sync.SyncRunner
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import javax.inject.Provider
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SyncModule {
    @Provides @Singleton @Named("cloudSync")
    fun syncStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("zuri_cloud_sync") }

    @Provides @Singleton
    fun syncPrefs(@Named("cloudSync") store: DataStore<Preferences>) = SyncPrefs(store)

    @Provides @Singleton
    fun accountImpl(clerk: ClerkAuth, store: CloudAccountStore, api: Provider<CloudApi>, sync: Provider<CloudSyncImpl>, db: ZuriDatabase, clock: Clock) =
        CloudAccountImpl(clerk, store, api, sync, db, clock)

    @Provides fun tokenSource(impl: CloudAccountImpl): CloudApi.TokenSource = impl

    @Provides @Singleton
    fun feedApplier(db: ZuriDatabase, clock: Clock) = FeedApplier(db, clock)

    @Provides @Singleton
    fun runner(api: CloudApi, applier: FeedApplier, prefs: SyncPrefs, db: ZuriDatabase, clock: Clock) = SyncRunner(api, applier, prefs, db, clock)

    @Provides @Singleton
    fun media(@ApplicationContext context: Context, db: ZuriDatabase, api: CloudApi, prefs: SyncPrefs, store: CloudAccountStore, clock: Clock) =
        CloudMediaStore(context, db, api, prefs, store, clock)

    @Provides @Singleton
    fun syncImpl(
        @ApplicationContext context: Context, runner: SyncRunner, prefs: SyncPrefs, media: CloudMediaStore, db: ZuriDatabase,
        api: Provider<CloudApi>, store: CloudAccountStore,
    ) = CloudSyncImpl(context, runner, prefs, media, db, api, store)

    @Provides fun cloudAccount(impl: CloudAccountImpl): CloudAccount = impl
    @Provides fun cloudSync(impl: CloudSyncImpl): CloudSync = impl
    @Provides fun cloudMedia(impl: CloudMediaStore): CloudMedia = impl

    @Provides @Singleton
    fun whatsAppLink(api: CloudApi, store: CloudAccountStore, prefs: SyncPrefs, sync: CloudSync): app.zuri.android.domain.cloud.WhatsAppLink =
        app.zuri.android.engine.sync.WhatsAppLinkImpl(api, store, prefs, sync)

    @Provides @Singleton
    fun cloudAi(db: ZuriDatabase, api: CloudApi, store: CloudAccountStore, clock: Clock, prefs: SyncPrefs) = app.zuri.android.engine.sync.CloudAiImpl(db, api, store, clock, prefs)
    @Provides fun cloudReplies(impl: app.zuri.android.engine.sync.CloudAiImpl): app.zuri.android.domain.cloud.CloudReplies = impl
    @Provides @Singleton
    fun relations(api: CloudApi, store: CloudAccountStore): app.zuri.android.domain.cloud.Relations = app.zuri.android.engine.sync.RelationsImpl(api, store)
    @Provides @Singleton
    fun businessStudio(api: CloudApi, store: CloudAccountStore, db: ZuriDatabase): app.zuri.android.domain.business.BusinessStudio =
        app.zuri.android.engine.sync.BusinessStudioImpl(api, store, db.cloudCacheDao(), chatFor = { cid -> db.cloudSyncDao().conversationsOfContact(cid).firstOrNull { !it.isGroup }?.id })

    @Provides @Singleton
    fun documents(@ApplicationContext context: Context, api: CloudApi, store: CloudAccountStore, db: ZuriDatabase, @Named("apiBaseUrl") base: String): app.zuri.android.domain.documents.Documents =
        app.zuri.android.engine.sync.DocumentsImpl(api, store, java.io.File(context.cacheDir, "docs"), db.cloudCacheDao(), base)

    @Provides @Singleton
    fun businessAi(api: CloudApi, store: CloudAccountStore, advisor: app.zuri.android.domain.cloud.CloudAdvisor, db: ZuriDatabase): app.zuri.android.domain.business.BusinessAi =
        app.zuri.android.engine.sync.BusinessAiImpl(api, store, advisor, db.cloudCacheDao())

    @Provides @Singleton
    fun memoryHub(@ApplicationContext context: Context, api: CloudApi, store: CloudAccountStore, db: ZuriDatabase, prefs: SyncPrefs): app.zuri.android.domain.memory.MemoryHub =
        app.zuri.android.engine.sync.MemoryHubImpl(context, api, store, db, prefs)

    @Provides @Singleton
    fun whatsAppContacts(db: ZuriDatabase): app.zuri.android.domain.cloud.WhatsAppContacts = app.zuri.android.engine.sync.WhatsAppContactsImpl(db)

    @Provides @Singleton
    fun intelligence(api: CloudApi, store: CloudAccountStore, db: ZuriDatabase): app.zuri.android.domain.business.BusinessIntelligence =
        app.zuri.android.engine.sync.IntelligenceImpl(api, store, db.cloudCacheDao())

    @Provides @Singleton
    fun importer(api: CloudApi): app.zuri.android.domain.imports.Importer = app.zuri.android.engine.sync.ImporterImpl(api)

    @Provides @Singleton
    fun meetingHandoff(api: CloudApi, store: CloudAccountStore): app.zuri.android.domain.meetings.MeetingHandoff =
        app.zuri.android.engine.sync.MeetingHandoffImpl(api, store)

    @Provides @Singleton
    fun cloudAdvisor(api: CloudApi, prefs: SyncPrefs, store: CloudAccountStore): app.zuri.android.domain.cloud.CloudAdvisor =
        app.zuri.android.engine.sync.CloudAdvisorImpl(api, prefs, store)
    @Provides fun aiSettings(impl: app.zuri.android.engine.sync.CloudAiImpl): app.zuri.android.domain.cloud.AiSettings = impl

    @Provides @Singleton
    fun uploader(db: ZuriDatabase, api: CloudApi, prefs: SyncPrefs, store: CloudAccountStore) = app.zuri.android.engine.sync.CaptureUploader(db, api, prefs, store)

    @Provides @Singleton
    fun networking(db: ZuriDatabase, api: CloudApi, store: CloudAccountStore, clock: Clock): app.zuri.android.domain.cloud.Networking =
        app.zuri.android.engine.sync.NetworkingImpl(db, api, store, clock)

    @Provides @Singleton
    fun avatars(@ApplicationContext context: Context, db: ZuriDatabase, api: CloudApi, store: CloudAccountStore) = AvatarStore(context, db, api, store)
    @Provides fun cloudAvatars(impl: AvatarStore): app.zuri.android.domain.cloud.CloudAvatars = impl
}
