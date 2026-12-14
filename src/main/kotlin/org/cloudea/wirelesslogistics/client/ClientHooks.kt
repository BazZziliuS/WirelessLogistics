package org.cloudea.wirelesslogistics.client

import net.minecraft.client.Minecraft
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.client.screen.ControllerScreen

/**
 * Client only actions triggered from common code. Only call this behind a client side check,
 * so the client classes are never loaded on a dedicated server.
 */
object ClientHooks {
    fun showLinks(entity: ControllerBlockEntity) {
        org.cloudea.wirelesslogistics.client.selection.LinkHighlight.show(entity)
    }

    fun ctrlDown(): Boolean = net.minecraft.client.gui.screens.Screen.hasControlDown()

    fun startLinking(entity: ControllerBlockEntity) {
        org.cloudea.wirelesslogistics.client.selection.BlockSelection.startLinking(entity, reopen = false)
    }

    fun openControllerScreen(entity: ControllerBlockEntity) {
        Minecraft.getInstance().setScreen(ControllerScreen(entity))
    }
}
