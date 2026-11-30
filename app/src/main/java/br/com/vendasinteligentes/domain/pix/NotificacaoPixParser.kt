package br.com.vendasinteligentes.domain.pix

import br.com.vendasinteligentes.util.Formatters

/** Pix recebido extraído do texto de uma notificação do banco. */
data class NotificacaoPix(
    val valorCentavos: Long,
    val nomePagador: String?
)

/**
 * Lê notificações de Pix recebido do Nubank, por exemplo:
 * - "Transferência recebida" / "Você recebeu uma transferência de R$ 10,50 de Fulano de Tal."
 * - "Pix recebido" / "Você recebeu um Pix de R$ 1.250,00 de FULANO."
 *
 * Notificações de Pix enviado, agendado, devolvido ou estornado são ignoradas.
 */
object NotificacaoPixParser {

    /** Pacotes dos apps de banco cujas notificações são lidas. */
    val PACOTES_SUPORTADOS = setOf(
        "com.nu.production" // Nubank
    )

    private val regexValor = Regex("""R\$\s*(\d{1,3}(?:\.\d{3})+|\d+),(\d{2})""")
    private val regexNome = Regex("""^\s*(?:de|do|da)\s+([^\n.,!;]+)""", RegexOption.IGNORE_CASE)
    private val palavrasExcluidas = listOf("enviou", "enviad", "agendad", "devolu", "estorn", "cancelad", "nao foi", "falhou")

    fun interpretar(titulo: String?, texto: String?): NotificacaoPix? {
        val completo = listOfNotNull(titulo, texto).joinToString("\n").trim()
        if (completo.isEmpty()) return null

        val norm = Formatters.normalizarTexto(completo)
        val ehRecebimento = norm.contains("receb")
        val ehPix = norm.contains("pix") || norm.contains("transferencia")
        if (!ehRecebimento || !ehPix) return null
        if (palavrasExcluidas.any { norm.contains(it) }) return null

        // Procura o valor no corpo primeiro (o título raramente tem valor)
        val fonte = texto?.takeIf { regexValor.containsMatchIn(it) } ?: completo
        val matchValor = regexValor.find(fonte) ?: return null
        val reais = matchValor.groupValues[1].replace(".", "").toLongOrNull() ?: return null
        val centavos = matchValor.groupValues[2].toLong()
        val valorCentavos = reais * 100 + centavos
        if (valorCentavos <= 0) return null

        val depoisDoValor = fonte.substring(matchValor.range.last + 1)
        val nome = regexNome.find(depoisDoValor)?.groupValues?.get(1)
            ?.trim()
            ?.replace(Regex("""\s+"""), " ")
            ?.takeIf { it.length >= 2 && it.any { c -> c.isLetter() } }

        return NotificacaoPix(valorCentavos, nome)
    }
}
