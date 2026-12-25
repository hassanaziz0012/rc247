package me.hassandev.rc247

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.IntentCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data object UpToDate : UpdateStatus
    data class Available(val version: String) : UpdateStatus
    data class Downloading(val version: String, val percent: Int) : UpdateStatus
    data class Installing(val version: String) : UpdateStatus
    data class Failed(val message: String) : UpdateStatus
}

/**
 * Keeps the app up to date with its GitHub releases.
 *
 * Installing closes the app, so automatic updates only install while it's in the background. While
 * it's open, a new version is offered instead. Android only accepts an update signed with the same
 * key as the installed app.
 */
class Updater private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val installer = context.packageManager.packageInstaller
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()
    private var lastLook = 0L

    private val _status = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val status = _status.asStateFlow()

    private val _automatic = MutableStateFlow(prefs.getBoolean("automatic", true))
    val automatic = _automatic.asStateFlow()

    /** Whether the app is on screen. */
    @Volatile
    var visible = false
        private set

    fun setAutomatic(on: Boolean) {
        prefs.edit { putBoolean("automatic", on) }
        _automatic.value = on
        schedule()
    }

    /** Android asks for this once, under "Install unknown apps". */
    fun canInstall() = context.packageManager.canRequestPackageInstalls()

    fun schedule() {
        val work = WorkManager.getInstance(context)
        if (BuildConfig.DEBUG || !automatic.value) {
            work.cancelUniqueWork(PERIODIC)
            return
        }
        work.enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.HOURS).setConstraints(online).build(),
        )
    }

    fun onShown() {
        visible = true
        val now = System.currentTimeMillis()
        if (BuildConfig.DEBUG || !automatic.value || now - lastLook < LOOK_EVERY_MS) return
        lastLook = now
        scope.launch { run(install = false, quiet = true) }
    }

    fun onHidden() {
        visible = false
        if (BuildConfig.DEBUG || !automatic.value || status.value !is UpdateStatus.Available) return
        // The wait leaves time for a session that is still starting.
        WorkManager.getInstance(context).enqueueUniqueWork(
            SOON, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<UpdateWorker>()
                .setInitialDelay(2, TimeUnit.MINUTES).setConstraints(online).build(),
        )
    }

    /** What "Check for updates" and "Update" do. */
    fun checkAndInstall() {
        scope.launch { run(install = true, quiet = false) }
    }

    suspend fun updateInBackground() {
        if (automatic.value && !visible) run(install = true, quiet = true)
    }

    /** [quiet] is for checks nobody asked for: they don't report errors, or ask for anything. */
    private suspend fun run(install: Boolean, quiet: Boolean) {
        if (!lock.tryLock()) return
        val before = status.value
        try {
            if (before is UpdateStatus.Installing && installer.mySessions.isNotEmpty() && quiet) return
            if (!quiet) _status.value = UpdateStatus.Checking
            val release = latest()
            if (release == null || !isNewer(release.version, BuildConfig.VERSION_NAME)) {
                _status.value = if (quiet) UpdateStatus.Idle else UpdateStatus.UpToDate
                return
            }
            _status.value = UpdateStatus.Available(release.version)
            if (!install || !canInstall()) return
            // Don't download a version again and again if it can't install without a tap.
            val needsTap = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || prefs.getString("needsTap", null) == release.version
            if (quiet && needsTap) return
            install(release, quiet)
        } catch (e: IOException) {
            fail(before, quiet, e.message ?: "The update couldn't be downloaded")
        } catch (e: JSONException) {
            fail(before, quiet, "GitHub sent an answer this app doesn't understand")
        } finally {
            lock.unlock()
        }
    }

    private fun fail(before: UpdateStatus, quiet: Boolean, message: String) {
        _status.value = when {
            !quiet -> UpdateStatus.Failed(message)
            before is UpdateStatus.Available -> before
            else -> UpdateStatus.Idle
        }
    }

    private suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        val connection = open("https://api.github.com/repos/$REPO/releases/latest")
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            when (val code = connect(connection)) {
                200 -> parseRelease(JSONObject(connection.inputStream.bufferedReader().use { it.readText() }))
                404 -> null // no releases yet
                403, 429 -> throw IOException("GitHub is limiting requests. Try again in an hour")
                else -> throw IOException("GitHub returned error $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun install(release: Release, quiet: Boolean) = withContext(Dispatchers.IO) {
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(release.size)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        var committed = false
        try {
            installer.openSession(id).use { session ->
                download(release, session)
                // Opened while this was downloading: leave it for when the app is closed.
                if (quiet && visible) {
                    _status.value = UpdateStatus.Available(release.version)
                    return@withContext
                }
                _status.value = UpdateStatus.Installing(release.version)
                val result = Intent(context, InstallReceiver::class.java).putExtra(VERSION, release.version)
                val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                session.commit(
                    PendingIntent.getBroadcast(context, id, result, PendingIntent.FLAG_UPDATE_CURRENT or mutable).intentSender,
                )
                committed = true
            }
        } finally {
            if (!committed) runCatching { installer.abandonSession(id) }
        }
    }

    private fun download(release: Release, session: PackageInstaller.Session) {
        val connection = open(release.apkUrl)
        try {
            val code = connect(connection)
            if (code != 200) throw IOException("The download failed with error $code")
            val hash = MessageDigest.getInstance("SHA-256")
            var done = 0L
            session.openWrite("rc247.apk", 0, release.size).use { out ->
                connection.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        hash.update(buffer, 0, read)
                        done += read
                        _status.value = UpdateStatus.Downloading(release.version, (done * 100 / release.size).toInt())
                    }
                }
                session.fsync(out)
            }
            val sha256 = hash.digest().joinToString("") { "%02x".format(it) }
            if (done != release.size || (release.sha256 != null && sha256 != release.sha256)) {
                throw IOException("The download was damaged. Try again")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "rc247-app")
    }

    private fun connect(connection: HttpURLConnection): Int = try {
        connection.responseCode
    } catch (e: IOException) {
        throw IOException("Can't reach GitHub", e)
    }

    internal fun onResult(intent: Intent) {
        val version = intent.getStringExtra(VERSION).orEmpty()
        when (val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> _status.value = UpdateStatus.Idle
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (visible && confirm != null) {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else {
                    val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
                    runCatching { installer.abandonSession(id) }
                    needsTap(version)
                }
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> _status.value = UpdateStatus.Available(version)
            else -> {
                needsTap(version)
                val reason = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "error $code"
                if (visible) _status.value = UpdateStatus.Failed("Android didn't install it: $reason")
            }
        }
    }

    private fun needsTap(version: String) {
        prefs.edit { putString("needsTap", version) }
        _status.value = UpdateStatus.Available(version)
    }

    companion object {
        private const val REPO = "hassanaziz0012/rc247"
        private const val PERIODIC = "updates"
        private const val SOON = "update-soon"
        private const val VERSION = "version"
        private const val LOOK_EVERY_MS = 10 * 60_000L
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        @Volatile
        private var instance: Updater? = null

        fun get(context: Context): Updater = instance ?: synchronized(this) {
            instance ?: Updater(context.applicationContext).also { instance = it }
        }
    }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Updater.get(applicationContext).updateInBackground()
        return Result.success()
    }
}

/** Android reports here how an install went. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.get(context).onResult(intent)
}
