package com.example.protocols

import android.content.Context
import com.example.core.model.TvPlatform
import okhttp3.OkHttpClient

class TvAdapterFactory(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val androidTvKeyStore: AndroidTvKeyStore
) {
    fun create(platform: TvPlatform): TvProtocolAdapter {
        return when (platform) {
            TvPlatform.ANDROID_TV -> AndroidTvRemoteAdapter(androidTvKeyStore)
            TvPlatform.LG_WEBOS -> LgWebOsAdapter(httpClient)
            TvPlatform.SAMSUNG_TIZEN -> SamsungTizenAdapter(httpClient)
            TvPlatform.UNKNOWN -> AndroidTvRemoteAdapter(androidTvKeyStore)
        }
    }
}
