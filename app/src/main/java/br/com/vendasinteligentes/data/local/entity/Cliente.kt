package br.com.vendasinteligentes.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import br.com.vendasinteligentes.util.Formatters

@Entity(
    tableName = "clientes",
    indices = [
        Index(value = ["nomeNormalizado"], unique = true)
    ]
)
data class Cliente(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val nome: String,
    val nomeNormalizado: String = Formatters.normalizarNomeCliente(nome)
) {
    /** Cliente excluído: some das listas, mas as vendas dele continuam no histórico. */
    val excluido: Boolean get() = nomeNormalizado.startsWith(PREFIXO_EXCLUIDO)

    companion object {
        /**
         * Marca, no nomeNormalizado, um cliente excluído. O "#" nunca aparece num nome normalizado
         * de verdade (só letras, números e espaços), então ninguém digitado no livro-caixa cai nele.
         */
        const val PREFIXO_EXCLUIDO = "#excluido#"
        const val NOME_EXCLUIDO = "Cliente excluído"
    }
}
