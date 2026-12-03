package com.cabina360.operator

import android.content.Context
import androidx.room.Room
import com.cabina360.operator.data.DefaultAuthRepository
import com.cabina360.operator.data.DefaultEventRepository
import com.cabina360.operator.data.DefaultSubscriptionRepository
import com.cabina360.operator.data.EventRepository
import com.cabina360.operator.data.StoreRepository
import com.cabina360.operator.data.LocalEventRepository
import com.cabina360.operator.data.preferences.OperatorPreferences
import com.cabina360.operator.data.local.CabinaDatabase
import com.cabina360.operator.data.remote.NetworkFactory
import com.cabina360.operator.data.security.SecureTokenStore
import com.cabina360.operator.data.security.OfflineAccess
import com.cabina360.operator.data.capture.CaptureRepository
import com.cabina360.operator.data.sync.SyncCoordinator
import com.cabina360.operator.data.sync.SyncRepository
import com.cabina360.operator.data.video.DefaultVideoProcessor
import com.cabina360.operator.data.video.DesignCatalog
import com.cabina360.operator.data.video.BrandingAssetStore
import com.cabina360.operator.data.video.AudioAssetStore
import com.cabina360.operator.data.templates.EventTemplateStore
import com.cabina360.operator.data.presets.RecordingPresetRepository
import com.cabina360.operator.data.motion.MotionDetectionService

class AppContainer(context: Context) {
    private val database = Room.databaseBuilder(
        context,
        CabinaDatabase::class.java,
        "cabina360.db",
    ).addMigrations(
        CabinaDatabase.MIGRATION_1_2,
        CabinaDatabase.MIGRATION_2_3,
        CabinaDatabase.MIGRATION_3_4,
        CabinaDatabase.MIGRATION_4_5,
        CabinaDatabase.MIGRATION_5_6,
        CabinaDatabase.MIGRATION_6_7,
    ).build()
    private val tokenStore = SecureTokenStore(context)
    private val api = NetworkFactory.create(tokenStore)
    val designCatalog = DesignCatalog(context, api)
    val storeRepository = StoreRepository(context, api)
    val offlineAccess = OfflineAccess(context, api, tokenStore, database.trialCaptureDao())
    val brandingAssetStore = BrandingAssetStore(context)
    val audioAssetStore = AudioAssetStore(context)
    val eventTemplateStore = EventTemplateStore(context)
    val recordingPresetRepository = RecordingPresetRepository(database.recordingPresetDao())

    val authRepository = DefaultAuthRepository(api, tokenStore, database.eventDao(), offlineAccess)
    val preferences = OperatorPreferences(context)
    val syncCoordinator = SyncCoordinator(context, preferences)
    val eventRepository: EventRepository = if (BuildConfig.LOCAL_ONLY) {
        LocalEventRepository(database.eventDao())
    } else {
        DefaultEventRepository(
            context,
            api,
            database,
            brandingAssetStore,
            offlineAccess,
            syncCoordinator,
        )
    }
    val subscriptionRepository = DefaultSubscriptionRepository(api, offlineAccess)
    val motionDetectionService = MotionDetectionService(context)
    val syncRepository = SyncRepository(
        api,
        database.videoDao(),
        database.uploadTaskDao(),
        database.reservedTokenDao(),
        DefaultVideoProcessor(context, brandingAssetStore, audioAssetStore),
        offlineAccess,
    )
    val uploadTasks = database.uploadTaskDao().observePending()
    val captureRepository = CaptureRepository(
        context,
        database.eventDao(),
        database.videoDao(),
        database.reservedTokenDao(),
        syncCoordinator,
        recordingPresetRepository,
        database,
        offlineAccess,
        designCatalog,
    )
}
