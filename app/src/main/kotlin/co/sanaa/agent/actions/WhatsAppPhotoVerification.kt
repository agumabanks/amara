package co.sanaa.agent.actions

import co.sanaa.agent.core.VerificationEvidence

/** Facts must come from one visible outgoing media row in the exact chat. */
internal object WhatsAppPhotoVerification {
    fun evaluate(packageName: String, exactTarget: Boolean, photo: Boolean,
        fullCaption: Boolean, delivery: String?): VerificationEvidence {
        if (packageName != "com.whatsapp" || !exactTarget || !photo || !fullCaption ||
            delivery?.lowercase() !in setOf("sent", "delivered", "read"))
            return VerificationEvidence.impossible(
                "Photo, complete caption and delivery marker were not proven in the exact target's outgoing row",
                packageName)
        return VerificationEvidence(true, 0.9, packageName, delivery, System.currentTimeMillis())
    }
}
