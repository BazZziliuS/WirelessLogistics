package org.cloudea.wirelesslogistics.graph

/** What a redstone signal into the controller block does to its graph **/
enum class RedstoneMode(val key: String) {
    /** The graph always runs **/
    IGNORED("ignored"),
    /** A signal switches the controller off (the default): a lever turns the whole network off **/
    DISABLES("disables"),
    /** The controller only runs while it gets a signal **/
    REQUIRED("required");

    fun active(powered: Boolean): Boolean = when (this) {
        IGNORED -> true
        DISABLES -> !powered
        REQUIRED -> powered
    }

    companion object {
        fun of(ordinal: Int): RedstoneMode = entries.getOrElse(ordinal) { DISABLES }
    }
}
