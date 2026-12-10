package co.sanaa.agent.modules

/** Deterministic, evidence-limited choice saved with each creative, including its destination. */
object AmaraDesignSelection {
    val DESIGNS=setOf("orbit","spotlight","gallery","split","typography")
    val PLACEMENTS=setOf("tiktok","status","story","reel")
    data class Choice(val design:String,val placement:String,val reason:String)
    fun choose(ad:AmaraAdSpec,direction:String,channel:AmaraCreativeDirector.Channel,variant:Int):Choice {
        val placement=when(channel) {
            AmaraCreativeDirector.Channel.STATUS->"status"
            AmaraCreativeDirector.Channel.TIKTOK_STORY->"story"
            AmaraCreativeDirector.Channel.REEL->"reel"
            else->"tiktok"
        }
        val words=direction=="kinetic"
        val ephemeral=placement in setOf("status","story")
        // Prefer readable offer/contact scenes on ephemeral placements; cycle only eligible designs.
        val eligible=when {
            words && ephemeral->listOf("split","typography","orbit")
            words->listOf("typography","orbit","split","spotlight")
            ephemeral->listOf("split","orbit","spotlight")
            ad.gallery.size>1->listOf("gallery","spotlight","orbit","split")
            ad.stampWording.isNotBlank()->listOf("spotlight","orbit","split")
            else->listOf("orbit","split","spotlight")
        }
        val design=eligible[Math.floorMod(variant,eligible.size)]
        return Choice(design,placement,when {
            words->"Words clarify this service or intangible offer; no portfolio claim from its cover image."
            ephemeral->"A clear offering, price and contact suit this short-lived placement."
            design=="gallery"->"Multiple real catalogue photographs support a sequence of product views."
            ad.stampWording.isNotBlank()->"The actual stamp photograph and fixed wording identify the offer."
            else->"Real catalogue photography identifies this physical offering."
        })
    }
    /** Saved at Story admission, while its verified feed source and fingerprint remain intact. */
    fun forStory(ad:AmaraAdSpec,variant:Int):AmaraAdSpec {
        val motion=ad.motion ?: return ad
        if(motion.version !in AmaraMotionPlan.CAMPAIGN_VERSIONS)return ad
        val choice=choose(ad,motion.direction,AmaraCreativeDirector.Channel.TIKTOK_STORY,variant)
        return ad.copy(motion=motion.copy(design=choice.design,placement=choice.placement,selectionReason=choice.reason))
    }
}
