package co.sanaa.agent.modules
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class HealthAlertDeliveryTest {
 @Test fun acknowledgedConditionsDoNotRealertWhenAnotherConditionChanges() {
  val context=ApplicationProvider.getApplicationContext<Context>()
  context.getSharedPreferences("health_alert_delivery_v2",0).edit().clear().commit()
  val store=HealthAlertDelivery(context)
  store.record(listOf("Battery 7%", "WhatsApp held"))
  val restarted=HealthAlertDelivery(context)
  assertEquals(listOf("No internet"),restarted.unseen(listOf("Battery 8%","WhatsApp held","No internet")))
  assertTrue(restarted.unseen(listOf("WhatsApp held")).isEmpty())
 }
 @Test fun queuedAttemptGetsReminderAfterTwoHoursAndRestart() {
  val context=ApplicationProvider.getApplicationContext<Context>()
  context.getSharedPreferences("health_alert_delivery_v2",0).edit().clear().commit()
  val store=HealthAlertDelivery(context);val reasons=listOf("YouTube held")
  val interval=2*60*60_000L;store.recordAttempt(reasons,1000L)
  assertTrue(store.due(reasons,interval,interval).isEmpty())
  assertEquals(reasons,HealthAlertDelivery(context).due(reasons,interval+1000L,interval))
 }
 @Test fun resolvedConditionClearsAttemptAndAcknowledgement() {
  val context=ApplicationProvider.getApplicationContext<Context>()
  context.getSharedPreferences("health_alert_delivery_v2",0).edit().clear().commit()
  val store=HealthAlertDelivery(context);val reasons=listOf("YouTube held")
  store.record(reasons);store.recordAttempt(reasons,1000L);store.reconcile(emptyList())
  assertEquals(reasons,store.due(reasons,2000L,2*60*60_000L))
 }
 @Test fun backwardsClockDoesNotSilenceAnUnacknowledgedCondition() {
  val context=ApplicationProvider.getApplicationContext<Context>()
  context.getSharedPreferences("health_alert_delivery_v2",0).edit().clear().commit()
  val store=HealthAlertDelivery(context);val reasons=listOf("No internet")
  store.recordAttempt(reasons,2000L)
  assertEquals(reasons,store.due(reasons,1000L,2*60*60_000L))
 }
 @Test fun legacyQueuedFlagsDoNotPermanentlySilenceNewReminders() {
  val context=ApplicationProvider.getApplicationContext<Context>()
  context.getSharedPreferences("health_alert_delivery_v2",0).edit().clear().commit()
  val reason="YouTube held"
  context.getSharedPreferences("health_alert_delivery",0).edit()
   .putBoolean(co.sanaa.agent.core.ContentHashing.hash(reason),true).commit()
  assertEquals(listOf(reason),HealthAlertDelivery(context).due(listOf(reason),1000L,2*60*60_000L))
 }
 @Test fun admittedUnresolvedConditionDoesNotCreateReminderJobsAfterRestart() {
  val context=ApplicationProvider.getApplicationContext<Context>()
  context.getSharedPreferences("health_alert_delivery_v2",0).edit().clear().commit()
  val store=HealthAlertDelivery(context);val reasons=listOf("YouTube held for 120 minutes")
  store.recordAttempt(reasons,1000L);store.recordAdmitted(reasons)
  val restarted=HealthAlertDelivery(context)
  assertTrue(restarted.due(listOf("YouTube held for 720 minutes"),86_400_000L,7_200_000L).isEmpty())
  assertEquals(listOf("No internet"),restarted.due(reasons+"No internet",86_400_000L,7_200_000L))
  restarted.reconcile(emptyList())
  assertEquals(reasons,restarted.due(reasons,86_400_000L,7_200_000L))
 }
}
