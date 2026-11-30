package br.com.vendasinteligentes

import br.com.vendasinteligentes.domain.pix.PixBrCode
import br.com.vendasinteligentes.domain.pix.PixConfig
import br.com.vendasinteligentes.domain.pix.TipoChavePix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PixBrCodeTest {

    @Test
    fun crc16_valorDeReferenciaDoAlgoritmo() {
        // Valor de verificação padrão do CRC-16/CCITT-FALSE
        assertEquals("29B1", PixBrCode.crc16("123456789"))
    }

    @Test
    fun gerar_reproduzExemploOficialDoManualDoBancoCentral() {
        val esperado = "00020126580014br.gov.bcb.pix0136123e4567-e12b-12d1-a456-426655440000" +
            "5204000053039865802BR5913Fulano de Tal6008BRASILIA62070503***63041D3D"
        val gerado = PixBrCode.gerar(
            chave = "123e4567-e12b-12d1-a456-426655440000",
            nomeRecebedor = "Fulano de Tal",
            cidade = "BRASILIA",
            valorCentavos = null,
            txid = "***"
        )
        assertEquals(esperado, gerado)
    }

    @Test
    fun gerar_comValorETxid_incluiCamposECrcValido() {
        val payload = PixBrCode.gerar("12345678901", "José da Silva", "Manaus", 1050L, "VENDA12C3")
        assertTrue(payload.contains("54051" + "0.50"))
        assertTrue(payload.contains("5913Jose da Silva"))
        assertTrue(payload.contains("6006Manaus"))
        assertTrue(payload.contains("62130509VENDA12C3"))
        // O CRC no fim precisa bater com o restante do código
        val semCrc = payload.dropLast(4)
        assertTrue(semCrc.endsWith("6304"))
        assertEquals(PixBrCode.crc16(semCrc), payload.takeLast(4))
    }

    @Test
    fun formatarValor_usaPontoEDuasCasas() {
        assertEquals("0.05", PixBrCode.formatarValor(5))
        assertEquals("10.50", PixBrCode.formatarValor(1050))
        assertEquals("1250.00", PixBrCode.formatarValor(125000))
    }

    @Test
    fun limparTexto_removeAcentosECorta() {
        assertEquals("Conceicao do Araguaia".take(15).trim(), PixBrCode.limparTexto("Conceição do Araguaia", 15))
        assertEquals("Joao Mercearia", PixBrCode.limparTexto("João  Mercearia!", 25))
    }

    @Test
    fun normalizarChave_porTipo() {
        assertEquals("12345678901", PixBrCode.normalizarChave(TipoChavePix.CPF_CNPJ, "123.456.789-01").getOrThrow())
        assertEquals("+5592999998888", PixBrCode.normalizarChave(TipoChavePix.CELULAR, "(92) 99999-8888").getOrThrow())
        assertEquals("+5592999998888", PixBrCode.normalizarChave(TipoChavePix.CELULAR, "+55 92 99999-8888").getOrThrow())
        assertEquals("loja@exemplo.com", PixBrCode.normalizarChave(TipoChavePix.EMAIL, " Loja@Exemplo.com ").getOrThrow())
        assertTrue(PixBrCode.normalizarChave(TipoChavePix.CPF_CNPJ, "123").isFailure)
        assertTrue(PixBrCode.normalizarChave(TipoChavePix.EMAIL, "sem-arroba").isFailure)
        assertTrue(PixBrCode.normalizarChave(TipoChavePix.ALEATORIA, "abc").isFailure)
    }

    @Test
    fun txidValido_somenteAlfanumericoAte25() {
        assertEquals("VENDA12C3", PixBrCode.txidValido("VENDA-12_C3"))
        assertEquals(25, PixBrCode.txidValido("A".repeat(40)).length)
        assertEquals("***", PixBrCode.txidValido("--"))
    }

    @Test
    fun pixConfig_validar() {
        assertNull(PixConfig(TipoChavePix.CPF_CNPJ, "12345678901", "Loja", "Manaus").validar())
        assertNotNull(PixConfig(TipoChavePix.CPF_CNPJ, "12345678901", "  ", "Manaus").validar())
        assertNotNull(PixConfig(TipoChavePix.CPF_CNPJ, "12345678901", "Loja", "").validar())
        assertNotNull(PixConfig(TipoChavePix.CELULAR, "123", "Loja", "Manaus").validar())
    }
}
