package br.com.vendasinteligentes.data.repository

import androidx.room.withTransaction
import br.com.vendasinteligentes.data.local.AppDatabase
import br.com.vendasinteligentes.data.local.entity.Cliente
import br.com.vendasinteligentes.data.local.entity.CobrancaPix
import br.com.vendasinteligentes.data.local.entity.ItemVenda
import br.com.vendasinteligentes.data.local.entity.MovimentacaoConta
import br.com.vendasinteligentes.data.local.entity.Produto
import br.com.vendasinteligentes.data.local.entity.RascunhoLivroCaixa
import br.com.vendasinteligentes.data.local.entity.PalavraChaveProduto
import br.com.vendasinteligentes.data.local.entity.PixRecebido
import br.com.vendasinteligentes.data.local.entity.StatusCobranca
import br.com.vendasinteligentes.data.local.entity.StatusPixRecebido
import br.com.vendasinteligentes.data.local.entity.TipoMovimentacao
import br.com.vendasinteligentes.data.local.entity.Venda
import br.com.vendasinteligentes.data.local.model.ClienteComSaldo
import br.com.vendasinteligentes.data.local.model.MovimentacaoComCliente
import br.com.vendasinteligentes.data.local.model.MovimentacaoExtrato
import br.com.vendasinteligentes.data.local.model.VendaComItens
import br.com.vendasinteligentes.data.local.model.ResumoVendasProduto
import br.com.vendasinteligentes.data.local.model.PalavraChaveComProduto
import br.com.vendasinteligentes.domain.compra.LeitorCupomFiscal
import br.com.vendasinteligentes.domain.parser.ItemInterpretado
import br.com.vendasinteligentes.data.local.entity.CompraNota
import br.com.vendasinteligentes.data.local.entity.ItemCompra
import br.com.vendasinteligentes.data.local.model.CompraComItens
import br.com.vendasinteligentes.util.Formatters
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Item digitado a partir de uma nota fiscal de compra.
 * Se [produtoId] for nulo, o produto é localizado por nome/variante ou criado automaticamente.
 */
data class ItemCompraEntrada(
    val produtoId: Long?,
    val nome: String,
    val variante: String?,
    val quantidade: Int,
    val valorTotalCentavos: Long,
    /** Usado apenas quando um produto novo precisa ser criado. */
    val precoVendaNovoProdutoCentavos: Long = 0
) {
    /** Custo unitário arredondado ao centavo mais próximo. */
    val custoUnitarioCentavos: Long
        get() = if (quantidade > 0) (valorTotalCentavos + quantidade / 2) / quantidade else 0
}

/**
 * Cópia de tudo o que a exclusão de uma venda alterou, para o botão "Desfazer" restaurar exatamente.
 */
/** Pagamento excluído, com o que for preciso para desfazer. */
data class PagamentoExcluido(
    val movimentacao: MovimentacaoConta,
    val cobranca: CobrancaPix?,
    val pixRecebidos: List<PixRecebido>,
    /** Vendas que voltaram a "em aberto" -> quando constavam como pagas. */
    val vendasDesmarcadas: Map<Long, Long>
)

/** O que a exclusão de um cliente mudou, para dar para desfazer. */
data class ClienteExcluido(
    val cliente: Cliente,
    val cobrancasCanceladas: List<CobrancaPix>
)

data class VendaExcluida(
    val vendaComItens: VendaComItens,
    val movimentacoes: List<MovimentacaoConta>,
    val cobrancasCanceladas: List<CobrancaPix>,
    /** Outras vendas que passaram a constar como pagas porque o saldo zerou com a exclusão. */
    val vendasQuitadasPelaExclusao: List<Long>
) {
    val vendaId: Long get() = vendaComItens.venda.id
}

/** Venda gravada a partir do livro-caixa (usada para oferecer o QR Pix logo após a compra). */
data class VendaRegistrada(
    val vendaId: Long,
    val nomeCliente: String,
    val valorTotalCentavos: Long,
    val descricao: String
)

