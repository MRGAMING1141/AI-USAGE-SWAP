package com.example.data.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.domain.model.ReleaseInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream

/**
 * Checks official HTTPS GitHub Releases for the latest Claude Switch APK and downloads or exports
 * the app APK to a user-chosen destination stream (via Android SAF CreateDocument) without
 * requiring sensitive storage or package-install permissions.
 */
class ApkUpdateManager(
    private val httpClient: OkHttpClient,
) {
    suspend fun exportInstalledApkToStream(
        context: Context,
        outputStream: OutputStream,
        onProgress: (bytesCopied: Long, totalBytes: Long) -> Unit,
    ): Result<Long> = withContext(Dispatchers.IO) {
        val sourcePath = context.applicationInfo?.sourceDir
            ?: return@withContext Result.failure(IllegalStateException("Installed APK path is unavailable on this device."))
        val apkFile = File(sourcePath)
        if (!apkFile.exists() || !apkFile.canRead()) {
            return@withContext Result.failure(IllegalStateException("Unable to read installed APK package."))
        }
        val totalBytes = apkFile.length()
        val buffer = ByteArray(16 * 1024)
        var copied = 0L
        try {
            FileInputStream(apkFile).use { input ->
                outputStream.use { out ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        copied += read
                        onProgress(copied, totalBytes)
                    }
                    out.flush()
                }
            }
            Result.success(copied)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Could not save APK to device: ${e.localizedMessage ?: "I/O error"}")
            )
        }
    }

    /**
     * Copies the installed APK into an app-private cache directory exposed via FileProvider so
     * users can share the APK via Android's native share sheet (Quick Share, Bluetooth, messaging,
     * email, Drive, etc.) without any storage permissions.
     */
    suspend fun prepareShareableApkUri(
        context: Context,
        versionName: String,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        val sourcePath = context.applicationInfo?.sourceDir
            ?: return@withContext Result.failure(IllegalStateException("Installed APK path is unavailable on this device."))
        val sourceFile = File(sourcePath)
        if (!sourceFile.exists() || !sourceFile.canRead()) {
            return@withContext Result.failure(IllegalStateException("Unable to read installed APK package."))
        }
        try {
            val shareDir = File(context.cacheDir, "shared_apks")
            if (!shareDir.exists()) {
                shareDir.mkdirs()
            }
            val fileName = localReleaseApkFileName(versionName)
            val targetFile = File(shareDir, fileName)
            // Clean up any older cached APK files to keep app cache lean.
            shareDir.listFiles()?.forEach { child ->
                if (child.isFile && child.name != fileName) {
                    child.delete()
                }
            }
            val buffer = ByteArray(16 * 1024)
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(targetFile).use { out ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                targetFile,
            )
            Result.success(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Could not prepare APK for sharing: ${e.localizedMessage ?: "I/O error"}")
            )
        }
    }

    suspend fun fetchLatestRelease(repoSlug: String): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        if (repoSlug.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter a GitHub repository (owner/repo) to check for online updates, or tap 'Save Release APK to Device' to save this APK now.")
            )
        }
        val cleanSlug = sanitizeRepoSlug(repoSlug)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Invalid GitHub repository format. Use owner/repo or a full github.com/owner/repo URL.")
            )

        val latestReq = buildGitHubGetRequest("https://api.github.com/repos/$cleanSlug/releases/latest")

        try {
            httpClient.newCall(latestReq).execute().use { response ->
                val body = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> {
                        val info = parseGitHubReleaseJson(body, cleanSlug)
                        return@withContext if (info != null) Result.success(info)
                        else Result.failure(IllegalStateException("Release metadata could not be parsed."))
                    }
                    response.code == 403 -> {
                        return@withContext Result.failure(
                            IllegalStateException("GitHub API rate limit reached. Try again later or open the Releases page directly.")
                        )
                    }
                    response.code != 404 -> {
                        return@withContext Result.failure(
                            IllegalStateException("Release check failed with HTTP ${response.code}.")
                        )
                    }
                }
            }

            // /releases/latest returns 404 when a repo only has pre-releases, has 0 releases, or is private.
            // Fall back to /releases?per_page=10 to find pre-releases and distinguish empty vs private/missing repos.
            val listReq = buildGitHubGetRequest("https://api.github.com/repos/$cleanSlug/releases?per_page=10")
            httpClient.newCall(listReq).execute().use { listResp ->
                val listBody = listResp.body?.string().orEmpty()
                when {
                    listResp.isSuccessful -> {
                        val parsed = parseGitHubReleasesArrayJson(listBody, cleanSlug)
                        if (parsed != null) {
                            Result.success(parsed)
                        } else {
                            Result.failure(
                                IllegalStateException(
                                    "Repository github.com/$cleanSlug is public, but no GitHub Release is published yet. Open GitHub → Releases → 'Create a new release', attach your .apk file, and publish it."
                                )
                            )
                        }
                    }
                    listResp.code == 404 -> Result.failure(
                        IllegalStateException(
                            "Repository github.com/$cleanSlug was not found (HTTP 404). Make sure the repository is set to Public on GitHub and double-check the owner/repo spelling."
                        )
                    )
                    listResp.code == 403 -> Result.failure(
                        IllegalStateException("GitHub API rate limit reached. Try again later or open the Releases page directly.")
                    )
                    else -> Result.failure(
                        IllegalStateException("Release check failed with HTTP ${listResp.code}.")
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Unable to reach GitHub Releases: ${e.localizedMessage ?: "network error"}")
            )
        }
    }

    private fun buildGitHubGetRequest(url: String): Request = Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "ClaudeSwitch-Android")
        .get()
        .build()

    suspend fun downloadApkToStream(
        downloadUrl: String,
        outputStream: OutputStream,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
    ): Result<Long> = withContext(Dispatchers.IO) {
        if (!downloadUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(SecurityException("Only HTTPS APK download URLs are permitted."))
        }

        val request = Request.Builder()
            .url(downloadUrl)
            .header("Accept", "application/octet-stream")
            .header("User-Agent", "ClaudeSwitch-Android")
            .get()
            .build()

        val call = httpClient.newCall(request)
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("APK download failed with HTTP ${response.code}.")
                    )
                }
                val body = response.body
                    ?: return@withContext Result.failure(IllegalStateException("Empty APK response body."))
                val totalBytes = body.contentLength()
                val buffer = ByteArray(16 * 1024)
                var downloaded = 0L

                body.byteStream().use { input ->
                    outputStream.use { out ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, totalBytes)
                        }
                        out.flush()
                    }
                }
                Result.success(downloaded)
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Download interrupted: ${e.localizedMessage ?: "I/O error"}")
            )
        }
    }

    companion object {
        fun localReleaseApkFileName(versionName: String): String {
            val clean = versionName.trim().ifBlank { "1.0" }.replace(Regex("[^A-Za-z0-9._-]"), "_")
            return "ClaudeSwitch-v$clean.apk"
        }

        fun buildShareApkIntent(context: Context, apkUri: Uri, versionName: String): Intent {
            val fileName = localReleaseApkFileName(versionName)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, apkUri)
                putExtra(Intent.EXTRA_SUBJECT, "Claude Switch v$versionName APK")
                putExtra(Intent.EXTRA_TEXT, "Claude Switch v$versionName Android APK ($fileName)")
                clipData = ClipData.newUri(context.contentResolver, fileName, apkUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            return Intent.createChooser(sendIntent, "Share Claude Switch APK").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        fun buildLocalReleaseInfo(context: Context, versionName: String, repoSlug: String): ReleaseInfo {
            val sizeBytes = runCatching {
                context.applicationInfo?.sourceDir?.let { File(it).length() } ?: 0L
            }.getOrDefault(0L)
            return ReleaseInfo(
                versionName = versionName,
                tagName = "v$versionName",
                releaseNotes = "Saved directly from this installed Claude Switch package.",
                publishedAt = "",
                apkDownloadUrl = null,
                apkFileName = localReleaseApkFileName(versionName),
                apkSizeBytes = sizeBytes,
                htmlReleaseUrl = releasesPageUrl(repoSlug).orEmpty(),
            )
        }

        fun sanitizeRepoSlug(raw: String): String? {
            var trimmed = raw.trim()
                .substringBefore('?')
                .substringBefore('#')
                .trim()
            if (trimmed.isBlank()) return null

            val isFullGitHubUrl = trimmed.startsWith("https://github.com/", ignoreCase = true) ||
                trimmed.startsWith("http://github.com/", ignoreCase = true) ||
                trimmed.startsWith("https://www.github.com/", ignoreCase = true) ||
                trimmed.startsWith("http://www.github.com/", ignoreCase = true) ||
                trimmed.startsWith("github.com/", ignoreCase = true) ||
                trimmed.startsWith("www.github.com/", ignoreCase = true)

            trimmed = trimmed
                .removePrefix("https://www.github.com/")
                .removePrefix("http://www.github.com/")
                .removePrefix("https://github.com/")
                .removePrefix("http://github.com/")
                .removePrefix("www.github.com/")
                .removePrefix("github.com/")
                .trim('/')

            val parts = trimmed.split('/').filter { it.isNotBlank() }
            if (parts.size < 2) return null
            if (!isFullGitHubUrl && parts.size != 2) return null

            val owner = parts[0]
            val repo = parts[1].removeSuffix(".git")
            val validSegment = Regex("^[A-Za-z0-9._\\-]{1,80}$")
            return if (validSegment.matches(owner) && validSegment.matches(repo)) {
                "$owner/$repo"
            } else null
        }

        fun releasesPageUrl(repoSlug: String): String? {
            val clean = sanitizeRepoSlug(repoSlug) ?: return null
            return "https://github.com/$clean/releases"
        }

        fun parseGitHubReleasesArrayJson(rawJson: String, repoSlug: String): ReleaseInfo? {
            return try {
                val arr = JSONArray(rawJson)
                var firstValid: ReleaseInfo? = null
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optBoolean("draft", false)) continue
                    val parsed = parseGitHubReleaseJson(obj.toString(), repoSlug) ?: continue
                    if (parsed.apkDownloadUrl != null) return parsed
                    if (firstValid == null) firstValid = parsed
                }
                firstValid
            } catch (_: Exception) {
                null
            }
        }

        fun parseGitHubReleaseJson(rawJson: String, repoSlug: String): ReleaseInfo? {
            return try {
                val root = JSONObject(rawJson)
                val tag = root.optString("tag_name", "").trim()
                val version = tag.removePrefix("v").removePrefix("V").ifBlank {
                    root.optString("name", "").trim().removePrefix("v").removePrefix("V")
                }
                if (version.isBlank()) return null

                val notes = root.optString("body", "").trim()
                val publishedAt = root.optString("published_at", "").trim()
                val htmlUrl = root.optString("html_url", "").trim()
                    .takeIf { it.startsWith("https://") }
                    ?: releasesPageUrl(repoSlug).orEmpty()

                var apkUrl: String? = null
                var apkName = "claude-switch-$version.apk"
                var apkSize = 0L

                val assets = root.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "")
                        val url = asset.optString("browser_download_url", "")
                        if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
                            apkUrl = url
                            apkName = name
                            apkSize = asset.optLong("size", 0L)
                            break
                        }
                    }
                }

                ReleaseInfo(
                    versionName = version,
                    tagName = tag.ifBlank { "v$version" },
                    releaseNotes = notes,
                    publishedAt = publishedAt,
                    apkDownloadUrl = apkUrl,
                    apkFileName = apkName,
                    apkSizeBytes = apkSize,
                    htmlReleaseUrl = htmlUrl,
                )
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Compares semantic version strings (e.g., "1.0.0" vs "1.2.0" or "v1.1.3-beta").
         * Returns true iff [latest] is strictly newer than [current].
         */
        fun isNewerVersion(current: String, latest: String): Boolean {
            val curParts = parseVersionNumbers(current)
            val latParts = parseVersionNumbers(latest)
            val maxLen = maxOf(curParts.size, latParts.size)
            for (i in 0 until maxLen) {
                val c = curParts.getOrElse(i) { 0 }
                val l = latParts.getOrElse(i) { 0 }
                if (l > c) return true
                if (l < c) return false
            }
            return false
        }

        private fun parseVersionNumbers(version: String): List<Int> {
            val clean = version.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
            return clean.split('.').mapNotNull { segment ->
                segment.filter { it.isDigit() }.toIntOrNull()
            }
        }
    }
}
