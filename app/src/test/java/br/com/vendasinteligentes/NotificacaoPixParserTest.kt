package br.com.vendasinteligentes

import br.com.vendasinteligentes.domain.pix.NotificacaoPix
import br.com.vendasinteligentes.domain.pix.NotificacaoPixParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificacaoPixParserTest {

    @Test
    fun transferenciaRecebida_comNome() {
        val r = NotificacaoPixParser.interpretar(
            "Transferência recebida",
            "Você recebeu uma transferência de R$ 10,50 de Wellington Souza."
        )
        assertEquals(NotificacaoPix(1050, "Wellington Souza"), r)
    }

    @Test
    fun pixRecebido_valorComMilhar() {
        val r = NotificacaoPixParser.interpretar("Pix recebido", "Você recebeu um Pix de R$ 1.250,00 de MARIA DA SILVA")
        assertEquals(NotificacaoPix(125000, "MARIA DA SILVA"), r)
    }

    @Test
    fun semNomeDoPagador() {
        val r = NotificacaoPixParser.interpretar("Pix recebido", "Você recebeu R$ 7,00 via Pix.")
        assertEquals(NotificacaoPix(700, null), r)
    }

    @Test
    fun ignoraPixEnviadoEAgendado() {
        assertNull(NotificacaoPixParser.interpretar("Pix enviado", "Você enviou R$ 10,00 para Fulano."))
        assertNull(NotificacaoPixParser.interpretar("Pix agendado", "Pix de R$ 10,00 agendado, será recebido amanhã."))
        assertNull(NotificacaoPixParser.interpretar("Pix devolvido", "Você recebeu a devolução de um Pix de R$ 5,00."))
    }

    @Test
    fun ignoraNotificacoesQueNaoSaoPix() {
        assertNull(NotificacaoPixParser.interpretar("Compra aprovada", "Compra de R$ 30,00 aprovada em PADARIA."))
        assertNull(NotificacaoPixParser.interpretar("Fatura", "Sua fatura de R$ 300,00 fecha amanhã."))
        assertNull(NotificacaoPixParser.interpretar("Pix recebido", "Você recebeu um Pix."))
        assertNull(NotificacaoPixParser.interpretar(null, null))
    }
}
