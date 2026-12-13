package org.cloudea.wirelesslogistics.client.editor

import net.minecraft.client.resources.language.I18n
import net.minecraft.core.Direction
import org.cloudea.wirelesslogistics.WirelessLogistics
import org.cloudea.wirelesslogistics.graph.Type

/**
 * Translations of the node editor, from the regular Minecraft lang files (`gui.wirelesslogistics.*`).
 * Names that have no translation, like the parameters a player gives a function, are shown as they are.
 */
internal object EditorLang {
    private const val PREFIX = "gui.${WirelessLogistics.MOD_ID}"

    /**
     * A text with a count in the plural form the language needs: `key.one`, `key.few`, `key.many` or `key.other`
     * (English: one / other; Russian: one / few / many), the plain `key` when the language has no forms for it.
     */
    fun count(key: String, n: Number): String {
        val form = pluralForm(n.toLong(), net.minecraft.client.Minecraft.getInstance().languageManager.selected)
        val fallbacks = listOf(form, if (form == "many" || form == "few") "other" else "many", "other")
        val found = fallbacks.map { "$PREFIX.$key.$it" }.firstOrNull(I18n::exists) ?: "$PREFIX.$key"
        return I18n.get(found, n)
    }

    /** The CLDR plural category of [n] in [language]: Slavic languages have three, most others two **/
    internal fun pluralForm(n: Long, language: String): String {
        val abs = kotlin.math.abs(n)
        return when (language.substringBefore('_')) {
            "ru", "uk", "be" -> when {
                abs % 10 == 1L && abs % 100 != 11L -> "one"
                abs % 10 in 2..4 && abs % 100 !in 12..14 -> "few"
                else -> "many"
            }
            else -> if (abs == 1L) "one" else "other"
        }
    }

    /** A fixed text of the editor, `key` without the prefix **/
    fun text(key: String, vararg args: Any): String = I18n.get("$PREFIX.$key", *args)

    fun node(name: String) = translateName("node", name)

    /** What a node does, `key` is [org.cloudea.wirelesslogistics.registry.NodeType.key] **/
    // no format arguments: a description may contain a plain % sign
    fun description(key: String): String =
        net.minecraft.locale.Language.getInstance().getOrDefault("$PREFIX.node.$key.desc")

    fun pin(name: String) = translateName("pin", name)

    fun category(name: String) = translateName("category", name)

    fun type(type: Type) = translateName("type", type.name)

    fun face(face: Direction) = translateName("face", face.serializedName)

    /** An option of a choice pin, e.g. `whitelist` **/
    fun choice(option: String) = translateName("choice", option)

    fun bool(value: Boolean) = text(if (value) "true" else "false")

    /** `Block Link` → `gui.wirelesslogistics.node.block_link` **/
    private fun translateName(group: String, name: String): String {
        val key = "$PREFIX.$group." + name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        return if (I18n.exists(key)) I18n.get(key) else name
    }
}
