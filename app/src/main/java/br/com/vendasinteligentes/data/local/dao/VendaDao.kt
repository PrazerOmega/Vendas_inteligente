package br.com.vendasinteligentes.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import br.com.vendasinteligentes.data.local.entity.ItemVenda
import br.com.vendasinteligentes.data.local.entity.Venda
import br.com.vendasinteligentes.data.local.model.VendaComItens
import br.com.vendasinteligentes.data.local.model.VendaDeProduto
import kotlinx.coroutines.flow.Flow

@Dao
interface VendaDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertVenda(venda: Venda): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItens(itens: List<ItemVenda>)

    @Transaction
    @Query("SELECT * FROM vendas ORDER BY dataHoraOcorrencia DESC, id DESC")
    fun getAllVendasComItens(): Flow<List<VendaComItens>>

    @Transaction
    @Query("SELECT * FROM vendas WHERE id = :vendaId LIMIT 1")
    suspend fun getVendaComItensById(vendaId: Long): VendaComItens?

    @Query("SELECT * FROM vendas WHERE id = :vendaId LIMIT 1")
    suspend fun getById(vendaId: Long): Venda?

    @Query("SELECT id FROM vendas WHERE clienteId = :clienteId AND dataHoraPagamento IS NULL")
    suspend fun getIdsEmAberto(clienteId: Long): List<Long>

    @Query("UPDATE vendas SET dataHoraPagamento = NULL WHERE id IN (:vendaIds)")
    suspend fun desmarcarPagas(vendaIds: List<Long>)

    /** Vendas do cliente marcadas como pagas exatamente nesses momentos. */
    @Query("SELECT * FROM vendas WHERE clienteId = :clienteId AND dataHoraPagamento IN (:momentos)")
    suspend fun getPagasEm(clienteId: Long, momentos: List<Long>): List<Venda>

    @Query("UPDATE vendas SET dataHoraPagamento = :dataHora WHERE id = :vendaId")
    suspend fun definirPagamento(vendaId: Long, dataHora: Long?)

    @Query("SELECT COUNT(*) FROM itens_venda WHERE produtoId = :produtoId")
    suspend fun contarItensDoProduto(produtoId: Long): Int

    @Query("DELETE FROM itens_venda WHERE vendaId = :vendaId")
    suspend fun deleteItens(vendaId: Long)

    @Query("DELETE FROM vendas WHERE id = :vendaId")
    suspend fun deleteById(vendaId: Long)

    @Query("UPDATE vendas SET dataHoraPagamento = :dataHora WHERE id = :vendaId AND dataHoraPagamento IS NULL")
    suspend fun marcarPaga(vendaId: Long, dataHora: Long)

    /** Marca como pagas as vendas em aberto do cliente registradas até [registradasAte]. */
    @Query("""
        UPDATE vendas SET dataHoraPagamento = :dataHora
        WHERE clienteId = :clienteId AND dataHoraPagamento IS NULL AND dataHoraRegistro <= :registradasAte
    """)
    suspend fun marcarPagasDoCliente(clienteId: Long, dataHora: Long, registradasAte: Long)

    /** Todas as saídas de produtos (itens vendidos), da mais recente para a mais antiga. */
    @Query(
        """
        SELECT i.produtoId AS produtoId, v.id AS vendaId, v.dataHoraOcorrencia AS dataHora,
               i.quantidade AS quantidade, i.valorTotalItemCentavos AS valorTotalCentavos,
               c.nome AS nomeCliente, i.precoNormalCentavos IS NOT NULL AS emPromocao
        FROM itens_venda i
        INNER JOIN vendas v ON v.id = i.vendaId
        INNER JOIN clientes c ON c.id = v.clienteId
        ORDER BY v.dataHoraOcorrencia DESC, v.id DESC
        """
    )
    fun observarVendasDeProdutos(): Flow<List<VendaDeProduto>>
}
