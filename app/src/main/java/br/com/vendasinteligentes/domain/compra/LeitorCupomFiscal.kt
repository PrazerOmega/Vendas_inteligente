package br.com.vendasinteligentes.domain.compra

import br.com.vendasinteligentes.data.local.entity.PalavraChaveProduto
import br.com.vendasinteligentes.data.local.entity.Produto
import br.com.vendasinteligentes.util.Formatters
import kotlin.math.abs
import kotlin.math.roundToInt

/** Um pedaço de texto lido da foto, com a posição dele na imagem. */
data class TrechoOcr(val texto: String, val esquerda: Int, val topo: Int, val direita: Int, val base: Int) {
    val centroY: Float get() = (topo + base) / 2f
    val altura: Int get() = base - topo
}

/** Item lido do cupom. A quantidade vem como no papel (pode ser 0,5 kg). */
data class ItemCupom(
    val descricao: String,
    val quantidade: Double,
    val unidade: String?,
    val valorUnitarioCentavos: Long?,
    val valorTotalCentavos: Long,
    val textoOriginal: String
) {
    /** O estoque do app é em unidades inteiras: 0,5 kg vira 1; 2,0 vira 2. */
    val quantidadeInteira: Int get() = quantidade.roundToInt().coerceAtLeast(1)
    val quantidadeFracionada: Boolean get() = abs(quantidade - quantidade.roundToInt()) > 0.001
}

data class CupomLido(
    val itens: List<ItemCupom>,
    val totalCentavos: Long?,
    val fornecedor: String?,
    val data: String?,
    val numero: String?
) {
    val somaItensCentavos: Long get() = itens.sumOf { it.valorTotalCentavos }
    /** O total impresso no cupom bate com a soma dos itens lidos? (null se não achou o total) */
    val totalConfere: Boolean? get() = totalCentavos?.let { abs(it - somaItensCentavos) <= 1 }
}

/**
 * Interpreta o texto de um cupom fiscal (NFC-e / SAT) lido por OCR. Formatos comuns:
 *   001 7891234567890 REFRIG COCA COLA 2L 6 UN X 8,99 53,94
 *   001 7891234567890 REFRIG COCA COLA 2L
 *       6 UN X 8,99            53,94
 */
object LeitorCupomFiscal {

    private const val QTD = """(\d{1,4}(?:[.,]\d{1,3})?)"""
    private const val UN = """(UN|UND|UNID|KG|CX|PC|PCT|PT|FD|LT|L|G|GR|DZ|FR|GF|BD|SC|ML|BJ|EMB|PAC|FARD)"""
    private const val PRECO = """(\d{1,3}(?:\.\d{3})+,\d{2}|\d+[.,]\d{2})"""
    private const val FIM = """(?:\s*[A-Z]{1,3}\d{0,2})?\s*$"""

    /** Item inteiro numa linha: [nº] [código] descrição qtd [un] x unitário total */
    private val regexItemLinhaUnica = Regex(
        """^(?:\d{1,3}\s+)?(?:\d{4,14}\s+)?(.+?)\s+$QTD\s*$UN?\s*[X*]?\s*$PRECO\s+(?:[A-Z]{1,3}\s+)?$PRECO$FIM"""
    )

    /** Segunda linha de um item em duas linhas: qtd [un] x unitário total */
    private val regexQuantidadeEValores = Regex(
        """^$QTD\s*$UN?\s*[X*]\s*$PRECO\s+(?:.*?\s)?$PRECO$FIM"""
    )

    /** Primeira linha de um item em duas linhas: nº código descrição */
    private val regexInicioItem = Regex("""^(\d{1,3})\s+(?:\d{4,14}\s+)?([A-Z].*)$""")

    private val regexTotal = Regex("""(VALOR\s+TOTAL|TOTAL\s+R\$|VALOR\s+A\s+PAGAR|^TOTAL\b)""")
    private val regexData = Regex("""\b(\d{2}/\d{2}/\d{4})\b""")
    private val regexNumero = Regex("""(?:NFC-?E|EXTRATO|CUPOM|N[ºO°.]+)\s*(?:N[ºO°.]*\s*)?:?\s*(\d{3,9})""")
    private val palavrasDeCabecalho = listOf("CNPJ", "IE:", "I.E", "IM:", "DOCUMENTO AUXILIAR", "CUPOM FISCAL", "ENDERECO", "RUA ", "AV ", "AV.")

