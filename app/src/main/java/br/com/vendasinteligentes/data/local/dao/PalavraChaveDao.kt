package br.com.vendasinteligentes.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import br.com.vendasinteligentes.data.local.entity.PalavraChaveProduto
import br.com.vendasinteligentes.data.local.model.PalavraChaveComProduto
import kotlinx.coroutines.flow.Flow

@Dao
interface PalavraChaveDao {
    @Transaction
    @Query("SELECT * FROM palavras_chave_produto ORDER BY termoNormalizado ASC")
    fun observarTodas(): Flow<List<PalavraChaveComProduto>>

    @Query("SELECT * FROM palavras_chave_produto")
    suspend fun getTodasSync(): List<PalavraChaveProduto>

    @Query("SELECT * FROM palavras_chave_produto WHERE termoNormalizado = :termoNormalizado LIMIT 1")
    suspend fun getPorTermo(termoNormalizado: String): PalavraChaveProduto?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun inserir(palavra: PalavraChaveProduto): Long

    @Query("DELETE FROM palavras_chave_produto WHERE id = :id")
    suspend fun excluir(id: Long)
}
