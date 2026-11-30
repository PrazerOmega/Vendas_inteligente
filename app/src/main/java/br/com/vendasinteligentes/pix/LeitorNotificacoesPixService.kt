package br.com.vendasinteligentes.pix

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import br.com.vendasinteligentes.VendasApplication
import br.com.vendasinteligentes.data.repository.ResultadoPixRecebido
import br.com.vendasinteligentes.domain.pix.NotificacaoPixParser
import br.com.vendasinteligentes.util.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Lê as notificações do app do banco. Quando chega um Pix recebido, tenta ligá-lo a uma cobrança pendente
 * e registra o pagamento sozinho se não houver dúvida.
 *
 * Só funciona depois que o usuário libera "Acesso a notificações" para o app nas configurações do Android.
 */
class LeitorNotificacoesPixService : NotificationListenerService() {

    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        // Pix que chegaram enquanto o app estava fechado continuam na bandeja
        runCatching { activeNotifications }.getOrNull()?.forEach { processar(it) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        processar(sbn)
    }

    override fun onDestroy() {
        escopo.cancel()
        super.onDestroy()
    }

    private fun processar(sbn: StatusBarNotification) {
        if (sbn.packageName !in NotificacaoPixParser.PACOTES_SUPORTADOS) return
        val extras = sbn.notification.extras
        val titulo = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val texto = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()

        val pix = NotificacaoPixParser.interpretar(titulo, texto) ?: return
        val momento = sbn.notification.`when`.takeIf { it > 0 } ?: sbn.postTime
        // A mesma notificação pode ser entregue de novo (atualização, reconexão do serviço)
        val chave = "${sbn.packageName}|${sbn.key}|$momento|${pix.valorCentavos}"
        val textoCompleto = listOfNotNull(titulo, texto).joinToString(" — ")

        val app = application as VendasApplication
        escopo.launch {
            try {
                val resultado = app.pixRepository.processarNotificacao(pix, chave, textoCompleto, momento)
                avisar(resultado)
            } catch (e: Exception) {
                Log.e(TAG, "Falha ao processar Pix recebido", e)
            }
        }
    }

    private fun avisar(resultado: ResultadoPixRecebido) {
        when (resultado) {
            is ResultadoPixRecebido.Registrado -> {
                val c = resultado.cobranca
                val referencia = c.cobranca.vendaId?.let { "Venda #$it" } ?: "dívida total"
                NotificacoesApp.notificar(
                    this, c.cobranca.id.toInt(),
                    "Pix registrado: ${c.cliente.nome}",
                    "${Formatters.formatarMoeda(c.cobranca.valorCentavos)} lançado na conta ($referencia)."
                )
            }
            is ResultadoPixRecebido.AguardandoEscolha -> {
                val p = resultado.pix
                NotificacoesApp.notificar(
                    this, ID_BASE_AGUARDANDO + p.id.toInt(),
                    "Pix de ${Formatters.formatarMoeda(p.valorCentavos)} precisa de confirmação",
                    "Há ${resultado.candidatas.size} cobranças possíveis" +
                        (p.nomePagador?.let { " (pagador: $it)" } ?: "") + ". Toque para escolher."
                )
            }
            is ResultadoPixRecebido.SemCobranca, ResultadoPixRecebido.JaProcessado -> Unit
        }
    }

    companion object {
        private const val TAG = "LeitorPix"
        private const val ID_BASE_AGUARDANDO = 1_000_000

        fun acessoLiberado(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun componente(context: Context) = ComponentName(context, LeitorNotificacoesPixService::class.java)
    }
}
