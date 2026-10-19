package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class ShopBoundBusinessBriefTest {
    @Test fun ownerGuidanceNeverMovesToAnotherShop() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val identity=context.getSharedPreferences("terminal_shop_identity",Context.MODE_PRIVATE)
        identity.edit().putString("scope","708:128").commit()
        val config=SecureConfig(context,useEncryptedPrefs=false)
        config.businessBrief="Use concise replies; confirm delivery before promising."
        assertEquals(config.businessBrief,config.businessBriefForShop("708:128"))
        assertEquals("",config.businessBriefForShop("319:37"))
        assertEquals("",config.businessBriefForShop(""))
        identity.edit().putString("scope","319:37").commit()
        assertEquals("",config.businessBriefForShop("319:37"))
        config.businessBrief=config.businessBrief // An identical remote sync is not a new shop brief.
        assertEquals("",config.businessBriefForShop("319:37"))
        assertEquals(config.businessBrief,config.businessBriefForShop("708:128"))
        config.businessBrief="New shop guidance"
        assertEquals("New shop guidance",config.businessBriefForShop("319:37"))
        assertEquals("",config.businessBriefForShop("708:128"))
    }
    @Test fun legacyUnboundGuidanceIsStoredButNotUsed() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("sanaa_agent_secrets_test",Context.MODE_PRIVATE).edit()
            .putString("business_brief","legacy private guidance").remove("business_brief_scope").commit()
        val config=SecureConfig(context,useEncryptedPrefs=false)
        assertEquals("legacy private guidance",config.businessBrief)
        assertEquals("",config.businessBriefForShop("708:128"))
    }
}
