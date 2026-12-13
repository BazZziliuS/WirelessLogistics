package org.cloudea.wirelesslogistics.integration.guideme

import net.minecraft.client.Minecraft
import net.neoforged.fml.ModList
import org.cloudea.wirelesslogistics.WirelessLogistics

/**
 * Optional GuideME support: the guide book of the mod. Its pages are markdown files in
 * `assets/wirelesslogistics/guides/wirelesslogistics/guide/` (translations in `_<language>` folders).
 * GuideME classes are only touched through [GuideBook], which is only loaded when GuideME is installed.
 */
object GuideCompat {
    const val MOD_ID = "guideme"
    val GUIDE_ID = WirelessLogistics.id("guide")

    val isLoaded: Boolean by lazy { ModList.get()?.isLoaded(MOD_ID) ?: false }

    /** Registers the guide, client side during mod construction **/
    fun register() {
        if (isLoaded) GuideBook.register()
    }

    /** Opens the guide on its start page **/
    fun open() {
        if (!isLoaded) return
        // after the current frame: the guide replaces the editor screen, which must not go away mid-drawing
        Minecraft.getInstance().tell {
            val player = Minecraft.getInstance().player ?: return@tell
            GuideBook.open(player)
        }
    }
}

/** The only place that references GuideME **/
private object GuideBook {
    fun register() {
        guideme.Guide.builder(GuideCompat.GUIDE_ID).build()
    }

    fun open(player: net.minecraft.world.entity.player.Player) {
        guideme.GuidesCommon.openGuide(player, GuideCompat.GUIDE_ID)
    }
}
