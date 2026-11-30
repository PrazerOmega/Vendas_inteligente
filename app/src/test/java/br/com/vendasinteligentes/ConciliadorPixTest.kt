package br.com.vendasinteligentes

import br.com.vendasinteligentes.data.local.entity.Cliente
import br.com.vendasinteligentes.data.local.entity.CobrancaPix
import br.com.vendasinteligentes.data.local.model.CobrancaComCliente
import br.com.vendasinteligentes.domain.pix.ConciliadorPix
import br.com.vendasinteligentes.domain.pix.ConciliadorPix.Resultado
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConciliadorPixTest {

    private fun cobranca(id: Long, cliente: String, valor: Long, criadaEm: Long = 1000) = CobrancaComCliente(
        CobrancaPix(id = id, clienteId = id, valorCentavos = valor, txid = "T$id", payload = "", dataHoraCriacao = criadaEm),
        Cliente(id = id, nome = cliente, nomeNormalizado = cliente.lowercase())
    )

    private val ana = cobranca(1, "Ana", 1050)
    private val bruno = cobranca(2, "Bruno Lima", 1050)
    private val carla = cobranca(3, "Carla", 2000)

    @Test
    fun valorUnico_semNome_registraSozinho() {
        val r = ConciliadorPix.conciliar(2000, null, 5000, listOf(ana, bruno, carla))
        assertEquals(Resultado.Unica(carla), r)
    }

    @Test
    fun valorRepetido_semNome_pedeEscolha() {
        val r = ConciliadorPix.conciliar(1050, null, 5000, listOf(ana, bruno, carla))
        assertEquals(Resultado.Ambigua(listOf(ana, bruno)), r)
    }

    @Test
    fun valorRepetido_nomeDesempata() {
        val r = ConciliadorPix.conciliar(1050, "BRUNO L SANTOS", 5000, listOf(ana, bruno, carla))
        assertEquals(Resultado.Unica(bruno), r)
    }

    @Test
    fun valorUnico_nomeDeOutraPessoa_pedeEscolha() {
        val r = ConciliadorPix.conciliar(2000, "Roberto Alves", 5000, listOf(ana, bruno, carla))
        assertEquals(Resultado.Ambigua(listOf(carla)), r)
    }

    @Test
    fun valorSemCobranca() {
        assertEquals(Resultado.Nenhuma, ConciliadorPix.conciliar(999, null, 5000, listOf(ana, bruno, carla)))
    }

    @Test
    fun pixAnteriorACobranca_naoConcilia() {
        val nova = cobranca(4, "Diego", 3000, criadaEm = 9000)
        assertEquals(Resultado.Nenhuma, ConciliadorPix.conciliar(3000, null, 5000, listOf(nova)))
    }

    @Test
    fun nomesCompativeis_ignoraAcentoECaixa() {
        assertTrue(ConciliadorPix.nomesCompativeis("José", "JOSE CARLOS"))
        assertTrue(!ConciliadorPix.nomesCompativeis("Zé", "JOSE CARLOS"))
    }
}
