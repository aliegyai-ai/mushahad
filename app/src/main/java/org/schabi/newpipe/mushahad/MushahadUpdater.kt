package org.schabi.newpipe.mushahad

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.grack.nanojson.JsonParser
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import org.schabi.newpipe.BuildConfig
import org.schabi.newpipe.R

/**
 * Mushahad: updates the app by itself from the GitHub releases of
 * github.com/aliegyai-ai/mushahad, without Obtainium or any store.
 *
 * - On start (at most every few hours) it asks GitHub for the latest release.
 * - If it is newer, the APK is downloaded in the background.
 * - When the user leaves the app, the update is installed with PackageInstaller.
 *   On Android 12+ that needs no tap once this app has installed itself once.
 */
object MushahadUpdater {
    private const val TAG = "MushahadUpdater"
    private const val API_URL =
        "https://api.github.com/repos/aliegyai-ai/mushahad/releases/latest"
    private const val VERSION_CODE_BASE = 2_000_000
    private const val CHECK_INTERVAL_MS = 3L * 60 * 60 * 1000
    private const val PREF_LAST_CHECK = "mushahad_update_last_check"
    private const val PREF_PENDING_APK = "mushahad_update_pending_apk"
    private const val PREF_PENDING_CODE = "mushahad_update_pending_code"
    private const val PREF_ASKED_PERMISSION = "mushahad_update_asked_permission"
    private const val TIMEOUT_MS = 30_000

    private data class Release(val number: Int, val apkUrl: String)

    private var running = false
    private var promptedThisSession = false

    /** Called from MainActivity.onResume: offer an already downloaded update. */
    @JvmStatic
    fun onResumeCheck(activity: Activity) {
        if (promptedThisSession || running) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
        val path = prefs.getString(PREF_PENDING_APK, null) ?: return
        if (!File(path).exists() || prefs.getInt(PREF_PENDING_CODE, 0) <= BuildConfig.VERSION_CODE) {
            cleanup(activity)
            return
        }
        promptedThisSession = true
        onUpdateReady(activity)
    }

