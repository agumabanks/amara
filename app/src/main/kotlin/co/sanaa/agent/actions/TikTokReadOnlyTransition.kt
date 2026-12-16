package co.sanaa.agent.actions

/** A read-only button acknowledgement is not proof of a screen transition. */
internal object TikTokReadOnlyTransition {
    /** A cold launch can retain a label-free cached root after the package
     * has appeared. Refresh only that foreground package and never relaunch. */
    suspend fun <T:Any> refreshed(owned:()->Boolean, renew:()->Unit,
                                  observe:suspend ()->T?):T? {
        repeat(3) {
            if(!owned())return null
            renew()
            if(!owned())return null
            val result=observe()
            if(!owned())return null
            if(result!=null)return result
        }
        return null
    }

    suspend fun await(owned:()->Boolean,ready:()->Boolean,semantic:()->Boolean,
        gesture:()->Boolean,settle:suspend ()->Unit):Boolean {
        if(!owned()) return false
        semantic()
        repeat(6) {
            settle()
            if(ready()) return true
            // The old control can disappear before the destination tree arrives.
            // Waiting is read-only; ownership is rechecked before a retry gesture.
        }
        // Retry once only while the exact original control and input remain bound.
        if(!owned() || !gesture()) return false
        repeat(12) {
            settle()
            if(ready()) return true
        }
        return false
    }
}
