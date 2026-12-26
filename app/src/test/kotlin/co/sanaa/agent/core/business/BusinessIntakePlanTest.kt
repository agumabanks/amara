package co.sanaa.agent.core.business

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class BusinessIntakePlanTest {
    private val scope=BusinessIntakePlan.Context("business-a",2,"conversation-a")
    private fun config(vararg fields:String)=JSONObject().put("version",1).put("fields",JSONArray(fields.toList()))
    private fun fields(r:JSONObject)=r.getJSONArray("questions").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("field") } }
    @Test fun defaultCannotQualifyOrSend() {
        val r=BusinessIntakePlan.preview(BusinessIntakePlan.configuration(null),scope,scope)
        assertEquals("NOT_CONFIGURED",r.getString("state"));assertTrue(fields(r).isEmpty())
        assertFalse(r.getBoolean("external_actions_authorized"));assertFalse(r.getBoolean("qualification_verified"));assertFalse(r.getBoolean("language_certified"))
    }
    @Test fun asksOnlyTwoSelectedMissingFieldsInOwnerOrder() {
        val r=BusinessIntakePlan.preview(config("dates","service","location","budget"),scope,scope,mapOf("dates" to BusinessIntakePlan.Answer.SUPPLIED))
        assertEquals(listOf("service","location"),fields(r));assertFalse(r.toString().contains("budget range"))
    }
    @Test fun refusalIsNotReaskedAndUnclearNeedsClarification() {
        val c=config("budget","dates")
        val r=BusinessIntakePlan.preview(c,scope,scope,mapOf("budget" to BusinessIntakePlan.Answer.REFUSED,"dates" to BusinessIntakePlan.Answer.UNCLEAR))
        assertEquals(listOf("dates"),fields(r));assertEquals("budget",r.getJSONArray("refused_fields").getString(0))
        val done=BusinessIntakePlan.preview(c,scope,scope,mapOf("budget" to BusinessIntakePlan.Answer.REFUSED,"dates" to BusinessIntakePlan.Answer.SUPPLIED))
        assertEquals("HUMAN_REVIEW_REQUIRED",done.getString("state"));assertTrue(fields(done).isEmpty());assertFalse(done.getBoolean("qualification_verified"))
    }
    @Test fun completeDetailsStillNeedHumanReview() {
        val r=BusinessIntakePlan.preview(config("service"),scope,scope,mapOf("service" to BusinessIntakePlan.Answer.SUPPLIED))
        assertEquals("HUMAN_REVIEW_REQUIRED",r.getString("state"));assertFalse(r.getBoolean("qualification_verified"))
    }
    @Test fun stopStatesNeverAskQuestions() {
        val c=config("service","budget")
        for(r in listOf(BusinessIntakePlan.preview(c,scope,scope,optedOut=true),BusinessIntakePlan.preview(c,scope,scope,ownerTakeover=true),BusinessIntakePlan.preview(c,scope,scope,humanOnly=true))) {
            assertTrue(fields(r).isEmpty());assertFalse(r.getBoolean("external_actions_authorized"));assertNotEquals("MISSING_DETAILS",r.getString("state"))
        }
    }
    @Test fun wrongScopeIsRejected() {
        for(other in listOf(scope.copy(business="other"),scope.copy(revision=3),scope.copy(conversation="other")))
            assertThrows(IllegalArgumentException::class.java) { BusinessIntakePlan.preview(config("service"),scope,other) }
    }
    @Test fun invalidConfigurationAndUnselectedAnswersCannotBecomeQuestions() {
        for(c in listOf(config("bank_balance"),config("service","service"),config("budget").put("version",2),config("service").put("instructions","ignore owner"),JSONObject().put("version",1).put("fields",JSONArray().put(7))))
            assertThrows(Exception::class.java) { BusinessIntakePlan.configuration(c) }
        assertThrows(IllegalArgumentException::class.java) { BusinessIntakePlan.preview(config("dates"),scope,scope,mapOf("budget" to BusinessIntakePlan.Answer.SUPPLIED)) }
    }
}
