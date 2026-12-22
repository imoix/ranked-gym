package dev.rankedgym

import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

internal fun timelineWord22(english:Boolean,ru:String,en:String)=if(english) en else ru

private fun timelineLocale22(english:Boolean)=if(english) Locale.ENGLISH else Locale.forLanguageTag("ru")

internal fun timelineDate22(day:LocalDate,english:Boolean):String =
    day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(timelineLocale22(english)))

private fun timelineNumber22(value:Double,english:Boolean):String =
    NumberFormat.getNumberInstance(timelineLocale22(english)).apply {
        maximumFractionDigits=2
        isGroupingUsed=false
    }.format(if(abs(value)<.000000001) 0.0 else value)

internal fun timelineKind22(kind:BodyKind14,en:Boolean):String=when(kind) {
    BodyKind14.HEIGHT -> timelineWord22(en,"Рост","Height")
    BodyKind14.WEIGHT -> timelineWord22(en,"Вес","Weight")
    BodyKind14.BODY_FAT -> timelineWord22(en,"Доля общего жира","Total body fat")
    BodyKind14.NECK -> timelineWord22(en,"Обхват шеи","Neck circumference")
    BodyKind14.SHOULDERS -> timelineWord22(en,"Обхват плеч","Shoulder circumference")
    BodyKind14.CHEST -> timelineWord22(en,"Обхват груди","Chest circumference")
    BodyKind14.WAIST -> timelineWord22(en,"Обхват талии","Waist circumference")
    BodyKind14.HIP -> timelineWord22(en,"Обхват бёдер","Hip circumference")
    BodyKind14.ARM -> timelineWord22(en,"Обхват руки","Upper arm circumference")
    BodyKind14.FOREARM -> timelineWord22(en,"Обхват предплечья","Forearm circumference")
    BodyKind14.THIGH -> timelineWord22(en,"Обхват бедра","Thigh circumference")
    BodyKind14.CALF -> timelineWord22(en,"Обхват голени","Calf circumference")
}

internal fun timelineKey22(key:BodyTimelineKey22,en:Boolean):String =
    timelineKind22(key.kind,en)+when(key.side) {
        BodySide14.LEFT -> timelineWord22(en," · слева"," · left")
        BodySide14.RIGHT -> timelineWord22(en," · справа"," · right")
        null -> ""
    }

internal fun timelineUnit22(kind:BodyKind14,en:Boolean,delta:Boolean=false):String=when(kind.canonicalUnit) {
    BodyUnit14.KG -> timelineWord22(en," кг"," kg")
    BodyUnit14.CM -> timelineWord22(en," см"," cm")
    BodyUnit14.PERCENT -> if(delta) timelineWord22(en," п. п."," pp") else "%"
    else -> error("Unexpected canonical unit")
}

internal fun timelineReading22(reading:BodyTimelineReading22?,kind:BodyKind14,en:Boolean):String =
    reading?.let { timelineNumber22(it.canonical,en)+timelineUnit22(kind,en) } ?: "—"

internal fun timelineDifference22(delta:Double?,kind:BodyKind14,en:Boolean):String =
    delta?.let { (if(it>.000000001) "+" else "")+timelineNumber22(it,en)+timelineUnit22(kind,en,true) } ?: "—"

internal fun timelineMethod22(reading:BodyTimelineReading22,en:Boolean):String {
    val method=when(reading.row.method) {
        "MANUAL" -> timelineWord22(en,"Ручной ввод","Manual")
        "DEURENBERG" -> timelineWord22(en,"Оценка Deurenberg","Deurenberg estimate")
        "RFM" -> timelineWord22(en,"Оценка RFM","RFM estimate")
        else -> reading.row.method
    }
    return "$method · v${reading.row.methodVersion}"
}

internal fun timelineRp22(rp:Int?):String=rp?.let { "$it RP" } ?: "—"
internal fun timelineDeltaRp22(rp:Int?):String=rp?.let { (if(it>0) "+" else "")+"$it RP" } ?: "—"
internal fun timelineRankLabel22(muscle:Muscle?,en:Boolean):String =
    muscle?.let { if(en) it.en else it.ru } ?: timelineWord22(en,"Общий ранг","Overall rank")
