package br.com.vendasinteligentes.domain.pix

import br.com.vendasinteligentes.data.local.model.CobrancaComCliente
import br.com.vendasinteligentes.util.Formatters

/**
 * Decide a qual cobrança pendente um Pix recebido pertence.
 * Só retorna [Resultado.Unica] quando não há dúvida; nos demais casos o usuário escolhe.
 */
object ConciliadorPix {

    sealed class Resultado {
        data class Unica(val cobranca: CobrancaComCliente) : Resultado()
        data class Ambigua(val candidatas: List<CobrancaComCliente>) : Resultado()
        object Nenhuma : Resultado()
    }

    fun conciliar(
        valorCentavos: Long,
        nomePagador: String?,
        dataHoraRecebimento: Long,
        pendentes: List<CobrancaComCliente>
    ): Resultado {
        // Uma notificação anterior à cobrança não pode ser o pagamento dela
        val mesmoValor = pendentes.filter {
            it.cobranca.valorCentavos == valorCentavos && it.cobranca.dataHoraCriacao <= dataHoraRecebimento
        }
        if (mesmoValor.isEmpty()) return Resultado.Nenhuma

        if (nomePagador.isNullOrBlank()) {
            return if (mesmoValor.size == 1) Resultado.Unica(mesmoValor.first()) else Resultado.Ambigua(mesmoValor)
        }

        val compativeis = mesmoValor.filter { nomesCompativeis(it.cliente.nome, nomePagador) }
        return when {
            compativeis.size == 1 -> Resultado.Unica(compativeis.first())
            compativeis.size > 1 -> Resultado.Ambigua(compativeis)
            // O banco informou um nome que não bate com nenhum cliente: pode ser outra pessoa pagando
            else -> Resultado.Ambigua(mesmoValor)
        }
    }

    /** O primeiro nome do cliente precisa aparecer no nome de quem pagou. */
    fun nomesCompativeis(nomeCliente: String, nomePagador: String): Boolean {
        val tokensCliente = Formatters.normalizarNomeCliente(nomeCliente).split(" ").filter { it.isNotBlank() }
        val tokensPagador = Formatters.normalizarNomeCliente(nomePagador).split(" ").filter { it.isNotBlank() }
        val primeiro = tokensCliente.firstOrNull() ?: return false
        return primeiro in tokensPagador
    }
}
