package com.tur4no.bluetoothradar

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

private const val CHANNEL = "disconnect"

internal fun notificationsOn(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

// Sin acceso a Bluetooth no hay campanitas ni avisos, aunque el interruptor quede guardado en "encendido".
internal fun bellsOn(ctx: Context) = btAccess(ctx) && ctx.getSharedPreferences("bells", 0).getBoolean("show", false)
internal fun setBellsOn(ctx: Context, on: Boolean) = ctx.getSharedPreferences("bells", 0).edit().putBoolean("show", on).apply()
internal fun hasBell(ctx: Context, address: String) = ctx.getSharedPreferences("bells", 0).getBoolean(address, false)
internal fun toggleBell(ctx: Context, address: String) =
    ctx.getSharedPreferences("bells", 0).edit().putBoolean(address, !hasBell(ctx, address)).apply()

/** Crearlo con la app abierta hace que Android 13+ pida el permiso de notificaciones. */
internal fun alertChannel(ctx: Context): NotificationManager = ctx.getSystemService(NotificationManager::class.java).apply {
    createNotificationChannel(NotificationChannel(CHANNEL, "Desconexiones", NotificationManager.IMPORTANCE_HIGH))
}

/** El sistema avisa cuando un equipo se desconecta o queda fuera de alcance: no hace falta tener nada corriendo. */
class DisconnectReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission")
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_DISCONNECTED) return
        @Suppress("DEPRECATION")
        val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
        // Al apagar el Bluetooth se desconecta todo: eso no es un olvido.
        if (!bellsOn(ctx) || !hasBell(ctx, device.address) || ctx.getSystemService(BluetoothManager::class.java).adapter?.isEnabled != true) return
        val name = runCatching { device.name }.getOrNull() ?: device.address
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        alertChannel(ctx).notify(
            device.address.hashCode(),
            Notification.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_bell).setContentTitle("$name se desconectó")
                .setContentText("Puede que te estés alejando.").setContentIntent(open).setAutoCancel(true).build(),
        )
    }
}
