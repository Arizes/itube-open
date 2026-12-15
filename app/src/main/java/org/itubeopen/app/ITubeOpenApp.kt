package org.itubeopen.app

import android.app.Application
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import org.itubeopen.app.cache.ITubeCacheManager
import org.itubeopen.app.cache.LegacyITubeImporter
import org.itubeopen.app.data.db.ITubeDatabase
import org.itubeopen.app.data.media.ItunesChartsProvider
import org.itubeopen.app.data.media.NewPipeMediaProvider
import org.itubeopen.app.data.prefs.ITubeSettings
import org.itubeopen.app.playback.AudioEffectsController
import org.itubeopen.app.playback.PlaybackCoordinator
import java.util.concurrent.TimeUnit

class ITubeOpenApp : Application() {

    lateinit var okHttpClient: OkHttpClient
        private set
    lateinit var database: ITubeDatabase
        private set
    lateinit var settings: ITubeSettings
        private set
    lateinit var cacheManager: ITubeCacheManager
        private set
    lateinit var legacyImporter: LegacyITubeImporter
        private set
    lateinit var mediaProvider: NewPipeMediaProvider
        private set
    lateinit var chartsProvider: ItunesChartsProvider
        private set
    lateinit var audioEffectsController: AudioEffectsController
        private set
    lateinit var playbackCoordinator: PlaybackCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 16
        }
        okHttpClient = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        database = ITubeDatabase.getInstance(this)
        settings = ITubeSettings(this)
        cacheManager = ITubeCacheManager(this, okHttpClient, database.dao())
        legacyImporter = LegacyITubeImporter(this, database.dao(), okHttpClient)
        mediaProvider = NewPipeMediaProvider(okHttpClient)
        chartsProvider = ItunesChartsProvider(okHttpClient)
        audioEffectsController = AudioEffectsController()
        playbackCoordinator = PlaybackCoordinator(
            context = this,
            dao = database.dao(),
            settings = settings,
            cacheManager = cacheManager,
            mediaProvider = mediaProvider,
            audioEffectsController = audioEffectsController
        )
    }

    override fun onTerminate() {
        cacheManager.release()
        super.onTerminate()
    }
}
