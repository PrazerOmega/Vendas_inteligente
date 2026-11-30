package br.com.vendasinteligentes.data.local.model

import androidx.room.Embedded
import br.com.vendasinteligentes.data.local.entity.MovimentacaoConta

/** Linha do extrato do cliente, com a situação da venda ligada à movimentação (se houver). */
data class MovimentacaoExtrato(
    @Embedded
    val movimentacao: MovimentacaoConta,
    val vendaPagaEm: Long?
) {
    val vendaEmAberto: Boolean
        get() = movimentacao.vendaId != null && vendaPagaEm == null
}
