package br.com.vendasinteligentes.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "produtos",
    indices = [
        Index(value = ["nome", "variante"], unique = true)
    ]
)
data class Produto(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val nome: String,
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val variante: String? = null,
    val custoAquisicaoCentavos: Long,
    val precoVendaCentavos: Long,
    val estoqueAtual: Int,
    /** Preço de promoção. Enquanto preenchido, as vendas usam este valor no lugar do preço normal. */
    val precoPromocionalCentavos: Long? = null
) {
    val emPromocao: Boolean
        get() = precoPromocionalCentavos != null

    /** Preço cobrado agora: o promocional, se houver, senão o normal. */
    val precoEfetivoCentavos: Long
        get() = precoPromocionalCentavos ?: precoVendaCentavos

    val margemBrutaCentavos: Long
        get() = precoEfetivoCentavos - custoAquisicaoCentavos

    val nomeExibicao: String
        get() = if (variante.isNullOrBlank()) nome else "$nome ($variante)"
}
