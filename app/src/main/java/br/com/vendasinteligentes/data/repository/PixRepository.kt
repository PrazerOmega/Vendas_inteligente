package br.com.vendasinteligentes.data.repository

import androidx.room.withTransaction
import br.com.vendasinteligentes.data.local.AppDatabase
import br.com.vendasinteligentes.data.local.entity.CobrancaPix
import br.com.vendasinteligentes.data.local.entity.MovimentacaoConta
import br.com.vendasinteligentes.data.local.entity.PixRecebido
import br.com.vendasinteligentes.data.local.entity.StatusCobranca
import br.com.vendasinteligentes.data.local.entity.StatusPixRecebido
import br.com.vendasinteligentes.data.local.entity.TipoMovimentacao
import br.com.vendasinteligentes.data.local.model.CobrancaComCliente
import br.com.vendasinteligentes.domain.pix.ConciliadorPix
import br.com.vendasinteligentes.domain.pix.NotificacaoPix
import br.com.vendasinteligentes.domain.pix.PixBrCode
import br.com.vendasinteligentes.domain.pix.PixConfig
import kotlinx.coroutines.flow.Flow

/** Resultado do processamento de uma notificação de Pix recebido. */
sealed class ResultadoPixRecebido {
    data class Registrado(val cobranca: CobrancaComCliente) : ResultadoPixRecebido()
    data class AguardandoEscolha(val pix: PixRecebido, val candidatas: List<CobrancaComCliente>) : ResultadoPixRecebido()
    data class SemCobranca(val pix: PixRecebido) : ResultadoPixRecebido()
    /** A mesma notificação já tinha sido processada. */
    object JaProcessado : ResultadoPixRecebido()
}

