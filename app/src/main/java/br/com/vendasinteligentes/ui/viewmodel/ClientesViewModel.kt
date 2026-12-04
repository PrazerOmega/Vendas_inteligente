package br.com.vendasinteligentes.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import br.com.vendasinteligentes.data.local.entity.Cliente
import br.com.vendasinteligentes.data.local.model.ClienteComSaldo
import br.com.vendasinteligentes.data.local.model.CobrancaComCliente
import br.com.vendasinteligentes.data.local.model.MovimentacaoExtrato
import br.com.vendasinteligentes.data.repository.PixRepository
import br.com.vendasinteligentes.data.repository.ClienteExcluido
import br.com.vendasinteligentes.data.repository.VendaExcluida
import br.com.vendasinteligentes.data.repository.VendasRepository
import br.com.vendasinteligentes.util.Formatters
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ClientesUiState(
    val clientesComSaldo: List<ClienteComSaldo> = emptyList(),
    val termoBusca: String = "",
    val clienteSelecionado: ClienteComSaldo? = null,
    val extratoSelecionado: List<MovimentacaoExtrato> = emptyList(),
    val mostrarDialogoNovoCliente: Boolean = false,
    val erro: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class ClientesViewModel(
    private val repository: VendasRepository,
    private val pixRepository: PixRepository
) : ViewModel() {

    private val _termoBusca = MutableStateFlow("")
    private val _clienteSelecionadoId = MutableStateFlow<Long?>(null)
    private val _mostrarDialogo = MutableStateFlow(false)
    private val _erro = MutableStateFlow<String?>(null)

    // Observa o cliente pelo id para o saldo do diálogo acompanhar pagamentos que chegam por Pix
    private val _clienteSelecionado = _clienteSelecionadoId.flatMapLatest { id ->
        if (id == null) flowOf(null) else repository.getClienteComSaldo(id)
    }

    private val _extrato = _clienteSelecionadoId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.getExtratoCliente(id)
    }

    private val _cobrancaAbertaId = MutableStateFlow<Long?>(null)

    /** Cobrança Pix cujo QR está aberto na tela; acompanha o status em tempo real. */
    val cobrancaAberta: StateFlow<CobrancaComCliente?> = _cobrancaAbertaId.flatMapLatest { id ->
        if (id == null) flowOf(null) else pixRepository.observarCobranca(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _mensagemPix = MutableStateFlow<String?>(null)
    val mensagemPix: StateFlow<String?> = _mensagemPix

    private val _dados = combine(
        repository.clientesComSaldo,
        _termoBusca,
        _clienteSelecionado,
        _extrato
    ) { lista, busca, selecionado, extratoLista ->
        val filtrados = if (busca.isBlank()) {
            lista
        } else {
            val q = Formatters.normalizarTexto(busca)
            lista.filter { Formatters.normalizarTexto(it.cliente.nome).contains(q) }
        }
        Triple(filtrados, selecionado, extratoLista)
    }

    val uiState: StateFlow<ClientesUiState> = combine(
        _dados,
        _mostrarDialogo,
        _erro,
        _termoBusca
    ) { dados, dialogo, erroMsg, busca ->
        ClientesUiState(
            clientesComSaldo = dados.first,
            termoBusca = busca,
            clienteSelecionado = dados.second,
            extratoSelecionado = dados.third,
            mostrarDialogoNovoCliente = dialogo,
            erro = erroMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ClientesUiState()
    )

    fun onBuscaAlterada(novaBusca: String) {
        _termoBusca.value = novaBusca
    }

    fun selecionarCliente(cliente: ClienteComSaldo?) {
        _clienteSelecionadoId.value = cliente?.cliente?.id
        _ultimaExclusao.value = null
    }

    fun cobrarVenda(vendaId: Long) = abrirCobranca { pixRepository.gerarCobrancaVenda(vendaId) }

    fun cobrarDividaTotal(clienteId: Long) = abrirCobranca { pixRepository.gerarCobrancaDivida(clienteId) }

    private fun abrirCobranca(gerar: suspend () -> Long) {
        viewModelScope.launch {
            try {
                _cobrancaAbertaId.value = gerar()
            } catch (e: Exception) {
                _mensagemPix.value = e.message ?: "Não foi possível gerar o QR code."
            }
        }
    }

    fun fecharCobranca() {
        _cobrancaAbertaId.value = null
    }

    fun registrarRecebimentoManual(cobrancaId: Long) {
        viewModelScope.launch {
            try {
                pixRepository.registrarRecebimentoManual(cobrancaId)
            } catch (e: Exception) {
                _mensagemPix.value = e.message ?: "Não foi possível registrar o recebimento."
            }
        }
    }

    fun cancelarCobranca(cobrancaId: Long) {
        viewModelScope.launch {
            pixRepository.cancelarCobranca(cobrancaId)
            _cobrancaAbertaId.value = null
        }
    }

    private val _mensagem = MutableStateFlow<String?>(null)
    /** Mensagens gerais (ex.: falha ao excluir venda). */
    val mensagem: StateFlow<String?> = _mensagem

    private val _ultimaExclusao = MutableStateFlow<VendaExcluida?>(null)
    /** Última venda excluída no extrato aberto, enquanto ainda dá para desfazer. */
    val ultimaExclusao: StateFlow<VendaExcluida?> = _ultimaExclusao

    fun excluirVenda(vendaId: Long) {
        viewModelScope.launch {
            repository.excluirVenda(vendaId)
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

    private val _clienteExcluido = MutableStateFlow<ClienteExcluido?>(null)
    /** Último cliente excluído, enquanto ainda dá para desfazer. */
    val clienteExcluido: StateFlow<ClienteExcluido?> = _clienteExcluido

    fun excluirCliente(clienteId: Long) {
        viewModelScope.launch {
            repository.excluirCliente(clienteId)
                .onSuccess {
                    _clienteSelecionadoId.value = null
                    _ultimaExclusao.value = null
                    _clienteExcluido.value = it
                }
                .onFailure { _mensagem.value = it.message ?: "Não foi possível excluir o cliente." }
        }
    }

    fun desfazerExclusaoCliente() {
        val excluido = _clienteExcluido.value ?: return
        _clienteExcluido.value = null
        viewModelScope.launch {
            repository.restaurarCliente(excluido).onFailure {
                _mensagem.value = "Não foi possível desfazer: ${it.message}"
            }
        }
    }

    fun descartarDesfazerCliente() {
        _clienteExcluido.value = null
    }

    fun limparMensagem() {
        _mensagem.value = null
    }

    fun limparMensagemPix() {
        _mensagemPix.value = null
    }

    fun abrirDialogoNovoCliente() {
        _erro.value = null
        _mostrarDialogo.value = true
    }

    fun fecharDialogo() {
        _mostrarDialogo.value = false
        _erro.value = null
    }

    fun salvarCliente(nome: String) {
        if (nome.isBlank() || nome.trim().length < 2) {
            _erro.value = "O nome do cliente deve ter ao menos 2 caracteres."
            return
        }

        viewModelScope.launch {
            try {
                repository.salvarCliente(
                    Cliente(
                        nome = nome
                    )
                )
                fecharDialogo()
            } catch (e: Exception) {
                _erro.value = e.message ?: "Erro ao salvar cliente."
            }
        }
    }

    class Factory(
        private val repository: VendasRepository,
        private val pixRepository: PixRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ClientesViewModel(repository, pixRepository) as T
        }
    }
}
