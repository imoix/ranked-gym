package dev.rankedgym

import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

/** Stable wire IDs are independent from labels, ordinals and list position. */
enum class Theme26(val id: String, val ru: String, val en: String) {
    CARBON("carbon", "Carbon Black", "Carbon Black"),
    AMOLED("amoled", "AMOLED", "AMOLED"),
    LIGHT("light", "Светлая", "Light"),
    SYSTEM("system", "Системная", "System"),
    MIDNIGHT("midnight", "Midnight Blue", "Midnight Blue"),
    OBSIDIAN("obsidian", "Obsidian Gold", "Obsidian Gold"),
    GRAPHITE("graphite", "Graphite Mint", "Graphite Mint");
    companion object { fun parse(id: String) = entries.first { it.id == id } }
}

enum class Block26(val id:String, val ru:String, val en:String) {
    RANK("rank","Ранг","Rank"), SERIES("series","Серия недель","Weekly series"),
    BODY("body","Модель тела","Body model");
    companion object { fun parse(id:String) = entries.first { it.id==id } }
}

data class Layout26(val order:List<Block26> = Block26.entries.toList(), val hidden:Set<Block26> = emptySet()) {
    init { require(order.size==Block26.entries.size && order.toSet()==Block26.entries.toSet()) }
    val visible get()=order.filterNot { it in hidden }
    fun move(block:Block26, by:Int):Layout26 {
        require(by == -1 || by == 1)
        val at=order.indexOf(block); val to=at+by
        if(to !in order.indices) return this
        return copy(order=order.toMutableList().also { it.removeAt(at); it.add(to,block) })
    }
    fun toggle(block:Block26)=copy(hidden=if(block in hidden) hidden-block else hidden+block)
}

data class Palette26(val background:Int,val card:Int,val text:Int,val secondary:Int,val accentText:Int,
                     val edge:Int,val focus:Int,val light:Boolean=false) {
    val brand:Int get()=0x181232
    val onBrand:Int get()=0xfafaff
    fun highContrast():Palette26 = if(light)
        copy(background=0xffffff,card=0xffffff,text=0x000000,secondary=0x171717,edge=0x373737,focus=0x20105c)
    else copy(text=0xffffff,secondary=0xf3f3f3,edge=0xb9b9b9,focus=0xffffff)
}

fun Theme26.palette(darkSystem:Boolean,highContrast:Boolean=false):Palette26 {
    val scheme = when(this) {
        Theme26.SYSTEM -> return (if(darkSystem) Theme26.CARBON else Theme26.LIGHT).palette(darkSystem,highContrast)
        Theme26.CARBON -> Palette26(0x090909,0x18171f,0xfafaff,0xc9c8d8,0xd9d6ff,0x757488,0xc2baf2)
        Theme26.AMOLED -> Palette26(0x000000,0x080808,0xffffff,0xd1d1d1,0xe6dfff,0x787878,0xe3dcff)
        Theme26.LIGHT -> Palette26(0xf2f2f6,0xffffff,0x141322,0x49485b,0x382267,0x686879,0x4d367d,true)
        Theme26.MIDNIGHT -> Palette26(0x070f1d,0x142039,0xf4f7ff,0xc6d2ed,0xc6ddff,0x788ba8,0xcee4ff)
        Theme26.OBSIDIAN -> Palette26(0x110f0d,0x231e18,0xfffbf2,0xdacfb9,0xf5d38d,0x95846b,0xf9d994)
        Theme26.GRAPHITE -> Palette26(0x101818,0x1a2827,0xf1fffb,0xc1d7d1,0xa8efd7,0x7f9992,0xb4f4e0)
    }
    return if(highContrast) scheme.highContrast() else scheme
}

/** Glass is an enhancement. Never lose the opaque fallback, including on AMOLED. */
fun glass26(theme:Theme26,requested:Boolean,blurAvailable:Boolean,highContrast:Boolean) =
    requested && blurAvailable && !highContrast && theme!=Theme26.AMOLED

fun contrast26(a:Int,b:Int):Double {
    fun lum(rgb:Int):Double {
        fun ch(shift:Int):Double { val v=(rgb ushr shift and 255)/255.0
            return if(v<=0.04045) v/12.92 else ((v+0.055)/1.055).pow(2.4) }
        return ch(16)*.2126+ch(8)*.7152+ch(0)*.0722
    }
    val x=lum(a); val y=lum(b);return (maxOf(x,y)+.05)/(minOf(x,y)+.05)
}

object Units26 {
    private fun locale(en:Boolean)=if(en) Locale.US else Locale.forLanguageTag("ru-RU")
    fun number(n:Double,en:Boolean):String {
        require(n.isFinite())
        return NumberFormat.getNumberInstance(locale(en)).apply { maximumFractionDigits=2 }.format(n)
    }
    fun weight(n:Double,en:Boolean)=number(n,en)+" "+if(en) "kg" else "кг"
    fun length(n:Double,en:Boolean)=number(n,en)+" "+if(en) "cm" else "см"
    fun date(d:LocalDate,en:Boolean):String=d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale(en)))
    fun blocks(n:Int,en:Boolean):String {
        val m=abs(n.toLong()); val unit=if(en) { if(m==1L) "block" else "blocks" }
            else if(m%100 in 11L..14L) "блоков" else when(m%10){1L->"блок";in 2L..4L->"блока";else->"блоков"}
        return "$n $unit"
    }
}