class VendasRepository(private val database: AppDatabase) {

    private val produtoDao = database.produtoDao()
    private val clienteDao = database.clienteDao()
    private val movimentacaoDao = database.movimentacaoContaDao()
    private val vendaDao = database.vendaDao()
    private val rascunhoDao = database.rascunhoDao()
    private val compraDao = database.compraDao()

    // --- PRODUTOS ---

    val produtos: Flow<List<Produto>> = produtoDao.getAll()

    /** Quantidade vendida e data de cada venda, por produto (vem das vendas gravadas). */
    val resumoVendasPorProduto: Flow<Map<Long, ResumoVendasProduto>> =
        vendaDao.observarVendasDeProdutos().map { ResumoVendasProduto.porProduto(it) }

    suspend fun getProdutosSync(): List<Produto> = produtoDao.getAllSync()

    suspend fun salvarProduto(produto: Produto) {
        require(produto.nome.isNotBlank()) { "O nome do produto é obrigatório." }
        require(produto.custoAquisicaoCentavos >= 0) { "O custo de aquisição não pode ser negativo." }
        require(produto.precoVendaCentavos >= 0) { "O preço de venda não pode ser negativo." }
        require(produto.estoqueAtual >= 0) { "A quantidade em estoque não pode ser negativa." }
        produto.precoPromocionalCentavos?.let { promo ->
            require(promo >= 0) { "O preço promocional não pode ser negativo." }
            require(promo < produto.precoVendaCentavos) { "O preço promocional deve ser menor que o preço normal." }
        }

        val formatado = produto.copy(
            nome = produto.nome.trim(),
            variante = produto.variante?.trim()?.ifBlank { null }
        )
        val existente = produtoDao.findByNomeEVariante(formatado.nome, formatado.variante)
        require(existente == null || existente.id == formatado.id) {
            "Já existe o produto \"${existente!!.nomeExibicao}\"."
        }

        if (formatado.id == 0L) {
            produtoDao.insert(formatado)
        } else {
            produtoDao.update(formatado)
        }
    }

    /**
     * Exclui um produto que nunca foi vendido. Produto com vendas não pode sair do banco
     * (o histórico das vendas aponta para ele), então a exclusão é recusada com uma mensagem clara.
     */
    suspend fun excluirProduto(produto: Produto) = database.withTransaction {
        check(vendaDao.contarItensDoProduto(produto.id) == 0) {
            "\"${produto.nomeExibicao}\" já tem vendas registradas e não pode ser excluído."
        }
        produtoDao.delete(produto)
    }

    // --- CLIENTES ---

    val clientesComSaldo: Flow<List<ClienteComSaldo>> = clienteDao.getAllComSaldo()

    fun getClienteComSaldo(clienteId: Long): Flow<ClienteComSaldo?> =
        clienteDao.getClienteComSaldoById(clienteId)

    fun getMovimentacoesCliente(clienteId: Long): Flow<List<MovimentacaoConta>> =
        movimentacaoDao.getByClienteId(clienteId)

    fun getExtratoCliente(clienteId: Long): Flow<List<MovimentacaoExtrato>> =
        movimentacaoDao.getExtratoCliente(clienteId)

    suspend fun getClientesSync(): List<Cliente> = clienteDao.getAllSync()

    suspend fun getOrCreateCliente(nome: String): Cliente {
        val trimmed = nome.trim()
        require(trimmed.isNotBlank()) { "O nome do cliente é obrigatório." }
        val norm = Formatters.normalizarNomeCliente(trimmed)
        require(norm.length >= 2) { "O nome do cliente deve ter ao menos 2 caracteres válidos." }

        val existente = clienteDao.findByNomeNormalizado(norm)
        if (existente != null) {
            return existente
        }

        // Tenta inserir; se houver colisão de concorrência devido ao índice UNIQUE, recupera o cliente existente
        return try {
            val novoId = clienteDao.insert(
                Cliente(
                    nome = trimmed,
                    nomeNormalizado = norm
                )
            )
            clienteDao.getById(novoId) ?: error("Erro ao carregar cliente recém-criado '$trimmed'.")
        } catch (e: Exception) {
            clienteDao.findByNomeNormalizado(norm)
                ?: throw e
        }
    }

