package dev.rankedgym

import kotlinx.serialization.json.*

internal const val PROGRAM_EXCHANGE_MAP_KEY25="programExchange25"
private const val PROGRAM_EXCHANGE_LIMIT25=2_000_000

internal fun decodeProgramExchangeMap25(raw:String?):Map<String,ExchangeDoc25> {
    if(raw==null)return emptyMap()
    require(raw.length<=PROGRAM_EXCHANGE_LIMIT25 && raw.toByteArray(Charsets.UTF_8).size<=PROGRAM_EXCHANGE_LIMIT25)
    val rows=Json.parseToJsonElement(raw).jsonObject
    require(rows.size<=40)
    return rows.mapValues { (id,row) ->
        require(id.length in 3..150 && id.none(Char::isISOControl))
        ExchangeCodec25.decode(row.jsonPrimitive.content).also { require(it.kind=="program") }
    }
}

internal fun encodeProgramExchangeMap25(rows:Map<String,ExchangeDoc25>):String =
    buildJsonObject {
        rows.toSortedMap().forEach { (key,value) -> put(key,ExchangeCodec25.encode(value)) }
    }.toString().also { require(it.length<=PROGRAM_EXCHANGE_LIMIT25); decodeProgramExchangeMap25(it) }