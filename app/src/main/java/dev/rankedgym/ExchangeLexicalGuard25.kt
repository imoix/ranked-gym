package dev.rankedgym

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive

/** Strict RFC8259 framing before building a tree. In particular, last-key-wins is not a
 * safe default for a preview of externally supplied files. Limit recursion before parsing. */
internal class LexicalGuard25(private val s:String) {
    private var i=0
    private var nodes=0
    fun check() { space(); value(0);space();require(i==s.length) }
    private fun space() { while(i<s.length && (s[i]==' ' || s[i]=='\n' || s[i]=='\r' || s[i]=='\t')) i++ }
    private fun take(c:Char):Boolean { if(i<s.length && s[i]==c){i++;return true};return false }
    private fun value(depth:Int) {
        require(depth<=16 && ++nodes<=40000 && i<s.length)
        when(s[i]) {
            '{' -> { i++;space();if(take('}'))return
                val names=mutableSetOf<String>()
                while(true) {
                    val key=string();require(names.add(key));space();require(take(':'));space()
                    value(depth+1);space();if(take('}'))return;require(take(','));space()
                }
            }
            '[' -> { i++;space();if(take(']'))return
                while(true) { value(depth+1);space();if(take(']'))return;require(take(','));space() }
            }
            '"' -> string()
            'n' -> literal("null")
            't' -> literal("true")
            'f' -> literal("false")
            else -> number()
        }
    }
    private fun literal(v:String) { require(s.startsWith(v,i));i+=v.length }
    private fun number() {
        val start=i;take('-')
        if(!take('0')) { require(i<s.length && s[i] in '1'..'9');while(i<s.length && s[i] in '0'..'9')i++ }
        if(take('.')) digits()
        if(i<s.length && (s[i]=='e'||s[i]=='E')) {
            i++;if(!take('+')) take('-');digits()
        }
        require(i-start in 1..80)
    }
    private fun digits() {val start=i;while(i<s.length && s[i] in '0'..'9')i++;require(i>start)}
    private fun string():String {
        val start=i;require(take('"'))
        while(i<s.length) {
            val c=s[i++]
            if(c=='"') {
                require(i-start<=4096)
                val decoded=Json.parseToJsonElement(s.substring(start,i)).jsonPrimitive.content
                var n=0
                while(n<decoded.length) {
                    val ch=decoded[n++]
                    if(ch.isHighSurrogate()){require(n<decoded.length && decoded[n++].isLowSurrogate())}
                    else require(!ch.isLowSurrogate())
                }
                return decoded
            }
            require(c>='\u0020')
            if(c=='\\'){
                require(i<s.length)
                when(s[i++]) {
                    '"','\\','/','b','f','n','r','t' -> Unit
                    'u' -> repeat(4) { require(i<s.length && s[i++].let { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' }) }
                    else -> throw IllegalArgumentException("Invalid escape")
                }
            }
        }
        throw IllegalArgumentException("Unterminated string")
    }
}
