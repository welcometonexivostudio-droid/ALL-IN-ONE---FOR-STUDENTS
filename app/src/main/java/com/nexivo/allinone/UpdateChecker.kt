package com.nexivo.allinone

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val build: Int, val title: String, val downloadUrl: String, val notes: String)

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data object UpToDate : UpdateState()
    data class Available(val info: UpdateInfo) : UpdateState()
    data class Failed(val reason: String) : UpdateState()
}

/** Looks for the newest APK published as a GitHub Release (test builds only). */
object UpdateChecker {

    /** Blocking network call: run it off the main thread. Throws when the check fails. */
    fun fetchLatest(repo: String): UpdateInfo {
        val connection = URL("https://api.github.com/repos/$repo/releases/latest")
            .openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "AllInOne-App")

            val code = connection.responseCode
            if (code == 404) throw IllegalStateException("No release published yet")
            if (code != 200) throw IllegalStateException("GitHub answered $code")

            val text = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(text)
            val tag = json.getString("tag_name")
            val build = tag.takeLastWhile { it.isDigit() }.toIntOrNull()
                ?: throw IllegalStateException("Unknown version tag")

            var downloadUrl = ""
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    if (asset.optString("name").endsWith(".apk")) {
                        downloadUrl = asset.optString("browser_download_url")
                        break
                    }
                }
            }
            if (downloadUrl.isEmpty()) throw IllegalStateException("No APK in the latest release")

            return UpdateInfo(build, json.optString("name", tag), downloadUrl, json.optString("body", ""))
        } finally {
            connection.disconnect()
        }
    }
}
