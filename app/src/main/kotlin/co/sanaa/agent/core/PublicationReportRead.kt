package co.sanaa.agent.core

import android.content.Context
import android.database.sqlite.SQLiteDatabase

object PublicationReportRead {
    fun read(context:Context,countsOnly:Boolean=true):Map<String,Any?> {
        if(!PublicationReportingControl(context).enabled())return PublicationReportingControl.unavailable()
        return try { PublicationReportingLocks.observe(if(countsOnly)"diagnostic-read" else "settings-read",successful={ result:Map<String,Any?> -> result["available"]!=false }) {
            val original=java.io.File(context.applicationInfo.dataDir,"databases/amara_memory.db")
            val reporting=java.io.File(context.applicationInfo.dataDir,"databases/publication_reporting.db")
            if(!original.isFile || !reporting.isFile)return@observe PublicationReportingControl.unavailable()
            // Refuse WAL sidecars: a SQLite reader can otherwise create/update shared-memory files.
            if(listOf(original,reporting).any {java.io.File(it.path+"-wal").exists() || java.io.File(it.path+"-shm").exists()})
                return@observe PublicationReportingControl.unavailable()
            val noRepair=android.database.DatabaseErrorHandler { /* Read-only diagnostics must never delete corrupt files. */ }
            SQLiteDatabase.openDatabase(original.path,null,SQLiteDatabase.OPEN_READONLY,noRepair).use { memory ->
                SQLiteDatabase.openDatabase(reporting.path,null,SQLiteDatabase.OPEN_READONLY,noRepair).use { view ->
                    val transactions=memory.rawQuery("SELECT idempotency_key,capability,target,content_hash,approval_id,state,created_at,updated_at,evidence FROM side_effect_transactions",null).use { c -> buildList {
                        while(c.moveToNext())add(SideEffectTransaction(c.getString(0),c.getString(1),c.getString(2),c.getString(3),if(c.isNull(4))null else c.getLong(4),SideEffectState.valueOf(c.getString(5)),c.getLong(6),c.getLong(7),c.getString(8)))
                    }}
                    val report=PublicationEvidenceView.reportFrom(view,transactions)
                    if(countsOnly)report.filterKeys {it in setOf("verifiedAtSend","verifiedByReconciliation","unconfirmed","failedAsRecorded")} else report
                }
            }
        }}catch(_:Exception) {PublicationReportingControl.unavailable()}
    }
}
