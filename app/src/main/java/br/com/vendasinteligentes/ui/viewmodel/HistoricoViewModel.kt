package br.com.vendasinteligentes.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import br.com.vendasinteligentes.data.local.entity.TipoMovimentacao
import br.com.vendasinteligentes.data.local.model.MovimentacaoComCliente
import br.com.vendasinteligentes.data.repository.PagamentoExcluido
import br.com.vendasinteligentes.data.repository.VendaExcluida
import br.com.vendasinteligentes.data.repository.VendasRepository
import br.com.vendasinteligentes.ui.components.VendaParaExcluir
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class FiltroHistorico {
    TODOS,
    COMPRAS,
    PAGAMENTOS
}

data class HistoricoUiState(
    val movimentacoes: List<MovimentacaoComCliente> = emptyList(),
    val filtro: FiltroHistorico = FiltroHistorico.TODOS
)

class HistoricoViewModel(private val repository: VendasRepository) : ViewModel() {

    private val _filtro = MutableStateFlow(FiltroHistorico.TODOS)

    val uiState: StateFlow<HistoricoUiState> = combine(
        repository.todasMovimentacoesComCliente,
        _filtro
    ) { lista, filtroAtual ->
        val filtrados = when (filtroAtual) {
            FiltroHistorico.TODOS -> lista
            FiltroHistorico.COMPRAS -> lista.filter { it.movimentacao.tipo == TipoMovimentacao.COMPRA }
            FiltroHistorico.PAGAMENTOS -> lista.filter { it.movimentacao.tipo == TipoMovimentacao.PAGAMENTO }
        }
        HistoricoUiState(movimentacoes = filtrados, filtro = filtroAtual)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HistoricoUiState()
    )

    fun onFiltroSelecionado(novoFiltro: FiltroHistorico) {
        _filtro.value = novoFiltro
    }

    private val _vendaParaExcluir = MutableStateFlow<VendaParaExcluir?>(null)
    val vendaParaExcluir: StateFlow<VendaParaExcluir?> = _vendaParaExcluir

    private val _mensagem = MutableStateFlow<String?>(null)
    val mensagem: StateFlow<String?> = _mensagem

    /** Busca a situação atual da venda (paga ou não) antes de pedir a confirmação. */
    fun pedirExclusao(item: MovimentacaoComCliente) {
        val vendaId = item.movimentacao.vendaId ?: return
        viewModelScope.launch {
            val venda = repository.getVenda(vendaId)
            if (venda == null) {
                _mensagem.value = "Venda #$vendaId não encontrada."
                return@launch
            }
            _vendaParaExcluir.value = VendaParaExcluir(
                vendaId = vendaId,
                nomeCliente = item.cliente.nome,
                descricao = item.movimentacao.descricao,
                valorCentavos = venda.valorTotalCentavos,
                paga = venda.dataHoraPagamento != null
            )
        }
    }

    private val _ultimaExclusao = MutableStateFlow<VendaExcluida?>(null)
    /** Última venda excluída, enquanto ainda dá para desfazer. */
    val ultimaExclusao: StateFlow<VendaExcluida?> = _ultimaExclusao

    fun confirmarExclusao() {
        val venda = _vendaParaExcluir.value ?: return
        _vendaParaExcluir.value = null
        viewModelScope.launch {
            repository.excluirVenda(venda.vendaId)
                .onSuccess { _ultimaExclusao.value = it }
                .onFailure { _mensagem.value = it.message ?: "Não foi possível excluir a venda." }
        }
    }

    fun desfazerExclusao() {
        val excluida = _ultimaExclusao.value ?: return
        _ultimaExclusao.value = null
        viewModelScope.launch {
            repository.restaurarVenda(excluida).onFailure {
                _mensagem.value = "Não foi possível desfazer: ${it.message}"
            }
        }
    }

    fun descartarDesfazer() {
        _ultimaExclusao.value = null
    }

    // --- Excluir dinheiro recebido ---

    private val _pagamentoParaExcluir = MutableStateFlow<MovimentacaoComCliente?>(null)
    val pagamentoParaExcluir: StateFlow<MovimentacaoComCliente?> = _pagamentoParaExcluir

    private val _ultimoPagamentoExcluido = MutableStateFlow<PagamentoExcluido?>(null)
    /** Último pagamento excluído, enquanto ainda dá para desfazer. */
    val ultimoPagamentoExcluido: StateFlow<PagamentoExcluido?> = _ultimoPagamentoExcluido

    fun pedirExclusaoPagamento(item: MovimentacaoComCliente) {
        if (item.movimentacao.tipo == TipoMovimentacao.PAGAMENTO) _pagamentoParaExcluir.value = item
    }

    fun cancelarExclusaoPagamento() {
        _pagamentoParaExcluir.value = null
    }

    fun confirmarExclusaoPagamento() {
        val item = _pagamentoParaExcluir.value ?: return
        _pagamentoParaExcluir.value = null
        viewModelScope.launch {
            repository.excluirPagamento(item.movimentacao.id)
                .onSuccess { _ultimoPagamentoExcluido.value = it }
                .onFailure { _mensagem.value = it.message ?: "Não foi possível excluir o pagamento." }
        }
    }

    fun desfazerExclusaoPagamento() {
        val excluido = _ultimoPagamentoExcluido.value ?: return
        _ultimoPagamentoExcluido.value = null
        viewModelScope.launch {
            repository.restaurarPagamento(excluido).onFailure {
                _mensagem.value = "Não foi possível desfazer: ${it.message}"
            }
        }
    }

    fun descartarDesfazerPagamento() {
        _ultimoPagamentoExcluido.value = null
    }

    fun cancelarExclusao() {
        _vendaParaExcluir.value = null
    }

    fun limparMensagem() {
        _mensagem.value = null
    }

    class Factory(private val repository: VendasRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HistoricoViewModel(repository) as T
        }
    }
}
