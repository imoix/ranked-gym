package dev.rankedgym

/** GS1 identity is kept as digits, not a number. Printed codes survive leading zeros. */
@ConsistentCopyVisibility
data class Barcode21 private constructor(val printed: String, val canonical14: String) {
    val sourceId: String get() = "gtin-" + canonical14

    companion object {
        fun parse(raw: String): Barcode21? {
            if (raw.length > 40) return null
            val digits = raw.filterNot { it == ' ' || it == '\u00a0' || it == '\u202f' || it == '-' }
            if (digits.length !in setOf(8, 12, 13, 14) || digits.any { it !in '0'..'9' } ||
                digits.all { it == '0' }) return null
            val sum = digits.dropLast(1).reversed().mapIndexed { i, c ->
                c.digitToInt() * if (i % 2 == 0) 3 else 1
            }.sum()
            if ((10 - sum % 10) % 10 != digits.last().digitToInt()) return null
            return Barcode21(digits, digits.padStart(14,'0'))
        }

        /** UPC-E and EAN-8 both contain eight digits; only the detected symbology may expand UPC-E. */
        fun fromUpce(raw: String): Barcode21? {
            if (raw.length != 8 || raw.any { it !in '0'..'9' } || raw[0] !in "01") return null
            val body = raw.substring(1,7)
            val expanded = when (val last = body.last()) {
                '0','1','2' -> body.take(2) + last + "0000" + body.substring(2,5)
                '3' -> body.take(3) + "00000" + body.substring(3,5)
                '4' -> body.take(4) + "00000" + body[4]
                else -> body.take(5) + "0000" + last
            }
            return parse(raw[0] + expanded + raw.last())
        }
    }
}

/** Accepts at most one code per camera opening; never creates a product, portion or meal. */
class BarcodeFrameGate21 {
    private var identity: String? = null
    @Synchronized fun accept(code: Barcode21): Boolean {
        if (identity != null) return false
        identity = code.canonical14
        return true
    }
}