    suspend fun salvarCliente(cliente: Cliente): Long {
        require(cliente.nome.isNotBlank()) { "O nome do cliente é obrigatório." }
        val trimmed = cliente.nome.trim()
        val norm = Formatters.normalizarNomeCliente(trimmed)
        require(norm.length >= 2) { "O nome do cliente deve ter ao menos 2 caracteres válidos." }

        val formatado = cliente.copy(
            nome = trimmed,
            nomeNormalizado = norm
        )

        val existente = clienteDao.findByNomeNormalizado(norm)
        if (formatado.id == 0L && existente != null) {
            throw IllegalArgumentException("Já existe um cliente cadastrado equivalente a '${existente.nome}'.")
        }
        if (formatado.id != 0L && existente != null && existente.id != formatado.id) {
            throw IllegalArgumentException("Já existe outro cliente cadastrado com o nome '${existente.nome}'.")
        }

        return if (formatado.id == 0L) {
            clienteDao.insert(formatado)
        } else {
            clienteDao.update(formatado)
            formatado.id
        }
    }

    /**
     * Exclui um cliente: ele some das listas e a dívida (ou o crédito) dele deixa de aparecer.
     * As vendas e pagamentos continuam no histórico, em nome de "Cliente excluído", para não
     * mexer no estoque nem nas vendas de cada produto. Os QRs Pix pendentes dele são cancelados.
     */
    suspend fun excluirCliente(clienteId: Long): Result<ClienteExcluido> = runCatching {
        database.withTransaction {
            val cliente = clienteDao.getById(clienteId) ?: error("Cliente não encontrado.")
            check(!cliente.excluido) { "Este cliente já foi excluído." }

            val pixDao = database.pixDao()
            val pendentes = pixDao.getPendentesDoCliente(clienteId)
            pendentes.forEach { pixDao.atualizarCobranca(it.copy(status = StatusCobranca.CANCELADA)) }

            clienteDao.update(
                cliente.copy(
                    nome = Cliente.NOME_EXCLUIDO,
                    nomeNormalizado = Cliente.PREFIXO_EXCLUIDO + cliente.id
                )
            )
            ClienteExcluido(cliente, pendentes)
        }
    }

    /** Desfaz a exclusão: o cliente volta com o mesmo nome, saldo e QRs pendentes. */
    suspend fun restaurarCliente(excluido: ClienteExcluido): Result<Unit> = runCatching {
        database.withTransaction {
            val original = excluido.cliente
            val ocupado = clienteDao.findByNomeNormalizado(original.nomeNormalizado)
            check(ocupado == null) {
                "Já existe outro cliente chamado \"${ocupado!!.nome}\". Renomeie ou exclua esse antes de desfazer."
            }
            clienteDao.update(original)

            val pixDao = database.pixDao()
            for (cobranca in excluido.cobrancasCanceladas) {
                val atual = pixDao.getCobranca(cobranca.id) ?: continue
                if (atual.status == StatusCobranca.CANCELADA) {
                    pixDao.atualizarCobranca(atual.copy(status = StatusCobranca.PENDENTE))
                }
            }
            atualizarVendasECobrancas(database, original.id, System.currentTimeMillis())
        }
    }

    // --- RASCUNHO LIVRO-CAIXA ---

    val rascunho: Flow<RascunhoLivroCaixa?> = rascunhoDao.getRascunho()

