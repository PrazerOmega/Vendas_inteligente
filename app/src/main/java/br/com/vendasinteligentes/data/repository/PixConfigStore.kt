package br.com.vendasinteligentes.data.repository

import android.content.Context
import br.com.vendasinteligentes.domain.pix.PixConfig
import br.com.vendasinteligentes.domain.pix.TipoChavePix
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Guarda a chave Pix, o nome e a cidade do recebedor no próprio aparelho. */
class PixConfigStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("pix_config", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(ler())

    val config: StateFlow<PixConfig?> = _config.asStateFlow()

    fun atual(): PixConfig? = _config.value

    fun salvar(config: PixConfig) {
        prefs.edit()
            .putString(KEY_TIPO, config.tipoChave.name)
            .putString(KEY_CHAVE, config.chave)
            .putString(KEY_NOME, config.nomeRecebedor)
            .putString(KEY_CIDADE, config.cidade)
            .apply()
        _config.value = config
    }

    private fun ler(): PixConfig? {
        val tipo = prefs.getString(KEY_TIPO, null)?.let { runCatching { TipoChavePix.valueOf(it) }.getOrNull() }
        val chave = prefs.getString(KEY_CHAVE, null)
        val nome = prefs.getString(KEY_NOME, null)
        val cidade = prefs.getString(KEY_CIDADE, null)
        if (tipo == null || chave == null || nome == null || cidade == null) return null
        return PixConfig(tipo, chave, nome, cidade)
    }

    private companion object {
        const val KEY_TIPO = "tipo_chave"
        const val KEY_CHAVE = "chave"
        const val KEY_NOME = "nome_recebedor"
        const val KEY_CIDADE = "cidade"
    }
}
