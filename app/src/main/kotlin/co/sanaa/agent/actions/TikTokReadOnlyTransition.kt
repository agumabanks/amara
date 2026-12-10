package co.sanaa.agent.actions

/** A read-only button acknowledgement is not proof of a screen transition. */
internal object TikTokReadOnlyTransition {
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
