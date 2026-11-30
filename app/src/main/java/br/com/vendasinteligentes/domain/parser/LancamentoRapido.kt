package br.com.vendasinteligentes.domain.parser

import br.com.vendasinteligentes.data.local.entity.Produto

/**
 * Monta as linhas do livro-caixa a partir do formulário de lançamento rápido
 * (cliente → Compra/Pagamento → item ou valor). As linhas seguem o mesmo formato
 * do texto livre, então passam pelo [LivroCaixaParser] como qualquer outra.
 */
object LancamentoRapido {

    /** Nome do produto como o parser reconhece exatamente (nome + variante). */
    fun nomeCompleto(produto: Produto): String =
        if (produto.variante.isNullOrBlank()) produto.nome else "${produto.nome} ${produto.variante}"

    fun linhaCompra(cliente: String, quantidade: Int, produto: Produto): String? {
        val nome = cliente.trim().replace(Regex("\\s+"), " ")
        if (nome.isEmpty() || quantidade <= 0) return null
        return "$nome comprou $quantidade ${nomeCompleto(produto)}"
    }

    fun linhaPagamento(cliente: String, valorCentavos: Long): String? {
        val nome = cliente.trim().replace(Regex("\\s+"), " ")
        if (nome.isEmpty() || valorCentavos <= 0) return null
        val reais = valorCentavos / 100
        val centavos = valorCentavos % 100
        val valor = if (centavos == 0L) "$reais" else "$reais,${centavos.toString().padStart(2, '0')}"
        return "$nome me pagou $valor"
    }

    /**
     * Remove a linha [linhaNumero] (começa em 1) do rascunho. Só remove se a linha ainda for
     * [textoEsperado] — a prévia pode estar um instante atrás do texto. Devolve null se não bater.
     */
    fun removerLinha(rascunho: String, linhaNumero: Int, textoEsperado: String): String? {
        val linhas = rascunho.lines()
        val i = linhaNumero - 1
        if (i !in linhas.indices || linhas[i] != textoEsperado) return null
        return linhas.filterIndexed { idx, _ -> idx != i }.joinToString("\n")
    }

    /** Acrescenta a linha no fim do rascunho, cada lançamento numa linha. */
    fun acrescentar(rascunho: String, linha: String): String {
        val base = rascunho.trimEnd()
        return if (base.isEmpty()) linha else "$base\n$linha"
    }
}
