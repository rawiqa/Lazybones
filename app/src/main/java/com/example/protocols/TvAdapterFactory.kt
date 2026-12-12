package com.example.protocols

import android.content.Context
import com.example.core.model.TvPlatform
import com.example.security.CertificatePinStore
import okhttp3.OkHttpClient

class TvAdapterFactory(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val androidTvKeyStore: AndroidTvKeyStore,
    private val pinStore: CertificatePinStore = CertificatePinStore()
) {
    fun create(platform: TvPlatform): TvProtocolAdapter {
        return when (platform) {
            TvPlatform.ANDROID_TV -> AndroidTvRemoteAdapter(androidTvKeyStore, pinStore)
            TvPlatform.LG_WEBOS -> LgWebOsAdapter(httpClient, pinStore)
            TvPlatform.SAMSUNG_TIZEN -> SamsungTizenAdapter(httpClient, pinStore)
            TvPlatform.UNKNOWN -> AndroidTvRemoteAdapter(androidTvKeyStore, pinStore)
        }
    }
}
