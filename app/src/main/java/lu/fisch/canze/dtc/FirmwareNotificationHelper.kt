package lu.fisch.canze.dtc

import android.Manifest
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
import lu.fisch.canze.R
import lu.fisch.canze.activities.MainActivity
import java.util.Locale

object FirmwareNotificationHelper {

    private const val CHANNEL_ID = "canze_firmware_updates"
    private const val NOTIFICATION_ID = 2301

    fun notifyFirmwareChanges(context: Context, changes: List<FirmwareChangeEvent>) {
        if (changes.isEmpty()) return
        val appContext = context.applicationContext

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel(appContext)

        val isCs = Locale.getDefault().language.startsWith("cs")
        val title = if (isCs) {
            if (changes.size == 1) {
                "Změna firmwaru: ${changes.first().ecu}"
            } else {
                "Zjištěna změna firmwaru (${changes.size} ECU)"
            }
        } else {
            if (changes.size == 1) {
                "Firmware updated: ${changes.first().ecu}"
            } else {
                "Firmware updates detected (${changes.size} ECUs)"
            }
        }

        val lines = changes.map { ev ->
            val diff = ev.diffParts().joinToString(", ") { (label, oldVal, newVal) ->
                "$label: ${oldVal.ifBlank { "--" }} → ${newVal.ifBlank { "--" }}"
            }
            "${ev.ecu}: $diff"
        }
        val body = lines.joinToString("\n")

        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.ui_diag_fw_notif_channel),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.ui_diag_fw_notif_channel_desc)
        }
        nm.createNotificationChannel(channel)
    }
}