class PixRepository(
    private val database: AppDatabase,
    private val configProvider: () -> PixConfig?,
    private val relogio: () -> Long = System::currentTimeMillis
) {
    private val pixDao = database.pixDao()
    private val vendaDao = database.vendaDao()
    private val movimentacaoDao = database.movimentacaoContaDao()
    private val clienteDao = database.clienteDao()

    val cobrancasPendentes: Flow<List<CobrancaComCliente>> = pixDao.observarPendentes()
    val pixRecebidos: Flow<List<PixRecebido>> = pixDao.observarPixRecebidos()

    fun observarCobranca(id: Long): Flow<CobrancaComCliente?> = pixDao.observarCobranca(id)

    suspend fun getPendentes(): List<CobrancaComCliente> = pixDao.getPendentesSync()

    // --- GERAÇÃO DE COBRANÇAS ---

    /** Gera (ou reaproveita) a cobrança Pix de uma venda específica. Retorna o id da cobrança. */
    suspend fun gerarCobrancaVenda(vendaId: Long): Long = database.withTransaction {
        val clienteId = (vendaDao.getById(vendaId) ?: error("Venda #$vendaId não encontrada.")).clienteId
        // Põe a situação em dia antes: a venda pode ter sido quitada por fora (dinheiro, dívida total, crédito)
        atualizarVendasECobrancas(database, clienteId, relogio())
        val venda = vendaDao.getById(vendaId)!!
        check(venda.dataHoraPagamento == null) { "A venda #$vendaId já está paga." }

        // Crédito do cliente cobre parte da venda: cobra só o que falta
        val divida = -movimentacaoDao.calcularSaldoCliente(clienteId)
        val valor = minOf(venda.valorTotalCentavos, divida)

        pixDao.getPendentePorVenda(vendaId)?.let { pendente ->
            if (pendente.valorCentavos == valor) return@withTransaction pendente.id
            pixDao.atualizarCobranca(pendente.copy(status = StatusCobranca.CANCELADA))
        }
        criarCobranca(clienteId, vendaId, valor, "VENDA$vendaId")
    }

    /** Gera a cobrança Pix de toda a dívida do cliente. Retorna o id da cobrança. */
    suspend fun gerarCobrancaDivida(clienteId: Long): Long = database.withTransaction {
        val divida = -movimentacaoDao.calcularSaldoCliente(clienteId)
        check(divida > 0) { "Este cliente não tem dívida em aberto." }

        val anteriores = pixDao.getPendentesDividaCliente(clienteId)
        anteriores.firstOrNull { it.valorCentavos == divida }?.let { return@withTransaction it.id }
        // O valor da dívida mudou: as cobranças antigas não valem mais
        anteriores.forEach { pixDao.atualizarCobranca(it.copy(status = StatusCobranca.CANCELADA)) }

        criarCobranca(clienteId, null, divida, "DIVIDA$clienteId")
    }

    private suspend fun criarCobranca(clienteId: Long, vendaId: Long?, valorCentavos: Long, prefixoTxid: String): Long {
        val config = configProvider() ?: error("Configure sua chave Pix na tela Pix antes de gerar o QR code.")
        config.validar()?.let { error("Configuração Pix inválida: $it") }
        val chave = PixBrCode.normalizarChave(config.tipoChave, config.chave).getOrThrow()

        val agora = relogio()
        val id = pixDao.inserirCobranca(
            CobrancaPix(
                clienteId = clienteId,
                vendaId = vendaId,
                valorCentavos = valorCentavos,
                txid = "",
                payload = "",
                dataHoraCriacao = agora
            )
        )
        // O txid leva o id da cobrança para ser único mesmo se a venda for cobrada de novo
        val txid = PixBrCode.txidValido("${prefixoTxid}C$id")
        val payload = PixBrCode.gerar(chave, config.nomeRecebedor, config.cidade, valorCentavos, txid)
        val cobranca = pixDao.getCobranca(id)!!
        pixDao.atualizarCobranca(cobranca.copy(txid = txid, payload = payload))
        return id
    }

    suspend fun cancelarCobranca(cobrancaId: Long) {
        val cobranca = pixDao.getCobranca(cobrancaId) ?: return
        if (cobranca.status == StatusCobranca.PENDENTE) {
            pixDao.atualizarCobranca(cobranca.copy(status = StatusCobranca.CANCELADA))
        }
    }

    // --- RECEBIMENTO ---

    /** Usado no botão "Recebi" quando o pagamento foi confirmado fora do app. */
    suspend fun registrarRecebimentoManual(cobrancaId: Long) {
        database.withTransaction { pagarCobranca(cobrancaId, relogio()) }
    }

    /**
     * Processa uma notificação de Pix recebido: registra o pagamento sozinho quando só uma cobrança
     * pendente é compatível; caso contrário guarda o Pix para o usuário escolher.
     */
    suspend fun processarNotificacao(
        notificacao: NotificacaoPix,
        chaveNotificacao: String,
        textoNotificacao: String,
        dataHoraRecebimento: Long
    ): ResultadoPixRecebido = database.withTransaction {
        val pix = PixRecebido(
            chaveNotificacao = chaveNotificacao,
            valorCentavos = notificacao.valorCentavos,
            nomePagador = notificacao.nomePagador,
            textoNotificacao = textoNotificacao,
            dataHoraRecebimento = dataHoraRecebimento,
            status = StatusPixRecebido.SEM_COBRANCA
        )
        val pixId = pixDao.inserirPixRecebido(pix)
        if (pixId == -1L) return@withTransaction ResultadoPixRecebido.JaProcessado
        val salvo = pix.copy(id = pixId)

        when (val r = ConciliadorPix.conciliar(
            notificacao.valorCentavos, notificacao.nomePagador, dataHoraRecebimento, pixDao.getPendentesSync()
        )) {
            is ConciliadorPix.Resultado.Unica -> {
                pagarCobranca(r.cobranca.cobranca.id, dataHoraRecebimento)
                pixDao.atualizarPixRecebido(
                    salvo.copy(status = StatusPixRecebido.CONCILIADO, cobrancaId = r.cobranca.cobranca.id)
                )
                ResultadoPixRecebido.Registrado(r.cobranca)
            }
            is ConciliadorPix.Resultado.Ambigua -> {
                val aguardando = salvo.copy(status = StatusPixRecebido.AGUARDANDO_ESCOLHA)
                pixDao.atualizarPixRecebido(aguardando)
                ResultadoPixRecebido.AguardandoEscolha(aguardando, r.candidatas)
            }
            ConciliadorPix.Resultado.Nenhuma -> ResultadoPixRecebido.SemCobranca(salvo)
        }
    }

    /** Cobranças que podem receber um Pix que ficou aguardando escolha. */
    suspend fun candidatasPara(pixId: Long): List<CobrancaComCliente> {
        val pix = pixDao.getPixRecebido(pixId) ?: return emptyList()
        return pixDao.getPendentesSync().filter { it.cobranca.valorCentavos == pix.valorCentavos }
    }

    /** O usuário escolheu a qual cobrança pertence um Pix que ficou aguardando. */
    suspend fun resolverPix(pixId: Long, cobrancaId: Long) {
        database.withTransaction {
            val pix = pixDao.getPixRecebido(pixId) ?: error("Pix não encontrado.")
            check(pix.status == StatusPixRecebido.AGUARDANDO_ESCOLHA || pix.status == StatusPixRecebido.SEM_COBRANCA) {
                "Este Pix já foi tratado."
            }
            pagarCobranca(cobrancaId, pix.dataHoraRecebimento)
            pixDao.atualizarPixRecebido(pix.copy(status = StatusPixRecebido.CONCILIADO, cobrancaId = cobrancaId))
        }
    }

    suspend fun ignorarPix(pixId: Long) {
        val pix = pixDao.getPixRecebido(pixId) ?: return
        if (pix.status != StatusPixRecebido.CONCILIADO) {
            pixDao.atualizarPixRecebido(pix.copy(status = StatusPixRecebido.IGNORADO))
        }
    }

    /** Lança o pagamento na conta do cliente e marca a cobrança (e as vendas cobertas) como pagas. Chamar dentro de transação. */
    private suspend fun pagarCobranca(cobrancaId: Long, dataHora: Long) {
        val cobranca = pixDao.getCobranca(cobrancaId) ?: error("Cobrança não encontrada.")
        check(cobranca.status == StatusCobranca.PENDENTE) { "Esta cobrança não está mais pendente." }

        val descricao = if (cobranca.vendaId != null) "Pix recebido (Venda #${cobranca.vendaId})"
                        else "Pix recebido (dívida total)"
        val movId = movimentacaoDao.insert(
            MovimentacaoConta(
                clienteId = cobranca.clienteId,
                tipo = TipoMovimentacao.PAGAMENTO,
                valorCentavos = cobranca.valorCentavos,
                dataHoraOcorrencia = dataHora,
                dataHoraRegistro = relogio(),
                descricao = descricao
            )
        )
        pixDao.atualizarCobranca(
            cobranca.copy(status = StatusCobranca.PAGA, dataHoraPagamento = dataHora, movimentacaoId = movId)
        )

        if (cobranca.vendaId != null) {
            vendaDao.marcarPaga(cobranca.vendaId, dataHora)
            // Uma venda paga pelo Pix não precisa mais aparecer na cobrança da dívida total
            pixDao.getPendentesDividaCliente(cobranca.clienteId).forEach {
                pixDao.atualizarCobranca(it.copy(status = StatusCobranca.CANCELADA))
            }
        } else {
            // A dívida total cobre todas as vendas existentes quando o QR foi gerado
            vendaDao.marcarPagasDoCliente(cobranca.clienteId, dataHora, cobranca.dataHoraCriacao)
        }
        atualizarVendasECobrancas(database, cobranca.clienteId, dataHora)
    }
}

/**
 * Põe em dia as vendas e as cobranças Pix do cliente depois de qualquer mudança no saldo. Chamar dentro de transação.
 * - Se o cliente não deve mais nada, todas as vendas dele passam a constar como pagas.
 * - QR de venda já paga é cancelado: senão ele reapareceria ao cobrar a venda e um Pix do mesmo valor
 *   poderia ser conciliado com ele.
 * - QR da dívida total com valor diferente da dívida atual é cancelado.
 */
internal suspend fun atualizarVendasECobrancas(database: AppDatabase, clienteId: Long, dataHora: Long) {
    val saldo = database.movimentacaoContaDao().calcularSaldoCliente(clienteId)
    if (saldo >= 0) {
        database.vendaDao().marcarPagasDoCliente(clienteId, dataHora, Long.MAX_VALUE)
    }
    val pixDao = database.pixDao()
    pixDao.cancelarPendentesDeVendasPagas(clienteId)
    pixDao.cancelarPendentesDividaComOutroValor(clienteId, -saldo)
}