    /** Junta os trechos lidos em linhas, pela altura na imagem (o OCR costuma separar as colunas). */
    fun montarLinhas(trechos: List<TrechoOcr>): List<String> {
        if (trechos.isEmpty()) return emptyList()
        val ordenados = trechos.filter { it.texto.isNotBlank() }.sortedBy { it.centroY }
        val linhas = mutableListOf<MutableList<TrechoOcr>>()
        for (t in ordenados) {
            val atual = linhas.lastOrNull()
            if (atual != null) {
                val centro = atual.map { it.centroY }.average()
                val alturaMedia = atual.map { it.altura }.average().coerceAtLeast(1.0)
                if (abs(t.centroY - centro) <= alturaMedia * 0.5) {
                    atual += t
                    continue
                }
            }
            linhas += mutableListOf(t)
        }
        return linhas.map { linha -> linha.sortedBy { it.esquerda }.joinToString(" ") { it.texto.trim() } }
    }

    fun interpretar(linhasBrutas: List<String>): CupomLido {
        val linhas = linhasBrutas.map { normalizar(it) }.filter { it.isNotBlank() }
        val itens = mutableListOf<ItemCupom>()
        var total: Long? = null
        var inicioPendente: Pair<String, String>? = null // descrição, texto original

        for (linha in linhas) {
            if (regexTotal.containsMatchIn(linha)) {
                val valor = Regex(PRECO).findAll(linha).lastOrNull()?.value?.let(::centavos)
                if (valor != null && total == null && itens.isNotEmpty()) total = valor
                if (itens.isNotEmpty()) break
                continue
            }

            // Segunda linha de um item que começou na linha anterior
            val pendente = inicioPendente
            inicioPendente = null
            if (pendente != null) {
                val m = regexQuantidadeEValores.find(linha)
                if (m != null) {
                    item(pendente.first, m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4],
                        "${pendente.second} / $linha")?.let { itens += it }
                    continue
                }
            }

            // Item inteiro na mesma linha
            val unica = regexItemLinhaUnica.find(linha)
            if (unica != null) {
                val descricao = unica.groupValues[1]
                if (descricao.any { it.isLetter() } && !ehCabecalho(descricao)) {
                    val lido = item(descricao, unica.groupValues[2], unica.groupValues[3],
                        unica.groupValues[4], unica.groupValues[5], linha)
                    if (lido != null) {
                        itens += lido
                        continue
                    }
                }
            }

            // Começo de item (nº, código, descrição); os valores vêm na próxima linha
            val inicio = regexInicioItem.find(linha)
            if (inicio != null && !ehCabecalho(linha)) inicioPendente = inicio.groupValues[2] to linha
        }

