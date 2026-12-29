package dev.clonni.app.local

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// Android exige instalar la base y todos sus splits en una sola operación.
internal suspend fun installSplits(context: Context, copy: BuiltCopy) {
    val installer = context.packageManager.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(copy.pkg)
        setSize(copy.files.sumOf { it.length() })
        if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
    }
    val action = "${context.packageName}.INSTALL.${copy.pkg}"
    val results = Channel<Intent>(Channel.BUFFERED)
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == action) results.trySend(intent)
        }
    }
    ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
    try {
        withContext(Dispatchers.IO) {
            val id = installer.createSession(params)
            try {
                installer.openSession(id).use { session ->
                    for (file in copy.files) {
                        session.openWrite(file.name, 0, file.length()).use { stream ->
                            file.inputStream().use { it.copyTo(stream) }
                            session.fsync(stream)
                        }
                    }
                    val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    val callback = PendingIntent.getBroadcast(context, id,
                        Intent(action).setPackage(context.packageName), flags)
                    session.commit(callback.intentSender)
                }
            } catch (failure: Throwable) {
                runCatching { installer.abandonSession(id) }
                throw failure
            }
        }
        while (true) {
            val result = withTimeoutOrNull(180_000) { results.receive() }
                ?: error("Android no respondió. Pulsa Actualizar para verificar la instalación.")
            when (result.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_SUCCESS -> return
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val prompt = requireNotNull(result.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
                    context.startActivity(prompt)
                }
                PackageInstaller.STATUS_FAILURE_ABORTED -> error("Instalación cancelada.")
                else -> error(result.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    ?: "Android rechazó la instalación.")
            }
        }
    } finally {
        context.unregisterReceiver(receiver)
        results.close()
    }
}