    /** Called from MainActivity.onCreate. */
    @JvmStatic
    fun checkInBackground(activity: Activity, force: Boolean = false) {
        val context = activity.applicationContext
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val now = System.currentTimeMillis()
        if (running) return
        if (!force && now - prefs.getLong(PREF_LAST_CHECK, 0) < CHECK_INTERVAL_MS) return
        running = true

        Single.fromCallable { fetchLatestRelease() ?: Release(-1, "") }
            .subscribeOn(Schedulers.io())
            .map { release ->
                prefs.edit { putLong(PREF_LAST_CHECK, now) }
                if (release.number <= currentNumber()) {
                    cleanup(context)
                    return@map false
                }
                val file = download(context, release)
                prefs.edit {
                    putString(PREF_PENDING_APK, file.absolutePath)
                    putInt(PREF_PENDING_CODE, VERSION_CODE_BASE + release.number)
                }
                true
            }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ ready ->
                running = false
                if (ready && !activity.isFinishing) {
                    promptedThisSession = true
                    onUpdateReady(activity)
                } else if (force) {
                    Toast.makeText(context, R.string.app_update_unavailable_toast,
                        Toast.LENGTH_SHORT).show()
                }
            }, { error ->
                running = false
                Log.w(TAG, "Update check failed", error)
            })
    }

    /** Installs a downloaded update, if there is one. */
    @JvmStatic
    fun installPendingIfAny(context: Context) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val path = prefs.getString(PREF_PENDING_APK, null) ?: return
        val code = prefs.getInt(PREF_PENDING_CODE, 0)
        val file = File(path)
        if (!file.exists() || code <= BuildConfig.VERSION_CODE) {
            cleanup(context)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            return // the user has not allowed installs yet; we ask again next time
        }
        try {
            install(context, file)
        } catch (e: Exception) {
            Log.e(TAG, "Install failed", e)
        }
    }

    private fun currentNumber(): Int = BuildConfig.VERSION_CODE - VERSION_CODE_BASE

    private fun fetchLatestRelease(): Release? {
        val conn = URL(API_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = TIMEOUT_MS
        conn.readTimeout = TIMEOUT_MS
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "Mushahad-Updater")
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JsonParser.`object`().from(body)
            val tag = json.getString("tag_name") ?: return null
            // tags look like "v1.7": the number after the dot is our build number
            val number = tag.substringAfterLast('.').toIntOrNull() ?: return null
            val assets = json.getArray("assets") ?: return null
            for (i in 0 until assets.size) {
                val asset = assets.getObject(i)
                val name = asset.getString("name") ?: continue
                if (name.endsWith(".apk")) {
                    return Release(number, asset.getString("browser_download_url"))
                }
            }
            return null
        } finally {
            conn.disconnect()
        }
    }

    private fun download(context: Context, release: Release): File {
        val dir = File(context.cacheDir, "updates")
        dir.mkdirs()
        val target = File(dir, "mushahad-${release.number}.apk")
        if (target.exists() && target.length() > 0) return target
        dir.listFiles()?.forEach { it.delete() }
        val tmp = File(dir, "download.tmp")
        var url = URL(release.apkUrl)
        var redirects = 0
        while (true) {
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", "Mushahad-Updater")
            val code = conn.responseCode
            if (code in 300..399 && redirects < 5) {
                url = URL(url, conn.getHeaderField("Location"))
                conn.disconnect()
                redirects++
                continue
            }
            if (code != HttpURLConnection.HTTP_OK) {
                conn.disconnect()
                throw IllegalStateException("Download failed: HTTP $code")
            }
            conn.inputStream.use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            conn.disconnect()
            break
        }
        if (!tmp.renameTo(target)) throw IllegalStateException("Could not save update")
        return target
    }

    @SuppressLint("UnspecifiedImmutableFlag")
    private fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("mushahad.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(context, InstallResultReceiver::class.java)
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                flags = flags or PendingIntent.FLAG_MUTABLE
            }
            val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            session.commit(pending.intentSender)
        }
    }

    /**
     * The very first self-update must be confirmed by the user (Android rule), and that
     * confirmation can only appear while the app is open. After that, the app is its own
     * installer and later updates install silently when the app is left.
     */
    private fun onUpdateReady(activity: Activity) {
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()
        if (needsPermission) {
            askForInstallPermission(activity)
            return
        }
        if (isOwnInstaller(activity) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Toast.makeText(activity, R.string.mushahad_update_ready, Toast.LENGTH_LONG).show()
            return // installs silently in onStop
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.mushahad_update_install_title)
            .setMessage(R.string.mushahad_update_install_message)
            .setPositiveButton(R.string.mushahad_update_install_now) { _, _ ->
                installPendingIfAny(activity.applicationContext)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    @Suppress("DEPRECATION")
    private fun isOwnInstaller(context: Context): Boolean {
        val installer = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager.getInstallSourceInfo(context.packageName)
                    .installingPackageName
            } else {
                context.packageManager.getInstallerPackageName(context.packageName)
            }
        } catch (e: Exception) {
            null
        }
        return installer == context.packageName
    }

    /** Called from MainActivity.onStop. Only installs when no confirmation is needed. */
    @JvmStatic
    fun installSilentlyIfPossible(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isOwnInstaller(context)) {
            installPendingIfAny(context)
        }
    }

    private fun askForInstallPermission(activity: Activity) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
        if (prefs.getBoolean(PREF_ASKED_PERMISSION, false)) return
        prefs.edit { putBoolean(PREF_ASKED_PERMISSION, true) }
        AlertDialog.Builder(activity)
            .setTitle(R.string.mushahad_update_permission_title)
            .setMessage(R.string.mushahad_update_permission_message)
            .setPositiveButton(R.string.mushahad_update_permission_allow) { _, _ ->
                try {
                    activity.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + activity.packageName)
                        )
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Could not open install settings", e)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun cleanup(context: Context) {
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            remove(PREF_PENDING_APK)
            remove(PREF_PENDING_CODE)
        }
        File(context.cacheDir, "updates").listFiles()?.forEach { it.delete() }
    }

    /** Receives the result of the install session. */
    class InstallResultReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    // first self-update: Android wants the user to confirm once
                    @Suppress("DEPRECATION")
                    val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    if (confirm != null) {
                        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        try {
                            context.startActivity(confirm)
                        } catch (e: Exception) {
                            Log.w(TAG, "Could not show install confirmation", e)
                        }
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> cleanup(context)
                else -> Log.w(
                    TAG,
                    "Install result: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                )
            }
        }
    }
}
