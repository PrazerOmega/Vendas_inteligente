package br.com.vendasinteligentes.data.local.model

import java.util.Calendar

/** Uma saída de produto: em qual venda, quando, quantas unidades e para quem. */
data class VendaDeProduto(
    val produtoId: Long,
    val vendaId: Long,
    val dataHora: Long,
    val quantidade: Int,
    val valorTotalCentavos: Long,
    val nomeCliente: String,
    /** O item saiu pelo preço de promoção. */
    val emPromocao: Boolean = false
)

/** Resumo de vendas de um produto para a tela de estoque. */
data class ResumoVendasProduto(
    val totalVendido: Int,
    val ultimaVenda: Long?,
    val vendas: List<VendaDeProduto>
) {
    /** Vendas agrupadas por mês (mais recente primeiro), com o total de cada mês. */
    fun porMes(): List<MesDeVendas> = vendas
        .groupBy { MesDeVendas.chave(it.dataHora) }
        .map { (chave, lista) ->
            MesDeVendas(
                ano = chave / 12,
                mes = chave % 12,
                unidades = lista.sumOf { it.quantidade },
                valorCentavos = lista.sumOf { it.valorTotalCentavos },
                vendas = lista.sortedByDescending { it.dataHora }
            )
        }
        .sortedByDescending { it.ano * 12 + it.mes }

    /** Unidades vendidas no mesmo mês de [agora]. */
    fun vendidosNoMes(agora: Long = System.currentTimeMillis()): Int {
        val chave = MesDeVendas.chave(agora)
        return vendas.filter { MesDeVendas.chave(it.dataHora) == chave }.sumOf { it.quantidade }
    }

    companion object {
        val VAZIO = ResumoVendasProduto(0, null, emptyList())

        /** Agrupa por produto; [vendas] deve vir da mais recente para a mais antiga. */
        fun porProduto(vendas: List<VendaDeProduto>): Map<Long, ResumoVendasProduto> =
            vendas.groupBy { it.produtoId }.mapValues { (_, lista) ->
                ResumoVendasProduto(
                    totalVendido = lista.sumOf { it.quantidade },
                    ultimaVenda = lista.maxOf { it.dataHora },
                    vendas = lista.sortedByDescending { it.dataHora }
                )
            }
    }
}

/** Um mês do histórico de vendas de um produto. [mes] vai de 0 (janeiro) a 11. */
data class MesDeVendas(
    val ano: Int,
    val mes: Int,
    val unidades: Int,
    val valorCentavos: Long,
    val vendas: List<VendaDeProduto>
) {
    companion object {
        fun chave(dataHora: Long): Int {
            val c = Calendar.getInstance().apply { timeInMillis = dataHora }
            return c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH)
        }
    }
}
