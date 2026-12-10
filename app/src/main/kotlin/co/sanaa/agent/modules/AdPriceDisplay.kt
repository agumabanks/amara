package co.sanaa.agent.modules

import java.util.Locale

/** Display an unqualified Uganda shilling amount without changing its value or terms. */
object AdPriceDisplay {
    private val ugx = Regex("(?i)^(?:UGX|USh|Shs)\\s*([0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)$")
    private val amountFirst = Regex("^([0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)\\s*/=$")
    fun format(value:String):String {
        val match=ugx.matchEntire(value.trim()) ?: amountFirst.matchEntire(value.trim()) ?: return value
        val amount=match.groupValues[1].replace(",", "").toLongOrNull() ?: return value
        if (amount <= 0) return value
        return String.format(Locale.US,"%,d",amount)+"/="
    }
}
