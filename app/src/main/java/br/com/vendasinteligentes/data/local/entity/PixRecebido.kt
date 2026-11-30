package br.com.vendasinteligentes.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class StatusPixRecebido {
    CONCILIADO,         // Ligado a uma cobrança e lançado como pagamento
    AGUARDANDO_ESCOLHA, // Mais de uma cobrança compatível: o usuário precisa escolher
    SEM_COBRANCA,       // Nenhuma cobrança pendente com esse valor
    IGNORADO            // Descartado pelo usuário
}

/** Pix recebido, lido da notificação do banco. */
@Entity(
    tableName = "pix_recebidos",
    indices = [
        Index(value = ["chaveNotificacao"], unique = true),
        Index(value = ["status"])
    ]
)
data class PixRecebido(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** Identifica a notificação para não processar o mesmo Pix duas vezes. */
    val chaveNotificacao: String,
    val valorCentavos: Long,
    val nomePagador: String?,
    val textoNotificacao: String,
    val dataHoraRecebimento: Long,
    val status: StatusPixRecebido,
    val cobrancaId: Long? = null
)
