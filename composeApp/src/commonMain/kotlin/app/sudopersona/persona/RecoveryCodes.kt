package app.sudopersona.persona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem

/**
 * Recovery codes live in a note marked with [KIND_FIELD] = [KIND], one code per line in its text,
 * so any app that opens the vault still shows them. Used codes are listed in [USED_FIELD], one per
 * line. They're shown crossed out instead of deleted.
 */
object RecoveryCodes {
    const val KIND_FIELD = "sudovault_kind"
    const val KIND = "recovery_codes"
    const val USED_FIELD = "recovery_codes_used"

    /** When this few are left, it's time to get new ones from the site. */
    const val LOW = 2

    fun new(): VaultItem = VaultItem(type = ItemType.SECURE_NOTE, name = "Recovery Codes").withField(KIND_FIELD, KIND)

    /** Pulls codes out of pasted text: one per line. Blank lines and list numbers ("1." "2)") are dropped. */
    fun parse(text: String?): List<String> = text.orEmpty().lineSequence()
        .map { it.trim().replace(Regex("^\\d{1,2}[.)]\\s+"), "") }
        .filter { it.isNotEmpty() }
        .distinct()
        .toList()
}

fun VaultItem.isRecoveryCodes(): Boolean = type == ItemType.SECURE_NOTE && field(RecoveryCodes.KIND_FIELD) == RecoveryCodes.KIND

fun VaultItem.recoveryCodes(): List<String> = RecoveryCodes.parse(notes)

fun VaultItem.usedRecoveryCodes(): Set<String> = RecoveryCodes.parse(field(RecoveryCodes.USED_FIELD)).toSet()

/** The codes not marked as used yet. */
fun VaultItem.unusedRecoveryCodes(): List<String> = usedRecoveryCodes().let { used -> recoveryCodes().filterNot { it in used } }

/** Marks [code] as used (or not used again). Codes that are no longer in the list are dropped from the used list. */
fun VaultItem.withRecoveryCodeUsed(code: String, used: Boolean): VaultItem {
    val all = recoveryCodes()
    val next = (if (used) usedRecoveryCodes() + code else usedRecoveryCodes() - code).filter { it in all }
    return withField(RecoveryCodes.USED_FIELD, next.joinToString("\n").ifEmpty { null })
}
