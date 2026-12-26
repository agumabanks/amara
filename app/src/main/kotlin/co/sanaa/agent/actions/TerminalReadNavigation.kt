package co.sanaa.agent.actions
internal object TerminalReadNavigation {
    private const val TERMINAL = "com.soko24.soko_seller_terminal"
    private const val SELLER_TOOLS = "Create or open a seller tool"
    private val tabs = setOf("Sell", "Today", "Me")

    fun servicesMenuLabel(packageName: String, labels: List<String>): String =
        if (packageName == TERMINAL && labels.containsAll(tabs) &&
            "Point of Sale" in labels && SELLER_TOOLS in labels
        ) "Me" else "More"

    fun canReturnToSell(packageName: String, labels: List<String>): Boolean {
        if (packageName != TERMINAL || !labels.containsAll(tabs) ||
            co.sanaa.agent.core.ProtectedScreenClassifier.classify(labels) != null
        ) return false
        return "Shifts & Cash" in labels ||
            (SELLER_TOOLS in labels && (
                "Customize Me" in labels || labels.containsAll(listOf("Services", "Tour service controls"))
            ))
    }
}