        return CupomLido(
            itens = itens,
            totalCentavos = total,
            fornecedor = acharFornecedor(linhas),
            data = linhas.firstNotNullOfOrNull { regexData.find(it)?.groupValues?.get(1) },
            numero = linhas.firstNotNullOfOrNull { regexNumero.find(it)?.groupValues?.get(1) }
        )
    }

    private fun item(
        descricaoBruta: String, qtdTexto: String, unidade: String, unitarioTexto: String, totalTexto: String, original: String
    ): ItemCupom? {
        val quantidade = qtdTexto.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        val total = centavos(totalTexto) ?: return null
        val descricao = limparDescricao(descricaoBruta)
        if (descricao.length < 2) return null
        return ItemCupom(
            descricao = descricao,
            quantidade = quantidade,
            unidade = unidade.ifBlank { null },
            valorUnitarioCentavos = centavos(unitarioTexto),
            valorTotalCentavos = total,
            textoOriginal = original
        )
    }

    private fun ehCabecalho(texto: String) = palavrasDeCabecalho.any { texto.contains(it) } ||
        texto.startsWith("#") || texto.contains("DESCRICAO") || texto.contains("CODIGO")

    private fun acharFornecedor(linhas: List<String>): String? = linhas
        .take(4)
        .firstOrNull { l -> l.count { it.isLetter() } >= 4 && palavrasDeCabecalho.none { l.contains(it) } && !regexData.containsMatchIn(l) }
        ?.let { titulo(it) }

    /** Maiúsculas, sem acento, vírgula como separador decimal, espaços simples. */
    private fun normalizar(texto: String): String =
        Formatters.normalizarTexto(texto).uppercase()
            .replace('×', 'X')
            .replace(Regex("""\s+"""), " ")
            // Erros comuns do OCR em valores: "12, 00" / "12 ,00" -> "12,00"; "12,O0" -> "12,00"
            .replace(Regex("""(\d)\s*,\s*(\d{2})(?!\d)"""), "$1,$2")
            .replace(Regex("""\b([\dO]+),([\dO]{2})\b""")) { m ->
                if (m.value.any(Char::isDigit)) m.value.replace('O', '0') else m.value
            }
            .trim()

    private fun limparDescricao(texto: String): String = titulo(
        texto.replace(Regex("""\s+"""), " ").trim().trimEnd('-', '.', ' ')
    )

    private fun titulo(texto: String) = texto.lowercase().split(' ')
        .joinToString(" ") { p -> p.replaceFirstChar { it.uppercase() } }

    internal fun centavos(texto: String): Long? {
        val limpo = texto.trim()
        val decimal = Regex("""^(\d{1,3}(?:\.\d{3})+|\d+)[.,](\d{2})$""").find(limpo) ?: return null
        val reais = decimal.groupValues[1].replace(".", "").toLongOrNull() ?: return null
        return reais * 100 + decimal.groupValues[2].toLong()
    }

    // --- Associação com os produtos cadastrados ---

    /**
     * Acha o produto cadastrado que corresponde à descrição do cupom, que costuma vir abreviada
     * ("REFRIG COCA COLA 2L" -> "Coca-Cola 2L"). Exige que todas as palavras do nome do produto
     * apareçam na descrição (inteiras ou abreviadas, com pelo menos 3 letras). Na dúvida, null.
     */
    fun associarProduto(
        descricao: String,
        produtos: List<Produto>,
        palavrasChave: List<PalavraChaveProduto> = emptyList()
    ): Produto? {
        val tokensCupom = tokens(descricao)
        if (tokensCupom.isEmpty()) return null

        // 1. Palavras-chave cadastradas pelo usuário têm prioridade
        porPalavraChave(tokensCupom, produtos, palavrasChave)?.let { return it }

        // Pontuação: fração das palavras da variante achadas no cupom, depois quantas foram achadas
        data class Candidato(val produto: Produto, val fracaoVariante: Double, val acertosVariante: Int, val tamanhoNome: Int)

        val candidatos = produtos.mapNotNull { p ->
            val tokensNome = tokens(p.nome)
            if (tokensNome.isEmpty() || !tokensNome.all { n -> tokensCupom.any { c -> combina(n, c) } }) return@mapNotNull null
            val tokensVariante = p.variante?.let { tokens(it) } ?: emptyList()
            val acertos = tokensVariante.count { v -> tokensCupom.any { c -> combina(v, c) } }
            // Variante informada e nada dela no cupom: pode ser outro sabor/tamanho, não arrisca
            if (tokensVariante.isNotEmpty() && acertos == 0) return@mapNotNull null
            val fracao = if (tokensVariante.isEmpty()) 0.0 else acertos.toDouble() / tokensVariante.size
            Candidato(p, fracao, acertos, tokensNome.size)
        }
        if (candidatos.isEmpty()) return null
        val ordem = compareBy<Candidato>({ it.fracaoVariante }, { it.acertosVariante }, { it.tamanhoNome })
        val melhor = candidatos.maxWith(ordem)
        val empatados = candidatos.count { ordem.compare(it, melhor) == 0 }
        return if (empatados == 1) melhor.produto else null
    }

    /**
     * Palavra-chave vale quando todas as palavras dela aparecem na descrição (inteiras).
     * Se mais de uma valer, ganha a mais específica (mais palavras, depois mais letras).
     */
    private fun porPalavraChave(
        tokensCupom: List<String>, produtos: List<Produto>, palavrasChave: List<PalavraChaveProduto>
    ): Produto? {
        val porId = produtos.associateBy { it.id }
        val validas = palavrasChave.filter { pc ->
            val t = pc.termoNormalizado.split(' ').filter { it.isNotEmpty() }
            t.isNotEmpty() && t.all { it in tokensCupom } && pc.produtoId in porId
        }
        if (validas.isEmpty()) return null
        val ordem = compareBy<PalavraChaveProduto>({ it.termoNormalizado.split(' ').size }, { it.termoNormalizado.length })
        val melhor = validas.maxWith(ordem)
        val empatadas = validas.filter { ordem.compare(it, melhor) == 0 }.map { it.produtoId }.distinct()
        return if (empatadas.size == 1) porId[melhor.produtoId] else null
    }

    /** Forma usada para guardar e comparar palavras-chave: "Energ. Monster" -> "energ monster". */
    fun normalizarTermo(texto: String): String = tokens(texto).joinToString(" ")

    private fun tokens(texto: String): List<String> =
        Formatters.normalizarTexto(texto)
            .split(Regex("""[^a-z0-9]+"""))
            .filter { it.length >= 2 || it.any(Char::isDigit) }

    private fun combina(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.any(Char::isDigit) || b.any(Char::isDigit)) return false
        val (curto, longo) = if (a.length <= b.length) a to b else b to a
        if (curto.length >= 3 && longo.startsWith(curto)) return true
        // plural simples: chocolates / chocolate
        return a.trimEnd('s') == b.trimEnd('s') && a.length >= 3
    }
}
