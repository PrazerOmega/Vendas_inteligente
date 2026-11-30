package br.com.vendasinteligentes.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class StatusCobranca {
    PENDENTE,  // QR gerado, aguardando o Pix
    PAGA,      // Pix recebido e pagamento lançado na conta do cliente
    CANCELADA  // Cancelada pelo usuário ou substituída por outra cobrança
}

/**
 * Cobrança Pix gerada para uma venda específica ([vendaId] preenchido)
 * ou para toda a dívida do cliente ([vendaId] nulo).
 */
@Entity(
    tableName = "cobrancas_pix",
    foreignKeys = [
        ForeignKey(
            entity = Cliente::class,
            parentColumns = ["id"],
            childColumns = ["clienteId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["clienteId"]),
        Index(value = ["vendaId"]),
        Index(value = ["status"])
    ]
)
data class CobrancaPix(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val clienteId: Long,
    val vendaId: Long? = null,
    val valorCentavos: Long,
    /** Identificador enviado no QR (campo txid do BR Code). */
    val txid: String,
    /** Código Pix "copia e cola" (BR Code) usado para desenhar o QR. */
    val payload: String,
    val status: StatusCobranca = StatusCobranca.PENDENTE,
    val dataHoraCriacao: Long,
    val dataHoraPagamento: Long? = null,
    /** Movimentação de pagamento lançada quando a cobrança foi paga. */
    val movimentacaoId: Long? = null
) {
    val isDividaTotal: Boolean get() = vendaId == null
}
