package br.com.vendasinteligentes.data.local

import androidx.room.TypeConverter
import br.com.vendasinteligentes.data.local.entity.StatusCobranca
import br.com.vendasinteligentes.data.local.entity.StatusPixRecebido
import br.com.vendasinteligentes.data.local.entity.TipoMovimentacao

class Converters {
    @TypeConverter
    fun fromTipoMovimentacao(value: TipoMovimentacao): String = value.name

    @TypeConverter
    fun toTipoMovimentacao(value: String): TipoMovimentacao = TipoMovimentacao.valueOf(value)

    @TypeConverter
    fun fromStatusCobranca(value: StatusCobranca): String = value.name

    @TypeConverter
    fun toStatusCobranca(value: String): StatusCobranca = StatusCobranca.valueOf(value)

    @TypeConverter
    fun fromStatusPixRecebido(value: StatusPixRecebido): String = value.name

    @TypeConverter
    fun toStatusPixRecebido(value: String): StatusPixRecebido = StatusPixRecebido.valueOf(value)
}
