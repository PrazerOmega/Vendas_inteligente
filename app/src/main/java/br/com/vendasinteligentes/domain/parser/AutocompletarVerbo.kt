package br.com.vendasinteligentes.domain.parser

/**
 * Sugere "comprou" ou "pagou" enquanto o usuário digita no livro-caixa.
 *
 * Regras (para não atrapalhar nomes de clientes e produtos):
 * - só completa a palavra em que o cursor está, e só quando o cursor está no fim dela;
 * - nunca na primeira palavra da linha (ali vai o nome do cliente: "Carlos", "Pedro"...);
 * - nunca se a linha já tem "comprou" ou "pagou" antes (o resto é produto/valor).
 */
object AutocompletarVerbo {

    val VERBOS = listOf("comprou", "pagou")

    /** [inicio, fim) é o trecho do texto que será trocado por [palavra]. */
    data class Sugestao(val inicio: Int, val fim: Int, val palavra: String)

    fun sugerir(texto: String, cursor: Int): Sugestao? {
        if (cursor < 0 || cursor > texto.length) return null
        // O cursor precisa estar no fim da palavra
        if (cursor < texto.length && !texto[cursor].isWhitespace()) return null

        var inicio = cursor
        while (inicio > 0 && !texto[inicio - 1].isWhitespace()) inicio--
        val palavra = texto.substring(inicio, cursor).lowercase()
        if (palavra.isEmpty() || !palavra.all { it.isLetter() }) return null

        val inicioLinha = texto.lastIndexOf('\n', inicio - 1) + 1
        val antes = texto.substring(inicioLinha, inicio).lowercase()
        if (antes.isBlank()) return null
        val palavrasAntes = antes.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (palavrasAntes.any { it in VERBOS }) return null

        val verbo = VERBOS.firstOrNull { it.startsWith(palavra) && it != palavra } ?: return null
        return Sugestao(inicio, cursor, verbo)
    }

    /**
     * Expansão automática: se a última tecla foi um espaço logo depois de um início de verbo
     * ("fulano c" + espaço), troca por "fulano comprou ". Devolve o novo texto e cursor, ou null.
     */
    fun expandirAoDigitarEspaco(textoAnterior: String, textoNovo: String, cursorNovo: Int): Pair<String, Int>? {
        if (textoNovo.length != textoAnterior.length + 1) return null
        if (cursorNovo < 1 || cursorNovo > textoNovo.length || textoNovo[cursorNovo - 1] != ' ') return null
        val posEspaco = cursorNovo - 1
        if (textoNovo.removeRange(posEspaco, cursorNovo) != textoAnterior) return null
        val sugestao = sugerir(textoNovo, posEspaco) ?: return null
        val novo = textoNovo.substring(0, sugestao.inicio) + sugestao.palavra + textoNovo.substring(posEspaco)
        return novo to (sugestao.inicio + sugestao.palavra.length + 1)
    }

    /** Aplica a sugestão e devolve o novo texto e a posição do cursor (depois do espaço). */
    fun aplicar(texto: String, sugestao: Sugestao): Pair<String, Int> {
        val depois = texto.substring(sugestao.fim)
        val espaco = if (depois.startsWith(" ")) "" else " "
        val novo = texto.substring(0, sugestao.inicio) + sugestao.palavra + espaco + depois
        return novo to (sugestao.inicio + sugestao.palavra.length + 1)
    }
}
