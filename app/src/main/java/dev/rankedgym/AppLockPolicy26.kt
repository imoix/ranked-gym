package dev.rankedgym

internal const val MIN_PIN26=6
internal const val MAX_PIN26=12

internal fun validAppPin26(pin:CharSequence)=pin.length in MIN_PIN26..MAX_PIN26 && pin.all { it in '0'..'9' }

/** A proof is accepted only in the same foreground session that requested it. */
internal class AppLockSession26(enabled:Boolean) {
    var locked=enabled
        private set
    private var started=false
    private var epoch=0L
    private var protected=enabled

    fun start(enabled:Boolean) {
        if(protected!=enabled) {
            epoch++
            locked=enabled
        }
        protected=enabled
        started=true
    }
    fun stop() {
        epoch++
        started=false
        locked=protected
    }
    fun ticket():Long?=epoch.takeIf { started && locked }
    fun accept(ticket:Long):Boolean {
        if(!started || !locked || ticket!=epoch) return false
        locked=false
        epoch++
        return true
    }
    fun setOptIn(enabled:Boolean) {
        if(protected==enabled)return
        protected=enabled
        epoch++
        // A change can only originate from unlocked settings. If it arrives after a
        // lifecycle interruption, keep the new enabled state locked.
        locked=enabled && !started
    }
}

internal const val PIN_MAX_DELAY_MS26=15*60_000L
internal fun pinFailureDelay26(failures:Int):Long=when {
    failures<5 -> 0
    failures>=10 -> PIN_MAX_DELAY_MS26
    else -> minOf(PIN_MAX_DELAY_MS26,30_000L*(1L shl (failures-5)))
}

internal data class PinRetry26(
    val failures:Int, val boot:Int, val wallEnd:Long,val elapsedEnd:Long,
) {
    fun remaining(boot:Int,wallNow:Long,elapsedNow:Long):Long {
        val max=pinFailureDelay26(failures)
        if(max==0L)return 0
        val (end,now)=if(boot>=0 && boot==this.boot) elapsedEnd to elapsedNow else wallEnd to wallNow
        return if(end<=now) 0 else if(now<0) max else (end-now).coerceAtMost(max)
    }
    companion object {
        val empty=PinRetry26(0,-1,0,0)
        fun after(previous:Int,boot:Int,wall:Long,elapsed:Long):PinRetry26 {
            val count=(previous.coerceIn(0,999)+1)
            val delay=pinFailureDelay26(count)
            return PinRetry26(count,boot,wall.coerceIn(0,Long.MAX_VALUE-delay)+delay,
                elapsed.coerceIn(0,Long.MAX_VALUE-delay)+delay)
        }
    }
}
