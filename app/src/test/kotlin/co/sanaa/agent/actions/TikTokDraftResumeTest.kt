package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class TikTokDraftResumeTest {
    private val pkg=TikTokSoundSelection.PACKAGE
    private fun frame(): TikTokSoundSelection.Frame {
        fun n(id:String,text:String,x:Int)=TikTokSoundSelection.Node(id,null,pkg,1,"$pkg:id/$id","android.widget.TextView",text,"",
            TikTokSoundSelection.Bounds(x,100,x+100,150),clickable=id!="umo")
        return TikTokSoundSelection.Frame(pkg,1,TikTokSoundSelection.Bounds(0,0,720,473),listOf(
            n("umo","Continue editing this post?",10),n("v9g","Save draft",180),n("umk","Edit",436)))
    }
    @Test fun attachedPromptMustBeTheOnlyDirectChildOverTheSameFocusedApp() {
        fun accepted(parent:Int?=12,active:Boolean=true,focused:Boolean=true,above:Boolean=true,
                     children:List<Int> = listOf(13),upper:List<Int> = listOf(13)) =
            TikTokDraftResume.attached(12,13,parent,active,focused,above,children,upper)
        assertTrue(accepted())
        assertFalse(accepted(parent=null))
        assertFalse(accepted(parent=11))
        assertFalse(accepted(active=false))
        assertFalse(accepted(focused=false))
        assertFalse(accepted(above=false))
        assertFalse(accepted(children=listOf(9)))
        assertFalse(accepted(upper=listOf(13,14)))
        assertFalse(accepted(children=listOf(13,14)))
    }
    @Test fun selectsOnlyExactSaveDraft() { assertEquals("Save draft",TikTokDraftResume.save(frame())?.text) }
    @Test fun currentDraftPromptCanBeReportedWithoutOfferingAnAutomaticSave() {
        val roles = mapOf("umo" to "ur3", "v9g" to "vci", "umk" to "uqz")
        val original = frame()
        val frame = original.copy(nodes = original.nodes.map { node ->
            node.copy(id = "$pkg:id/${roles.getValue(node.path)}")
        })
        assertTrue(TikTokDraftResume.needsOwner(frame))
        assertNull(TikTokDraftResume.save(frame))
        assertFalse(TikTokDraftResume.needsOwner(frame.copy(nodes = frame.nodes.dropLast(1))))
    }
    @Test fun onlyTwoStableSeparatedCurrentPromptReadingsCanPreserveADraft() {
        val roles = mapOf("umo" to "ur3", "v9g" to "vci", "umk" to "uqz")
        val original = frame()
        val f = original.copy(nodes=original.nodes.map { node ->
            node.copy(id="$pkg:id/${roles.getValue(node.path)}", bounds=if(node.text==TikTokDraftResume.PROMPT)
                node.bounds.copy(top=20,bottom=70) else node.bounds)
        })
        assertNull(TikTokDraftResume.save(f))
        assertEquals("Save draft",TikTokDraftResume.stableSave(f,f)?.text)
        assertNull(TikTokDraftResume.stableSave(f,f.copy(windowId=9)))
        assertNull(TikTokDraftResume.stableSave(f,f.copy(nodes=f.nodes+f.nodes[1])))
        assertNull(TikTokDraftResume.stableSave(f,f.copy(nodes=f.nodes.map {
            if(it.text=="Edit") it.copy(bounds=f.nodes[1].bounds) else it })))
        for (text in listOf("Post","Discard","Send","Next")) {
            val changed=f.copy(nodes=f.nodes+f.nodes[0].copy(path="extra",text=text))
            assertNull(TikTokDraftResume.stableSave(changed,changed))
        }
    }
    @Test fun ambiguousForeignDisabledAndEditorSurfacesRemainHeld() {
        val f=frame()
        assertNull(TikTokDraftResume.save(f.copy(packageName="other")))
        assertNull(TikTokDraftResume.save(f.copy(nodes=f.nodes+f.nodes[1])))
        assertNull(TikTokDraftResume.save(f.copy(nodes=f.nodes.map { if(it.text=="Save draft")it.copy(enabled=false) else it })))
        assertNull(TikTokDraftResume.save(f.copy(nodes=f.nodes+f.nodes[0].copy(text="Post"))))
        assertNull(TikTokDraftResume.save(f.copy(nodes=f.nodes+f.nodes[0].copy(editable=true))))
        assertNull(TikTokDraftResume.save(f.copy(nodes=f.nodes.drop(1))))
    }
}
