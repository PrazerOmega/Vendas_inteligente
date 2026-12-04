package br.com.vendasinteligentes.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import br.com.vendasinteligentes.data.local.entity.Produto
import kotlinx.coroutines.flow.Flow

@Dao
interface ProdutoDao {
    @Query("SELECT * FROM produtos ORDER BY nome ASC, variante ASC")
    fun getAll(): Flow<List<Produto>>

    @Query("SELECT * FROM produtos ORDER BY nome ASC, variante ASC")
    suspend fun getAllSync(): List<Produto>

    @Query("SELECT * FROM produtos WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): Produto?

    /**
     * Produto com exatamente este nome e esta variante. Variante nula só encontra produto sem
     * variante (nunca "Coca (Lata)" para "Coca"), porque o índice único não barra NULLs repetidos.
     */
    @Query("""
        SELECT * FROM produtos
        WHERE LOWER(TRIM(nome)) = LOWER(TRIM(:nome))
          AND (
            (NULLIF(TRIM(:variante), '') IS NULL AND NULLIF(TRIM(variante), '') IS NULL)
            OR LOWER(TRIM(variante)) = LOWER(TRIM(:variante))
          )
        ORDER BY id
        LIMIT 1
    """)
    suspend fun findByNomeEVariante(nome: String, variante: String?): Produto?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(produto: Produto): Long

    @Update
    suspend fun update(produto: Produto)

    @Delete
    suspend fun delete(produto: Produto)

    @Query("UPDATE produtos SET estoqueAtual = :novoEstoque WHERE id = :id")
    suspend fun atualizarEstoque(id: Long, novoEstoque: Int)
}
