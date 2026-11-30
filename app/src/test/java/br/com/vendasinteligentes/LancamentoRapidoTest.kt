package br.com.vendasinteligentes

import br.com.vendasinteligentes.data.local.entity.Cliente
import br.com.vendasinteligentes.data.local.entity.Produto
import br.com.vendasinteligentes.domain.parser.ItemInterpretado
import br.com.vendasinteligentes.domain.parser.LancamentoRapido
import br.com.vendasinteligentes.domain.parser.LivroCaixaParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LancamentoRapidoTest {

    private val amendoim90 = Produto(id = 1, nome = "Amendoim", variante = "90g",
        custoAquisicaoCentavos = 150, precoVendaCentavos = 300, estoqueAtual = 10)
    private val amendoim200 = Produto(id = 2, nome = "Amendoim", variante = "200g",
        custoAquisicaoCentavos = 300, precoVendaCentavos = 600, estoqueAtual = 10)
    private val monster = Produto(id = 3, nome = "monster",
        custoAquisicaoCentavos = 800, precoVendaCentavos = 1200, estoqueAtual = 5)
    private val produtos = listOf(amendoim90, amendoim200, monster)
    private val clientes = listOf(Cliente(id = 1, nome = "Fulano"))

    private fun interpretar(linha: String) = LivroCaixaParser.interpretar(linha, produtos, clientes)

    @Test
    fun compra_geraLinhaQueOParserEntendeComOProdutoEscolhido() {
        val linha = LancamentoRapido.linhaCompra("Fulano", 2, amendoim200)!!
        assertEquals("Fulano comprou 2 Amendoim 200g", linha)
        val r = interpretar(linha)
        assertTrue(r.erros.toString(), r.valido)
        val compra = r.itens.single() as ItemInterpretado.Compra
        assertEquals(2L, compra.produto.id)
        assertEquals(1200L, compra.valorTotalCentavos)
    }

    @Test
    fun compra_produtoSemVariante() {
        val r = interpretar(LancamentoRapido.linhaCompra("Fulano", 1, monster)!!)
        assertEquals(3L, (r.itens.single() as ItemInterpretado.Compra).produto.id)
    }

    @Test
    fun pagamento_geraLinhaQueOParserEntende() {
        assertEquals("Fulano me pagou 10", LancamentoRapido.linhaPagamento("Fulano", 1000))
        val linha = LancamentoRapido.linhaPagamento(" Fulano ", 1050)!!
        assertEquals("Fulano me pagou 10,50", linha)
        val pg = interpretar(linha).itens.single() as ItemInterpretado.Pagamento
        assertEquals(1050L, pg.valorCentavos)
        assertEquals("Fulano me pagou 0,05", LancamentoRapido.linhaPagamento("Fulano", 5))
    }

    @Test
    fun camposInvalidos_naoGeramLinha() {
        assertNull(LancamentoRapido.linhaCompra(" ", 1, monster))
        assertNull(LancamentoRapido.linhaCompra("Fulano", 0, monster))
        assertNull(LancamentoRapido.linhaPagamento("Fulano", 0))
    }

    @Test
    fun acrescentar_colocaNaProximaLinha() {
        assertEquals("a", LancamentoRapido.acrescentar("", "a"))
        assertEquals("x\na", LancamentoRapido.acrescentar("x\n\n", "a"))
    }

    @Test
    fun removerLinha_tiraSoALinhaEscolhida() {
        val texto = "a comprou 1 monster\nb me pagou 5\nc comprou 2 monster"
        assertEquals("a comprou 1 monster\nc comprou 2 monster",
            LancamentoRapido.removerLinha(texto, 2, "b me pagou 5"))
        assertEquals("b me pagou 5\nc comprou 2 monster",
            LancamentoRapido.removerLinha(texto, 1, "a comprou 1 monster"))
    }

    @Test
    fun removerLinha_textoMudou_naoRemove() {
        assertNull(LancamentoRapido.removerLinha("a comprou 1 monster", 1, "a comprou 2 monster"))
        assertNull(LancamentoRapido.removerLinha("a comprou 1 monster", 3, "x"))
    }

    @Test
    fun removerLinha_numeracaoBateComOParser() {
        val texto = "Fulano comprou 1 monster\n\nFulano me pagou 5"
        val pg = LivroCaixaParser.interpretar(texto, produtos, clientes).itens[1]
        assertEquals("Fulano comprou 1 monster\n",
            LancamentoRapido.removerLinha(texto, pg.linhaNumero, pg.textoOriginal))
    }
}
