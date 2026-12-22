package dev.rankedgym

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val numericDraft26=Regex("[0-9]{0,6}([.,][0-9]{0,3})?")
fun isDecimalDraft26(s:String):Boolean=numericDraft26.matches(s)
fun readDecimalDraft26(s:String):Double? =
    s.takeIf(::isDecimalDraft26)?.replace(',','.')?.toDoubleOrNull()?.takeIf(Double::isFinite)

enum class CountUnit26(val enOne:String,val enMany:String,val ruOne:String,val ruFew:String,val ruMany:String) {
    SET("set","sets","подход","подхода","подходов"),
    DAY("day","days","день","дня","дней"),
    REP("rep","reps","повторение","повторения","повторений"),
}
fun countLabel26(count:Int,unit:CountUnit26,english:Boolean):String{
    require(count>=0)
    val name=if(english)if(count==1)unit.enOne else unit.enMany else when{
        count%100 in 11..14->unit.ruMany
        count%10==1->unit.ruOne
        count%10 in 2..4->unit.ruFew
        else->unit.ruMany
    }
    return "$count $name"
}
fun localDate26(day:LocalDate,english:Boolean):String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(if(english)Locale.ENGLISH else Locale.forLanguageTag("ru")).format(day)