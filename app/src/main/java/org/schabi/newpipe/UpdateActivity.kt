/*
 * SPDX-FileCopyrightText: 2026 FlipPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe

import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonParser
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.schabi.newpipe.util.KeyHelper
import org.schabi.newpipe.util.ListHelper
import org.schabi.newpipe.views.FocusOverlayView

/**
 * FlipPipe: in-app updater. The update check (see [NewVersionWorker]) only
 * ever posted a notification that opened the APK link in a browser, which
 * left flip-phone users with no working way to update. This screen does
 * the whole job inside the app: look up the latest FlipPipe GitHub
 * release, download its APK with progress and cancel, verify size and
 * SHA-256 (when GitHub provides a digest) plus package name, version
 * code and signing certificate (it must match the installed app's),
 * then ask before handing the file to the system installer. Everything is
 * D-pad operable: one primary button, one secondary button, focus lands
 * on the primary action.
 */
class UpdateActivity : AppCompatActivity() {

    private lateinit var statusView: TextView
    private lateinit var notesView: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var primaryButton: Button
    private lateinit var secondaryButton: Button

    @Volatile
    private var cancelRequested = false

    @Volatile
    private var activeConnection: HttpURLConnection? = null

    private var latestVersionName: String? = null
    private var latestVersionCode = 0
    private var apkUrl: String? = null
    private var apkSize = -1L
    private var apkSha256: String? = null
    private var downloadedApk: File? = null
    private var pendingInstall = false

    @Volatile
    private var downloading = false

