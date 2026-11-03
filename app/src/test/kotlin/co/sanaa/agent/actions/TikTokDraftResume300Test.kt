package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class TikTokDraftResume300Test {
    private val pkg=TikTokSoundSelection.PACKAGE
    private fun frame(title:String="uk0", save:String="v6l", edit:String="ujw"):TikTokSoundSelection.Frame {
        fun node(path:String,id:String,text:String,b:TikTokSoundSelection.Bounds,click:Boolean)=
            TikTokSoundSelection.Node(path,"panel",pkg,1816,"$pkg:id/$id","android.widget.Button",
                text,"",b,clickable=click)
        return TikTokSoundSelection.Frame(pkg,1816,TikTokSoundSelection.Bounds(0,0,720,473),listOf(
            node("title",title,"Continue editing this post?",TikTokSoundSelection.Bounds(180,114,657,157),false),
            node("save",save,"Save draft",TikTokSoundSelection.Bounds(180,184,418,256),true),
            node("edit",edit,"Edit",TikTokSoundSelection.Bounds(436,184,675,256),true)))
    }
    @Test fun capturedOppoPopupSelectsOnlySaveDraft() {
        val selected=TikTokDraftResume.save(frame())!!
        assertEquals("$pkg:id/v6l",selected.id)
        assertEquals("Save draft",selected.text)
        assertEquals(1816,selected.windowId)
    }
    @Test fun oldObservedLayoutStillWorks() {
        assertEquals("$pkg:id/v9g",TikTokDraftResume.save(frame("umo","v9g","umk"))?.id)
    }
    @Test fun oppoResumePromptBindsOnlyItsMatchingSaveButton() {
        assertEquals("$pkg:id/v6p", TikTokDraftResume.save(frame("uka","v6p","uk7"))?.id)
        assertNull(TikTokDraftResume.save(frame("uka","v6l","uk7")))
    }
    @Test fun resourceBundlesCannotMixOrCompete() {
        assertNull(TikTokDraftResume.save(frame("umo","v6l","umk")))
        assertNull(TikTokDraftResume.save(frame("uk0","v9g","ujw")))
        val f=frame()
        assertNull(TikTokDraftResume.save(f.copy(nodes=f.nodes+frame("umo","v9g","umk").nodes)))
        assertNull(TikTokDraftResume.save(f.copy(nodes=f.nodes+f.nodes[1])))
    }
    @Test fun editorsPublishingAndDiscardControlsRemainHeld() {
        val f=frame()
        for(text in listOf("Post","Send","Your Story","Discard"))
            assertNull(TikTokDraftResume.save(f.copy(nodes=f.nodes+f.nodes[0].copy(path="unsafe",text=text))))
        assertNull(TikTokDraftResume.save(f.copy(nodes=f.nodes+f.nodes[0].copy(path="input",editable=true))))
    }
    @Test fun staleForeignDisabledOrInvisibleControlsDoNotAuthorizeRecovery() {
        val f=frame()
        assertNull(TikTokDraftResume.save(f.copy(packageName="other")))
        for(n in listOf(f.nodes[1].copy(enabled=false),f.nodes[1].copy(visible=false),
            f.nodes[1].copy(windowId=7),f.nodes[1].copy(packageName="other")))
            assertNull(TikTokDraftResume.save(f.copy(nodes=listOf(f.nodes[0],n,f.nodes[2]))))
    }
    @Test fun missingTitleEditOrUnknownLayoutCannotBeSaved() {
        val f=frame()
        assertNull(TikTokDraftResume.save(f.copy(nodes=f.nodes.drop(1))))
        assertNull(TikTokDraftResume.save(f.copy(nodes=f.nodes.dropLast(1))))
        assertNull(TikTokDraftResume.save(frame("unknown","save","edit")))
    }
}
