package app.sudopersona.bitwarden

import app.sudopersona.core.AppJson
import kotlinx.serialization.Serializable

/**
 * Turns an unlocked [VaultItem] and generator settings into text and back, so the iPhone side of
 * the app can pass them across. It's never saved to disk. It only moves inside the running app
 * while the vault is unlocked.
 */
object ItemJson {
    @Serializable
    data class Field(val name: String, val value: String? = null, val type: Int = 0)

    @Serializable
    data class Attachment(val id: String, val fileName: String, val sizeName: String? = null, val size: Long? = null)

    @Serializable
    data class HistoryEntry(val password: String, val lastUsedDate: String)

    @Serializable
    data class Card(val cardholderName: String? = null, val brand: String? = null, val number: String? = null, val expMonth: String? = null, val expYear: String? = null, val code: String? = null)

    @Serializable
    data class Identity(
        val title: String? = null, val firstName: String? = null, val middleName: String? = null, val lastName: String? = null,
        val address1: String? = null, val address2: String? = null, val address3: String? = null, val city: String? = null,
        val state: String? = null, val postalCode: String? = null, val country: String? = null, val company: String? = null,
        val email: String? = null, val phone: String? = null, val ssn: String? = null, val username: String? = null,
        val passportNumber: String? = null, val licenseNumber: String? = null,
    )

    @Serializable
    data class Item(
        val id: String? = null, val type: Int, val folderId: String? = null, val name: String, val notes: String? = null,
        val username: String? = null, val password: String? = null, val uris: List<String> = emptyList(), val totp: String? = null,
        val card: Card? = null, val identity: Identity? = null, val attachments: List<Attachment> = emptyList(),
        val fields: List<Field> = emptyList(), val reprompt: Boolean = false, val favorite: Boolean = false,
        val revisionDate: String? = null, val deleted: Boolean = false, val organizationId: String? = null, val readOnlyReason: String? = null,
        val deletedDate: String? = null, val passwordHistory: List<HistoryEntry> = emptyList(),
    )

    fun encode(i: VaultItem): String = AppJson.encodeToString(
        Item.serializer(),
        Item(
            i.id, i.type.code, i.folderId, i.name, i.notes, i.username, i.password, i.uris, i.totp,
            i.card?.let { Card(it.cardholderName, it.brand, it.number, it.expMonth, it.expYear, it.code) },
            i.identity?.let {
                Identity(it.title, it.firstName, it.middleName, it.lastName, it.address1, it.address2, it.address3, it.city, it.state, it.postalCode, it.country, it.company, it.email, it.phone, it.ssn, it.username, it.passportNumber, it.licenseNumber)
            },
            i.attachments.map { Attachment(it.id, it.fileName, it.sizeName, it.size) },
            i.fields.map { Field(it.name, it.value, it.type.code) },
            i.reprompt, i.favorite, i.revisionDate, i.deleted, i.organizationId, i.readOnlyReason,
            i.deletedDate, i.passwordHistory.map { HistoryEntry(it.password, it.lastUsedDate) },
        ),
    )

    fun decode(text: String): VaultItem {
        val i = AppJson.decodeFromString(Item.serializer(), text)
        return VaultItem(
            id = i.id,
            type = ItemType.entries.firstOrNull { it.code == i.type } ?: ItemType.LOGIN,
            folderId = i.folderId,
            name = i.name,
            notes = i.notes,
            username = i.username,
            password = i.password,
            uris = i.uris,
            totp = i.totp,
            card = i.card?.let { CardData(it.cardholderName, it.brand, it.number, it.expMonth, it.expYear, it.code) },
            identity = i.identity?.let {
                IdentityData(it.title, it.firstName, it.middleName, it.lastName, it.address1, it.address2, it.address3, it.city, it.state, it.postalCode, it.country, it.company, it.email, it.phone, it.ssn, it.username, it.passportNumber, it.licenseNumber)
            },
            attachments = i.attachments.map { AttachmentInfo(it.id, it.fileName, it.sizeName, it.size) },
            fields = i.fields.map { f -> ItemField(f.name, f.value, FieldType.entries.firstOrNull { it.code == f.type } ?: FieldType.TEXT) },
            reprompt = i.reprompt,
            favorite = i.favorite,
            revisionDate = i.revisionDate,
            deleted = i.deleted,
            organizationId = i.organizationId,
            readOnlyReason = i.readOnlyReason,
            deletedDate = i.deletedDate,
            passwordHistory = i.passwordHistory.map { PasswordHistoryEntry(it.password, it.lastUsedDate) },
        )
    }

    @Serializable
    private data class PasswordJson(val length: Int, val lowercase: Boolean, val uppercase: Boolean, val numbers: Boolean, val special: Boolean, val avoidAmbiguous: Boolean, val minLowercase: Int, val minUppercase: Int, val minNumbers: Int, val minSpecial: Int)

    @Serializable
    private data class PassphraseJson(val words: Int, val separator: String, val capitalize: Boolean, val includeNumber: Boolean)

    @Serializable
    private data class UsernameJson(val kind: String, val email: String? = null, val domain: String? = null, val useWebsite: Boolean = false, val website: String? = null, val service: String? = null, val token: String? = null, val baseUrl: String? = null, val capitalize: Boolean = false, val includeNumber: Boolean = true)

    fun passwordOptions(o: PasswordOptions) = AppJson.encodeToString(PasswordJson.serializer(), PasswordJson(o.length, o.lowercase, o.uppercase, o.numbers, o.special, o.avoidAmbiguous, o.minLowercase, o.minUppercase, o.minNumbers, o.minSpecial))

    fun passphraseOptions(o: PassphraseOptions) = AppJson.encodeToString(PassphraseJson.serializer(), PassphraseJson(o.words, o.separator, o.capitalize, o.includeNumber))

    fun usernameOptions(o: UsernameOptions): String = AppJson.encodeToString(
        UsernameJson.serializer(),
        when (o) {
            is UsernameOptions.RandomWord -> UsernameJson("word", capitalize = o.capitalize, includeNumber = o.includeNumber)
            is UsernameOptions.Subaddress -> UsernameJson("subaddress", email = o.email, useWebsite = o.useWebsite, website = o.website)
            is UsernameOptions.CatchAll -> UsernameJson("catchall", domain = o.domain, useWebsite = o.useWebsite, website = o.website)
            is UsernameOptions.Forwarded -> when (val s = o.service) {
                is ForwarderService.AddyIo -> UsernameJson("forwarded", service = "addyio", token = s.token, domain = s.domain, baseUrl = s.baseUrl, website = o.website)
                is ForwarderService.SimpleLogin -> UsernameJson("forwarded", service = "simplelogin", token = s.apiKey, baseUrl = s.baseUrl, website = o.website)
                is ForwarderService.DuckDuckGo -> UsernameJson("forwarded", service = "duckduckgo", token = s.token, website = o.website)
                is ForwarderService.FirefoxRelay -> UsernameJson("forwarded", service = "firefox", token = s.token, website = o.website)
                is ForwarderService.Fastmail -> UsernameJson("forwarded", service = "fastmail", token = s.token, website = o.website)
                is ForwarderService.ForwardEmail -> UsernameJson("forwarded", service = "forwardemail", token = s.token, domain = s.domain, website = o.website)
            }
        },
    )
}
