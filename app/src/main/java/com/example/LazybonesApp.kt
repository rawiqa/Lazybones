package com.example

import android.app.Application
import com.example.connection.TvConnectionManager
import com.example.discovery.DeviceDiscoveryManager
import com.example.discovery.NsdDiscoveryClient
import com.example.discovery.SsdpScanner
import com.example.discovery.WifiNetworkMonitor
import com.example.feedback.FeedbackManager
import com.example.protocols.AndroidTvKeyStore
import com.example.protocols.TvAdapterFactory
import com.example.security.AndroidKeystoreKeys
import com.example.security.CertificatePinStore
import com.example.security.SharedPrefsPinStorage
import com.example.sensors.IrBlasterController
import com.example.sensors.VoiceInputHelper
import com.example.storage.LazybonesDatabase
import com.example.storage.SettingsDataStore
import com.example.storage.TvRepository
import com.example.update.UpdateManager
import com.example.wake.MacResolver
import com.example.wake.TvMacStore
import com.example.wake.WakeOnLanSender
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class LazybonesApp : Application() {

    lateinit var httpClient: OkHttpClient
        private set
    lateinit var settingsDataStore: SettingsDataStore
        private set
    lateinit var tvRepository: TvRepository
        private set
    lateinit var wifiMonitor: WifiNetworkMonitor
        private set
    lateinit var discoveryManager: DeviceDiscoveryManager
        private set
    lateinit var connectionManager: TvConnectionManager
        private set
    lateinit var feedbackManager: FeedbackManager
        private set
    lateinit var voiceInputHelper: VoiceInputHelper
        private set
    lateinit var irBlasterController: IrBlasterController
        private set
    lateinit var updateManager: UpdateManager
        private set
    lateinit var macStore: TvMacStore
        private set

    override fun onCreate() {
        super.onCreate()
        httpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()

        settingsDataStore = SettingsDataStore(this)
        val database = LazybonesDatabase.getInstance(this)
        val secretCipher = AndroidKeystoreKeys.defaultCipher()
        val pinStore = CertificatePinStore(SharedPrefsPinStorage(this))
        tvRepository = TvRepository(database.savedTvDao(), secretCipher, pinStore)

        wifiMonitor = WifiNetworkMonitor(this).apply { start() }
        val ssdpScanner = SsdpScanner(this, httpClient)
        val nsdClient = NsdDiscoveryClient(this)
        discoveryManager = DeviceDiscoveryManager(nsdClient, ssdpScanner, wifiMonitor)

        irBlasterController = IrBlasterController(this)
        macStore = TvMacStore(this)

        val keyStore = AndroidTvKeyStore(this, secretCipher)
        val adapterFactory = TvAdapterFactory(this, httpClient, keyStore, pinStore)
        connectionManager = TvConnectionManager(
            adapterFactory = adapterFactory,
            tvRepository = tvRepository,
            settingsDataStore = settingsDataStore,
            wifiMonitor = wifiMonitor,
            irBlaster = irBlasterController,
            macStore = macStore,
            wakeOnLan = WakeOnLanSender(),
            macResolver = MacResolver(httpClient, macStore)
        )

        updateManager = UpdateManager(this, httpClient, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong())
        feedbackManager = FeedbackManager(this)
        voiceInputHelper = VoiceInputHelper(this)
    }

    override fun onTerminate() {
        wifiMonitor.stop()
        voiceInputHelper.stopListening()
        super.onTerminate()
    }
}
