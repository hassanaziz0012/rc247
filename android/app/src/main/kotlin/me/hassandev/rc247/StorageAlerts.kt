package me.hassandev.rc247

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Every 6 hours, looks at each paired computer's disks and warns about the ones that are nearly full. */
object StorageAlerts {
    /** The computer a tapped warning is about. */
    const val HOST = "storage-host"
    private const val CHANNEL = "storage"
    private const val WORK = "storage-alerts"

    fun schedule(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<StorageWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    fun allowed(context: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Replaces the computer's last warning, or takes it away once there is room again. */
    @SuppressLint("MissingPermission")
    fun show(context: Context, computer: Computer, disks: List<Disk>) {
        val manager = NotificationManagerCompat.from(context)
        val text = warning(disks)
        if (text == null) {
            manager.cancel(computer.host, 1)
            return
        }
        if (!allowed(context)) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Low storage", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = Intent(context, MainActivity::class.java)
            .setAction("storage:${computer.host}") // keeps each computer's intent apart
            .putExtra(HOST, computer.host)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        manager.notify(
            computer.host, 1,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_storage)
                .setContentTitle("${computer.name} is running out of storage")
                .setContentText(text)
                .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build(),
        )
    }
}

/** What to say about the disks that are low, or null if none is. */
fun warning(disks: List<Disk>): String? = disks.filter { it.low }
    .joinToString("\n") { "${it.name}: ${formatSize(it.free)} left of ${formatSize(it.total)}" }
    .ifEmpty { null }

class StorageWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        ComputerStore(applicationContext).load().forEach { computer ->
            try {
                StorageAlerts.show(applicationContext, computer, Agent(computer).stats().disks)
            } catch (_: AgentException) {
                // Off, away or not updated yet: look again next time.
            }
        }
        return Result.success()
    }
}
