package br.com.vendasinteligentes.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import br.com.vendasinteligentes.data.local.entity.Produto
import br.com.vendasinteligentes.data.local.model.PalavraChaveComProduto
import br.com.vendasinteligentes.data.repository.VendasRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PalavrasChaveViewModel(private val repository: VendasRepository) : ViewModel() {

    val palavras: StateFlow<List<PalavraChaveComProduto>> = repository.palavrasChave
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val produtos: StateFlow<List<Produto>> = repository.produtos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _erro = MutableStateFlow<String?>(null)
    val erro: StateFlow<String?> = _erro.asStateFlow()

    /** Devolve true se salvou (para a tela limpar o campo). */
    fun adicionar(termo: String, produtoId: Long?, aoSalvar: () -> Unit) {
        if (produtoId == null) {
            _erro.value = "Escolha o produto."
            return
        }
        viewModelScope.launch {
            repository.adicionarPalavraChave(termo, produtoId)
                .onSuccess { _erro.value = null; aoSalvar() }
                .onFailure { _erro.value = it.message ?: "Não foi possível salvar." }
        }
    }

    fun excluir(id: Long) {
        viewModelScope.launch { repository.excluirPalavraChave(id) }
    }

    fun limparErro() {
        _erro.value = null
    }

    class Factory(private val repository: VendasRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = PalavrasChaveViewModel(repository) as T
    }
}
