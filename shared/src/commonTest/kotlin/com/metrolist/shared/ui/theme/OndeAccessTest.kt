package com.metrolist.shared.ui.theme

import com.metrolist.shared.settings.Settings
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class OndeAccessTest {
    @Test
    fun localProfileAndDemoEntitlements() = runTest {
        val previous = Settings.sharedOverrideForTest()
        val settings = Settings(MapSettings())
        val access = OndeAccess
        val password = "test credential 365"
        Settings.replaceSharedForTest(settings)
        try {
            access.enabled = true
            access.select(Pass.Annual)
            assertFalse(access.premium)
            assertNotNull(access.authenticate("demo","short",true))
            assertNull(access.authenticate("demo",password,true))
            assertFalse(settings.ondeLocalProfile.contains(password))
            assertTrue(settings.exportBackupSettings().entries.none { it.key == "ondeLocalProfile" })
            assertTrue(access.offer)
            repeat(FREE_SKIPS) { assertTrue(OndeRules.skip()) }
            assertFalse(OndeRules.skip())
            assertEquals(listOf(1001L), remainingWindow("1000,1001", 3601000L))
            assertFalse(OndeRules.order())
            assertFalse(OndeRules.download(true,listOf("test-id")))
            assertNotNull(access.authenticate("other",password,true))
            access.select(Pass.Monthly)
            repeat(50) { assertTrue(OndeRules.skip()) }
            assertTrue(OndeRules.order())
            assertTrue(access.premium)
            access.select(Pass.Free)
            assertFalse(access.premium)
            access.logout()
            assertTrue(access.alias.isEmpty())
            assertNotNull(access.authenticate("demo",password + "!",false))
            assertNull(access.authenticate("DEMO",password,false))
            access.select(Pass.Annual)
            assertTrue(access.premium)
            access.logout()
            assertFalse(access.premium)
        } finally {
            access.logout()
            access.enabled = false
            Settings.replaceSharedForTest(previous)
        }
    }
}
