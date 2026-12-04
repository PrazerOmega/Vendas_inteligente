package br.com.vendasinteligentes

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import br.com.vendasinteligentes.data.local.AppDatabase
import br.com.vendasinteligentes.data.local.entity.Produto
import br.com.vendasinteligentes.data.local.entity.StatusCobranca
import br.com.vendasinteligentes.data.local.entity.StatusPixRecebido
import br.com.vendasinteligentes.data.local.entity.TipoMovimentacao
import br.com.vendasinteligentes.data.repository.PixRepository
import br.com.vendasinteligentes.data.repository.ResultadoPixRecebido
import br.com.vendasinteligentes.data.repository.VendasRepository
import br.com.vendasinteligentes.domain.parser.LivroCaixaParser
import br.com.vendasinteligentes.domain.pix.NotificacaoPix
import br.com.vendasinteligentes.domain.pix.PixConfig
import br.com.vendasinteligentes.domain.pix.TipoChavePix
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class PixRepositoryTest {

    private lateinit var database: AppDatabase
    private lateinit var vendas: VendasRepository
    private lateinit var pix: PixRepository
    private var config: PixConfig? = PixConfig(TipoChavePix.CPF_CNPJ, "123.456.789-01", "Moambas JDR", "Manaus")
    private var chaveSeq = 0

    @Before
    fun setup() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        vendas = VendasRepository(database)
        pix = PixRepository(database, { config })
        vendas.salvarProduto(Produto(nome = "Amendoim", variante = null, custoAquisicaoCentavos = 100, precoVendaCentavos = 350, estoqueAtual = 100))
        vendas.salvarProduto(Produto(nome = "Refrigerante", variante = null, custoAquisicaoCentavos = 200, precoVendaCentavos = 500, estoqueAtual = 100))
    }

    @After
    fun tearDown() = database.close()

    private suspend fun lancar(texto: String) {
        val r = LivroCaixaParser.interpretar(texto, vendas.getProdutosSync(), vendas.getClientesSync())
        assertTrue("Erros no texto: ${r.erros}", r.erros.isEmpty())
        vendas.confirmarOperacoes(r.itens).getOrThrow()
    }

    private suspend fun clienteId(nome: String) = vendas.getClientesSync().first { it.nome == nome }.id

    private suspend fun extrato(nome: String) = vendas.getExtratoCliente(clienteId(nome)).first()

    private suspend fun vendaIds(nome: String) = extrato(nome).mapNotNull { it.movimentacao.vendaId }.sorted()

    private suspend fun saldo(nome: String) = vendas.getClienteComSaldo(clienteId(nome)).first()!!.saldoCentavos

    private suspend fun receber(valor: Long, nome: String?, momento: Long = System.currentTimeMillis() + 1_000) =
        pix.processarNotificacao(NotificacaoPix(valor, nome), "chave-${chaveSeq++}", "texto", momento)

    @Test
    fun pixDeUmaVenda_registraPagamentoSozinhoEMarcaVendaPaga() = runTest {
        lancar("Ana comprou 2 amendoins")
        lancar("Ana comprou 1 refrigerante")
        val (vendaAmendoim, vendaRefri) = vendaIds("Ana")

        val cobrancaId = pix.gerarCobrancaVenda(vendaAmendoim)
        val cobranca = pix.observarCobranca(cobrancaId).first()!!.cobranca
        assertEquals(700L, cobranca.valorCentavos)
        assertTrue(cobranca.payload.contains("5404" + "7.00"))
        assertTrue(cobranca.txid.startsWith("VENDA$vendaAmendoim"))

        val r = receber(700, "ANA PAULA SOUZA")
        assertTrue(r is ResultadoPixRecebido.Registrado)

        assertEquals(StatusCobranca.PAGA, pix.observarCobranca(cobrancaId).first()!!.cobranca.status)
        assertEquals(-500L, saldo("Ana")) // ainda deve o refrigerante
        val linhas = extrato("Ana").associateBy { it.movimentacao.vendaId }
        assertNotNull(linhas[vendaAmendoim]!!.vendaPagaEm)
        assertNull(linhas[vendaRefri]!!.vendaPagaEm)
        assertTrue(extrato("Ana").any { it.movimentacao.descricao == "Pix recebido (Venda #$vendaAmendoim)" })
    }

    @Test
    fun mesmaNotificacaoDuasVezes_naoLancaEmDobro() = runTest {
        lancar("Ana comprou 2 amendoins")
        pix.gerarCobrancaVenda(vendaIds("Ana").first())
        val momento = System.currentTimeMillis() + 1_000

        val primeira = pix.processarNotificacao(NotificacaoPix(700, null), "nubank|1", "t", momento)
        val repetida = pix.processarNotificacao(NotificacaoPix(700, null), "nubank|1", "t", momento)

        assertTrue(primeira is ResultadoPixRecebido.Registrado)
        assertEquals(ResultadoPixRecebido.JaProcessado, repetida)
        assertEquals(0L, saldo("Ana"))
    }

    @Test
    fun gerarDuasVezesParaMesmaVenda_reaproveitaCobranca() = runTest {
        lancar("Ana comprou 2 amendoins")
        val venda = vendaIds("Ana").first()
        assertEquals(pix.gerarCobrancaVenda(venda), pix.gerarCobrancaVenda(venda))
    }

    @Test
    fun doisClientesComMesmoValor_semNome_aguardaEscolhaEDepoisResolve() = runTest {
        lancar("Ana comprou 2 amendoins")
        lancar("Bruno comprou 2 amendoins")
        pix.gerarCobrancaVenda(vendaIds("Ana").first())
        val cobrancaBruno = pix.gerarCobrancaVenda(vendaIds("Bruno").first())

        val r = receber(700, null)
        assertTrue(r is ResultadoPixRecebido.AguardandoEscolha)
        r as ResultadoPixRecebido.AguardandoEscolha
        assertEquals(2, r.candidatas.size)
        assertEquals(-700L, saldo("Ana"))
        assertEquals(-700L, saldo("Bruno"))

        pix.resolverPix(r.pix.id, cobrancaBruno)
        assertEquals(0L, saldo("Bruno"))
        assertEquals(-700L, saldo("Ana"))
        assertEquals(StatusPixRecebido.CONCILIADO, pix.pixRecebidos.first().first().status)
    }

    @Test
    fun doisClientesComMesmoValor_nomeDoPagadorDesempata() = runTest {
        lancar("Ana comprou 2 amendoins")
        lancar("Bruno comprou 2 amendoins")
        pix.gerarCobrancaVenda(vendaIds("Ana").first())
        pix.gerarCobrancaVenda(vendaIds("Bruno").first())

        val r = receber(700, "BRUNO CARVALHO")
        assertTrue(r is ResultadoPixRecebido.Registrado)
        assertEquals(0L, saldo("Bruno"))
        assertEquals(-700L, saldo("Ana"))
    }

    @Test
    fun pixRecebidoAntesDaCobranca_naoEhConciliado() = runTest {
        lancar("Ana comprou 2 amendoins")
        pix.gerarCobrancaVenda(vendaIds("Ana").first())

        val r = receber(700, null, momento = 1_000L) // notificação antiga na bandeja
        assertTrue(r is ResultadoPixRecebido.SemCobranca)
        assertEquals(-700L, saldo("Ana"))
    }

    @Test
    fun dividaTotal_quitaTodasAsVendas() = runTest {
        lancar("Ana comprou 2 amendoins")
        lancar("Ana comprou 1 refrigerante")
        lancar("Ana me pagou 2 reais")

        val cobrancaId = pix.gerarCobrancaDivida(clienteId("Ana"))
        assertEquals(1000L, pix.observarCobranca(cobrancaId).first()!!.cobranca.valorCentavos)

        assertTrue(receber(1000, "Ana") is ResultadoPixRecebido.Registrado)
        assertEquals(0L, saldo("Ana"))
        assertTrue(extrato("Ana").filter { it.movimentacao.vendaId != null }.all { it.vendaPagaEm != null })
    }

    @Test
    fun dividaTotal_valorMudou_cancelaCobrancaAntiga() = runTest {
        lancar("Ana comprou 2 amendoins")
        val antiga = pix.gerarCobrancaDivida(clienteId("Ana"))
        lancar("Ana comprou 1 refrigerante")
        val nova = pix.gerarCobrancaDivida(clienteId("Ana"))

        assertTrue(antiga != nova)
        assertEquals(StatusCobranca.CANCELADA, pix.observarCobranca(antiga).first()!!.cobranca.status)
        assertEquals(listOf(nova), pix.getPendentes().map { it.cobranca.id })
    }

    @Test
    fun recebimentoManual_registraPagamento() = runTest {
        lancar("Ana comprou 2 amendoins")
        val cobranca = pix.gerarCobrancaVenda(vendaIds("Ana").first())
        pix.registrarRecebimentoManual(cobranca)
        assertEquals(0L, saldo("Ana"))
        assertTrue(extrato("Ana").first { it.movimentacao.vendaId != null }.vendaPagaEm != null)
    }

    @Test
    fun pagamentoPeloLivroCaixaQueZeraSaldo_marcaVendasComoPagas() = runTest {
        lancar("Ana comprou 2 amendoins")
        lancar("Ana me pagou 7 reais")
        assertTrue(extrato("Ana").first { it.movimentacao.vendaId != null }.vendaPagaEm != null)
    }

    @Test
    fun loteComVariasLinhasDoMesmoCliente_viraUmaVendaComQrDoTotal() = runTest {
        val texto = "Ana comprou 2 amendoins\nBruno comprou 1 amendoim\nAna comprou 1 refrigerante\nAna comprou 1 amendoim"
        val r = LivroCaixaParser.interpretar(texto, vendas.getProdutosSync(), vendas.getClientesSync())
        val registradas = vendas.confirmarOperacoes(r.itens).getOrThrow()

        // Uma venda por cliente, na ordem em que aparecem no texto
        assertEquals(listOf("Ana", "Bruno"), registradas.map { it.nomeCliente })
        val vendaAna = registradas[0]
        assertEquals(1550L, vendaAna.valorTotalCentavos) // 3 amendoins (1050) + 1 refrigerante (500)
        assertEquals("Compra: 2x Amendoim, 1x Refrigerante, 1x Amendoim", vendaAna.descricao)

        val itens = database.vendaDao().getVendaComItensById(vendaAna.vendaId)!!.itens
        assertEquals(3, itens.size)
        assertEquals(1, extrato("Ana").size)
        assertEquals(-1550L, saldo("Ana"))
        assertEquals(96, vendas.getProdutosSync().first { it.nome == "Amendoim" }.estoqueAtual)

        // O QR da venda cobra o total da compra
        val cobranca = pix.gerarCobrancaVenda(vendaAna.vendaId)
        assertEquals(1550L, pix.observarCobranca(cobranca).first()!!.cobranca.valorCentavos)
    }

    @Test
    fun excluirVenda_devolveEstoqueTiraDebitoECancelaCobrancas() = runTest {
        lancar("Ana comprou 2 amendoins")
        lancar("Ana comprou 1 refrigerante")
        val (vendaAmendoim, vendaRefri) = vendaIds("Ana")
        val qrVenda = pix.gerarCobrancaVenda(vendaAmendoim)
        val qrDivida = pix.gerarCobrancaDivida(clienteId("Ana"))

        vendas.excluirVenda(vendaAmendoim).getOrThrow()

        assertEquals(100, vendas.getProdutosSync().first { it.nome == "Amendoim" }.estoqueAtual)
        assertEquals(-500L, saldo("Ana"))
        assertEquals(listOf(vendaRefri), vendaIds("Ana"))
        assertNull(database.vendaDao().getVendaComItensById(vendaAmendoim))
        assertEquals(StatusCobranca.CANCELADA, pix.observarCobranca(qrVenda).first()!!.cobranca.status)
        assertEquals(StatusCobranca.CANCELADA, pix.observarCobranca(qrDivida).first()!!.cobranca.status)
        // A outra venda continua em aberto e cobrável
        assertNull(extrato("Ana").first { it.movimentacao.vendaId == vendaRefri }.vendaPagaEm)
    }

    @Test
    fun excluirVendaJaPaga_pagamentoViraCredito() = runTest {
        lancar("Ana comprou 2 amendoins")
        val venda = vendaIds("Ana").first()
        pix.registrarRecebimentoManual(pix.gerarCobrancaVenda(venda))

        vendas.excluirVenda(venda).getOrThrow()

        assertEquals(700L, saldo("Ana")) // crédito do Pix que ficou
        assertEquals(1, extrato("Ana").size)
        assertEquals(100, vendas.getProdutosSync().first { it.nome == "Amendoim" }.estoqueAtual)
    }

    @Test
    fun excluirVendaQueZeraSaldo_marcaAsOutrasComoPagas() = runTest {
        lancar("Ana comprou 2 amendoins")
        lancar("Ana comprou 1 refrigerante")
        lancar("Ana me pagou 5 reais")
        val (vendaAmendoim, vendaRefri) = vendaIds("Ana")

        vendas.excluirVenda(vendaAmendoim).getOrThrow()

        assertEquals(0L, saldo("Ana"))
        assertNotNull(extrato("Ana").first { it.movimentacao.vendaId == vendaRefri }.vendaPagaEm)
    }

    @Test
    fun excluirVendaInexistente_falhaSemMexerEmNada() = runTest {
        lancar("Ana comprou 2 amendoins")
        assertTrue(vendas.excluirVenda(9999).isFailure)
        assertEquals(-700L, saldo("Ana"))
    }

    @Test
    fun desfazerExclusao_restauraTudoComoEra() = runTest {
        lancar("Ana comprou 2 amendoins\nAna comprou 1 refrigerante")
        lancar("Ana comprou 1 amendoim")
        lancar("Ana me pagou 3,50")
        val (vendaGrande, vendaPequena) = vendaIds("Ana")
        val qrVenda = pix.gerarCobrancaVenda(vendaGrande)
        val qrDivida = pix.gerarCobrancaDivida(clienteId("Ana"))

        val extratoAntes = extrato("Ana")
        val itensAntes = database.vendaDao().getVendaComItensById(vendaGrande)!!
        val saldoAntes = saldo("Ana")

        val excluida = vendas.excluirVenda(vendaGrande).getOrThrow()
        // Sobrou só a venda pequena (350), já coberta pelo pagamento: ficou como paga
        assertEquals(0L, saldo("Ana"))
        assertNotNull(extrato("Ana").first { it.movimentacao.vendaId == vendaPequena }.vendaPagaEm)

        vendas.restaurarVenda(excluida).getOrThrow()

        assertEquals(saldoAntes, saldo("Ana"))
        assertEquals(extratoAntes, extrato("Ana")) // mesmos ids, valores, datas e situação de pagamento
        assertEquals(itensAntes, database.vendaDao().getVendaComItensById(vendaGrande))
        assertEquals(97, vendas.getProdutosSync().first { it.nome == "Amendoim" }.estoqueAtual)
        assertEquals(99, vendas.getProdutosSync().first { it.nome == "Refrigerante" }.estoqueAtual)
        assertEquals(StatusCobranca.PENDENTE, pix.observarCobranca(qrVenda).first()!!.cobranca.status)
        assertEquals(StatusCobranca.PENDENTE, pix.observarCobranca(qrDivida).first()!!.cobranca.status)
    }

    @Test
    fun desfazerExclusao_semEstoque_falhaSemMexerEmNada() = runTest {
        vendas.salvarProduto(Produto(nome = "Bala", variante = null, custoAquisicaoCentavos = 10, precoVendaCentavos = 50, estoqueAtual = 1))
        lancar("Ana comprou 1 bala")
        val excluida = vendas.excluirVenda(vendaIds("Ana").first()).getOrThrow()
        lancar("Bruno comprou 1 bala") // o estoque devolvido já foi vendido

        assertTrue(vendas.restaurarVenda(excluida).isFailure)
        assertEquals(0L, saldo("Ana"))
        assertEquals(0, vendas.getProdutosSync().first { it.nome == "Bala" }.estoqueAtual)
    }

    @Test
    fun semConfiguracaoPix_naoGeraCobranca() = runTest {
        config = null
        lancar("Ana comprou 2 amendoins")
        try {
            pix.gerarCobrancaVenda(vendaIds("Ana").first())
            fail("Deveria exigir a configuração Pix")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("chave Pix"))
        }
        assertTrue(pix.getPendentes().isEmpty())
    }

    @Test
    fun resumoVendasPorProduto_somaQuantidadesGuardaDataESegueExclusao() = runTest {
        lancar("Ana comprou 2 amendoins")
        lancar("Bia comprou 3 amendoins\nBia comprou 1 refrigerante")
        val amendoimId = vendas.getProdutosSync().first { it.nome == "Amendoim" }.id
        val refriId = vendas.getProdutosSync().first { it.nome == "Refrigerante" }.id

        val resumo = vendas.resumoVendasPorProduto.first()
        val amendoim = resumo[amendoimId]!!
        assertEquals(5, amendoim.totalVendido)
        assertEquals(2, amendoim.vendas.size)
        assertEquals(listOf("Bia", "Ana"), amendoim.vendas.map { it.nomeCliente }) // mais recente primeiro
        assertNotNull(amendoim.ultimaVenda)
        assertEquals(amendoim.vendas.first().dataHora, amendoim.ultimaVenda)
        assertEquals(1, resumo[refriId]!!.totalVendido)

        // Excluir a venda da Ana tira as 2 unidades do total
        val vendaAna = vendaIds("Ana").single()
        vendas.excluirVenda(vendaAna).getOrThrow()
        assertEquals(3, vendas.resumoVendasPorProduto.first()[amendoimId]!!.totalVendido)
    }

    private suspend fun pagamentos(nome: String) =
        extrato(nome).filter { it.movimentacao.tipo == TipoMovimentacao.PAGAMENTO }.map { it.movimentacao }

    @Test
    fun excluirPagamentoDoLivroCaixa_voltaDividaEReabreVenda_eDesfazerVoltaTudo() = runTest {
        lancar("Ana comprou 2 amendoins")
        lancar("Ana me pagou 7")
        val vendaId = vendaIds("Ana").single()
        val pagaEm = vendas.getVenda(vendaId)!!.dataHoraPagamento
        assertNotNull(pagaEm)
        assertEquals(0L, saldo("Ana"))

        val excluido = vendas.excluirPagamento(pagamentos("Ana").single().id).getOrThrow()
        assertEquals(-700L, saldo("Ana"))
        assertTrue(pagamentos("Ana").isEmpty())
        assertNull(vendas.getVenda(vendaId)!!.dataHoraPagamento)

        vendas.restaurarPagamento(excluido).getOrThrow()
        assertEquals(0L, saldo("Ana"))
        assertEquals(pagaEm, vendas.getVenda(vendaId)!!.dataHoraPagamento)
        assertEquals(excluido.movimentacao.id, pagamentos("Ana").single().id)
    }

    @Test
    fun excluirPagamentoPix_cancelaCobrancaIgnoraPix_eDesfazerVoltaTudo() = runTest {
        lancar("Ana comprou 2 amendoins")
        val vendaId = vendaIds("Ana").single()
        val cobrancaId = pix.gerarCobrancaVenda(vendaId)
        assertTrue(receber(700, "Ana Souza") is ResultadoPixRecebido.Registrado)

        val excluido = vendas.excluirPagamento(pagamentos("Ana").single().id).getOrThrow()
        assertEquals(-700L, saldo("Ana"))
        assertNull(vendas.getVenda(vendaId)!!.dataHoraPagamento)
        val cobranca = pix.observarCobranca(cobrancaId).first()!!.cobranca
        assertEquals(StatusCobranca.CANCELADA, cobranca.status)
        assertNull(cobranca.movimentacaoId)
        assertEquals(StatusPixRecebido.IGNORADO, database.pixDao().observarPixRecebidos().first().single().status)

        vendas.restaurarPagamento(excluido).getOrThrow()
        assertEquals(0L, saldo("Ana"))
        assertNotNull(vendas.getVenda(vendaId)!!.dataHoraPagamento)
        assertEquals(StatusCobranca.PAGA, pix.observarCobranca(cobrancaId).first()!!.cobranca.status)
        assertEquals(StatusPixRecebido.CONCILIADO, database.pixDao().observarPixRecebidos().first().single().status)
    }

    @Test
    fun excluirPagamento_clienteContinuaComCredito_vendaSeguePaga() = runTest {
        lancar("Ana comprou 2 amendoins")
        lancar("Ana me pagou 10")
        lancar("Ana me pagou 5")
        val vendaId = vendaIds("Ana").single()
        val doCinco = pagamentos("Ana").first { it.valorCentavos == 500L }

        vendas.excluirPagamento(doCinco.id).getOrThrow()
        assertEquals(300L, saldo("Ana"))
        assertNotNull(vendas.getVenda(vendaId)!!.dataHoraPagamento)
    }

    @Test
    fun excluirPagamento_naoApagaCompra() = runTest {
        lancar("Ana comprou 2 amendoins")
        val compra = extrato("Ana").single().movimentacao
        assertTrue(vendas.excluirPagamento(compra.id).isFailure)
        assertEquals(-700L, saldo("Ana"))
    }

    @Test
    fun palavrasChave_naoRepeteESomemComOProduto() = runTest {
        val amendoim = vendas.getProdutosSync().first { it.nome == "Amendoim" }
        val refri = vendas.getProdutosSync().first { it.nome == "Refrigerante" }

        vendas.adicionarPalavraChave("  Amend. Dori ", amendoim.id).getOrThrow()
        assertEquals("amend dori", vendas.getPalavrasChaveSync().single().termoNormalizado)
        assertEquals("Amend. Dori", vendas.getPalavrasChaveSync().single().termo)

        // Mesma palavra (ignorando caixa/pontuação) não pode ir para outro produto
        val repetida = vendas.adicionarPalavraChave("AMEND DORI", refri.id)
        assertTrue(repetida.isFailure)
        assertTrue(repetida.exceptionOrNull()!!.message!!.contains("Amendoim"))
        assertTrue(vendas.adicionarPalavraChave(" x ", refri.id).isFailure)

        vendas.adicionarPalavraChave("REFRIG", refri.id).getOrThrow()
        assertEquals(2, vendas.palavrasChave.first().size)

        // Excluir o produto apaga as palavras-chave dele
        vendas.excluirProduto(refri)
        assertEquals(listOf("Amend. Dori"), vendas.palavrasChave.first().map { it.palavraChave.termo })
    }

    private suspend fun status(cobrancaId: Long) = pix.observarCobranca(cobrancaId).first()!!.cobranca.status

    @Test
    fun vendaPagaEmDinheiro_cancelaQrDaVenda_ePixDoMesmoValorNaoCaiNela() = runTest {
        lancar("Ana comprou 2 amendoins")
        val venda = vendaIds("Ana").single()
        val qr = pix.gerarCobrancaVenda(venda)

        lancar("Ana me pagou 7 reais")

        assertEquals(StatusCobranca.CANCELADA, status(qr))
        val erro = runCatching { pix.gerarCobrancaVenda(venda) }.exceptionOrNull()
        assertTrue(erro?.message, erro?.message?.contains("já está paga") == true)
        // Pix de 7 reais de outra pessoa, sem nome: não pode virar pagamento da Ana
        assertTrue(receber(700, null) is ResultadoPixRecebido.SemCobranca)
        assertEquals(0L, saldo("Ana"))
    }

    @Test
    fun dividaTotalPaga_cancelaQrDasVendas() = runTest {
        lancar("Ana comprou 2 amendoins")
        lancar("Ana comprou 1 refrigerante")
        val qrVenda = pix.gerarCobrancaVenda(vendaIds("Ana").first())
        val qrDivida = pix.gerarCobrancaDivida(clienteId("Ana"))

        pix.registrarRecebimentoManual(qrDivida)

        assertEquals(StatusCobranca.PAGA, status(qrDivida))
        assertEquals(StatusCobranca.CANCELADA, status(qrVenda))
        assertTrue(pix.getPendentes().isEmpty())
    }

    @Test
    fun pagamentoParcialEmDinheiro_cancelaQrDaDividaComValorAntigo() = runTest {
        lancar("Ana comprou 2 amendoins")
        lancar("Ana comprou 1 refrigerante")
        val qrAntigo = pix.gerarCobrancaDivida(clienteId("Ana"))

        lancar("Ana me pagou 2 reais")

        assertEquals(StatusCobranca.CANCELADA, status(qrAntigo))
        // Um Pix com o valor antigo não é mais conciliado com a Ana
        assertTrue(receber(1200, null) is ResultadoPixRecebido.SemCobranca)
        val qrNovo = pix.gerarCobrancaDivida(clienteId("Ana"))
        assertEquals(1000L, pix.observarCobranca(qrNovo).first()!!.cobranca.valorCentavos)
    }

    @Test
    fun compraCobertaPeloCredito_jaFicaPagaENaoGeraQr() = runTest {
        lancar("Ana me pagou 10 reais")
        lancar("Ana comprou 2 amendoins")

        assertEquals(300L, saldo("Ana"))
        assertNotNull(extrato("Ana").first { it.movimentacao.vendaId != null }.vendaPagaEm)
        val erro = runCatching { pix.gerarCobrancaVenda(vendaIds("Ana").single()) }.exceptionOrNull()
        assertTrue(erro?.message, erro?.message?.contains("já está paga") == true)
    }

    @Test
    fun creditoParcial_qrDaVendaCobraSoOQueFalta() = runTest {
        lancar("Ana me pagou 2 reais")
        lancar("Ana comprou 2 amendoins")
        val venda = vendaIds("Ana").single()
        assertNull(extrato("Ana").first { it.movimentacao.vendaId != null }.vendaPagaEm)

        val qr = pix.gerarCobrancaVenda(venda)
        assertEquals(500L, pix.observarCobranca(qr).first()!!.cobranca.valorCentavos)

        assertTrue(receber(500, "Ana") is ResultadoPixRecebido.Registrado)
        assertEquals(0L, saldo("Ana"))
        assertNotNull(extrato("Ana").first { it.movimentacao.vendaId != null }.vendaPagaEm)
    }

    @Test
    fun creditoMudouDepoisDoQr_qrDaVendaEhRefeitoComONovoValor() = runTest {
        lancar("Ana comprou 2 amendoins")
        val venda = vendaIds("Ana").single()
        val qrCheio = pix.gerarCobrancaVenda(venda)

        lancar("Ana me pagou 2 reais")
        val qrNovo = pix.gerarCobrancaVenda(venda)

        assertTrue(qrCheio != qrNovo)
        assertEquals(StatusCobranca.CANCELADA, status(qrCheio))
        assertEquals(500L, pix.observarCobranca(qrNovo).first()!!.cobranca.valorCentavos)
    }

    // --- EXCLUIR CLIENTE ---

    @Test
    fun excluirCliente_someDasListasEADividaSome_vendasFicamNoHistoricoEEstoqueNaoMuda() = runTest {
        lancar("Ana comprou 2 amendoins")
        lancar("Bia comprou 1 refrigerante")
        val anaId = clienteId("Ana")
        val qr = pix.gerarCobrancaVenda(vendaIds("Ana").single())
        val amendoimId = vendas.getProdutosSync().first { it.nome == "Amendoim" }.id

        val excluido = vendas.excluirCliente(anaId).getOrThrow()

        assertEquals("Ana", excluido.cliente.nome)
        assertEquals(listOf("Bia"), vendas.clientesComSaldo.first().map { it.cliente.nome })
        assertEquals(listOf("Bia"), vendas.getClientesSync().map { it.nome })
        // A venda continua no histórico, em nome de "Cliente excluído"
        val historico = vendas.todasMovimentacoesComCliente.first()
        assertEquals(2, historico.size)
        assertEquals("Cliente excluído", historico.single { it.movimentacao.clienteId == anaId }.cliente.nome)
        // Estoque e vendas do produto não mudam
        assertEquals(98, vendas.getProdutosSync().first { it.id == amendoimId }.estoqueAtual)
        assertEquals(2, vendas.resumoVendasPorProduto.first()[amendoimId]!!.totalVendido)
        // O QR pendente dela é cancelado e um Pix de 7 reais não cai mais nela
        assertEquals(StatusCobranca.CANCELADA, status(qr))
        assertTrue(receber(700, null) is ResultadoPixRecebido.SemCobranca)
    }

    @Test
    fun excluirCliente_mesmoNomeDepoisViraClienteNovoSemADividaAntiga() = runTest {
        lancar("Ana comprou 2 amendoins")
        vendas.excluirCliente(clienteId("Ana")).getOrThrow()

        lancar("Ana comprou 1 refrigerante")

        assertEquals(-500L, saldo("Ana"))
        assertEquals(1, vendas.getClientesSync().size)
    }

    @Test
    fun excluirCliente_textoDoLivroCaixaNaoCaiNoClienteExcluido() = runTest {
        lancar("Ana comprou 2 amendoins")
        val anaId = clienteId("Ana")
        vendas.excluirCliente(anaId).getOrThrow()

        lancar("Cliente excluído comprou 1 amendoim")

        val novo = vendas.getClientesSync().single()
        assertTrue(novo.id != anaId)
        assertEquals(-350L, saldo(novo.nome))
    }

    @Test
    fun desfazerExclusaoDeCliente_voltaNomeSaldoEQrPendente() = runTest {
        lancar("Ana comprou 2 amendoins")
        val qr = pix.gerarCobrancaVenda(vendaIds("Ana").single())
        val excluido = vendas.excluirCliente(clienteId("Ana")).getOrThrow()

        vendas.restaurarCliente(excluido).getOrThrow()

        assertEquals(listOf("Ana"), vendas.getClientesSync().map { it.nome })
        assertEquals(-700L, saldo("Ana"))
        assertEquals(StatusCobranca.PENDENTE, status(qr))
    }

    @Test
    fun desfazerExclusaoDeCliente_comNomeJaUsadoPorOutro_falhaSemMexerEmNada() = runTest {
        lancar("Ana comprou 2 amendoins")
        val excluido = vendas.excluirCliente(clienteId("Ana")).getOrThrow()
        lancar("Ana comprou 1 refrigerante")

        val erro = vendas.restaurarCliente(excluido).exceptionOrNull()

        assertTrue(erro?.message, erro?.message?.contains("Já existe outro cliente") == true)
        assertEquals(-500L, saldo("Ana"))
        assertEquals(1, vendas.getClientesSync().size)
    }
}