    suspend fun salvarTextoRascunho(texto: String) {
        val rascunhoAtual = rascunhoDao.getRascunhoSync()
        val agora = System.currentTimeMillis()

        if (texto.isBlank()) {
            rascunhoDao.limparRascunho()
            return
        }

        val inicioRascunho = if (rascunhoAtual != null && rascunhoAtual.texto.isNotBlank()) {
            // Preserva a data/hora inicial em que o rascunho começou a ser digitado
            rascunhoAtual.dataHoraInicioRascunho
        } else {
            agora
        }

        rascunhoDao.salvarRascunho(
            RascunhoLivroCaixa(
                id = 1,
                texto = texto,
                dataHoraInicioRascunho = inicioRascunho,
                dataHoraUltimaModificacao = agora
            )
        )
    }

    suspend fun limparRascunho() {
        rascunhoDao.limparRascunho()
    }

    // --- CONFIRMAÇÃO TRANSACIONAL ---

    /**
     * Grava o lote do livro-caixa numa única transação.
     * As compras do mesmo cliente no lote viram UMA venda (um ID, um QR), com um item por linha.
     * Retorna as vendas criadas, na ordem em que aparecem no texto.
     */
    suspend fun confirmarOperacoes(itens: List<ItemInterpretado>): Result<List<VendaRegistrada>> {
        if (itens.isEmpty()) {
            return Result.failure(IllegalArgumentException("Nenhuma operação para confirmar."))
        }

        return runCatching {
            database.withTransaction {
                val rascunhoAtual = rascunhoDao.getRascunhoSync()
                val dataHoraOcorrencia = rascunhoAtual?.dataHoraInicioRascunho ?: System.currentTimeMillis()
                val dataHoraRegistro = System.currentTimeMillis()

                val vendasRegistradas = mutableListOf<VendaRegistrada>()
                val clientesComVendaGravada = mutableSetOf<Long>()

                for (item in itens) {
                    // Localiza cliente pelo identificador normalizado ou cadastra de forma segura
                    val cliente = getOrCreateCliente(item.nomeCliente)

                    when (item) {
                        is ItemInterpretado.Compra -> {
                            // A venda do cliente é gravada inteira na primeira linha dele; as demais já entraram nela
                            if (!clientesComVendaGravada.add(cliente.id)) continue
                            val comprasDoCliente = itens.filterIsInstance<ItemInterpretado.Compra>()
                                .filter { getOrCreateCliente(it.nomeCliente).id == cliente.id }
                            vendasRegistradas += registrarVenda(cliente, comprasDoCliente, dataHoraOcorrencia, dataHoraRegistro)
                        }

                        is ItemInterpretado.Pagamento -> {
                            // Registra Crédito na conta do cliente
                            movimentacaoDao.insert(
                                MovimentacaoConta(
                                    clienteId = cliente.id,
                                    tipo = TipoMovimentacao.PAGAMENTO,
                                    valorCentavos = item.valorCentavos,
                                    dataHoraOcorrencia = dataHoraOcorrencia,
                                    dataHoraRegistro = dataHoraRegistro,
                                    descricao = "Pagamento recebido"
                                )
                            )
                        }
                    }
                }

                // Saldo zerado ou positivo quita as vendas do cliente: vale para quem pagou e também
                // para quem comprou usando crédito que já tinha. Cobranças Pix que perderam o sentido caem.
                itens.map { getOrCreateCliente(it.nomeCliente).id }
                    .distinct()
                    .forEach { atualizarVendasECobrancas(database, it, dataHoraRegistro) }

                // O lote gravado sai do rascunho na mesma transação: não há como confirmá-lo de novo
                rascunhoDao.limparRascunho()

                vendasRegistradas
            }
        }
    }

