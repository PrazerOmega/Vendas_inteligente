package br.com.vendasinteligentes.pix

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
import br.com.vendasinteligentes.MainActivity

/** Notificações que o próprio app mostra quando um Pix é registrado ou precisa de confirmação. */
object NotificacoesApp {

    private const val CANAL_PIX = "pix_recebidos"
    const val EXTRA_DESTINO = "destino"
    const val DESTINO_PIX = "pix"

    fun criarCanais(context: Context) {
        val canal = NotificationChannel(CANAL_PIX, "Pix recebidos", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Avisa quando um Pix é registrado na conta de um cliente ou precisa de confirmação."
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
    }

    fun podeNotificar(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun notificar(context: Context, id: Int, titulo: String, texto: String) {
        if (!podeNotificar(context)) return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_DESTINO, DESTINO_PIX)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notificacao = NotificationCompat.Builder(context, CANAL_PIX)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notificacao)
        } catch (_: SecurityException) {
            // Permissão revogada entre a checagem e o envio
        }
    }
}