    // FlipPipe: Back during a download cancels the download and
    // stays on this screen (the completion handler then offers
    // Download again); leaving outright would cancel silently
    // with no way back to the retry.
    private val downloadBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            cancelRequested = true
            activeConnection?.disconnect()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, downloadBackCallback)
        // FlipPipe: volume keys adjust music volume here too, like
        // every other screen, instead of the ringer stream.
        volumeControlStream = AudioManager.STREAM_MUSIC
        title = getString(R.string.update_screen_title)
        buildUi()
        // FlipPipe: same red D-pad focus overlay as every other
        // standalone screen; this one was built after that audit.
        FocusOverlayView.setupFocusObserver(this)
        checkForUpdate()
    }

    override fun onResume() {
        super.onResume()
        // Returning from the "install unknown apps" settings screen: if
        // the permission was granted and an APK is ready, install it.
        if (pendingInstall && downloadedApk != null && canInstallPackages()) {
            pendingInstall = false
            launchInstaller()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // FlipPipe: keypad transport keeps controlling playback
        // while an update checks or downloads, like the error and
        // file-picker screens; no text field here needs digits.
        if (KeyHelper.dispatchTransportKey(this, keyCode, event)) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        cancelRequested = true
        activeConnection?.disconnect()
        super.onDestroy()
    }

    private fun buildUi() {
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        statusView = TextView(this).apply {
            textSize = 18f
            setPadding(0, 0, 0, dp(16))
        }
        notesView = TextView(this).apply {
            textSize = 15f
            setPadding(0, 0, 0, dp(16))
            visibility = View.GONE
        }
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        primaryButton = Button(this).apply {
            textSize = 18f
            minHeight = dp(56)
        }
        secondaryButton = Button(this).apply {
            textSize = 18f
            minHeight = dp(56)
            text = getString(R.string.update_close)
            setOnClickListener { finish() }
        }
        // FlipPipe: same visible D-pad focus foreground as the rest
        // of the app; while the check runs, Close is the only
        // action, so it starts focused instead of focus nowhere.
        KeyHelper.applyFocusForeground(primaryButton)
        KeyHelper.applyFocusForeground(secondaryButton)
        secondaryButton.post { secondaryButton.requestFocus() }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
            setPadding(dp(20), dp(20), dp(20), dp(20))
            addView(
                TextView(this@UpdateActivity).apply {
                    text = getString(
                        R.string.update_current_version,
                        BuildConfig.VERSION_NAME
                    )
                    textSize = 16f
                    setPadding(0, 0, 0, dp(12))
                }
            )
            addView(statusView)
            addView(notesView)
            addView(progressBar)
            addView(primaryButton)
            addView(secondaryButton)
        }
        setContentView(ScrollView(this).apply { addView(column) })
    }

    private fun showPrimary(label: String, action: () -> Unit) {
        primaryButton.text = label
        primaryButton.isEnabled = true
        primaryButton.visibility = View.VISIBLE
        primaryButton.setOnClickListener { action() }
        primaryButton.post { primaryButton.requestFocus() }
    }

    private fun checkForUpdate() {
        statusView.text = getString(R.string.checking_updates_toast)
        notesView.visibility = View.GONE
        primaryButton.visibility = View.GONE
        progressBar.visibility = View.GONE
        // FlipPipe: hiding the focused primary button (Check again
        // or Try again) would strand D-pad focus nowhere while the
        // check runs; Close is the only action, so it takes focus.
        secondaryButton.post { secondaryButton.requestFocus() }
        Thread {
            try {
                val release = fetchLatestRelease()
                runOnUiThread { onReleaseInfo(release) }
            } catch (e: Exception) {
                runOnUiThread {
                    statusView.text = getString(
                        R.string.update_check_failed,
                        e.message ?: e.javaClass.simpleName
                    )
                    showPrimary(getString(R.string.update_retry)) { checkForUpdate() }
                }
            }
        }.start()
    }

    private fun fetchLatestRelease(): JsonObject {
        val connection = openConnection(RELEASES_API_URL)
        try {
            // FlipPipe: a non-200 answer (rate limit, server
            // error) still carries a JSON body, and parsing it as
            // a release misreported the failure as "no APK in
            // latest release"; name the HTTP status instead so
            // retrying later reads as the right move.
            val responseCode = connection.responseCode
            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("GitHub answered HTTP $responseCode")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            return JsonParser.`object`().from(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun onReleaseInfo(release: JsonObject) {
        val versionName = release.getString("tag_name")?.removePrefix("v")
        val asset = release.getArray("assets")
            ?.filterIsInstance<JsonObject>()
            ?.firstOrNull { it.getString("name")?.endsWith(".apk") == true }
        // FlipPipe: an APK asset without a download URL would
        // leave the Download button doing nothing at all when
        // pressed; treat it like a missing APK and offer retry.
        val downloadUrl = asset?.getString("browser_download_url")
        if (versionName == null || asset == null || downloadUrl.isNullOrBlank()) {
            statusView.text = getString(R.string.update_check_failed, "no APK in latest release")
            showPrimary(getString(R.string.update_retry)) { checkForUpdate() }
            return
        }
        val parts = versionName.split(".").map { it.toIntOrNull() ?: 0 }
        latestVersionName = versionName
        latestVersionCode = (parts.getOrElse(0) { 0 } * 10000) +
            (parts.getOrElse(1) { 0 } * 100) + parts.getOrElse(2) { 0 }
        apkUrl = downloadUrl
        apkSize = asset.getLong("size", -1L)
        apkSha256 = asset.getString("digest")
            ?.removePrefix("sha256:")
            ?.takeIf { it.length == 64 }

        // Keep the latest file only while it is still an update to
        // install; once it is the running version (or older), its
        // APK is dead weight too.
        pruneStaleApks(versionName, keepLatest = latestVersionCode > BuildConfig.VERSION_CODE)
        // FlipPipe: name when the latest release came out, so how
        // fresh it is is visible before choosing to download it
        // (or before deciding an up-to-date result is stale).
        val releaseDate = parseReleaseDate(release.getString("published_at"))
        val releasedSuffix = if (releaseDate != null) {
            val releasedOn =
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(releaseDate)
            // FlipPipe: the plain date still leaves the age to
            // mental arithmetic; name it (today, yesterday, or
            // days ago) so freshness reads at a glance.
            val age = releaseAge(releaseDate)
            if (age != null) {
                " " + getString(R.string.update_released_on_age, releasedOn, age)
            } else {
                " " + getString(R.string.update_released_on, releasedOn)
            }
        } else {
            ""
        }
        // FlipPipe: version codes step by one per release, so the
        // gap says how far behind this install is; a phone that
        // has not updated in weeks sees that at a glance instead
        // of comparing version numbers by eye.
        val releasesBehind = latestVersionCode - BuildConfig.VERSION_CODE
        val behindSuffix = when {
            releasesBehind == 1 ->
                " " + getString(R.string.update_one_release_newer)

            releasesBehind > 1 ->
                " " + getString(R.string.update_releases_newer, releasesBehind)

            else -> ""
        }
        if (latestVersionCode <= BuildConfig.VERSION_CODE) {
            // FlipPipe: name the latest version the check actually
            // found, and offer Check again here; before, this state
            // only had Close, so rechecking meant leaving the
            // screen and coming back.
            statusView.text = getString(
                R.string.update_up_to_date_detail,
                versionName
            ) + releasedSuffix
            showPrimary(getString(R.string.update_check_again)) { checkForUpdate() }
            return
        }

        // FlipPipe: show what the update actually changes before
        // asking for an ~18 MB download; the release notes carry a
        // "What's new" section, and without it the choice here was
        // download blind or skip blind.
        val whatsNew = extractWhatsNew(release.getString("body"))
        if (whatsNew != null) {
            notesView.text = getString(R.string.update_whats_new, versionName, whatsNew)
            notesView.visibility = View.VISIBLE
        } else {
            notesView.visibility = View.GONE
        }

        val existing = apkFile(versionName)
        if (existing.isFile && apkSize > 0 && existing.length() == apkSize &&
            verifyApk(existing)
        ) {
            downloadedApk = existing
            statusView.text = getString(
                R.string.update_ready_to_install,
                versionName
            ) + releasedSuffix + behindSuffix
            showPrimary(getString(R.string.update_install, versionName)) { install() }
        } else {
            // FlipPipe: a kept partial download resumes instead of
            // starting over; say how much is already on disk so
            // the wait (and the data) left is no surprise.
            val partial = File(existing.parentFile, existing.name + ".part")
            val alreadyHave = if (partial.isFile) partial.length() else 0L
            statusView.text = if (alreadyHave > 0 && apkSize > 0 &&
                alreadyHave < apkSize
            ) {
                getString(
                    R.string.update_available_resume,
                    versionName,
                    formatSize(apkSize),
                    formatSize(alreadyHave),
                    (alreadyHave * 100 / apkSize).toInt()
                )
            } else {
                getString(
                    R.string.update_available_detail,
                    versionName,
                    formatSize(apkSize)
                )
            } + releasedSuffix + behindSuffix
            // FlipPipe: warn before an ~18 MB download on a metered
            // connection (mobile data), naming what is still left
            // to fetch; on Wi-Fi nothing extra is shown. The choice
            // stays with the user - downloading still works.
            if (apkSize > 0 && ListHelper.isMeteredNetwork(this)) {
                val remaining = apkSize - minOf(alreadyHave, apkSize)
                statusView.text = statusView.text.toString() + "\n\n" +
                    getString(R.string.update_metered_warning, formatSize(remaining))
            }
            showPrimary(getString(R.string.update_download_install, versionName)) {
                download()
            }
        }
    }

    private fun download() {
        val url = apkUrl ?: return
        val versionName = latestVersionName ?: return
        // FlipPipe: check free space before starting, so a nearly
        // full phone gets a clear message up front instead of a
        // download that dies part-way. A kept partial download
        // already holds part of the file, so only the rest needs
        // room.
        var alreadyHave = 0L
        if (apkSize > 0) {
            val target = apkFile(versionName)
            val partial = File(target.parentFile, target.name + ".part")
            alreadyHave = if (partial.isFile) {
                minOf(partial.length(), apkSize)
            } else {
                0L
            }
            val needed = apkSize - alreadyHave
            val free = try {
                target.parentFile?.mkdirs()
                StatFs(target.parentFile?.path).availableBytes
            } catch (e: Exception) {
                -1L
            }
            if (free in 0 until needed) {
                statusView.text = getString(
                    R.string.update_not_enough_space,
                    formatSize(needed),
                    formatSize(free)
                )
                showPrimary(getString(R.string.update_retry)) { download() }
                return
            }
        }
        cancelRequested = false
        downloading = true
        downloadBackCallback.isEnabled = true
        // The notes have done their job once the download starts;
        // hiding them keeps progress and Cancel on one screen.
        notesView.visibility = View.GONE
        // FlipPipe: keep the screen awake for the download; a flip
        // phone left alone mid-update would otherwise sleep, and
        // the progress/cancel controls with it.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // FlipPipe: a resumed download starts from the part kept
        // on disk, so its first progress paint shows that percent
        // and size instead of flashing 0% until the connection
        // answers and the first report lands.
        val startPercent = if (apkSize > 0) {
            (alreadyHave * 100 / apkSize).toInt()
        } else {
            0
        }
        statusView.text = getString(
            R.string.update_downloading,
            versionName,
            startPercent,
            formatSize(alreadyHave),
            formatSize(apkSize),
            ""
        )
        progressBar.progress = startPercent
        progressBar.visibility = View.VISIBLE
        primaryButton.isEnabled = false
        secondaryButton.text = getString(R.string.update_cancel_download)
        secondaryButton.setOnClickListener {
            cancelRequested = true
            activeConnection?.disconnect()
        }
        secondaryButton.post { secondaryButton.requestFocus() }

        Thread {
            var failure: String? = null
            var result: File? = null
            try {
                result = downloadApk(url, versionName)
            } catch (e: Exception) {
                failure = e.message ?: e.javaClass.simpleName
            }
            runOnUiThread {
                downloading = false
                downloadBackCallback.isEnabled = false
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                progressBar.visibility = View.GONE
                secondaryButton.text = getString(R.string.update_close)
                secondaryButton.setOnClickListener { finish() }
                when {
                    cancelRequested -> {
                        // FlipPipe: say how much of the cancelled
                        // download is kept and how much is still
                        // left to fetch, so resuming is an informed
                        // choice on a metered connection.
                        val target = apkFile(versionName)
                        val partial = File(target.parentFile, target.name + ".part")
                        val kept = if (partial.isFile) partial.length() else 0L
                        statusView.text = if (kept > 0 && apkSize > 0 &&
                            kept < apkSize
                        ) {
                            getString(
                                R.string.update_download_cancelled_resume,
                                formatSize(kept),
                                (kept * 100 / apkSize).toInt(),
                                formatSize(apkSize - kept)
                            )
                        } else {
                            getString(R.string.update_download_cancelled)
                        }
                        showPrimary(getString(R.string.update_download_install, versionName)) {
                            download()
                        }
                    }

                    result != null -> {
                        downloadedApk = result
                        statusView.text = getString(
                            R.string.update_ready_to_install,
                            versionName
                        )
                        // FlipPipe: downloading never installs by
                        // itself; the verified APK waits here until
                        // Install is selected on the D-pad.
                        showPrimary(
                            getString(R.string.update_install, versionName)
                        ) { install() }
                    }

                    else -> {
                        // FlipPipe: a failed download that kept its
                        // partial file resumes on retry; say how
                        // much is already here and how much is
                        // left, like the cancelled case, instead of
                        // leaving the retry cost a guess. A corrupt
                        // download deletes its partial, so it falls
                        // back to the plain failure message.
                        val target = apkFile(versionName)
                        val partial = File(target.parentFile, target.name + ".part")
                        val kept = if (partial.isFile) partial.length() else 0L
                        statusView.text = if (kept > 0 && apkSize > 0 &&
                            kept < apkSize
                        ) {
                            getString(
                                R.string.update_download_failed_resume,
                                failure ?: "unknown error",
                                formatSize(kept),
                                (kept * 100 / apkSize).toInt(),
                                formatSize(apkSize - kept)
                            )
                        } else {
                            getString(
                                R.string.update_download_failed,
                                failure ?: "unknown error"
                            )
                        }
                        showPrimary(getString(R.string.update_retry)) { download() }
                    }
                }
            }
        }.start()
    }

    @Throws(IOException::class)
    private fun downloadApk(url: String, versionName: String): File {
        val target = apkFile(versionName)
        target.parentFile?.mkdirs()
        val partial = File(target.parentFile, target.name + ".part")
        // FlipPipe: a cancelled or failed download keeps its partial
        // file and the next attempt resumes from it with a Range
        // request, instead of fetching all ~18 MB again on what may
        // be a slow, flaky connection. If the server ignores the
        // range and answers 200, the download simply restarts.
        var resumeFrom = if (partial.isFile) partial.length() else 0L
        if (apkSize > 0 && resumeFrom >= apkSize) {
            partial.delete()
            resumeFrom = 0L
        }
        val connection = openConnection(url)
        if (resumeFrom > 0) {
            connection.setRequestProperty("Range", "bytes=$resumeFrom-")
        }
        activeConnection = connection
        var discardPartial = false
        try {
            val responseCode = connection.responseCode
            val resuming = resumeFrom > 0 &&
                responseCode == HttpURLConnection.HTTP_PARTIAL
            if (responseCode != HttpURLConnection.HTTP_OK && !resuming) {
                if (responseCode == 416) {
                    // Range not satisfiable: the partial no longer
                    // matches the file on the server, start clean.
                    discardPartial = true
                }
                throw IOException("HTTP $responseCode downloading update")
            }
            val total = when {
                apkSize > 0 -> apkSize

                connection.contentLengthLong > 0 ->
                    (if (resuming) resumeFrom else 0L) + connection.contentLengthLong

                else -> -1L
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            if (resuming) {
                // The SHA-256 check covers the whole file, so the
                // part already on disk is hashed before appending.
                partial.inputStream().use { existing ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = existing.read(buffer)
                        if (read < 0) {
                            break
                        }
                        digest.update(buffer, 0, read)
                        downloaded += read
                    }
                }
            }
            // FlipPipe: a resumed download starts from the part
            // already on disk, so show that progress at once
            // instead of sitting at 0% until new bytes arrive.
            var lastPercent = -1
            var lastReportNanos = 0L
            // FlipPipe: estimate time left from bytes fetched in
            // this attempt (a resumed part does not count), so a
            // slow connection shows whether to wait or cancel and
            // resume later. Shown only once the rate is meaningful.
            val startNanos = System.nanoTime()
            val startDownloaded = downloaded
            fun reportProgress() {
                if (total <= 0) {
                    return
                }
                val percent = (downloaded * 100 / total).toInt()
                val nowNanos = System.nanoTime()
                // FlipPipe: on a slow link one percent can take
                // minutes, and repainting only on a percent change
                // would freeze the speed and time-left text for
                // that whole stretch; refresh at least every five
                // seconds so the estimate stays live.
                if (percent == lastPercent &&
                    nowNanos - lastReportNanos < 5_000_000_000L
                ) {
                    return
                }
                lastPercent = percent
                lastReportNanos = nowNanos
                val done = downloaded
                val elapsedSeconds =
                    (nowNanos - startNanos) / 1_000_000_000.0
                val fetched = done - startDownloaded
                val eta = if (elapsedSeconds >= 2.0 && fetched > 0 &&
                    done < total
                ) {
                    val secondsLeft =
                        ((total - done) * elapsedSeconds / fetched)
                            .toLong() + 1
                    // FlipPipe: show the transfer speed beside the
                    // time left, so a crawling connection is obvious
                    // at a glance instead of only implied by a long
                    // estimate.
                    val rate = formatRate((fetched / elapsedSeconds).toLong())
                    // FlipPipe: a very slow link can put the wait
                    // past an hour; "~125m left" makes the reader
                    // do the division, so name hours once there
                    // are any, and days once the wait passes a
                    // whole day instead of reading "~31h left".
                    if (secondsLeft >= 86400) {
                        " · $rate · ~${secondsLeft / 86400}d " +
                            "${(secondsLeft % 86400) / 3600}h left"
                    } else if (secondsLeft >= 3600) {
                        " · $rate · ~${secondsLeft / 3600}h " +
                            "${(secondsLeft % 3600) / 60}m left"
                    } else if (secondsLeft >= 60) {
                        " · $rate · ~${secondsLeft / 60}m " +
                            "${secondsLeft % 60}s left"
                    } else {
                        " · $rate · ~${secondsLeft}s left"
                    }
                } else {
                    ""
                }
                runOnUiThread {
                    progressBar.progress = percent
                    statusView.text = getString(
                        R.string.update_downloading,
                        versionName,
                        percent,
                        formatSize(done),
                        formatSize(total),
                        eta
                    )
                }
            }
            reportProgress()
            connection.inputStream.use { input ->
                FileOutputStream(partial, resuming).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelRequested) {
                            throw IOException("cancelled")
                        }
                        val read = input.read(buffer)
                        if (read < 0) {
                            break
                        }
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        // FlipPipe: repaint on a percent change or
                        // every few seconds, not on every 64 KB chunk.
                        reportProgress()
                    }
                }
            }
            if (apkSize > 0 && downloaded != apkSize) {
                // A wrong-sized or corrupt file must not be resumed;
                // only an interrupted transfer keeps its partial.
                discardPartial = true
                throw IOException("size mismatch: got $downloaded of $apkSize bytes")
            }
            val expectedSha = apkSha256
            if (expectedSha != null) {
                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                    discardPartial = true
                    throw IOException("SHA-256 mismatch, download is corrupted")
                }
            }
            if (target.exists()) {
                target.delete()
            }
            if (!partial.renameTo(target)) {
                throw IOException("could not move downloaded APK into place")
            }
            if (!verifyApk(target)) {
                target.delete()
                throw IOException("downloaded file is not a newer FlipPipe APK")
            }
            return target
        } catch (e: Exception) {
            if (discardPartial) {
                partial.delete()
            }
            throw e
        } finally {
            activeConnection = null
            connection.disconnect()
        }
    }

    /**
     * The downloaded file must really be a newer FlipPipe build before we
     * offer it to the installer: same package, higher version code, and
     * signed with the same certificate as the installed app. A file that
     * merely claims the package name (or was re-signed by someone else)
     * is rejected here instead of failing obscurely in the installer.
     */
    private fun verifyApk(file: File): Boolean {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val info = packageManager.getPackageArchiveInfo(file.absolutePath, flags)
            ?: return false
        if (info.packageName != packageName) {
            return false
        }
        val archiveVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        if (archiveVersionCode <= BuildConfig.VERSION_CODE) {
            return false
        }
        val installed = try {
            packageManager.getPackageInfo(packageName, flags)
        } catch (e: PackageManager.NameNotFoundException) {
            return false
        }
        val archiveSigners = signerDigests(info)
        return archiveSigners.isNotEmpty() && archiveSigners == signerDigests(installed)
    }

    /** SHA-256 digests of an APK's signing certificates, as a set. */
    private fun signerDigests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: return emptySet()
        return signatures.map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun canInstallPackages(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            packageManager.canRequestPackageInstalls()
    }

    private fun install() {
        val apk = downloadedApk ?: return
        if (!apk.isFile) {
            statusView.text = getString(R.string.update_download_failed, "APK file missing")
            showPrimary(getString(R.string.update_retry)) { checkForUpdate() }
            return
        }
        if (!canInstallPackages()) {
            // Android 8.1+: installing APKs needs the per-app
            // "install unknown apps" permission. Explain, then send the
            // user to the exact settings screen; onResume continues.
            pendingInstall = true
            val dialog = AlertDialog.Builder(this)
                .setTitle(R.string.update_install_permission_title)
                .setMessage(R.string.update_install_permission_message)
                .setPositiveButton(R.string.update_open_settings) { _, _ ->
                    val intent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                }
                .setNegativeButton(R.string.update_close) { _, _ ->
                    pendingInstall = false
                    showPrimary(
                        getString(R.string.update_install, latestVersionName ?: "")
                    ) { install() }
                }
                .show()
            KeyHelper.focusDialogButton(dialog, AlertDialog.BUTTON_POSITIVE)
            return
        }
        launchInstaller()
    }

    private fun launchInstaller() {
        val apk = downloadedApk ?: return
        val uri = FileProvider.getUriForFile(this, "$packageName.updateprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        statusView.text = getString(
            R.string.update_installer_opened,
            latestVersionName ?: ""
        )
        showPrimary(getString(R.string.update_install, latestVersionName ?: "")) { install() }
        startActivity(intent)
    }

    /**
     * The "What's new" section of the release notes, between its
     * heading line and the "Honest caveats" section that follows
     * it, or null when the notes have no such section. Capped so
     * a long changelog cannot push the download button screens
     * away on a 480x800 display.
     */
    private fun extractWhatsNew(body: String?): String? {
        if (body.isNullOrBlank()) {
            return null
        }
        val lines = body.lines()
        val start = lines.indexOfFirst { it.startsWith("What's new") }
        if (start < 0) {
            return null
        }
        val section = lines.drop(start + 1)
            .takeWhile { !it.startsWith("Honest caveats") }
            .map { line ->
                if (line.startsWith("- ")) {
                    "• " + line.removePrefix("- ")
                } else {
                    line
                }
            }
            .joinToString("\n")
            .trim()
        if (section.isEmpty()) {
            return null
        }
        return if (section.length > 800) {
            section.take(800).trimEnd() + "…"
        } else {
            section
        }
    }

    /**
     * FlipPipe: every downloaded update used to stay in the app's
     * Downloads folder forever, about 18 MB a version, on a phone
     * with little storage to spare. Once the latest release is
     * known, older update APKs (and leftover partial downloads)
     * are dead weight: the installer only ever needs the newest.
     * The latest version's own file is kept, so an already
     * downloaded update can still install without re-downloading,
     * and its partial file is kept so an interrupted download of
     * the latest version can resume instead of starting over.
     */
    private fun pruneStaleApks(latestVersionName: String, keepLatest: Boolean) {
        val keepName = apkFile(latestVersionName).name
        apkFile(latestVersionName).parentFile?.listFiles()?.forEach { file ->
            val isUpdateApk = file.name.startsWith("FlipPipe-") &&
                (file.name.endsWith(".apk") || file.name.endsWith(".apk.part"))
            val isKept = keepLatest &&
                (file.name == keepName || file.name == "$keepName.part")
            if (isUpdateApk && !isKept) {
                file.delete()
            }
        }
    }

    private fun apkFile(versionName: String): File {
        val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(filesDir, "updates")
        return File(dir, "FlipPipe-$versionName.apk")
    }

    private fun openConnection(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = true
        connection.connectTimeout = 30_000
        connection.readTimeout = 60_000
        connection.setRequestProperty("User-Agent", "FlipPipe/${BuildConfig.VERSION_NAME}")
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        return connection
    }

    // FlipPipe: GitHub's published_at is an ISO-8601 UTC stamp;
    // show it as a plain local date, or nothing when it is missing
    // or unparsable rather than failing the whole update check.
    private fun parseReleaseDate(publishedAt: String?): Date? {
        if (publishedAt.isNullOrBlank()) {
            return null
        }
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            parser.timeZone = TimeZone.getTimeZone("UTC")
            parser.parse(publishedAt)
        } catch (e: Exception) {
            null
        }
    }

    // FlipPipe: whole local calendar days between the release
    // date and today, in words; a future date (clock skew) gets
    // no age rather than a nonsensical negative one. Older
    // releases step up to weeks, months, then years, so a phone
    // that has not updated in a long stretch does not read a
    // three-digit day count and do the division itself.
    private fun releaseAge(releaseDate: Date): String? {
        fun startOfDay(date: Date): Long {
            val calendar = Calendar.getInstance()
            calendar.time = date
            calendar.set(Calendar.HOUR_OF_DAY, 0)
            calendar.set(Calendar.MINUTE, 0)
            calendar.set(Calendar.SECOND, 0)
            calendar.set(Calendar.MILLISECOND, 0)
            return calendar.timeInMillis
        }
        val elapsed = startOfDay(Date()) - startOfDay(releaseDate)
        val days = (elapsed / (24L * 60L * 60L * 1000L)).toInt()
        return when {
            days < 0 -> null
            days == 0 -> getString(R.string.update_released_today)
            days == 1 -> getString(R.string.update_released_yesterday)
            days < 7 -> getString(R.string.update_released_days_ago, days)
            days < 14 -> getString(R.string.update_released_week_ago)
            days < 30 -> getString(R.string.update_released_weeks_ago, days / 7)
            days < 60 -> getString(R.string.update_released_month_ago)
            days < 365 -> getString(R.string.update_released_months_ago, days / 30)
            days < 730 -> getString(R.string.update_released_year_ago)
            else -> getString(R.string.update_released_years_ago, days / 365)
        }
    }

    // FlipPipe: small amounts (a nearly finished download's last
    // stretch, a small kept partial) read as 0.0 MB in the
    // one-decimal MB format, which looks like nothing; show
    // bytes or KB below 1 MB so the amount stays truthful.
    private fun formatSize(bytes: Long): String {
        if (bytes < 0) {
            return "?"
        }
        if (bytes < 1024) {
            return "$bytes B"
        }
        if (bytes < 1024 * 1024) {
            return "${bytes / 1024} KB"
        }
        return "%.1f MB".format(java.util.Locale.US, bytes / 1024.0 / 1024.0)
    }

    // FlipPipe: download speed in KB/s on slow links, where a
    // one-decimal MB format would round everything to 0.0 MB/s,
    // and in B/s on a link so slow that KB/s would read 0 while
    // bytes are still arriving.
    private fun formatRate(bytesPerSecond: Long): String {
        return when {
            bytesPerSecond < 1024 -> "$bytesPerSecond B/s"

            bytesPerSecond < 100 * 1024 ->
                "${bytesPerSecond / 1024} KB/s"

            else -> formatSize(bytesPerSecond) + "/s"
        }
    }

    companion object {
        private const val RELEASES_API_URL =
            "https://api.github.com/repos/Kaleaon/FlipPipe/releases/latest"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}