    /** Baixa o estoque e grava uma venda com todos os itens do cliente, mais o débito na conta dele. */
    private suspend fun registrarVenda(
        cliente: Cliente,
        compras: List<ItemInterpretado.Compra>,
        dataHoraOcorrencia: Long,
        dataHoraRegistro: Long
    ): VendaRegistrada {
        val itensVenda = mutableListOf<ItemVenda>()
        val descricoes = mutableListOf<String>()

        for (compra in compras) {
            // Verifica estoque atualizado com o banco (já descontando linhas anteriores do mesmo lote)
            val produtoAtual = produtoDao.getById(compra.produto.id)
                ?: error("Produto '${compra.produto.nomeExibicao}' não foi encontrado no banco.")

            if (produtoAtual.estoqueAtual < compra.quantidade) {
                error(
                    "Estoque insuficiente para o produto '${produtoAtual.nomeExibicao}'. " +
                    "Disponível: ${produtoAtual.estoqueAtual}, Solicitado: ${compra.quantidade}."
                )
            }
            produtoDao.atualizarEstoque(produtoAtual.id, produtoAtual.estoqueAtual - compra.quantidade)

            // Histórico imutável de preço e custo; vendaId é preenchido depois de criar a venda
            itensVenda += ItemVenda(
                vendaId = 0,
                produtoId = produtoAtual.id,
                nomeProdutoSnapshot = produtoAtual.nome,
                varianteSnapshot = produtoAtual.variante,
                quantidade = compra.quantidade,
                // Preço que apareceu na prévia (promocional, se havia promoção)
                precoUnitarioCentavos = compra.precoUnitarioCentavos,
                custoUnitarioCentavos = produtoAtual.custoAquisicaoCentavos,
                valorTotalItemCentavos = compra.valorTotalCentavos,
                precoNormalCentavos = if (compra.emPromocao) produtoAtual.precoVendaCentavos else null
            )
            descricoes += "${compra.quantidade}x ${produtoAtual.nomeExibicao}" +
                if (compra.emPromocao) {
                    " (promoção: ${Formatters.formatarMoeda(compra.precoUnitarioCentavos)} cada, " +
                        "normal ${Formatters.formatarMoeda(produtoAtual.precoVendaCentavos)})"
                } else {
                    ""
                }
        }

        val total = compras.sumOf { it.valorTotalCentavos }
        val vendaId = vendaDao.insertVenda(
            Venda(
                clienteId = cliente.id,
                dataHoraOcorrencia = dataHoraOcorrencia,
                dataHoraRegistro = dataHoraRegistro,
                valorTotalCentavos = total,
                observacao = compras.joinToString("\n") { it.textoOriginal }
            )
        )
        vendaDao.insertItens(itensVenda.map { it.copy(vendaId = vendaId) })

        val descricao = "Compra: " + descricoes.joinToString(", ")
        movimentacaoDao.insert(
            MovimentacaoConta(
                clienteId = cliente.id,
                tipo = TipoMovimentacao.COMPRA,
                valorCentavos = total,
                dataHoraOcorrencia = dataHoraOcorrencia,
                dataHoraRegistro = dataHoraRegistro,
                descricao = descricao,
                vendaId = vendaId
            )
        )
        return VendaRegistrada(vendaId, cliente.nome, total, descricao)
    }

    // --- EXCLUSÃO DE VENDA ---

    suspend fun getVenda(vendaId: Long): Venda? = vendaDao.getById(vendaId)

    /**
     * Exclui uma venda: devolve os itens ao estoque, remove o débito da conta do cliente
     * e cancela as cobranças Pix pendentes que dependiam dela.
     * Pagamentos já recebidos não são apagados: continuam na conta do cliente como crédito.
     */
    suspend fun excluirVenda(vendaId: Long): Result<VendaExcluida> = runCatching {
        database.withTransaction {
            val vendaComItens = vendaDao.getVendaComItensById(vendaId) ?: error("Venda #$vendaId não encontrada.")
            val venda = vendaComItens.venda
            val movimentacoes = movimentacaoDao.getCompraDaVenda(vendaId)
            val emAbertoAntes = vendaDao.getIdsEmAberto(venda.clienteId).toSet()

            for (item in vendaComItens.itens) {
                val produto = produtoDao.getById(item.produtoId) ?: continue
                produtoDao.atualizarEstoque(produto.id, produto.estoqueAtual + item.quantidade)
            }

            movimentacaoDao.deleteCompraDaVenda(vendaId)
            vendaDao.deleteItens(vendaId)
            vendaDao.deleteById(vendaId)

            // QR desta venda deixa de valer; o da dívida total também, porque o valor da dívida mudou
            val pixDao = database.pixDao()
            val pendentes = listOfNotNull(pixDao.getPendentePorVenda(vendaId)) +
                pixDao.getPendentesDividaCliente(venda.clienteId)
            pendentes.forEach { pixDao.atualizarCobranca(it.copy(status = StatusCobranca.CANCELADA)) }

            atualizarVendasECobrancas(database, venda.clienteId, System.currentTimeMillis())
            val quitadas = emAbertoAntes - vendaId - vendaDao.getIdsEmAberto(venda.clienteId).toSet()

            VendaExcluida(vendaComItens, movimentacoes, pendentes, quitadas.toList())
        }
    }

