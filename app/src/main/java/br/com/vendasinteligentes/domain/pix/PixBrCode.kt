package br.com.vendasinteligentes.domain.pix

import java.text.Normalizer

/**
 * Monta o código Pix "copia e cola" (BR Code estático, padrão EMV do Banco Central).
 * O mesmo texto é usado para desenhar o QR code. Funciona offline.
 */
object PixBrCode {

    private const val GUI_PIX = "br.gov.bcb.pix"

    fun gerar(
        chave: String,
        nomeRecebedor: String,
        cidade: String,
        valorCentavos: Long?,
        txid: String = "***"
    ): String {
        require(valorCentavos == null || valorCentavos > 0) { "O valor da cobrança deve ser maior que zero." }

        val contaRecebedor = campo("00", GUI_PIX) + campo("01", chave)
        val dadosAdicionais = campo("05", txid)

        val semCrc = buildString {
            append(campo("00", "01"))
            append(campo("26", contaRecebedor))
            append(campo("52", "0000"))
            append(campo("53", "986")) // BRL
            if (valorCentavos != null) append(campo("54", formatarValor(valorCentavos)))
            append(campo("58", "BR"))
            append(campo("59", limparTexto(nomeRecebedor, 25)))
            append(campo("60", limparTexto(cidade, 15)))
            append(campo("62", dadosAdicionais))
            append("6304")
        }
        return semCrc + crc16(semCrc)
    }

    /** txid do BR Code: apenas letras e números, até 25 caracteres. */
    fun txidValido(txid: String): String {
        val limpo = txid.filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }.take(25)
        return limpo.ifEmpty { "***" }
    }

    fun normalizarChave(tipo: TipoChavePix, chave: String): Result<String> = runCatching {
        val bruta = chave.trim()
        when (tipo) {
            TipoChavePix.CPF_CNPJ -> {
                val digitos = bruta.filter { it.isDigit() }
                require(digitos.length == 11 || digitos.length == 14) { "CPF deve ter 11 dígitos e CNPJ 14 dígitos." }
                digitos
            }
            TipoChavePix.CELULAR -> {
                var digitos = bruta.filter { it.isDigit() }
                if (digitos.length in 10..11) digitos = "55$digitos"
                require(digitos.length in 12..13 && digitos.startsWith("55")) {
                    "Celular deve ter DDD + número, ex.: (92) 99999-9999."
                }
                "+$digitos"
            }
            TipoChavePix.EMAIL -> {
                val email = bruta.lowercase()
                require(Regex("""^[^@\s]+@[^@\s]+\.[^@\s]+$""").matches(email)) { "E-mail inválido." }
                require(email.length <= 77) { "E-mail muito longo para uma chave Pix." }
                email
            }
            TipoChavePix.ALEATORIA -> {
                val uuid = bruta.lowercase()
                require(Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""").matches(uuid)) {
                    "Chave aleatória inválida (formato 123e4567-e89b-12d3-a456-426614174000)."
                }
                uuid
            }
        }
    }

    /** Remove acentos e caracteres fora do padrão do BR Code e corta no tamanho máximo. */
    fun limparTexto(texto: String, tamanhoMaximo: Int): String {
        val semAcento = Normalizer.normalize(texto.trim(), Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
        return semAcento
            .replace(Regex("""[^A-Za-z0-9 .\-]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(tamanhoMaximo)
            .trim()
    }

    fun formatarValor(centavos: Long): String = "%d.%02d".format(centavos / 100, centavos % 100)

    /** CRC16-CCITT (polinômio 0x1021, valor inicial 0xFFFF), exigido no campo 63 do BR Code. */
    fun crc16(texto: String): String {
        var crc = 0xFFFF
        for (byte in texto.toByteArray(Charsets.UTF_8)) {
            crc = crc xor ((byte.toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1
                crc = crc and 0xFFFF
            }
        }
        return "%04X".format(crc)
    }

    private fun campo(id: String, valor: String): String {
        val tamanho = valor.toByteArray(Charsets.UTF_8).size
        require(tamanho <= 99) { "Campo $id do Pix excede 99 caracteres." }
        return id + "%02d".format(tamanho) + valor
    }
}
