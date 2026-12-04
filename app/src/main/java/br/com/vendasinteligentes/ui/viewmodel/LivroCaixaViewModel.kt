package br.com.vendasinteligentes.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import br.com.vendasinteligentes.data.local.entity.Cliente
import br.com.vendasinteligentes.data.local.entity.Produto
import br.com.vendasinteligentes.data.local.model.CobrancaComCliente
import br.com.vendasinteligentes.data.repository.PixRepository
import br.com.vendasinteligentes.data.repository.VendaRegistrada
import br.com.vendasinteligentes.data.repository.VendasRepository
import br.com.vendasinteligentes.domain.parser.LancamentoRapido
import br.com.vendasinteligentes.domain.parser.LivroCaixaParser
import br.com.vendasinteligentes.domain.parser.ResultadoInterpretacao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LivroCaixaUiState(
    val textoRascunho: String = "",
    val dataHoraInicioRascunho: Long? = null,
    val resultado: ResultadoInterpretacao? = null,
    /** Texto de onde saiu [resultado]; difere de [textoRascunho] enquanto a nova interpretação não termina. */
    val textoInterpretado: String? = null,
    val emExecucao: Boolean = false,
    val mensagemSucesso: String? = null,
    val mensagemErro: String? = null,
    /** Vendas do último lote confirmado, para gerar o QR Pix na hora. */
    val vendasRegistradas: List<VendaRegistrada> = emptyList()
) {
    /** Só confirma a prévia do texto que está na tela, e uma vez por vez. */
    val podeConfirmar: Boolean
        get() = resultado?.valido == true && textoInterpretado == textoRascunho && !emExecucao
}

@OptIn(ExperimentalCoroutinesApi::class)
class LivroCaixaViewModel(
    private val repository: VendasRepository,
    private val pixRepository: PixRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LivroCaixaUiState())
    val uiState: StateFlow<LivroCaixaUiState> = _uiState.asStateFlow()

    private var autoSaveJob: Job? = null
    private var interpretacaoJob: Job? = null

    private val _cobrancaAbertaId = MutableStateFlow<Long?>(null)

    /** Cobrança Pix aberta logo após a compra; acompanha o status até o Pix cair. */
    val cobrancaAberta: StateFlow<CobrancaComCliente?> = _cobrancaAbertaId.flatMapLatest { id ->
        if (id == null) flowOf(null) else pixRepository.observarCobranca(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Listas para o formulário de lançamento rápido. */
    val produtos: StateFlow<List<Produto>> = repository.produtos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val clientes: StateFlow<List<Cliente>> = repository.clientesComSaldo
        .map { lista -> lista.map { it.cliente } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        carregarRascunho()
    }

    /** Exclui da prévia (e do rascunho) uma linha adicionada sem querer. */
    fun removerLinha(linhaNumero: Int, textoLinha: String) {
        val novo = LancamentoRapido.removerLinha(_uiState.value.textoRascunho, linhaNumero, textoLinha) ?: return
        onTextoAlterado(novo)
    }

    /** Lançamento rápido: acrescenta a linha montada pelo formulário ao rascunho. */
    fun adicionarLinha(linha: String) {
        onTextoAlterado(LancamentoRapido.acrescentar(_uiState.value.textoRascunho, linha))
    }

    private fun carregarRascunho() {
        viewModelScope.launch {
            val rascunho = repository.rascunho.firstOrNull()
            if (rascunho != null) {
                _uiState.update {
                    it.copy(
                        textoRascunho = rascunho.texto,
                        dataHoraInicioRascunho = rascunho.dataHoraInicioRascunho
                    )
                }
                if (rascunho.texto.isNotBlank()) {
                    interpretarTexto(rascunho.texto)
                }
            }
        }
    }

    fun onTextoAlterado(novoTexto: String) {
        _uiState.update {
            it.copy(
                textoRascunho = novoTexto,
                mensagemSucesso = null,
                mensagemErro = null,
                vendasRegistradas = if (novoTexto.isBlank()) it.vendasRegistradas else emptyList()
            )
        }

        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(400)
            repository.salvarTextoRascunho(novoTexto)
            interpretarTexto(novoTexto)
        }
    }

    fun interpretarTexto(texto: String = _uiState.value.textoRascunho) {
        // Uma interpretação mais nova substitui a anterior, que ainda poderia terminar depois
        interpretacaoJob?.cancel()
        if (texto.isBlank()) {
            _uiState.update { it.copy(resultado = null, textoInterpretado = null) }
            return
        }

        interpretacaoJob = viewModelScope.launch {
            val produtos = repository.getProdutosSync()
            val clientes = repository.getClientesSync()
            // Fora da thread da interface: compara cada linha com todos os produtos e clientes
            val resultado = withContext(Dispatchers.Default) {
                LivroCaixaParser.interpretar(texto, produtos, clientes)
            }
            _uiState.update { it.copy(resultado = resultado, textoInterpretado = texto) }
        }
    }

    fun confirmarLote() {
        val estado = _uiState.value
        if (!estado.podeConfirmar) return
        val resultado = estado.resultado ?: return

        // Marca antes de lançar a corrotina: um segundo toque rápido já encontra emExecucao = true
        _uiState.update {
            it.copy(emExecucao = true, mensagemErro = null, mensagemSucesso = null, vendasRegistradas = emptyList())
        }
        viewModelScope.launch {
            val res = repository.confirmarOperacoes(resultado.itens)
            res.fold(
                onSuccess = { vendas ->
                    // O lote foi gravado: limpa o rascunho para não ser confirmado de novo
                    autoSaveJob?.cancel()
                    interpretacaoJob?.cancel()
                    _uiState.update {
                        it.copy(
                            textoRascunho = "",
                            dataHoraInicioRascunho = null,
                            resultado = null,
                            textoInterpretado = null,
                            emExecucao = false,
                            mensagemSucesso = "Operações confirmadas e registradas com sucesso!",
                            vendasRegistradas = vendas
                        )
                    }
                },
                onFailure = { erro ->
                    _uiState.update {
                        it.copy(
                            emExecucao = false,
                            mensagemErro = erro.message ?: "Erro ao registrar operações."
                        )
                    }
                }
            )
        }
    }

    fun limparMensagens() {
        _uiState.update { it.copy(mensagemSucesso = null, mensagemErro = null, vendasRegistradas = emptyList()) }
    }

    fun gerarQrVenda(vendaId: Long) {
        viewModelScope.launch {
            try {
                _cobrancaAbertaId.value = pixRepository.gerarCobrancaVenda(vendaId)
            } catch (e: Exception) {
                _uiState.update { it.copy(mensagemErro = e.message ?: "Não foi possível gerar o QR code.") }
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
                _uiState.update { it.copy(mensagemErro = e.message ?: "Não foi possível registrar o recebimento.") }
            }
        }
    }

    fun cancelarCobranca(cobrancaId: Long) {
        viewModelScope.launch {
            pixRepository.cancelarCobranca(cobrancaId)
            _cobrancaAbertaId.value = null
        }
    }

    class Factory(
        private val repository: VendasRepository,
        private val pixRepository: PixRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LivroCaixaViewModel(repository, pixRepository) as T
        }
    }
}
