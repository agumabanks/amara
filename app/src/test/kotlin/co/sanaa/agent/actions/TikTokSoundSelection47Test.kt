package co.sanaa.agent.actions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokSoundSelection47Test {
    private fun captured(name:String):TikTokSoundSelection.Frame {
        val raw=JSONObject(javaClass.getResourceAsStream("/tiktok/47.1.4/$name-native.json")!!.bufferedReader().use{it.readText()})
        fun bounds(a:org.json.JSONArray)=TikTokSoundSelection.Bounds(a.getInt(0),a.getInt(1),a.getInt(2),a.getInt(3))
        val a=raw.getJSONArray("nodes")
        val nodes=(0 until a.length()).map { i -> val x=a.getJSONObject(i)
            TikTokSoundSelection.Node(x.getString("path"),x.optString("parent").takeIf{it.isNotBlank()},x.getString("package"),x.getInt("window_id"),
                x.getString("id"),x.getString("class"),x.getString("text"),x.getString("description"),bounds(x.getJSONArray("bounds")),
                visible=x.getBoolean("visible"),enabled=x.getBoolean("enabled"),clickable=x.getBoolean("clickable"),
                checkable=x.getBoolean("checkable"),checked=x.getBoolean("checked"),selected=x.getBoolean("selected"),editable=x.getBoolean("editable")) }
        return TikTokSoundSelection.Frame(raw.getString("package"),raw.getInt("window_id"),bounds(raw.getJSONArray("bounds")),nodes)
    }
    private fun TikTokSoundSelection.Frame.change(id:String, edit:(TikTokSoundSelection.Node)->TikTokSoundSelection.Node)=
        copy(nodes=nodes.map{if(it.id.endsWith(":id/$id"))edit(it) else it})
    @Test fun bothCapturedAttachedTracksConfirmButBlankComposerDoesNot() {
        for((name,track) in listOf("composer-bless-my-hustle" to "Bless My Hustle","composer-breathe-the-sky" to "Breathe the Sky")) {
            val f=captured(name);assertNotNull(TikTokSoundSelection.composerSound(f))
            assertTrue(TikTokSoundSelection.composerConfirmed(f,track))
            assertFalse(TikTokSoundSelection.composerConfirmed(f,"Another track"))
        }
        assertFalse(TikTokSoundSelection.composerConfirmed(captured("composer-no-sound"),"Light It Up Tonight"))
    }
    @Test fun removalMustBelongToTheExactCapturedSoundCapsule() {
        val f=captured("composer-bless-my-hustle");val track="Bless My Hustle"
        val bad=listOf(
            f.change("e1z"){it.copy(description="Unknown control")},
            f.change("e1z"){it.copy(id="${TikTokSoundSelection.PACKAGE}:id/unseen")},
            f.change("e1z"){it.copy(parent="0")},
            f.change("e1z"){it.copy(clickable=false)},
            f.change("e1z"){it.copy(className="android.widget.TextView")},
            f.change("e20"){it.copy(id="${TikTokSoundSelection.PACKAGE}:id/other_icon")},
            f.change("e20"){it.copy(parent="0")},
            f.change("e21"){it.copy(id="${TikTokSoundSelection.PACKAGE}:id/other_capsule")},
            f.change("e2a"){it.copy(clickable=false)},
            f.change("e29"){it.copy(id="${TikTokSoundSelection.PACKAGE}:id/other_title_row")})
        for(x in bad)assertFalse(TikTokSoundSelection.composerConfirmed(x,track))
    }
    @Test fun missingHiddenDisabledForeignAndDuplicateRemovalCannotConfirm() {
        val f=captured("composer-bless-my-hustle");val track="Bless My Hustle"
        for(id in listOf("e1z","e20","tv_top_text")) {
            assertFalse(TikTokSoundSelection.composerConfirmed(f.copy(nodes=f.nodes.filterNot{it.id.endsWith(":id/$id")}),track))
            for(edit in listOf<(TikTokSoundSelection.Node)->TikTokSoundSelection.Node>(
                {it.copy(visible=false)},{it.copy(enabled=false)},{it.copy(windowId=f.windowId+1)},
                {it.copy(packageName="other.app")},{it.copy(bounds=TikTokSoundSelection.Bounds(-1,0,10,10))}))
                assertFalse(TikTokSoundSelection.composerConfirmed(f.change(id,edit),track))
        }
        val remove=f.nodes.single{it.id.endsWith(":id/e1z")}
        assertFalse(TikTokSoundSelection.composerConfirmed(f.copy(nodes=f.nodes+remove.copy(path=remove.path+"/duplicate")),track))
        assertFalse(TikTokSoundSelection.composerConfirmed(f.copy(packageName="other.app"),track))
    }
    @Test fun unrelatedOrBroadGroupAndRemainingPickerCannotConfirm() {
        val f=captured("composer-bless-my-hustle");val track="Bless My Hustle"
        val capsule=f.nodes.single{it.id.endsWith(":id/e21")}
        val next=f.nodes.single{it.text=="Next"}
        assertFalse(TikTokSoundSelection.composerConfirmed(f.copy(nodes=f.nodes+next.copy(path=capsule.path+"/next",parent=capsule.path,bounds=capsule.bounds)),track))
        assertFalse(TikTokSoundSelection.composerConfirmed(f.change("e1z"){it.copy(bounds=capsule.bounds)},track))
        val sheet=capsule.copy(path="0/picker",parent="0",id="${TikTokSoundSelection.PACKAGE}:id/g0z")
        assertFalse(TikTokSoundSelection.composerConfirmed(f.copy(nodes=f.nodes+sheet),track))
    }

    @Test fun storyTriggerStaysOnTheConfirmedTrackAndDistinctFromNext() {
        val frame = captured("composer-bless-my-hustle")
        val track = "Bless My Hustle"
        val target = TikTokPublishControl.recheck(frame,frame,"caption",track)
        assertNotNull(target)
        assertTrue(target!!.clickable)
        assertFalse(frame.inside(frame.nodes.single { it.text == "Next" }, target))
        assertNull(TikTokPublishControl.recheck(frame,captured("composer-no-sound"),"caption",track))
        assertNull(TikTokPublishControl.recheck(frame,captured("composer-breathe-the-sky"),"caption",track))
        assertNull(TikTokPublishControl.recheck(frame,frame.change("tv_quick_publish") {
            it.copy(text="Post")
        },"caption",track))
    }
}
