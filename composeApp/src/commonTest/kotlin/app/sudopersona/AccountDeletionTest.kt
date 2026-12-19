@file:OptIn(kotlin.time.ExperimentalTime::class)

package app.sudopersona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.persona.DeletionDifficulty
import app.sudopersona.persona.DeletionDirectory
import app.sudopersona.persona.DeletionSite
import app.sudopersona.persona.DeletionStatus
import app.sudopersona.persona.daysSinceDeletionRequested
import app.sudopersona.persona.deletionConfirmedAt
import app.sudopersona.persona.deletionOverdue
import app.sudopersona.persona.deletionRequestedAt
import app.sudopersona.persona.deletionStatus
import app.sudopersona.persona.withDeletionConfirmed
import app.sudopersona.persona.withDeletionRequested
import app.sudopersona.persona.withoutDeletion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Tests for deleting an account at a site: finding the site's deletion page, and marking it Requested, then Confirmed. */
class AccountDeletionTest {
    private val dir = DeletionDirectory(
        listOf(
            DeletionSite("Gmail", "https://gmail.example/delete", "easy", listOf("gmail.com", "mail.google.com")),
            DeletionSite("Google", "https://google.example/delete", "medium", listOf("google.com", "accounts.google.com", "WWW.Google.de")),
            DeletionSite("Duplicate", "https://dup.example", "hard", listOf("google.com")),
        ),
    )

    @Test fun findsBySubdomainThenParentDomain() {
        assertEquals("Gmail", dir.find("mail.google.com")?.name)
        assertEquals("Google", dir.find("accounts.google.com")?.name)
        assertEquals("Google", dir.find("photos.google.com")?.name, "falls back to the parent domain")
        assertEquals("Google", dir.find("www.google.de")?.name, "www. and case are ignored")
        assertEquals("Google", dir.find("google.com")?.name, "the first site listing a domain wins")
        assertNull(dir.find("example.org"))
        assertNull(dir.find("com"))
        assertNull(dir.find(null))
    }

    @Test fun loginUsesItsWebsitesThenTheAccounts() {
        val login = VaultItem(type = ItemType.LOGIN, name = "Mail", uris = listOf("https://unknown.example", "https://mail.google.com/x"))
        assertEquals("Gmail", dir.forLogin(login)?.name)
        val bare = VaultItem(type = ItemType.LOGIN, name = "G")
        assertEquals("Google", dir.forLogin(bare, website = "google.com")?.name)
        assertNull(dir.forLogin(bare))
    }

    @Test fun notesAndEmailTemplatesBecomePlainText() {
        val s = DeletionSite(
            "X", "https://x.example", "hard",
            notes = "Message an [admin](https://x.example/staff).<br> **Warning:** it takes &amp; time.",
            email = "privacy@x.example",
            emailSubject = "Delete my account",
            emailBody = "My user name is XXXXXX.",
        )
        assertEquals("Message an admin (https://x.example/staff).\n Warning: it takes & time.", s.plainNotes)
        assertEquals("Subject: Delete my account\n\nMy user name is XXXXXX.", s.emailTemplate)
        assertEquals(DeletionDifficulty.HARD, s.level)
        assertNull(DeletionSite("Y").emailTemplate, "no email, no template")
    }

    @Test fun bundledDirectoryLoadsAndKnowsBigSites() {
        val bundled = DeletionDirectory.bundled
        assertTrue(bundled.sites.size > 1000, "JustDeleteMe's list should be built in (got ${bundled.sites.size})")
        assertTrue(bundled.sites.all { it.url.startsWith("http") })
        assertEquals("Reddit", bundled.find("old.reddit.com")?.name)
    }

    @Test fun requestedThenConfirmedThenCleared() {
        val login = VaultItem(type = ItemType.LOGIN, name = "Site")
        assertNull(login.deletionStatus())

        val requested = login.withDeletionRequested("2026-11-01T10:00:00Z")
        assertEquals(DeletionStatus.REQUESTED, requested.deletionStatus())
        assertEquals("2026-11-01T10:00:00Z", requested.deletionRequestedAt())
        assertNull(requested.deletionConfirmedAt())

        val confirmed = requested.withDeletionConfirmed("2026-11-20T09:00:00Z")
        assertEquals(DeletionStatus.CONFIRMED, confirmed.deletionStatus())
        assertEquals("2026-11-01T10:00:00Z", confirmed.deletionRequestedAt(), "keeps when it was requested")
        assertEquals("2026-11-20T09:00:00Z", confirmed.deletionConfirmedAt())

        val cleared = confirmed.withoutDeletion()
        assertNull(cleared.deletionStatus())
        assertNull(cleared.deletionRequestedAt())
        assertNull(cleared.deletionConfirmedAt())
    }

    @Test fun aRequestIsOverdueAfterAMonth() {
        val requested = VaultItem(type = ItemType.LOGIN, name = "Site").withDeletionRequested("2026-11-01T10:00:00Z")
        assertEquals(29, requested.daysSinceDeletionRequested(Instant.parse("2026-11-30T12:00:00Z")))
        assertFalse(requested.deletionOverdue(Instant.parse("2026-11-30T12:00:00Z")))
        assertTrue(requested.deletionOverdue(Instant.parse("2026-12-01T10:00:00Z")))
        val confirmed = requested.withDeletionConfirmed("2026-11-02T10:00:00Z")
        assertFalse(confirmed.deletionOverdue(Instant.parse("2027-06-01T00:00:00Z")), "confirmed is never overdue")
    }
}
