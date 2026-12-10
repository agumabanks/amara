package co.sanaa.agent.actions

/** A slow contact-picker render is not proof that a recipient is ambiguous. */
internal object WhatsAppRecipientWait {
    suspend fun select(permitted:()->Boolean,choose:()->Boolean,settle:suspend ()->Unit,
        attempts:Int=60,timeBudgetMs:Long=15_000L,clock:()->Long={System.nanoTime()/1_000_000L}):Boolean {
        val started=clock()
        repeat(attempts.coerceIn(1,60)) { index ->
            if(clock()-started>=timeBudgetMs.coerceIn(1,15_000L)) return false
            if(!permitted()) return false
            if(choose()) return true
            if(index<attempts.coerceIn(1,60)-1) settle()
        }
        return false
    }
}
