package app.sudopersona.autofill

import android.app.assist.AssistStructure
import android.view.View
import android.view.autofill.AutofillId
import app.sudopersona.persona.FieldInfo
import app.sudopersona.persona.FieldKind
import app.sudopersona.persona.classifyField

/** One fillable field of a form. */
data class FormField(val id: AutofillId, val kind: FieldKind)

/** The email, username, password and name boxes on the screen being filled, and which site or app it is. */
data class ParsedForm(val fields: List<FormField>, val webDomain: String?, val packageName: String)

/**
 * Walks through everything on the screen and finds the boxes worth filling. [classifyField]
 * decides what each box is for; this part only reads the screen.
 */
fun parseForm(structure: AssistStructure): ParsedForm? {
    val fields = mutableListOf<FormField>()
    var domain: String? = null

    fun visit(node: AssistStructure.ViewNode) {
        if (domain == null) node.webDomain?.takeIf { it.isNotBlank() }?.let { domain = it }
        val id = node.autofillId
        if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT && node.visibility == View.VISIBLE) {
            val attrs = node.htmlInfo?.attributes.orEmpty()
                .mapNotNull { a -> a.first?.lowercase()?.let { k -> k to a.second.orEmpty() } }
                .toMap()
            val info = FieldInfo(
                hints = node.autofillHints?.toList().orEmpty(),
                htmlType = attrs["type"],
                autocomplete = attrs["autocomplete"],
                name = listOfNotNull(attrs["name"], attrs["id"], node.idEntry).joinToString(" ").ifBlank { null },
                placeholder = node.hint?.toString() ?: attrs["placeholder"] ?: attrs["aria-label"],
                inputType = node.inputType,
            )
            classifyField(info)?.let { fields += FormField(id, it) }
        }
        for (i in 0 until node.childCount) visit(node.getChildAt(i))
    }

    for (i in 0 until structure.windowNodeCount) visit(structure.getWindowNodeAt(i).rootViewNode)
    // Name boxes are only filled when there's also a login box (like a sign-up form), not alone (like a shipping address).
    if (fields.none { it.kind == FieldKind.EMAIL || it.kind == FieldKind.USERNAME || it.kind == FieldKind.PASSWORD }) return null
    return ParsedForm(fields, domain, structure.activityComponent.packageName)
}