    /**
     * Exclui um dinheiro recebido (pagamento) lançado por engano. O valor volta a constar como
     * dívida; as vendas que esse pagamento tinha quitado voltam a "em aberto" (se o cliente ainda
     * deve algo); a cobrança Pix ligada a ele é cancelada e o Pix lido da notificação fica ignorado.
     */
    suspend fun excluirPagamento(movimentacaoId: Long): Result<PagamentoExcluido> = runCatching {
        database.withTransaction {
            val mov = movimentacaoDao.getById(movimentacaoId) ?: error("Pagamento não encontrado.")
            check(mov.tipo == TipoMovimentacao.PAGAMENTO) { "Só dá para excluir aqui dinheiro recebido." }
            val pixDao = database.pixDao()
            val cobranca = pixDao.getCobrancaPorMovimentacao(movimentacaoId)
            val pixRecebidos = cobranca?.let { pixDao.getPixRecebidosPorCobranca(it.id) } ?: emptyList()

            movimentacaoDao.deleteById(movimentacaoId)

            cobranca?.let {
                pixDao.atualizarCobranca(it.copy(status = StatusCobranca.CANCELADA, movimentacaoId = null))
            }
            pixRecebidos.forEach {
                pixDao.atualizarPixRecebido(it.copy(status = StatusPixRecebido.IGNORADO, cobrancaId = null))
            }

            // Vendas que este pagamento marcou como pagas (mesmo momento do pagamento ou do lançamento)
            val momentos = listOfNotNull(mov.dataHoraOcorrencia, mov.dataHoraRegistro, cobranca?.dataHoraPagamento).distinct()
            val marcadas = (vendaDao.getPagasEm(mov.clienteId, momentos) +
                listOfNotNull(cobranca?.vendaId?.let { vendaDao.getById(it) }))
                .filter { it.dataHoraPagamento != null }
                .distinctBy { it.id }
            val saldo = movimentacaoDao.calcularSaldoCliente(mov.clienteId)
            val desmarcadas = if (saldo < 0) marcadas else emptyList()
            desmarcadas.forEach { vendaDao.definirPagamento(it.id, null) }
            atualizarVendasECobrancas(database, mov.clienteId, System.currentTimeMillis())

            PagamentoExcluido(
                movimentacao = mov,
                cobranca = cobranca,
                pixRecebidos = pixRecebidos,
                vendasDesmarcadas = desmarcadas.associate { it.id to it.dataHoraPagamento!! }
            )
        }
    }

    /** Desfaz a exclusão de um pagamento: volta tudo como estava. */
    suspend fun restaurarPagamento(excluido: PagamentoExcluido): Result<Unit> = runCatching {
        database.withTransaction {
            check(movimentacaoDao.getById(excluido.movimentacao.id) == null) { "Este pagamento já existe." }
            movimentacaoDao.insert(excluido.movimentacao)
            val pixDao = database.pixDao()
            excluido.cobranca?.let { pixDao.atualizarCobranca(it) }
            excluido.pixRecebidos.forEach { pixDao.atualizarPixRecebido(it) }
            excluido.vendasDesmarcadas.forEach { (vendaId, pagaEm) -> vendaDao.definirPagamento(vendaId, pagaEm) }
            atualizarVendasECobrancas(database, excluido.movimentacao.clienteId, System.currentTimeMillis())
        }
    }

