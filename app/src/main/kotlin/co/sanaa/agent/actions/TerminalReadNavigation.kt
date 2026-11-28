package co.sanaa.agent.actions
internal object TerminalReadNavigation {
    fun servicesMenuLabel(packageName: String, labels: List<String>): String =
        if (packageName == "com.soko24.soko_seller_terminal" &&
            labels.containsAll(listOf("Point of Sale", "Sell", "Today", "Create or open a seller tool", "Me"))
        ) "Me" else "More"

    fun canReturnToSell(packageName:String,labels:List<String>):Boolean =
        packageName=="com.soko24.soko_seller_terminal" &&
        "Shifts & Cash" in labels && "Sell" in labels && "Today" in labels && "Me" in labels &&
        co.sanaa.agent.core.ProtectedScreenClassifier.classify(labels)==null
}
