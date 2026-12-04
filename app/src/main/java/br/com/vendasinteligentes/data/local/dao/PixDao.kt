package br.com.vendasinteligentes.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import br.com.vendasinteligentes.data.local.entity.CobrancaPix
import br.com.vendasinteligentes.data.local.entity.PixRecebido
import br.com.vendasinteligentes.data.local.model.CobrancaComCliente
import kotlinx.coroutines.flow.Flow

@Dao
interface PixDao {
    // --- COBRANÇAS ---

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun inserirCobranca(cobranca: CobrancaPix): Long

    @Update
    suspend fun atualizarCobranca(cobranca: CobrancaPix)

    @Query("SELECT * FROM cobrancas_pix WHERE id = :id LIMIT 1")
    suspend fun getCobranca(id: Long): CobrancaPix?

    @Transaction
    @Query("SELECT * FROM cobrancas_pix WHERE id = :id LIMIT 1")
    fun observarCobranca(id: Long): Flow<CobrancaComCliente?>

    @Transaction
    @Query("SELECT * FROM cobrancas_pix WHERE status = 'PENDENTE' ORDER BY dataHoraCriacao DESC, id DESC")
    fun observarPendentes(): Flow<List<CobrancaComCliente>>

    @Transaction
    @Query("SELECT * FROM cobrancas_pix WHERE status = 'PENDENTE' ORDER BY dataHoraCriacao DESC, id DESC")
    suspend fun getPendentesSync(): List<CobrancaComCliente>

    @Query("SELECT * FROM cobrancas_pix WHERE status = 'PENDENTE' AND vendaId = :vendaId ORDER BY id DESC LIMIT 1")
    suspend fun getPendentePorVenda(vendaId: Long): CobrancaPix?

    @Query("SELECT * FROM cobrancas_pix WHERE status = 'PENDENTE' AND clienteId = :clienteId AND vendaId IS NULL")
    suspend fun getPendentesDividaCliente(clienteId: Long): List<CobrancaPix>

    @Query("SELECT * FROM cobrancas_pix WHERE status = 'PENDENTE' AND clienteId = :clienteId")
    suspend fun getPendentesDoCliente(clienteId: Long): List<CobrancaPix>

    /** Cancela as cobranças pendentes de vendas do cliente que já estão pagas. */
    @Query("""
        UPDATE cobrancas_pix SET status = 'CANCELADA'
        WHERE status = 'PENDENTE' AND clienteId = :clienteId AND vendaId IS NOT NULL
          AND vendaId IN (SELECT id FROM vendas WHERE dataHoraPagamento IS NOT NULL)
    """)
    suspend fun cancelarPendentesDeVendasPagas(clienteId: Long)

    /** Cancela as cobranças pendentes da dívida total cujo valor não é mais a dívida do cliente. */
    @Query("""
        UPDATE cobrancas_pix SET status = 'CANCELADA'
        WHERE status = 'PENDENTE' AND clienteId = :clienteId AND vendaId IS NULL
          AND valorCentavos != :dividaCentavos
    """)
    suspend fun cancelarPendentesDividaComOutroValor(clienteId: Long, dividaCentavos: Long)

    // --- PIX RECEBIDOS ---

    /** Retorna -1 se a notificação já tinha sido registrada (chave repetida). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun inserirPixRecebido(pix: PixRecebido): Long

    @Update
    suspend fun atualizarPixRecebido(pix: PixRecebido)

    @Query("SELECT * FROM cobrancas_pix WHERE movimentacaoId = :movimentacaoId LIMIT 1")
    suspend fun getCobrancaPorMovimentacao(movimentacaoId: Long): CobrancaPix?

    @Query("SELECT * FROM pix_recebidos WHERE cobrancaId = :cobrancaId")
    suspend fun getPixRecebidosPorCobranca(cobrancaId: Long): List<PixRecebido>

    @Query("SELECT * FROM pix_recebidos WHERE id = :id LIMIT 1")
    suspend fun getPixRecebido(id: Long): PixRecebido?

    @Query("SELECT * FROM pix_recebidos ORDER BY dataHoraRecebimento DESC, id DESC LIMIT 30")
    fun observarPixRecebidos(): Flow<List<PixRecebido>>
}
