package co.sanaa.agent.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import co.sanaa.agent.core.PublicationReportRead
import org.json.JSONObject

/** DUMP-protected ordered diagnostic; result data only. Does not initialize AgentRuntime. */
class PublicationReportReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action!="co.sanaa.agent.action.READ_PUBLICATION_REPORT")return
        resultData=JSONObject(PublicationReportRead.read(context)).toString()
    }
}
