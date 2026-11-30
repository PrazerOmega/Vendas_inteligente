package br.com.vendasinteligentes

import br.com.vendasinteligentes.data.local.model.ResumoVendasProduto
import br.com.vendasinteligentes.data.local.model.VendaDeProduto
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class HistoricoProdutoTest {

    private fun data(ano: Int, mes: Int, dia: Int): Long =
        Calendar.getInstance().apply { clear(); set(ano, mes, dia, 12, 0) }.timeInMillis

    private fun venda(id: Long, dataHora: Long, qtd: Int) =
        VendaDeProduto(produtoId = 1, vendaId = id, dataHora = dataHora, quantidade = qtd,
            valorTotalCentavos = qtd * 1200L, nomeCliente = "Cliente $id")

    private val resumo = ResumoVendasProduto.porProduto(listOf(
        venda(1, data(2026, Calendar.SEPTEMBER, 3), 2),
        venda(2, data(2026, Calendar.NOVEMBER, 24), 1),
        venda(3, data(2026, Calendar.NOVEMBER, 27), 3),
        venda(4, data(2025, Calendar.NOVEMBER, 10), 5) // mesmo mês, outro ano
    ))[1L]!!

    @Test
    fun porMes_agrupaSomaEOrdenaDoMaisRecente() {
        val meses = resumo.porMes()
        assertEquals(listOf(2026 to Calendar.NOVEMBER, 2026 to Calendar.SEPTEMBER, 2025 to Calendar.NOVEMBER),
            meses.map { it.ano to it.mes })
        assertEquals(4, meses[0].unidades)
        assertEquals(4800L, meses[0].valorCentavos)
        assertEquals(listOf(3L, 2L), meses[0].vendas.map { it.vendaId })
        assertEquals(5, meses[2].unidades)
    }

    @Test
    fun vendidosNoMes_contaSoOMesAtual() {
        assertEquals(4, resumo.vendidosNoMes(data(2026, Calendar.NOVEMBER, 30)))
        assertEquals(0, resumo.vendidosNoMes(data(2026, Calendar.DECEMBER, 1)))
        assertEquals(11, resumo.totalVendido)
    }
}
