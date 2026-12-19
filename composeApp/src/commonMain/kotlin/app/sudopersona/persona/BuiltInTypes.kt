package app.sudopersona.persona

/**
 * Ready-made starting points in "New Persona" and "New Profile" (like Gaming or Financial).
 * Each one only fills in the form for you (name, icon, colour, password check). You can change
 * everything, and it's saved like any other persona or profile.
 */
data class BuiltInType(
    val name: String,
    /** The saved icon: `svg:<id>` of one of the app's own icons. */
    val icon: String,
    val color: Long,
    /** Ask for the master password before showing secrets. It's on for the sensitive ones. */
    val reprompt: Boolean = false,
    val description: String,
)

object BuiltInTypes {
    /** In A to Z order, shown after "Custom". */
    val all: List<BuiltInType> = listOf(
        BuiltInType("Burner", "svg:fire", 0xFFE8895A, description = "Throwaway sign-ups you can kill at any time."),
        BuiltInType("Financial", "svg:bank", 0xFF7FC75A, reprompt = true, description = "Banks, cards, investments and taxes."),
        BuiltInType("Gaming", "svg:controller", 0xFF8B7CF6, description = "Game stores, launchers and communities."),
        BuiltInType("Medical", "svg:medical", 0xFF3FBF9F, reprompt = true, description = "Health portals, pharmacies and insurance."),
        BuiltInType("Relationship", "svg:heart", 0xFFE05C7A, description = "Dating and personal accounts."),
        BuiltInType("Shopping", "svg:cart", 0xFFD9B04A, description = "Online stores and delivery services."),
        BuiltInType("Travel", "svg:plane", 0xFF5B9CF0, description = "Airlines, hotels and bookings."),
        BuiltInType("Work", "svg:briefcase", 0xFF9AA3B5, description = "Job sites, work tools and professional networks."),
    ).sortedBy { it.name.lowercase() }

    /** The ready-made ones whose name isn't used yet in [names]. Capital letters don't matter. */
    fun available(names: List<String>): List<BuiltInType> =
        all.filter { b -> names.none { it.equals(b.name, ignoreCase = true) } }
}
