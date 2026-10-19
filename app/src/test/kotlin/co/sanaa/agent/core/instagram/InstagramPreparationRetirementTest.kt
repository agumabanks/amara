package co.sanaa.agent.core.instagram
import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class InstagramPreparationRetirementTest {
    @Test fun oldUntouchedEpisodesRetireButActiveCurrentOwnerAndOtherShopJobsStay() {
        SQLiteDatabase.create(null).use { db ->
            db.execSQL("CREATE TABLE work_items(dedupe_key TEXT PRIMARY KEY,kind TEXT,status TEXT,attempt INTEGER)")
            val base="instagram:shop:328:41:"+"a".repeat(64)
            fun put(key:String,status:String="PENDING",attempt:Int=0,kind:String="INSTAGRAM_PUBLISH") {
                db.execSQL("INSERT INTO work_items VALUES(?,?,?,?)",arrayOf(key,kind,status,attempt))
            }
            put("$base:preparation:238")
            put("$base:preparation:239")
            put("$base:preparation:240")
            put("$base:preparation:237","IN_FLIGHT")
            put("$base:preparation:236","OWNER_CLOSED")
            put("$base:preparation:235",attempt=1)
            put(base)
            put(base.replace("328:41","708:128")+":preparation:238")
            put(base.replace("instagram:shop:","instagram:other:")+":preparation:238")
            assertEquals(1,InstagramPreparationRetirement.retire(db,"shop","328:41",239))
            assertEquals(0,InstagramPreparationRetirement.retire(db,"shop","328:41",239))
            assertEquals(8,db.rawQuery("SELECT COUNT(*) FROM work_items WHERE status!='COMPLETED'",null).use { it.moveToFirst();it.getInt(0) })
            assertEquals("COMPLETED",db.rawQuery("SELECT status FROM work_items WHERE dedupe_key=?",arrayOf("$base:preparation:238")).use { it.moveToFirst();it.getString(0) })
        }
    }
    @Test fun oldTimedPreparationRetiresButCurrentTimedPreparationStays() {
        SQLiteDatabase.create(null).use { db ->
            db.execSQL("CREATE TABLE work_items(dedupe_key TEXT PRIMARY KEY,kind TEXT,status TEXT,attempt INTEGER)")
            val base="instagram:shop:328:41:"+"b".repeat(64)
            for(key in listOf("$base:preparation:240:retry:1000","$base:preparation:241:retry:1000"))
                db.execSQL("INSERT INTO work_items VALUES(?,'INSTAGRAM_PUBLISH','PENDING',0)",arrayOf(key))
            assertEquals(1,InstagramPreparationRetirement.retire(db,"shop","328:41",241))
            assertEquals(1,db.rawQuery("SELECT COUNT(*) FROM work_items WHERE status='PENDING'",null).use { it.moveToFirst();it.getInt(0) })
        }
    }
    @Test fun cooldownDefersPendingExactChannelWithoutClosingOrReplayingJobs() {
        SQLiteDatabase.create(null).use { db ->
            db.execSQL("CREATE TABLE work_items(dedupe_key TEXT PRIMARY KEY,kind TEXT,status TEXT,attempt INTEGER,not_before INTEGER)")
            val base="instagram:shop:328:41:"+"c".repeat(64)
            fun put(key:String,status:String="PENDING",before:Long=0,kind:String="INSTAGRAM_PUBLISH")=
                db.execSQL("INSERT INTO work_items VALUES(?,?,?,2,?)",arrayOf(key,kind,status,before))
            put(base);put("$base:preparation:245:retry:1000")
            put("$base:preparation:244",before=9000)
            put("$base:preparation:243","IN_FLIGHT")
            put("$base:preparation:242","OWNER_CLOSED")
            put(base.replace("328:41","708:128"))
            put(base.replace("instagram:shop:","instagram:other:"))
            put("unrelated",kind="MARKET_ANALYSIS")
            assertEquals(2,InstagramPreparationRetirement.deferDuringCooldown(db,"shop","328:41",5000))
            assertEquals(0,InstagramPreparationRetirement.deferDuringCooldown(db,"shop","328:41",5000))
            assertEquals(2,db.rawQuery("SELECT COUNT(*) FROM work_items WHERE not_before=5000 AND status='PENDING' AND attempt=2",null).use { it.moveToFirst();it.getInt(0) })
            assertEquals(1,db.rawQuery("SELECT COUNT(*) FROM work_items WHERE not_before=9000",null).use { it.moveToFirst();it.getInt(0) })
            assertEquals(8,db.rawQuery("SELECT COUNT(*) FROM work_items",null).use { it.moveToFirst();it.getInt(0) })
            assertEquals(1,db.rawQuery("SELECT COUNT(*) FROM work_items WHERE status='IN_FLIGHT' AND not_before=0",null).use { it.moveToFirst();it.getInt(0) })
        }
    }
}
