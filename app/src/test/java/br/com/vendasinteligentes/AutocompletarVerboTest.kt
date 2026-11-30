package br.com.vendasinteligentes

import br.com.vendasinteligentes.domain.parser.AutocompletarVerbo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutocompletarVerboTest {

    private fun sugerir(texto: String) = AutocompletarVerbo.sugerir(texto, texto.length)?.palavra

    @Test
    fun letraC_sugereComprou() = assertEquals("comprou", sugerir("fulano c"))

    @Test
    fun letraP_sugerePagou() = assertEquals("pagou", sugerir("fulano p"))

    @Test
    fun maisLetras_continuaSugerindo() {
        assertEquals("comprou", sugerir("fulano comp"))
        assertEquals("pagou", sugerir("fulano me pa"))
    }

    @Test
    fun primeiraPalavraDaLinha_naoSugere() {
        assertNull(sugerir("c"))
        assertNull(sugerir("fulano comprou 2 monster\np"))
    }

    @Test
    fun depoisDoVerbo_naoSugere() {
        assertNull(sugerir("fulano comprou 2 c"))
        assertNull(sugerir("fulano me pagou p"))
    }

    @Test
    fun palavraCompletaOuDiferente_naoSugere() {
        assertNull(sugerir("fulano comprou"))
        assertNull(sugerir("fulano x"))
        assertNull(sugerir("fulano "))
    }

    @Test
    fun cursorNoMeioDaPalavra_naoSugere() =
        assertNull(AutocompletarVerbo.sugerir("fulano co", 8))

    @Test
    fun segundaLinha_sugere() =
        assertEquals("pagou", sugerir("fulano comprou 2 monster\nbeltrano me p"))

    private fun espaco(anterior: String): String? =
        AutocompletarVerbo.expandirAoDigitarEspaco(anterior, "$anterior ", anterior.length + 1)?.first

    @Test
    fun espacoDepoisDoC_viraComprou() = assertEquals("Teste comprou ", espaco("Teste c"))

    @Test
    fun espacoDepoisDoP_viraPagou() = assertEquals("fulano me pagou ", espaco("fulano me p"))

    @Test
    fun espaco_naoExpandeNomeNemProduto() {
        assertNull(espaco("c"))
        assertNull(espaco("fulano comprou 2 c"))
        assertNull(espaco("fulano comprou"))
    }

    @Test
    fun espacoNoMeioDoTexto_expandeSoAPalavraDoCursor() {
        val r = AutocompletarVerbo.expandirAoDigitarEspaco("fulano c1 monster", "fulano c 1 monster", 9)
        assertEquals("fulano comprou 1 monster" to 15, r)
    }

    @Test
    fun aplicar_trocaPalavraEPoeEspaco() {
        val texto = "fulano c\nbeltrano me pagou 5"
        val s = AutocompletarVerbo.sugerir(texto, 8)!!
        val (novo, cursor) = AutocompletarVerbo.aplicar(texto, s)
        assertEquals("fulano comprou \nbeltrano me pagou 5", novo)
        assertEquals(15, cursor)
    }
}
