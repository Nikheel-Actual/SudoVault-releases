@file:OptIn(kotlin.time.ExperimentalTime::class)

package app.sudopersona

import app.sudopersona.core.UserError
import app.sudopersona.persona.Broker
import app.sudopersona.persona.Brokers
import app.sudopersona.persona.DueReason
import app.sudopersona.persona.InfoKind
import app.sudopersona.persona.OptOutStatus
import app.sudopersona.persona.RealInfo
import app.sudopersona.persona.RealInfoBook
import app.sudopersona.persona.Severity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class BrokersTest {
    private val name = RealInfo("n1", "Real name", InfoKind.NAME)
    private val book = RealInfoBook(listOf(name, RealInfo("c1", "Visa", InfoKind.PAYMENT, "••42")))
    private fun at(day: String) = "${day}T12:00:00Z"
    private fun now(day: String) = Instant.parse(at(day))

    @Test fun builtInListIsWellFormed() {
        val ids = Brokers.builtIn.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "unique ids")
        assertTrue(Brokers.builtIn.all { it.url.startsWith("https://") && !it.custom })
        assertTrue(Brokers.appliesTo(InfoKind.PHONE))
        assertTrue(!Brokers.appliesTo(InfoKind.PAYMENT), "brokers don't list card numbers")
    }

    @Test fun requestsComeDueForAFollowUp() {
        val b = book.setOptOut("n1", "spokeo", OptOutStatus.REQUESTED, at("2026-01-01"))
        assertTrue(b.optOutsDue(now("2026-01-10")).isEmpty())
        val due = b.optOutsDue(now("2026-01-20")).single()
        assertEquals(DueReason.FOLLOW_UP, due.reason)
        assertEquals("Spokeo", due.broker.name)
    }

    @Test fun removalsComeBackForARecheckAndCheckingAgainResetsTheClock() {
        var b = book.setOptOut("n1", "whitepages", OptOutStatus.REMOVED, at("2026-01-01"))
        assertTrue(b.optOutsDue(now("2026-03-01")).isEmpty())
        assertEquals(DueReason.RECHECK, b.optOutsDue(now("2026-04-15")).single().reason)
        // "Checked: still removed" keeps the date it was removed and updates the date it was last checked.
        b = b.setOptOut("n1", "whitepages", OptOutStatus.REMOVED, at("2026-04-15"))
        val o = b.optOut("n1", "whitepages")!!
        assertEquals(at("2026-01-01"), o.since)
        assertEquals(at("2026-04-15"), o.checkedAt)
        assertTrue(b.optOutsDue(now("2026-05-01")).isEmpty())
        // Listed again: it goes back to the to-do list, with nothing due until you act.
        b = b.setOptOut("n1", "whitepages", null, at("2026-05-01"))
        assertNull(b.optOut("n1", "whitepages"))
    }

    @Test fun dueOptOutsBecomeOneLowFindingPerEntry() {
        val b = book.setOptOut("n1", "spokeo", OptOutStatus.REMOVED, at("2026-01-01"))
            .setOptOut("n1", "radaris", OptOutStatus.REQUESTED, at("2026-03-20"))
        val findings = b.brokerFindings(now("2026-04-15"))
        assertEquals(1, findings.size)
        assertEquals(Severity.LOW, findings[0].severity)
        assertTrue("Spokeo" in findings[0].message && "Radaris" in findings[0].message)
    }

    @Test fun customBrokersAreValidatedAndRemovableWithTheirRecords() {
        assertFailsWith<UserError> { book.addBroker(Broker("x", "", "https://a.com/optout")) }
        assertFailsWith<UserError> { book.addBroker(Broker("x", "Bad", "not a url")) }
        assertFailsWith<UserError> { book.addBroker(Broker("x", "spokeo", "https://a.com")) }
        var b = book.addBroker(Broker("x", "Example People", "example.com/optout"))
        assertEquals("https://example.com/optout", b.broker("x")!!.url)
        assertTrue(b.broker("x")!!.custom)
        b = b.setOptOut("n1", "x", OptOutStatus.NOT_LISTED, at("2026-01-01")).removeBroker("x")
        assertNull(b.broker("x"))
        assertTrue(b.optOuts.isEmpty())
        assertEquals(b, b.removeBroker("spokeo"), "built-in brokers stay")
    }

    @Test fun deletingRealInfoDropsItsOptOuts() {
        val b = book.setOptOut("n1", "spokeo", OptOutStatus.REQUESTED, at("2026-01-01")).delete("n1")
        assertTrue(b.optOuts.isEmpty())
        assertFailsWith<UserError> { book.setOptOut("gone", "spokeo", OptOutStatus.REMOVED, at("2026-01-01")) }
    }

    @Test fun theChecklistFollowsWhereYouLive() {
        val withMine = book.addBroker(Broker("x", "Local People Finder", "https://local.example/optout"))
        assertEquals(withMine.brokers, withMine.regionBrokers, "not chosen yet: everything, as before regions")
        val eu = withMine.withRegion(app.sudopersona.persona.Region.EU)
        assertEquals(listOf("x"), eu.regionBrokers.map { it.id }, "US brokers aren't shown in the EU; yours always are")
        val us = withMine.withRegion(app.sudopersona.persona.Region.US)
        assertTrue(us.regionBrokers.any { it.id == "spokeo" } && us.regionBrokers.any { it.id == "x" })
        // A US-only site stops reminding you once you've said you live somewhere else.
        val removed = us.setOptOut("n1", "spokeo", OptOutStatus.REMOVED, at("2026-01-01"))
        assertEquals(1, removed.optOutsDue(now("2026-06-01")).size)
        assertTrue(removed.withRegion(app.sudopersona.persona.Region.EU).optOutsDue(now("2026-06-01")).isEmpty())
    }

    @Test fun theErasureLetterCitesTheLawAndHoldsNoRealData() {
        val eu = Brokers.erasureRequest(app.sudopersona.persona.Region.EU)
        assertTrue("Article 17" in eu && "GDPR" in eu && "one month" in eu)
        assertTrue("LGPD" in Brokers.erasureRequest(app.sudopersona.persona.Region.BRAZIL))
        val generic = Brokers.erasureRequest(app.sudopersona.persona.Region.OTHER)
        assertTrue("Article" !in generic && "under" !in generic.substringBefore("To find"), "no law claimed where none is known")
        assertTrue("[your full name]" in generic, "placeholders only")
    }
}
