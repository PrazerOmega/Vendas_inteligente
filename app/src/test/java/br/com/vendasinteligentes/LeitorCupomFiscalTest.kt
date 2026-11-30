package br.com.vendasinteligentes

import br.com.vendasinteligentes.data.local.entity.PalavraChaveProduto
import br.com.vendasinteligentes.data.local.entity.Produto
import br.com.vendasinteligentes.domain.compra.LeitorCupomFiscal
import br.com.vendasinteligentes.domain.compra.TrechoOcr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeitorCupomFiscalTest {

    private val cupomLinhaUnica = """
        SENDAS DISTRIBUIDORA S/A
        CNPJ: 06.057.223/0001-71 IE: 123456789
        AV. EXEMPLO, 100 - SAO PAULO
        DOCUMENTO AUXILIAR DA NOTA FISCAL DE CONSUMIDOR ELETRONICA
        # CODIGO DESCRICAO QTD UN VL UNIT VL TOTAL
        001 7894900011517 REFRIG COCA COLA 2L 6 UN X 8,99 53,94 F
        002 7896004400013 CHOC TRENTO 32G 30 UN X 1,49 44,70
        003 7891000100103 BANANA PRATA KG 1,250 KG X 5,98 7,48
        QTD. TOTAL DE ITENS 3
        VALOR TOTAL R$ 106,12
        Cartao de Credito 106,12
        NFC-e n 000123456 Serie 001 27/11/2026 14:32:10
    """.trimIndent().lines()

    private val cupomDuasLinhas = """
        ATACADAO S.A.
        CNPJ 75.315.333/0001-09
        001 7894900011517 REFRIGERANTE COCA-COLA 2L
        6 UN X 8,99 53,94
        002 7896004400013 CHOCOLATE TRENTO 32G
        1 UN X 1.049,00 1.049,00
        TOTAL R$ 1.102,94
    """.trimIndent().lines()

    @Test
    fun cupomComItemEmUmaLinha() {
        val cupom = LeitorCupomFiscal.interpretar(cupomLinhaUnica)
        assertEquals(3, cupom.itens.size)

        val coca = cupom.itens[0]
        assertEquals("Refrig Coca Cola 2l", coca.descricao)
        assertEquals(6.0, coca.quantidade, 0.0)
        assertEquals(899L, coca.valorUnitarioCentavos)
        assertEquals(5394L, coca.valorTotalCentavos)

        assertEquals(4470L, cupom.itens[1].valorTotalCentavos)

        val banana = cupom.itens[2]
        assertEquals(1.25, banana.quantidade, 0.0001)
        assertTrue(banana.quantidadeFracionada)
        assertEquals(1, banana.quantidadeInteira)
        assertEquals(748L, banana.valorTotalCentavos)

        assertEquals(10612L, cupom.totalCentavos)
        assertEquals(true, cupom.totalConfere)
        assertEquals("Sendas Distribuidora S/a", cupom.fornecedor)
        assertEquals("27/11/2026", cupom.data)
        assertEquals("000123456", cupom.numero)
    }

    @Test
    fun cupomComItemEmDuasLinhasEMilhar() {
        val cupom = LeitorCupomFiscal.interpretar(cupomDuasLinhas)
        assertEquals(listOf("Refrigerante Coca-cola 2l", "Chocolate Trento 32g"), cupom.itens.map { it.descricao })
        assertEquals(listOf(6, 1), cupom.itens.map { it.quantidadeInteira })
        assertEquals(104900L, cupom.itens[1].valorTotalCentavos)
        assertEquals(110294L, cupom.totalCentavos)
        assertEquals(true, cupom.totalConfere)
    }

    @Test
    fun totalDiferenteDaSoma_avisa() {
        val cupom = LeitorCupomFiscal.interpretar(listOf(
            "001 123456 AGUA MINERAL 500ML 2 UN X 1,50 3,00",
            "VALOR TOTAL R$ 10,00"
        ))
        assertEquals(false, cupom.totalConfere)
    }

    @Test
    fun textoSemItens_naoInventaNada() {
        val cupom = LeitorCupomFiscal.interpretar(listOf("Ola mundo", "nada aqui 123"))
        assertTrue(cupom.itens.isEmpty())
        assertNull(cupom.totalCentavos)
    }

    @Test
    fun montarLinhas_juntaColunasPelaAltura() {
        // O OCR devolve a descrição e os valores como blocos separados, na mesma altura
        val trechos = listOf(
            TrechoOcr("6 UN X 8,99 53,94", 600, 102, 900, 122),
            TrechoOcr("001 789 COCA COLA 2L", 10, 100, 400, 120),
            TrechoOcr("002 789 TRENTO 32G", 10, 140, 400, 160),
            TrechoOcr("1 UN X 1,49 1,49", 600, 141, 900, 161),
        )
        assertEquals(
            listOf("001 789 COCA COLA 2L 6 UN X 8,99 53,94", "002 789 TRENTO 32G 1 UN X 1,49 1,49"),
            LeitorCupomFiscal.montarLinhas(trechos)
        )
    }

    private fun produto(id: Long, nome: String, variante: String? = null) =
        Produto(id = id, nome = nome, variante = variante, custoAquisicaoCentavos = 0, precoVendaCentavos = 0, estoqueAtual = 0)

    @Test
    fun associarProduto_aceitaAbreviacaoEVariante() {
        val produtos = listOf(
            produto(1, "Coca-Cola", "2L"),
            produto(2, "Coca-Cola", "350ml"),
            produto(3, "Trento", "chocolate"),
            produto(4, "Trento", "chocolate branco"),
            produto(5, "monster")
        )
        assertEquals(1L, LeitorCupomFiscal.associarProduto("Refrig Coca Cola 2l", produtos)?.id)
        assertEquals(3L, LeitorCupomFiscal.associarProduto("Choc Trento 32g", produtos)?.id)
        assertEquals(4L, LeitorCupomFiscal.associarProduto("Trento Choc Branco 32g", produtos)?.id)
        assertEquals(5L, LeitorCupomFiscal.associarProduto("Energetico Monster 473ml", produtos)?.id)
    }

    @Test
    fun associarProduto_naDuvidaNaoAssocia() {
        val produtos = listOf(produto(1, "Coca-Cola", "2L"), produto(2, "Coca-Cola", "350ml"))
        // Nem 2L nem 350ml aparecem: não dá para saber qual é
        assertNull(LeitorCupomFiscal.associarProduto("Refrig Coca Cola 600ml", produtos))
        assertNull(LeitorCupomFiscal.associarProduto("Sabao em po", produtos))
        assertFalse(LeitorCupomFiscal.associarProduto("Cola Branca", listOf(produto(1, "Coca-Cola"))) != null)
    }

    private fun palavra(termo: String, produtoId: Long) = PalavraChaveProduto(
        termo = termo, termoNormalizado = LeitorCupomFiscal.normalizarTermo(termo), produtoId = produtoId)

    @Test
    fun palavraChave_temPrioridadeSobreOReconhecimentoAutomatico() {
        val produtos = listOf(produto(1, "Refrigerante"), produto(2, "Coca-Cola", "2L"), produto(3, "Sabonete"))
        // Sem palavra-chave, "Pinho Sol" não bate com nada
        assertNull(LeitorCupomFiscal.associarProduto("Desinf Pinho Sol 1l", produtos))
        val chaves = listOf(palavra("PINHO SOL", 3), palavra("Refrig", 1))
        assertEquals(3L, LeitorCupomFiscal.associarProduto("Desinf Pinho Sol 1l", produtos, chaves)?.id)
        // "refrig" ligaria ao Refrigerante, mas a palavra-chave mais específica vence
        val maisEspecifica = chaves + palavra("refrig coca", 2)
        assertEquals(2L, LeitorCupomFiscal.associarProduto("Refrig Coca Cola 2l", produtos, maisEspecifica)?.id)
        assertEquals(1L, LeitorCupomFiscal.associarProduto("Refrig Guarana 2l", produtos, maisEspecifica)?.id)
    }

    @Test
    fun palavraChave_precisaDaPalavraInteira_eIgnoraAcentoEPontuacao() {
        val produtos = listOf(produto(1, "Sabão"), produto(2, "Leite"))
        val chaves = listOf(palavra("Sabão em Pó", 1), palavra("LT", 2))
        assertEquals("sabao em po", LeitorCupomFiscal.normalizarTermo(" Sabão  em Pó. "))
        assertEquals(1L, LeitorCupomFiscal.associarProduto("SABAO EM PO OMO 1KG", produtos, chaves)?.id)
        // "lt" não pode bater dentro de "ULTRA"
        assertNull(LeitorCupomFiscal.associarProduto("Detergente Ultra", produtos, chaves))
        assertEquals(2L, LeitorCupomFiscal.associarProduto("Leite Integral 1 lt", produtos, chaves)?.id)
    }

    @Test
    fun valoresQuebradosPeloOcr_saoJuntados() {
        // Texto exatamente como o leitor do celular devolveu numa foto de teste
        val cupom = LeitorCupomFiscal.interpretar("""
            MERCADO TESTE LTDA
            CNPJ: 00.000.000/0001 -00
            001 7898000000042 BEB ENERG 473ML
            2 UN X 9,00 18,00
            002 7898000000059 SABAO PO 1KG
            1 UN X 12, 00 12,00
            003 7898000000066 SAL REFINADO 1KG
            3 UN X 2,5O 7,5O
            VALOR TOTAL R$ 37,50
            Emissao 27/11/2026 18:00: 00
        """.trimIndent().lines())
        assertEquals(listOf("Beb Energ 473ml", "Sabao Po 1kg", "Sal Refinado 1kg"), cupom.itens.map { it.descricao })
        assertEquals(listOf(1800L, 1200L, 750L), cupom.itens.map { it.valorTotalCentavos })
        assertEquals(true, cupom.totalConfere)
    }
}
