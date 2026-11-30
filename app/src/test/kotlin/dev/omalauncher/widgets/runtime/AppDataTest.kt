package dev.omalauncher.widgets.runtime

import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import org.junit.Assert.assertEquals
import org.junit.Test

class AppDataTest {
    private fun Value.f(name: String) = (this as Obj).fields[name]

    @Test fun anAppThatIsntThereIsMissing() {
        val v = AppData.answer(installed = false)
        assertEquals(bool(false), v.f("installed"))
        assertEquals(bool(false), v.f("shares"))
        assertEquals(Str("missing"), v.f("status"))
        assertEquals(Null, v.f("data"))
        assertEquals(Null, v.f("name"))
    }

    @Test fun anInstalledAppWithoutTheProviderSharesNothing() {
        // Whatever it might say, without the provider nothing is read.
        val v = AppData.answer(installed = true, name = "Notes", status = "ok", json = "{}", allow = "notes://x")
        assertEquals(Str("missing"), v.f("status"))
        assertEquals(Null, v.f("data"))
        assertEquals(Null, v.f("allow"))
        assertEquals(Str("Notes"), v.f("name"))
    }

    @Test fun okCarriesTheParsedData() {
        val v = AppData.answer(installed = true, name = "Centsible", shares = true, status = "ok", json = " {\"spent\": 12.5, \"v\": 1} ", updated = 1_700_000_000_999, allow = "centsible://open/widgets")
        assertEquals(Str("ok"), v.f("status"))
        assertEquals(Num(12.5), v.f("data")!!.f("spent"))
        assertEquals(Num(1_700_000_000.0), v.f("updated"))
        assertEquals(Str("centsible://open/widgets"), v.f("allow"))
    }

    @Test fun askAndLockedCarryNoData() {
        for (status in listOf("ask", "locked")) {
            val v = AppData.answer(installed = true, shares = true, status = status, json = "{\"spent\": 1}", allow = "centsible://open/widgets")
            assertEquals(Str(status), v.f("status"))
            assertEquals(Null, v.f("data"))
            assertEquals(Str("centsible://open/widgets"), v.f("allow"))
        }
    }

    @Test fun whatCantBeReadIsAnError() {
        // No answer, a status from a later contract, JSON that doesn't parse, and JSON too big.
        assertEquals(Str("error"), AppData.answer(installed = true, shares = true, status = null).f("status"))
        assertEquals(Str("error"), AppData.answer(installed = true, shares = true, status = "later").f("status"))
        assertEquals(Str("error"), AppData.answer(installed = true, shares = true, status = "ok", json = "{spent").f("status"))
        assertEquals(Str("error"), AppData.answer(installed = true, shares = true, status = "ok", json = null).f("status"))
        val big = "[" + "1,".repeat(AppData.MAX_JSON / 2) + "1]"
        assertEquals(Str("error"), AppData.answer(installed = true, shares = true, status = "ok", json = big).f("status"))
        assertEquals(Null, AppData.answer(installed = true, shares = true, status = "ok", json = big).f("data"))
    }

    @Test fun theProviderLivesAtThePackagesOwnAuthority() {
        assertEquals("app.centsible.budget.omalauncher", AppData.authority("app.centsible.budget"))
    }
}
