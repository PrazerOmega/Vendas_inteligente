package br.com.vendasinteligentes.domain.pix

enum class TipoChavePix(val rotulo: String) {
    CPF_CNPJ("CPF/CNPJ"),
    CELULAR("Celular"),
    EMAIL("E-mail"),
    ALEATORIA("Chave aleatória")
}

/** Dados do recebedor usados para montar o QR Pix. */
data class PixConfig(
    val tipoChave: TipoChavePix,
    val chave: String,
    val nomeRecebedor: String,
    val cidade: String
) {
    /** Retorna a mensagem do primeiro problema encontrado, ou nulo se a configuração está válida. */
    fun validar(): String? {
        PixBrCode.normalizarChave(tipoChave, chave).exceptionOrNull()?.let { return it.message }
        if (PixBrCode.limparTexto(nomeRecebedor, 25).isBlank()) return "Informe o nome do recebedor."
        if (PixBrCode.limparTexto(cidade, 15).isBlank()) return "Informe a cidade."
        return null
    }
}
