package com.example.update

import org.json.JSONObject

/** Релиз, найденный на GitHub. */
data class ReleaseInfo(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val sha256: String?
)

/** Чистая логика самообновления: версии, разбор ответа GitHub, проверка адреса APK. */
object UpdateLogic {

    const val REPO_API_LATEST = "https://api.github.com/repos/rawiqa/Lazybones/releases/latest"
    const val APK_NAME = "Lazybones.apk"
    private const val TRUSTED_PREFIX = "https://github.com/rawiqa/Lazybones/releases/download/"

    /** «v1.3.2» → [1,3,2]; мусор после числа в компоненте отбрасывается («2-beta» → 2). */
    fun parseVersion(raw: String): List<Int>? {
        val parts = raw.trim().removePrefix("v").removePrefix("V").split('.')
        if (parts.isEmpty()) return null
        val nums = parts.map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: return null }
        return nums
    }

    fun isNewer(remote: String, local: String): Boolean {
        val r = parseVersion(remote) ?: return false
        val l = parseVersion(local) ?: return false
        val n = maxOf(r.size, l.size)
        for (i in 0 until n) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Скачиваем только с официального репозитория: чужую ссылку в ответе не принимаем. */
    fun isTrustedApkUrl(url: String): Boolean =
        url.startsWith(TRUSTED_PREFIX) && url.endsWith(".apk") && !url.contains("..")

    /**
     * Описание релиза для окна обновления: без служебной части (ссылка на скачивание, подпись)
     * и без markdown-разметки, чтобы читалось как обычный текст.
     */
    fun cleanNotes(raw: String): String {
        var t = raw.replace("\r\n", "\n")
        // Служебный шаблон релиза начинается с «## Скачать» — он человеку в окне не нужен.
        val cut = t.indexOf("## Скачать")
        if (cut >= 0) t = t.substring(0, cut)
        t = t.replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
            .replace("**", "").replace("`", "")
            .lines().joinToString("\n") { line ->
                val l = line.trimEnd()
                when {
                    l.startsWith("#") -> l.trimStart('#').trim()
                    l.startsWith("- ") -> "• " + l.removePrefix("- ")
                    else -> l
                }
            }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
        return t.ifBlank { "Описание изменений — на странице релиза на GitHub." }
    }

    fun parseRelease(json: String): ReleaseInfo? = runCatching {
        val root = JSONObject(json)
        if (root.optBoolean("draft", false)) return null
        val tag = root.optString("tag_name").ifBlank { return null }
        val assets = root.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name") != APK_NAME) continue
            val url = a.optString("browser_download_url")
            if (!isTrustedApkUrl(url)) continue
            val digest = a.optString("digest").takeIf { it.startsWith("sha256:") }
                ?.removePrefix("sha256:")?.lowercase()
            return ReleaseInfo(
                version = tag.removePrefix("v").removePrefix("V"),
                notes = cleanNotes(root.optString("body")),
                apkUrl = url,
                sizeBytes = a.optLong("size", 0L),
                sha256 = digest
            )
        }
        null
    }.getOrNull()
}
