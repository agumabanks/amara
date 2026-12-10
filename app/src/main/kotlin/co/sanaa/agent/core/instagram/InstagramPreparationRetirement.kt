package co.sanaa.agent.core.instagram
import android.database.sqlite.SQLiteDatabase
/** Only superseded, unclaimed preparation jobs for this exact account/shop. */
internal object InstagramPreparationRetirement {
    fun retire(db:SQLiteDatabase,account:String,scope:String,build:Int):Int {
        val pattern=Regex("${Regex.escape("instagram:$account:$scope:")}[0-9a-f]{64}:preparation:([0-9]+)(?::retry:[0-9]+)?")
        val keys=db.rawQuery("SELECT dedupe_key FROM work_items WHERE kind='INSTAGRAM_PUBLISH' AND status='PENDING' AND attempt=0",null).use { c ->
            buildList { while(c.moveToNext()) {
                val key=c.getString(0);val match=pattern.matchEntire(key)
                if(match!=null && match.groupValues[1].toIntOrNull()?.let { it<build }==true)add(key)
            } }
        }
        var changed=0
        keys.forEach { key ->
            val values=android.content.ContentValues().apply { put("status","COMPLETED") }
            changed+=db.update("work_items",values,"dedupe_key=? AND kind='INSTAGRAM_PUBLISH' AND status='PENDING' AND attempt=0",arrayOf(key))
        }
        return changed
    }
    /** Existing pending jobs respect the same channel cooldown as new discovery.
     * Change only eligibility time; preserve status, attempts, payload and receipts. */
    fun deferDuringCooldown(db:SQLiteDatabase,account:String,scope:String,until:Long):Int {
        if(account.isBlank() || scope.isBlank() || until<=0)return 0
        val pattern=Regex("${Regex.escape("instagram:$account:$scope:")}[0-9a-f]{64}(?::preparation:[0-9]+(?::retry:[0-9]+)?)?")
        val keys=db.rawQuery("SELECT dedupe_key FROM work_items WHERE kind='INSTAGRAM_PUBLISH' AND status='PENDING' AND not_before<?",arrayOf(until.toString())).use { c ->
            buildList { while(c.moveToNext()) { val key=c.getString(0);if(pattern.matches(key))add(key) } }
        }
        var changed=0
        for(key in keys) {
            val values=android.content.ContentValues().apply { put("not_before",until) }
            changed+=db.update("work_items",values,"dedupe_key=? AND kind='INSTAGRAM_PUBLISH' AND status='PENDING' AND not_before<?",arrayOf(key,until.toString()))
        }
        return changed
    }
}
