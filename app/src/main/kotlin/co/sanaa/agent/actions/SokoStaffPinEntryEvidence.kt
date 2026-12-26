package co.sanaa.agent.actions

/** Compare locally; never log or return the credential or password widget text. */
internal object SokoStaffPinEntryEvidence {
    fun matches(visible:String,expected:String):Boolean = expected.isNotBlank() &&
        (visible==expected || visible.length==expected.length && visible.all { it in setOf('•','●','*','·') })
}
