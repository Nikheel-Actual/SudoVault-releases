package app.sudopersona

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import app.sudopersona.bitwarden.ServerConfig
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.bitwarden.ItemType
import app.sudopersona.browser.BrowserChoice
import app.sudopersona.core.newId
import app.sudopersona.persona.Account
import app.sudopersona.persona.CoverIdentity
import app.sudopersona.persona.UsernameStyle
import app.sudopersona.persona.DeviceSettings
import app.sudopersona.persona.Kind
import app.sudopersona.persona.Persona
import app.sudopersona.persona.PersonaService
import app.sudopersona.persona.Profile
import app.sudopersona.persona.RiskProfile
import app.sudopersona.persona.TwoFactor
import app.sudopersona.platform.Platform
import app.sudopersona.platform.ThemeMode
import app.sudopersona.relay.RelayConfig
import app.sudopersona.relay.RelayKind
import app.sudopersona.ui.App
import app.sudopersona.ui.AppModel
import app.sudopersona.ui.HttpClients
import app.sudopersona.ui.Stage
import app.sudopersona.ui.Tab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * Takes screenshots of the real app with no network: three pretend accounts on a pretend server
 * ([FakeBitwarden]), filled with made-up personas using the app's own code, then the real screens
 * drawn off-screen at 1920 × 1200. Nothing goes online or touches the real app folder (tests use
 * build/test-data).
 *
 *     ./gradlew :composeApp:desktopTest --tests "*ScreenshotTour*" -Pshots=<folder>
 *
 * It's skipped in normal test runs.
 */
class ScreenshotTour {
    private val server = ServerConfig.selfHosted("https://${FakeBitwarden.HOST}")
    private val password = BitwardenTestAccount.PASSWORD

