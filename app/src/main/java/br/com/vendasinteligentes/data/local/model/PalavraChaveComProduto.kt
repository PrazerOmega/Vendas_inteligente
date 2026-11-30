package br.com.vendasinteligentes.data.local.model

import androidx.room.Embedded
import androidx.room.Relation
import br.com.vendasinteligentes.data.local.entity.PalavraChaveProduto
import br.com.vendasinteligentes.data.local.entity.Produto

data class PalavraChaveComProduto(
    @Embedded
    val palavraChave: PalavraChaveProduto,
    @Relation(parentColumn = "produtoId", entityColumn = "id")
    val produto: Produto
)
