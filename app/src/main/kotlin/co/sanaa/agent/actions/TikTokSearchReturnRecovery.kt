package co.sanaa.agent.actions

/** Search header clicks can be acknowledged without leaving public Search.
 * A maximum of two system Back actions allows keyboard dismissal then exit.
 * The caller must bind the exact original public query/window and owner state
 * before every action; editors, changed queries and changed windows cannot act.
 * Only an observed destination counts as success. No publication is retried. */
internal object TikTokSearchReturnRecovery {
    suspend fun await(owned:()->Boolean,ready:()->Boolean,semantic:()->Boolean,
        gesture:()->Boolean,systemBack:()->Boolean,settle:suspend ()->Unit):Boolean {
        if (!owned()) return false
        if (TikTokReadOnlyTransition.await(owned,ready,semantic,gesture,settle)) return true
        repeat(2) {
            if (ready()) return true
            if (!owned() || !systemBack()) return false
            repeat(6) {
                settle()
                if (ready()) return true
            }
        }
        return false
    }
}
