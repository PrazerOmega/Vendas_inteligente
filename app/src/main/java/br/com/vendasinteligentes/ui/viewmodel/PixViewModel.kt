package br.com.vendasinteligentes.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import br.com.vendasinteligentes.data.local.entity.PixRecebido
import br.com.vendasinteligentes.data.local.model.CobrancaComCliente
import br.com.vendasinteligentes.data.repository.PixConfigStore
import br.com.vendasinteligentes.data.repository.PixRepository
import br.com.vendasinteligentes.domain.pix.PixConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Pix que ficou aguardando escolha, com as cobranças que podem recebê-lo. */
data class EscolhaPix(val pix: PixRecebido, val candidatas: List<CobrancaComCliente>)

@OptIn(ExperimentalCoroutinesApi::class)
class PixViewModel(
    private val pixRepository: PixRepository,
    private val configStore: PixConfigStore
) : ViewModel() {

    val config: StateFlow<PixConfig?> = configStore.config

    val cobrancasPendentes: StateFlow<List<CobrancaComCliente>> = pixRepository.cobrancasPendentes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pixRecebidos: StateFlow<List<PixRecebido>> = pixRepository.pixRecebidos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _cobrancaAbertaId = MutableStateFlow<Long?>(null)
    val cobrancaAberta: StateFlow<CobrancaComCliente?> = _cobrancaAbertaId.flatMapLatest { id ->
        if (id == null) flowOf(null) else pixRepository.observarCobranca(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _escolha = MutableStateFlow<EscolhaPix?>(null)
    val escolha: StateFlow<EscolhaPix?> = _escolha

    private val _mensagem = MutableStateFlow<String?>(null)
    val mensagem: StateFlow<String?> = _mensagem

    /** Retorna o erro de validação, ou nulo se salvou. */
    fun salvarConfig(novaConfig: PixConfig): String? {
        novaConfig.validar()?.let { return it }
        configStore.salvar(novaConfig)
        _mensagem.value = "Configuração Pix salva."
        return null
    }

    fun abrirCobranca(id: Long) { _cobrancaAbertaId.value = id }
    fun fecharCobranca() { _cobrancaAbertaId.value = null }

    fun registrarRecebimentoManual(cobrancaId: Long) = executar { pixRepository.registrarRecebimentoManual(cobrancaId) }

    fun cancelarCobranca(cobrancaId: Long) = executar {
        pixRepository.cancelarCobranca(cobrancaId)
        _cobrancaAbertaId.value = null
    }

    fun abrirEscolha(pix: PixRecebido) = executar {
        _escolha.value = EscolhaPix(pix, pixRepository.candidatasPara(pix.id))
    }

    fun fecharEscolha() { _escolha.value = null }

    fun resolverPix(pixId: Long, cobrancaId: Long) = executar {
        pixRepository.resolverPix(pixId, cobrancaId)
        _escolha.value = null
        _mensagem.value = "Pagamento registrado."
    }

    fun ignorarPix(pixId: Long) = executar {
        pixRepository.ignorarPix(pixId)
        _escolha.value = null
    }

    fun limparMensagem() { _mensagem.value = null }

    private fun executar(acao: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                acao()
            } catch (e: Exception) {
                _mensagem.value = e.message ?: "Erro inesperado."
            }
        }
    }

    class Factory(
        private val pixRepository: PixRepository,
        private val configStore: PixConfigStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PixViewModel(pixRepository, configStore) as T
        }
    }
}