    @Test
    fun takeScreenshots() = runBlocking {
        val out = System.getProperty("sudovault.shots")?.let(::File) ?: return@runBlocking
        val data = Platform.dataDir
        check(data.path.replace('\\', '/').contains("/build/test-data")) { "Refusing to run outside the test data folder: $data" }
        data.deleteRecursively()
        data.mkdirs()
        out.mkdirs()

        val fake = FakeBitwarden()
        HttpClients.api = { fake.client() }
        HttpClients.icons = { fake.client() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val model = AppModel(scope)
        model.changeTheme(ThemeMode.DARK)

        // Three accounts, one for each risk profile. Only Verified Alias has the example personas.
        for ((tier, email) in listOf(RiskProfile.VERIFIED to "verified@example.com", RiskProfile.PSEUDONYM to "pseudonym@example.com", RiskProfile.ALIAS to "alias@example.com")) {
            val s = model.sessions.getValue(tier)
            s.vault.signIn(server, email, password)
            s.stage = Stage.Unlocked
        }
        model.switchProfile(RiskProfile.ALIAS)
        val alias = model.sessions.getValue(RiskProfile.ALIAS)
        val story = seed(alias.personas) { alias.core.generators.password(app.sudopersona.bitwarden.PasswordOptions()) }
        for (tier in listOf(RiskProfile.VERIFIED, RiskProfile.PSEUDONYM)) model.sessions.getValue(tier).let { it.vault.lock(); it.stage = Stage.Locked }
        model.changed()

        fun shot(name: String) {
            val scene = ImageComposeScene(1920, 1200, Density(1.25f)) { App(model) }
            try {
                // Draw a few frames first, so the layout, fonts and effects settle, like a real window's first second.
                var t = 0L
                repeat(24) {
                    scene.render(t)
                    t += 50_000_000L
                    Thread.sleep(40)
                }
                val img = scene.render(t)
                File(out, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
            } finally {
                scene.close()
            }
        }

        model.openPersona(null)
        shot("home")

        model.openPersona(story.john.id)
        model.profileId = story.gaming.id
        model.accountId = story.xbox.id
        shot("gaming")

        model.profileId = story.social.id
        model.accountId = story.instagram.id
        shot("social")

        model.tab = Tab.AUDIT
        shot("audit")

        model.tab = Tab.PERSONAS
        model.openPersona(null)
        model.switchProfile(RiskProfile.PSEUDONYM)
        shot("unlock")

        scope.cancel()
    }

    private class Story(val john: Persona, val gaming: Profile, val social: Profile, val xbox: Account, val instagram: Account)

    /** The example vault: made-up people and sites, each account with its own alias. */
    private suspend fun seed(ps: PersonaService, newPassword: () -> String): Story {
        ps.load()
        val addy = ps.saveRelay(RelayConfig(newId(), RelayKind.ADDY, "Addy.io", token = "demo-token", domain = "anonaddy.me"))
        val simple = ps.saveRelay(RelayConfig(newId(), RelayKind.SIMPLELOGIN, "SimpleLogin", token = "demo-token"))
        val catchAll = ps.saveRelay(RelayConfig(newId(), RelayKind.CATCH_ALL, "alexhart.example", domain = "alexhart.example"))

        fun cur(p: Persona) = ps.personas.first { it.id == p.id }

        suspend fun persona(name: String, color: Long, relay: RelayConfig, browser: BrowserChoice): Persona {
            val p = ps.savePersona(Persona(id = newId(), name = name, color = color, relayId = relay.id, kind = Kind.PERSON))
            DeviceSettings.setBrowser(p.id, browser)
            return p
        }

        suspend fun profile(p: Persona, name: String, icon: String = "") = ps.saveProfile(cur(p), ps.newProfile(name, null, icon = icon))

        suspend fun account(p: Persona, pr: Profile, name: String, site: String) = ps.saveAccount(cur(p), pr, ps.newAccount(name, site))

        /** A login with a new alias from the persona's relay, the same way New Login does it. */
        suspend fun login(p: Persona, a: Account, site: String, pw: String = newPassword(), favorite: Boolean = false, totp: String? = null, twoFactor: TwoFactor? = null): VaultItem {
            val r = ps.signup(cur(p), a, "https://$site", a.name, pw, twoFactor = twoFactor)
            return if (favorite || totp != null) ps.saveItem(cur(p), a, r.item.copy(favorite = favorite, totp = totp)) else r.item
        }

        val john = persona("John Smith", 0xFFB9A7FF, addy, BrowserChoice("brave", "John Smith"))
        val gaming = profile(john, "Gaming", "svg:controller")
        val social = profile(john, "Social Media")
        val xbox = account(john, gaming, "Xbox Live", "xbox.com")
        login(john, xbox, "xbox.com", favorite = true, totp = "JBSWY3DPEHPK3PXP", twoFactor = TwoFactor.AUTHENTICATOR)
        login(john, account(john, gaming, "Steam", "steampowered.com"), "steampowered.com", twoFactor = TwoFactor.AUTHENTICATOR)
        login(john, account(john, gaming, "Discord", "discord.com"), "discord.com", pw = "Gamer2026!")
        login(john, account(john, gaming, "Epic Games", "epicgames.com"), "epicgames.com")
        val instagram = account(john, social, "Instagram", "instagram.com")
        login(john, instagram, "instagram.com", favorite = true, twoFactor = TwoFactor.SMS)
        login(john, account(john, social, "TikTok", "tiktok.com"), "tiktok.com")

        val reused = newPassword()
        val nova = persona("Nova Reyes", 0xFF6FD6C0, simple, BrowserChoice("firefox", "Nova"))
        val creative = profile(nova, "Creative")
        login(nova, account(nova, creative, "Behance", "behance.net"), "behance.net")
        login(nova, account(nova, creative, "Reddit", "reddit.com"), "reddit.com", pw = reused)
        login(nova, account(nova, creative, "Spotify", "spotify.com"), "spotify.com")

        val alex = persona("Alex Hart", 0xFFF0A0C0, catchAll, BrowserChoice("edge", "Shopping"))
        val shopping = profile(alex, "Shopping", "svg:cart")
        val travel = profile(alex, "Travel", "svg:plane")
        login(alex, account(alex, shopping, "Amazon", "amazon.com"), "amazon.com", favorite = true, twoFactor = TwoFactor.AUTHENTICATOR)
        login(alex, account(alex, shopping, "Etsy", "etsy.com"), "etsy.com", pw = reused)
        val forum = account(alex, shopping, "Deal Forum", "dealforum.example")
        // An older login: an email typed by hand, no alias saved, and an unsafe http address.
        ps.saveItem(cur(alex), forum, VaultItem(type = ItemType.LOGIN, name = "Deal Forum", username = "alexh.deals@alexhart.example", password = newPassword(), uris = listOf("http://dealforum.example")))
        login(alex, account(alex, travel, "Airbnb", "airbnb.com"), "airbnb.com")
        login(alex, account(alex, travel, "Expedia", "expedia.com"), "expedia.com")

        // Fixed bios and covers, so every run makes the same pictures.
        ps.savePersonaBio(cur(john), "Console and PC gamer. Uses this persona for gaming and social accounts only.")
        ps.saveCoverIdentity(cur(john), CoverIdentity("John", "Smith", "1991-04-17", "Hamilton", "Ontario", "Canada", UsernameStyle.HANDLE, "pixelfox"))
        ps.savePersonaBio(cur(nova), "Design portfolio and music. Never linked to my real name.")
        ps.saveCoverIdentity(cur(nova), CoverIdentity("Nova", "Reyes", "1995-09-02", "Portland", "Oregon", "United States", UsernameStyle.FIRST_DOT_LAST))
        ps.savePersonaBio(cur(alex), "Online shopping and travel bookings.")
        ps.saveCoverIdentity(cur(alex), CoverIdentity("Alex", "Hart", "1987-01-23", "Leeds", "West Yorkshire", "United Kingdom", UsernameStyle.INITIAL_LAST))

        ps.load()
        return Story(cur(john), ps.personas.first { it.id == john.id }.profiles.first { it.id == gaming.id }, ps.personas.first { it.id == john.id }.profiles.first { it.id == social.id }, xbox, instagram)
    }
}
