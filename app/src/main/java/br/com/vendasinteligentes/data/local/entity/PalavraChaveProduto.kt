package br.com.vendasinteligentes.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Palavra-chave cadastrada pelo usuário: quando aparecer na descrição de um item da nota
 * (ex.: "ENERG MONSTER"), o item é ligado a [produtoId]. Cada palavra-chave aponta para um só produto.
 */
@Entity(
    tableName = "palavras_chave_produto",
    foreignKeys = [
        ForeignKey(
            entity = Produto::class,
            parentColumns = ["id"],
            childColumns = ["produtoId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["produtoId"]),
        Index(value = ["termoNormalizado"], unique = true)
    ]
)
data class PalavraChaveProduto(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** Como o usuário digitou. */
    val termo: String,
    /** Minúsculo, sem acento e sem pontuação (para comparar e evitar repetidas). */
    val termoNormalizado: String,
    val produtoId: Long
)
