package br.com.vendasinteligentes

import br.com.vendasinteligentes.domain.parser.LivroCaixaParser
import br.com.vendasinteligentes.util.Formatters
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatarValorEditavelTest {

    @Test
    fun formata_comVirgulaEDuasCasas() {
        assertEquals("8,00", Formatters.formatarValorEditavel(800))
        assertEquals("12,50", Formatters.formatarValorEditavel(1250))
        assertEquals("0,05", Formatters.formatarValorEditavel(5))
        assertEquals("1234,99", Formatters.formatarValorEditavel(123499))
    }

    @Test
    fun valorFormatado_eLidoDeVoltaPeloParser() {
        listOf(0L, 5L, 800L, 1250L, 123499L).forEach { centavos ->
            assertEquals(centavos, LivroCaixaParser.parseValorCentavos(Formatters.formatarValorEditavel(centavos)))
        }
    }
}
