package co.sanaa.agent.modules

import java.util.Locale

/** Display an unqualified Uganda shilling amount without changing its value or terms. */
object AdPriceDisplay {
    data class Parts(val qualifier: String, val amount: String, val unit: String)
    private val qualified = Regex("(?i)^(From\\s+)?(?:(UGX|USh|Shs)\\s*)?([0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)(\\s*/=)?(?:\\s+(per\\s+.+|/\\s*[^=\\s].*|each))?$")
    /** Split only explicit UGX prices. Unknown currencies and terms retain their complete label. */
    fun parts(value: String): Parts {
        val match = qualified.matchEntire(value.trim()) ?: return Parts("", value, "")
        val groups = match.groupValues
        val amount = groups[3].replace(",", "").toLongOrNull()
        if (amount == null || amount <= 0 || groups[2].isBlank() && groups[4].isBlank())
            return Parts("", value, "")
        return Parts(groups[1].trim(), String.format(Locale.US, "%,d", amount) + "/=", groups[5])
    }
    private val ugx = Regex("(?i)^(?:UGX|USh|Shs)\\s*([0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)$")
    private val amountFirst = Regex("^([0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)\\s*/=$")
    fun format(value:String):String {
        val match=ugx.matchEntire(value.trim()) ?: amountFirst.matchEntire(value.trim()) ?: return value
        val amount=match.groupValues[1].replace(",", "").toLongOrNull() ?: return value
        if (amount <= 0) return value
        return String.format(Locale.US,"%,d",amount)+"/="
    }
}