    /** Desfaz uma exclusão: recria a venda com o mesmo número, itens e débito, e reverte estoque e cobranças. */
    suspend fun restaurarVenda(excluida: VendaExcluida): Result<Unit> = runCatching {
        database.withTransaction {
            check(vendaDao.getById(excluida.vendaId) == null) { "A Venda #${excluida.vendaId} já existe." }

            for (item in excluida.vendaComItens.itens) {
                val produto = produtoDao.getById(item.produtoId)
                    ?: error("O produto '${item.nomeProdutoSnapshot}' foi excluído; não dá para restaurar a venda.")
                check(produto.estoqueAtual >= item.quantidade) {
                    "Estoque de '${produto.nomeExibicao}' insuficiente para restaurar a venda " +
                        "(disponível: ${produto.estoqueAtual}, necessário: ${item.quantidade})."
                }
                produtoDao.atualizarEstoque(produto.id, produto.estoqueAtual - item.quantidade)
            }

            vendaDao.insertVenda(excluida.vendaComItens.venda)
            vendaDao.insertItens(excluida.vendaComItens.itens)
            excluida.movimentacoes.forEach { movimentacaoDao.insert(it) }

            if (excluida.vendasQuitadasPelaExclusao.isNotEmpty()) {
                vendaDao.desmarcarPagas(excluida.vendasQuitadasPelaExclusao)
            }

            // Reabre as cobranças que a exclusão cancelou, se ninguém mexeu nelas depois
            val pixDao = database.pixDao()
            for (cobranca in excluida.cobrancasCanceladas) {
                val atual = pixDao.getCobranca(cobranca.id) ?: continue
                if (atual.status == StatusCobranca.CANCELADA) {
                    pixDao.atualizarCobranca(atual.copy(status = StatusCobranca.PENDENTE))
                }
            }
            atualizarVendasECobrancas(database, excluida.vendaComItens.venda.clienteId, System.currentTimeMillis())
        }
    }

    // --- PALAVRAS-CHAVE DA NOTA FISCAL ---

    val palavrasChave: Flow<List<PalavraChaveComProduto>> = database.palavraChaveDao().observarTodas()

    suspend fun getPalavrasChaveSync(): List<PalavraChaveProduto> = database.palavraChaveDao().getTodasSync()

    /** Cadastra uma palavra-chave para o produto. Falha se ela já estiver ligada a outro produto. */
    suspend fun adicionarPalavraChave(termo: String, produtoId: Long): Result<Unit> = runCatching {
        val texto = termo.trim().replace(Regex("""\s+"""), " ")
        val normalizado = LeitorCupomFiscal.normalizarTermo(texto)
        require(normalizado.isNotEmpty()) { "Digite uma palavra-chave com pelo menos 2 letras." }
        val dao = database.palavraChaveDao()
        dao.getPorTermo(normalizado)?.let { existente ->
            val produto = produtoDao.getById(existente.produtoId)
            error(
                if (existente.produtoId == produtoId) "Essa palavra-chave já está cadastrada para este produto."
                else "\"${existente.termo}\" já está ligada a ${produto?.nomeExibicao ?: "outro produto"}. Exclua lá antes."
            )
        }
        checkNotNull(produtoDao.getById(produtoId)) { "Produto não encontrado." }
        dao.inserir(PalavraChaveProduto(termo = texto, termoNormalizado = normalizado, produtoId = produtoId))
    }

    suspend fun excluirPalavraChave(id: Long) = database.palavraChaveDao().excluir(id)

    // --- HISTÓRICO ---

    val todasMovimentacoesComCliente: Flow<List<MovimentacaoComCliente>> =
        movimentacaoDao.getAllWithCliente()

