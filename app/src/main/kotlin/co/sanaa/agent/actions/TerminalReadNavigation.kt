package co.sanaa.agent.actions
internal object TerminalReadNavigation {
    fun canReturnToSell(packageName:String,labels:List<String>):Boolean =
        packageName=="com.soko24.soko_seller_terminal" &&
        "Shifts & Cash" in labels && "Sell" in labels && "Today" in labels && "Me" in labels &&
        co.sanaa.agent.core.ProtectedScreenClassifier.classify(labels)==null
}
