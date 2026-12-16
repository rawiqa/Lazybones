package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: ReleaseInfo) : UpdateState
    data class Downloading(val info: ReleaseInfo, val done: Long, val total: Long) : UpdateState
    data class Ready(val info: ReleaseInfo, val file: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

/**
 * Самообновление из GitHub Releases: проверка раз в сутки, скачивание с докачкой,
 * проверка файла, установка через системный установщик Android (подтверждает сам человек).
 */
class UpdateManager(
    private val context: Context,
    httpClient: OkHttpClient,
    private val currentVersion: String,
    private val currentVersionCode: Long
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val api = httpClient
    private val downloader = httpClient.newBuilder()
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val prefs = context.getSharedPreferences("lazybones_update", Context.MODE_PRIVATE)
    private val updatesDir get() = File(context.cacheDir, "updates").apply { mkdirs() }

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var downloadJob: Job? = null

    /** [auto]: фоновая проверка — не чаще раза в 20 часов и без показа ошибок. */
    fun check(auto: Boolean) {
        val busy = _state.value
        if (busy is UpdateState.Checking || busy is UpdateState.Downloading || busy is UpdateState.Ready) return
        if (auto) {
            val last = prefs.getLong(KEY_LAST_CHECK, 0L)
            if (System.currentTimeMillis() - last < 20L * 3600_000L) return
        }
        scope.launch {
            _state.value = UpdateState.Checking
            val result = runCatching { fetchLatest() }
            prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
            result.onSuccess { info ->
                if (info != null && UpdateLogic.isNewer(info.version, currentVersion)) {
                    _state.value = UpdateState.Available(info)
                } else {
                    cleanup()
                    _state.value = UpdateState.UpToDate
                }
            }.onFailure {
                _state.value = if (auto) UpdateState.Idle
                else UpdateState.Error("Не удалось проверить обновления. Проверьте интернет и попробуйте позже.")
            }
        }
    }

    private fun fetchLatest(): ReleaseInfo? {
        val req = Request.Builder()
            .url(UpdateLogic.REPO_API_LATEST)
            .header("Accept", "application/vnd.github+json")
            .build()
        api.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            return UpdateLogic.parseRelease(r.body?.string().orEmpty())
        }
    }

    fun download(info: ReleaseInfo) {
        if (downloadJob?.isActive == true) return
        downloadJob = scope.launch {
            _state.value = UpdateState.Downloading(info, 0, info.sizeBytes)
            val result = runCatching { downloadWithResume(info) }
            result.onSuccess { file -> _state.value = UpdateState.Ready(info, file) }
                .onFailure {
                    _state.value = UpdateState.Error(
                        (it.message ?: "Не удалось скачать обновление") +
                            ". Нажмите «Скачать» ещё раз — загрузка продолжится с того же места."
                    )
                }
        }
    }

    private suspend fun downloadWithResume(info: ReleaseInfo): File = withContext(Dispatchers.IO) {
        val part = File(updatesDir, "Lazybones-${info.version}.apk.part")
        val final = File(updatesDir, "Lazybones-${info.version}.apk")
        if (final.exists()) final.delete()
        var offset = if (part.exists()) part.length() else 0L
        if (info.sizeBytes > 0 && offset > info.sizeBytes) { part.delete(); offset = 0L }

        val builder = Request.Builder().url(info.apkUrl)
        if (offset > 0) builder.header("Range", "bytes=$offset-")
        downloader.newCall(builder.build()).execute().use { r ->
            if (r.code == 416) { part.delete(); error("Файл на сервере изменился, начните заново") }
            if (!r.isSuccessful) error("Сервер ответил ${r.code}")
            val resumed = r.code == 206
            if (!resumed) offset = 0L
            val body = r.body ?: error("Пустой ответ сервера")
            val total = if (info.sizeBytes > 0) info.sizeBytes else offset + body.contentLength()
            RandomAccessFile(part, "rw").use { raf ->
                if (!resumed) raf.setLength(0)
                raf.seek(offset)
                val buf = ByteArray(64 * 1024)
                var done = offset
                var lastEmit = 0L
                body.byteStream().use { input ->
                    while (isActive) {
                        val n = input.read(buf)
                        if (n < 0) break
                        raf.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastEmit > 200) {
                            lastEmit = now
                            _state.value = UpdateState.Downloading(info, done, total)
                        }
                    }
                }
            }
        }
        verify(part, info)
        if (!part.renameTo(final)) error("Не удалось сохранить файл обновления")
        final
    }

    @Suppress("DEPRECATION")
    private fun verify(file: File, info: ReleaseInfo) {
        fun bad(msg: String): Nothing { file.delete(); error(msg) }
        if (info.sizeBytes > 0 && file.length() != info.sizeBytes) bad("Файл скачан не полностью")
        if (info.sha256 != null) {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { s ->
                val b = ByteArray(64 * 1024)
                while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) }
            }
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            if (hex != info.sha256) bad("Контрольная сумма не совпала — файл повреждён")
        }
        val pkg = context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
            ?: bad("Файл обновления повреждён")
        if (pkg.packageName != context.packageName) bad("Файл не от этого приложения")
        val code = if (android.os.Build.VERSION.SDK_INT >= 28) pkg.longVersionCode else pkg.versionCode.toLong()
        if (code <= currentVersionCode) bad("В файле не более новая версия")
    }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun unknownSourcesIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun installIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun cleanup() {
        runCatching { updatesDir.listFiles()?.forEach { it.delete() } }
    }

    private companion object {
        const val KEY_LAST_CHECK = "last_check_ms"
    }
}