    val todasVendasComItens: Flow<List<VendaComItens>> =
        vendaDao.getAllVendasComItens()

    // --- COMPRAS (NOTAS FISCAIS DE ENTRADA) ---

    val comprasComItens: Flow<List<CompraComItens>> = compraDao.getAllComprasComItens()

    /**
     * Registra a nota fiscal de compra em uma única transação:
     * vincula/cria cada produto, soma a quantidade ao estoque e atualiza o custo de aquisição.
     */
    suspend fun registrarCompra(
        fornecedor: String?,
        numeroNota: String?,
        dataHoraCompra: Long,
        itens: List<ItemCompraEntrada>,
        observacao: String? = null
    ): Result<Long> {
        if (itens.isEmpty()) {
            return Result.failure(IllegalArgumentException("Adicione ao menos um item à nota."))
        }

        return runCatching {
            itens.forEach { item ->
                require(item.nome.isNotBlank()) { "Todos os itens precisam de um nome de produto." }
                require(item.quantidade > 0) { "A quantidade de '${item.nome}' deve ser maior que zero." }
                require(item.valorTotalCentavos >= 0) { "O valor de '${item.nome}' não pode ser negativo." }
            }

            database.withTransaction {
                val compraId = compraDao.insertCompra(
                    CompraNota(
                        fornecedor = fornecedor?.trim()?.ifBlank { null },
                        numeroNota = numeroNota?.trim()?.ifBlank { null },
                        dataHoraCompra = dataHoraCompra,
                        dataHoraRegistro = System.currentTimeMillis(),
                        valorTotalCentavos = itens.sumOf { it.valorTotalCentavos },
                        observacao = observacao?.trim()?.ifBlank { null }
                    )
                )

                val itensCompra = itens.map { item ->
                    val nome = item.nome.trim()
                    val variante = item.variante?.trim()?.ifBlank { null }

                    val produto = item.produtoId?.let { produtoDao.getById(it) }
                        ?: produtoDao.findByNomeEVariante(nome, variante)
                        ?: run {
                            val novoId = produtoDao.insert(
                                Produto(
                                    nome = nome,
                                    variante = variante,
                                    custoAquisicaoCentavos = item.custoUnitarioCentavos,
                                    precoVendaCentavos = item.precoVendaNovoProdutoCentavos.coerceAtLeast(0),
                                    estoqueAtual = 0
                                )
                            )
                            produtoDao.getById(novoId) ?: error("Erro ao cadastrar o produto '$nome'.")
                        }

                    produtoDao.update(
                        produto.copy(
                            estoqueAtual = produto.estoqueAtual + item.quantidade,
                            custoAquisicaoCentavos = item.custoUnitarioCentavos
                        )
                    )

                    ItemCompra(
                        compraId = compraId,
                        produtoId = produto.id,
                        nomeProdutoSnapshot = produto.nome,
                        varianteSnapshot = produto.variante,
                        quantidade = item.quantidade,
                        custoUnitarioCentavos = item.custoUnitarioCentavos,
                        valorTotalItemCentavos = item.valorTotalCentavos
                    )
                }

                compraDao.insertItens(itensCompra)
                compraId
            }
        }
    }

    /**
     * Exclui a nota e estorna do estoque as quantidades lançadas (sem ficar negativo).
     * O custo de aquisição não é revertido, pois pode ter sido alterado depois.
     */
    suspend fun excluirCompra(compraId: Long): Result<Unit> = runCatching {
        database.withTransaction {
            val compra = compraDao.getCompraComItensById(compraId)
                ?: error("Nota não encontrada.")
            compra.itens.forEach { item ->
                val produtoId = item.produtoId ?: return@forEach
                val produto = produtoDao.getById(produtoId) ?: return@forEach
                produtoDao.atualizarEstoque(
                    produto.id,
                    (produto.estoqueAtual - item.quantidade).coerceAtLeast(0)
                )
            }
            compraDao.deleteCompra(compra.compra)
        }
    }
}
