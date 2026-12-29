package org.cloudea.wirelesslogistics.test.client

import com.mojang.serialization.Lifecycle
import imgui.ImGui
import imgui.extension.imnodes.ImNodes
import net.minecraft.client.Minecraft
import net.minecraft.client.Screenshot
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.commands.arguments.EntityAnchorArgument
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.world.Difficulty
import net.minecraft.world.level.GameRules
import net.minecraft.world.level.GameType
import net.minecraft.world.level.LevelSettings
import net.minecraft.world.level.WorldDataConfiguration
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.levelgen.WorldOptions
import net.minecraft.world.level.levelgen.presets.WorldPresets
import net.minecraft.world.phys.Vec3
import net.neoforged.api.distmarker.Dist
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.fml.common.EventBusSubscriber
import net.neoforged.neoforge.client.event.ClientTickEvent
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.client.ClientHooks
import org.cloudea.wirelesslogistics.client.imgui.Gui
import org.cloudea.wirelesslogistics.client.screen.ControllerScreen
import org.cloudea.wirelesslogistics.client.selection.BlockSelection
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.FilterNode
import org.cloudea.wirelesslogistics.graph.node.logic.CompareNode
import org.cloudea.wirelesslogistics.graph.node.logic.MathNode
import org.cloudea.wirelesslogistics.client.editor.ItemPicker
import org.cloudea.wirelesslogistics.integration.draconic.MoveOpNode
import org.cloudea.wirelesslogistics.integration.draconic.ReactorControlNode
import org.cloudea.wirelesslogistics.integration.draconic.ReactorNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.graph.node.utilities.VarNode
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.registry.ModBlocks
import org.cloudea.wirelesslogistics.client.selection.LinkHighlight
import org.cloudea.wirelesslogistics.registry.ModNodes
import org.lwjgl.glfw.GLFW
import java.io.File
import java.util.concurrent.CompletableFuture

/**
 * Drives the real client through the controller editor like a player would, taking screenshots along the way.
 * Only active with `-Dwirelesslogistics.autotest=true` (the `clientAutoTest` run). Results go to
 * `run-autotest/screenshots/wl_*.png` and `run-autotest/autotest-report.txt`; the game quits when done.
 */
@EventBusSubscriber(modid = "wirelesslogistics", value = [Dist.CLIENT])
object ClientAutoTest {
    /**
     * "true" runs everything, "preview" only [checkPreviewOfOtherMods], "layout" only [nodeWithoutPosition],
     * "grouplinks" only [groupLinks]:
     * `runClientAutoTest -Pautotest=preview`
     */
    private val mode = System.getProperty("wirelesslogistics.autotest")
    private val enabled = mode != null
    private const val WORLD = "wl-autotest"

    private val mc: Minecraft get() = Minecraft.getInstance()
    private val report = StringBuilder()
    private var failures = 0
    private var worldRequested = false
    private var started = false
    private val steps = ArrayDeque<Pair<Int, () -> Unit>>()
    private var wait = 0

    private lateinit var controllerPos: BlockPos
    private lateinit var chestPos: BlockPos
    private val screen: ControllerScreen? get() = mc.screen as? ControllerScreen
    private val tile: ControllerBlockEntity get() = mc.level!!.getBlockEntity(controllerPos) as ControllerBlockEntity

    @SubscribeEvent
    fun onClientTick(event: ClientTickEvent.Post) {
        if (!enabled) return
        if (!worldRequested && mc.screen is TitleScreen) {
            worldRequested = true
            createWorld()
            return
        }
        val player = mc.player ?: return
        if (!started) {
            started = true
            controllerPos = player.blockPosition().east(2)
            chestPos = player.blockPosition().south(4)
            script()
        }
        if (wait > 0) {
            wait--
            return
        }
        val (delay, step) = steps.removeFirstOrNull() ?: return
        try {
            step()
        } catch (t: Throwable) {
            fail("step threw $t")
            t.printStackTrace()
        }
        wait = delay
    }

    private fun createWorld() {
        // the run goes on in the background: a pause menu on lost focus would stop the server ticks (AE2 networks)
        mc.options.pauseOnLostFocus = false
        File(mc.gameDirectory, "saves/$WORLD").deleteRecursively()
        val settings = LevelSettings(
            WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, GameRules(), WorldDataConfiguration.DEFAULT,
            Lifecycle.stable()
        )
        mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, WorldOptions(42L, false, false), { registries ->
            registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value()
                .createWorldDimensions()
        }, mc.screen!!)
    }

    private fun step(waitTicks: Int, action: () -> Unit) = steps.addLast(waitTicks to action)

    /** Blocks the script until [condition] holds (checked every tick), failing after [timeoutTicks] */
    private fun awaitUntil(what: String, timeoutTicks: Int = 400, condition: () -> Boolean) {
        var waited = 0
        lateinit var poll: () -> Unit
        poll = {
            when {
                condition() -> log("ready: $what (${waited}t)")
                ++waited > timeoutTicks -> fail("timed out waiting for $what")
                else -> steps.addFirst(0 to poll)
            }
        }
        step(0, poll)
    }

    /**
     * Building Gadgets 2 draws a see-through copy of a controller through a buffer that takes the texture out of every
     * render type. Lines have none, so the copy must not ask for them: the game crashed on it.
     */
    private fun checkPreviewOfOtherMods() {
        val copy = ControllerBlockEntity(controllerPos.above(20), tile.blockState).also { it.level = mc.level }
        val inner = mc.renderBuffers().bufferSource()
        fun draw(tile: ControllerBlockEntity, source: net.minecraft.client.renderer.MultiBufferSource) =
            mc.blockEntityRenderDispatcher.getRenderer(tile)!!
                .render(tile, 0f, com.mojang.blaze3d.vertex.PoseStack(), source, 0xF000F0, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
        fun asksForLines(tile: ControllerBlockEntity): Boolean {
            var lines = false
            draw(tile) { type -> if (type == net.minecraft.client.renderer.RenderType.lines()) lines = true; inner.getBuffer(type) }
            return lines
        }
        check(asksForLines(tile), "the controller in the world draws its signal waves")
        check(!asksForLines(copy), "a copy of the controller drawn by another mod has no signal waves")
        inner.endBatch()
    }

    /**
     * A layout saved at another UI scale that has no position for one of the nodes. Native imnodes stops the whole game
     * with an assert when it is asked for the position of a node it does not know.
     */
    private fun nodeWithoutPosition() {
        val placed = TickNode()
        val fresh = TickNode()
        step(10) {
            tile.graph.addNode(placed)
            tile.graph.addNode(fresh)
            tile.graph.setMeta("[node.${placed.id}]\norigin=100,60\n", 2f)
            tile.pushGraph()
        }
        step(20) { ClientHooks.openControllerScreen(tile) }
        step(5) { check(screen != null && tile.graph.nodes.size == 2, "a layout without one of its nodes opens") }
        step(10) {
            inFrame {
                val nodes = tile.graph.nodes.sortedBy { it.id }
                val x = nodes.map { ImNodes.getNodeGridSpacePosX(it.id) }
                val scaled = 100f * Gui.scale * screen!!.editor.zoom / 2f
                check(kotlin.math.abs(x[0] - scaled) < 1.5f, "the placed node follows the UI scale (${x[0]}, expected $scaled)")
                check(x[1] > x[0], "the node without a position goes next to it (${x[1]})")
            }
            screenshot("01a_node_without_position")
        }
        step(5) { screen?.onClose() }
    }

    /** One drag from a node of the selection links all of them, once each, and one undo takes that back **/
    private fun groupLinks() {
        val pins = org.cloudea.wirelesslogistics.client.editor.NodeRenderer.context.pinCenters
        lateinit var blocks: List<BlockNode>
        lateinit var insert: InsertNode
        lateinit var extract: ExtractNode
        var links = 0
        fun links() = tile.graph.links.size
        fun insertPin() = tile.graph.nodes.filterIsInstance<InsertNode>().first().OutputBlock
        fun blockPin(i: Int) = tile.graph.nodes.filterIsInstance<BlockNode>().sortedBy { it.id }[i].Link
        fun over(pin: () -> org.cloudea.wirelesslogistics.graph.pin.Pin) = inFrame {
            val at = pins.get(pin().id)
            Input.moveTo(Float.fromBits((at ushr 32).toInt()), Float.fromBits(at.toInt()))
        }
        fun drag(from: () -> org.cloudea.wirelesslogistics.graph.pin.Pin, shot: String?, to: () -> org.cloudea.wirelesslogistics.graph.pin.Pin) {
            step(5) { over(from) }
            step(5) { Input.holding = true }
            step(5) { Input.moveTo(canvasX(0.5f), canvasY(0.8f)) }
            if (shot != null) step(5) { screenshot("${shot}_free") }
            step(8) { over(to) }
            if (shot != null) step(5) { screenshot("${shot}_target") }
            step(8) { Input.holding = false }
        }
        step(20) { ClientHooks.openControllerScreen(tile) }
        step(20) {
            inFrame {
                blocks = List(4) { add(BlockNode(), 0.05f, 0.05f + it * 0.2f) }
                insert = add(InsertNode(), 0.65f, 0.05f)
                extract = add(ExtractNode(), 0.65f, 0.5f)
                screen!!.editor.pushUpdate()
            }
        }
        // a box around the four Block Links
        step(3) { Input.moveTo(canvasX(0.02f), canvasY(0.02f)) }
        step(3) { Input.holding = true }
        step(3) { Input.moveTo(canvasX(0.2f), canvasY(0.5f)) }
        step(3) { Input.moveTo(canvasX(0.5f), canvasY(0.98f)) }
        step(5) { Input.holding = false }
        step(3) { check(screen!!.editor.selectedNodes.toSet() == blocks.map { it.id }.toSet(), "a box selects the four Block Links (${screen!!.editor.selectedNodes.toList()})") }
        drag({ blockPin(2) }, "30_group_link", ::insertPin)
        step(10) {
            check(links() == 4 && insertPin().links.size == 4, "one drag links the whole selection (${links()} links)")
            check(insertPin().links.values.toSet().size == 4, "each node once")
            check(screen!!.editor.selectedNodes.size == 4, "the selection stays")
            screenshot("30_group_link_done")
        }
        drag({ blockPin(2) }, null, ::insertPin)
        step(5) {
            check(links() == 4, "the same drag again adds no second links (${links()})")
            Input.key(GLFW.GLFW_KEY_ESCAPE)
        }
        step(10) { if (screen == null) ClientHooks.openControllerScreen(tile) else inFrame { ImGui.closeCurrentPopup() } }
        step(5) {
            // the dragged node has its link, the others lack theirs
            inFrame {
                val keep = blockPin(0).links.keys
                tile.graph.links.keys.toList().filter { it !in keep }.forEach(tile.graph::unlink)
                screen!!.editor.pushUpdate()
            }
        }
        step(3) { Input.moveTo(canvasX(0.02f), canvasY(0.02f)) }
        step(3) { Input.holding = true }
        step(3) { Input.moveTo(canvasX(0.2f), canvasY(0.5f)) }
        step(3) { Input.moveTo(canvasX(0.5f), canvasY(0.98f)) }
        step(5) { Input.holding = false }
        drag({ blockPin(0) }, null, ::insertPin)
        step(5) { check(links() == 4, "a drag from a linked node links the others (${links()})") }
        step(5) { inFrame { screen!!.editor.undo() } }
        step(5) { check(links() == 1, "one undo takes the whole group back (${links()})") }
        step(5) { inFrame { screen!!.editor.redo() } }
        step(5) { check(links() == 4, "redo brings it again (${links()})") }
        // after the undo nothing is selected: a single node is linked as ever
        step(5) { links = links() }
        drag({ blockPin(3) }, null) { tile.graph.nodes.filterIsInstance<ExtractNode>().first().InputBlock }
        step(10) { check(links() == links + 1, "without a selection only the dragged node is linked (${links()})") }
        // the server has the same graph
        step(10) {
            onServer { level -> (level.getBlockEntity(controllerPos) as ControllerBlockEntity).graph.links.size }
                .thenAccept { check(it == links + 1, "the server has the links ($it)") }
        }
        step(5) { screen?.onClose() }
    }

    private const val GADGETS = "com.direwolf20.buildinggadgets2"

    /**
     * The real thing: a Cut-Paste Gadget in the hand with a whole controller in it, drawn by the gadget itself. It keeps
     * the states as they were, so the top, which has no block entity, is in the preview too (Copy-Paste resets them).
     */
    private fun previewInGadget() {
        if (!net.neoforged.fml.ModList.get().isLoaded("buildinggadgets2")) return step(0) { log("Building Gadgets 2 is not installed, its preview is not checked") }
        fun cache(name: String) = Class.forName("$GADGETS.client.renderer.VBORenderer").getDeclaredField(name).also { it.isAccessible = true }.get(null) as Map<*, *>
        val cut = controllerPos.north(5)
        step(10) { onServer { level -> level.setBlockAndUpdate(cut, ModBlocks.CONTROLLER.get().defaultBlockState()) } }
        step(20) {
            onServer { level ->
                val player = level.players().first()
                val stack = net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("buildinggadgets2:gadget_cut_paste")))
                // the gadget cuts with what the player holds
                player.inventory.setItem(player.inventory.selected, stack)
                val nbt = Class.forName("$GADGETS.util.GadgetNBT")
                fun set(name: String, value: Any) = nbt.methods.first { it.name == name }.invoke(null, stack, value)
                fun mode(name: String) = set("setMode", Class.forName("$GADGETS.util.modes.$name").getConstructor().newInstance())
                mode("Cut")
                set("setCopyStartPos", cut)
                set("setCopyEndPos", cut.above())
                stack.item.javaClass.methods.first { it.name == "cutAndStore" }.invoke(stack.item, player, stack)
                mode("Paste")
                set("setAnchorPos", controllerPos.south(2).below())
            }.exceptionally { fail("the gadget did not cut: ${it.cause ?: it}") }
        }
        // a crash of the preview ends the game here, without a report
        awaitUntil("the gadget draws the controller it cut", 200) { cache("blockEntityCache").values.any { it is ControllerBlockEntity } }
        step(20) {
            check(cache("blockEntityNullCache").isNotEmpty(), "the top of the controller is in the preview")
            screenshot("00d_gadget_preview")
        }
        step(5) { onServer { level -> level.players().first().let { it.inventory.setItem(it.inventory.selected, net.minecraft.world.item.ItemStack.EMPTY) } } }
        step(5) { log("the preview of Building Gadgets 2 did not crash the game") }
    }

    private fun script() {
        log("== Wireless Logistics client autotest ==")
        // no sound while the tests run
        mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0)
        // A fixed window size keeps node positions and screenshots comparable between runs
        GLFW.glfwRestoreWindow(mc.window.window)
        GLFW.glfwSetWindowSize(mc.window.window, 1600, 900)
        step(60) { log("joined world, player at ${mc.player!!.blockPosition()}") }
        step(20) {
            onServer { level ->
                level.setBlockAndUpdate(controllerPos, ModBlocks.CONTROLLER.get().defaultBlockState()
                    .setValue(org.cloudea.wirelesslogistics.block.FACING, net.minecraft.core.Direction.WEST))
                level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState())
            }
            mc.player!!.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(controllerPos))
        }
        awaitUntil("controller block entity on the client") { mc.level?.getBlockEntity(controllerPos) is ControllerBlockEntity }
        step(10) { screenshot("00_world") }
        if (mode != "layout" && mode != "grouplinks") {
            step(5) { checkPreviewOfOtherMods() }
            previewInGadget()
        }
        if (mode == "preview") return step(0) { finish() }
        if (mode == "layout") {
            nodeWithoutPosition()
            return step(0) { finish() }
        }
        if (mode == "grouplinks") {
            groupLinks()
            return step(0) { finish() }
        }
        // the mod's icon (mod list, CurseForge, Modrinth): the controller as an item, large and transparent
        step(5) { renderIcon() }
        // the model from the other sides: ports and antenna
        for ((name, facing) in listOf("00b_back" to net.minecraft.core.Direction.EAST, "00c_side" to net.minecraft.core.Direction.SOUTH)) {
            step(5) {
                onServer { level ->
                    level.setBlockAndUpdate(controllerPos, level.getBlockState(controllerPos).setValue(org.cloudea.wirelesslogistics.block.FACING, facing))
                }
            }
            step(10) { screenshot(name) }
        }
        step(5) {
            onServer { level ->
                level.setBlockAndUpdate(controllerPos, level.getBlockState(controllerPos).setValue(org.cloudea.wirelesslogistics.block.FACING, net.minecraft.core.Direction.WEST))
            }
        }

        // client integrations: JEI hands over its recipe screens, GuideME knows the guide and finds its pages
        step(5) {
            if (org.cloudea.wirelesslogistics.integration.jei.JeiCompat.isLoaded)
                check(org.cloudea.wirelesslogistics.integration.jei.JeiCompat.isAvailable, "JEI runtime is connected (R / U in the editor)")
            if (org.cloudea.wirelesslogistics.integration.guideme.GuideCompat.isLoaded) {
                val guide = guideme.Guides.getById(org.cloudea.wirelesslogistics.integration.guideme.GuideCompat.GUIDE_ID)
                check(guide != null, "GuideME has the guide")
                val pages = guide?.pages?.size ?: 0
                check(pages >= 8, "the guide has its pages ($pages)")
                check(guide?.pageExists(guide.startPage) == true, "the start page of the guide exists")
            }
        }

        // 1. Right click on the block opens the editor
        step(40) {
            check(mc.level!!.getBlockEntity(controllerPos) is ControllerBlockEntity, "client has the controller block entity")
            ClientHooks.openControllerScreen(tile)
        }
        step(5) {
            check(screen != null, "controller screen is open")
            check(Gui.isInitialized, "imgui is initialized")
            screenshot("01_editor_empty")
        }

        // 2. Right click on the empty canvas opens the "create node" menu
        step(10) { Input.click(GLFW.GLFW_MOUSE_BUTTON_RIGHT, canvasX(0.5f), canvasY(0.5f)) }
        step(5) {
            inFrame { log("context menu open: ${ImGui.isPopupOpen("node_editor_context")}") }
            screenshot("02_context_menu")
        }
        step(5) {
            inFrame { check(ImGui.isPopupOpen("node_editor_context"), "right click opens the node menu") }
            // an empty spot of the canvas, so no tooltip stays open in the screenshots
            Input.click(GLFW.GLFW_MOUSE_BUTTON_LEFT, canvasX(0.45f), canvasY(0.95f))
        }

        // 3. Build the classic chest -> chest graph
        lateinit var blockNode: BlockNode
        lateinit var variable: VarNode
        step(10) {
            inFrame {
                val graph = tile.graph
                // two rows, left to right like the items flow, with room between the nodes
                val tick = add(TickNode(), 0.01f, 0.05f)
                val extract = add(ExtractNode(), 0.36f, 0.05f)
                val insert = add(InsertNode(), 0.66f, 0.05f)
                val source = add(BlockNode(), 0.02f, 0.45f)
                variable = add(VarNode(Type.INT, 4), 0.36f, 0.45f)
                blockNode = add(BlockNode(), 0.62f, 0.45f)
                graph.link(extract.DoAction, tick.OnTick)
                graph.link(extract.InputBlock, source.Link)
                graph.link(insert.Inventory, extract.Inventory)
                graph.link(insert.DoAction, extract.PassEvent)
                graph.link(insert.OutputBlock, blockNode.Link)
                graph.link(extract.ItemsPerTick, variable.output)
                screen!!.editor.pushUpdate()
            }
        }
        step(40) {
            check(tile.graph.nodes.size == 6, "6 nodes were created (${tile.graph.nodes.size})")
            check(tile.graph.links.size == 6, "6 links were created (${tile.graph.links.size})")
            inFrame {
                // the server must not echo our own update back and reset the layout
                val x = ImNodes.getNodeScreenSpacePosX(variable.id)
                val y = ImNodes.getNodeScreenSpacePosY(variable.id)
                check(
                    kotlin.math.abs(x - canvasX(0.36f)) < 2f && kotlin.math.abs(y - canvasY(0.45f)) < 2f,
                    "nodes keep their position after syncing (variable at $x,$y)"
                )
            }
            inFrame {
                // the layout of the test graph itself: no node on top of another
                val boxes = tile.graph.nodes.map { node ->
                    val x = ImNodes.getNodeScreenSpacePosX(node.id)
                    val y = ImNodes.getNodeScreenSpacePosY(node.id)
                    floatArrayOf(x, y, x + ImNodes.getNodeDimensionsX(node.id), y + ImNodes.getNodeDimensionsY(node.id))
                }
                val overlaps = boxes.indices.sumOf { i ->
                    (i + 1 until boxes.size).count { j ->
                        val a = boxes[i]
                        val b = boxes[j]
                        a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]
                    }
                }
                check(overlaps == 0, "nodes of the test graph do not overlap ($overlaps overlapping pairs)")
            }
            screenshot("03_graph")
        }

        // 3b. The server reports what keeps nodes from working: the block links point nowhere yet
        step(30) {
            val problems = screen!!.editor.status.problems
            log("problems: $problems")
            check(problems[blockNode.id] != null, "the block link without a block has a problem (${problems[blockNode.id]})")
            check(problems.keys.none { tile.graph.findByNodeId(it) is TickNode }, "the tick node has no problem")
            screenshot("03b_problems")
        }

        // 4. Clicking a node selects it, the side panel shows it, Delete removes it
        step(5) {
            inFrame {
                Input.click(
                    GLFW.GLFW_MOUSE_BUTTON_LEFT,
                    ImNodes.getNodeScreenSpacePosX(variable.id) + 10f,
                    ImNodes.getNodeScreenSpacePosY(variable.id) + 8f
                )
            }
        }
        step(10) {
            inFrame {
                check(ImNodes.numSelectedNodes() == 1, "clicking a node title selects it")
            }
            screenshot("04_node_selected")
        }
        step(10) { Input.key(GLFW.GLFW_KEY_DELETE) }
        step(10) {
            check(tile.graph.findByNodeId(variable.id) == null, "Delete removes the selected node")
            check(tile.graph.nodes.size == 5, "5 nodes left (${tile.graph.nodes.size})")
            screenshot("05_node_deleted")
        }

        // 4b. Ctrl+Z brings the deleted node back, Ctrl+Y deletes it again
        step(5) {
            Input.ctrl = true
            Input.key(GLFW.GLFW_KEY_Z)
        }
        step(10) {
            check(tile.graph.findByNodeId(variable.id) != null, "Ctrl+Z brings the deleted node back")
            check(tile.graph.nodes.size == 6, "6 nodes after the undo (${tile.graph.nodes.size})")
            check(screen?.editor?.canRedo == true, "the undone change can be redone")
            Input.key(GLFW.GLFW_KEY_Y)
        }
        step(10) {
            Input.ctrl = false
            check(tile.graph.findByNodeId(variable.id) == null, "Ctrl+Y deletes the node again")
            check(tile.graph.nodes.size == 5, "5 nodes after the redo (${tile.graph.nodes.size})")
        }

        // 5. Selecting a block in the world for a Block Link node
        step(10) { inFrame { BlockSelection.start(blockNode) } }
        step(10) {
            check(mc.screen == null, "starting a selection closes the editor")
            mc.player!!.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(chestPos))
        }
        // look again right before: a real mouse over the game window may have turned the player meanwhile
        step(10) {
            mc.player!!.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(chestPos))
            screenshot("06_selecting_block")
        }
        step(20) {
            mc.player!!.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(chestPos))
            // a real left click in creative mode: it picks the block, and must not break it
            check(mc.player!!.isCreative, "the autotest plays in creative mode")
            mc.gameMode!!.startDestroyBlock(chestPos, net.minecraft.core.Direction.UP)
        }
        step(5) {
            val chest = onServer { level -> level.getBlockState(chestPos).block.descriptionId }.get()
            check(chest == "block.minecraft.chest", "a left click in creative picks the block without breaking it ($chest)")
            check(screen != null, "finishing the selection reopens the editor")
            val selected = tile.graph.findByNodeId(blockNode.id) as? BlockNode
            check(selected?.Position?.value == chestPos, "block link points at the chest (${selected?.Position?.value} vs $chestPos)")
            screenshot("07_after_selection")
        }

        // 6. Closing pushes the graph to the server, reopening loads it back
        step(20) { screen!!.onClose() }
        step(10) {
            check(mc.screen == null, "escape closes the editor")
            val serverNodes = onServer { level -> (level.getBlockEntity(controllerPos) as ControllerBlockEntity).graph.nodes.size }.get()
            check(serverNodes == 5, "server has the 5 nodes ($serverNodes)")
            ClientHooks.openControllerScreen(tile)
        }
        step(20) {
            check(tile.graph.nodes.size == 5, "reopened editor shows 5 nodes (${tile.graph.nodes.size})")
            val reopened = tile.graph.findByNodeId(blockNode.id) as? BlockNode
            check(reopened?.Position?.value == chestPos, "selected block survives closing and reopening (${reopened?.Position?.value})")
            screenshot("08_reopened")
        }

        // the properties of a Block Link: position and face stay inside the panel
        step(5) {
            inFrame {
                Input.click(
                    GLFW.GLFW_MOUSE_BUTTON_LEFT,
                    ImNodes.getNodeScreenSpacePosX(blockNode.id) + 10f,
                    ImNodes.getNodeScreenSpacePosY(blockNode.id) + 8f
                )
            }
        }
        step(10) {
            check(screen!!.editor.selectedNodes.contains(blockNode.id), "the block link is selected")
            screenshot("08b_block_properties")
        }

        // "show in world": the editor closes, the linked blocks and the range light up.
        // The source block of the graph gets a chest of its own first, so both links point at something.
        val sourceChest = { chestPos.east(3) }
        step(5) {
            onServer { level -> level.setBlockAndUpdate(sourceChest(), Blocks.CHEST.defaultBlockState()) }
            inFrame {
                val source = tile.graph.nodes.filterIsInstance<BlockNode>().first { it.id != blockNode.id }
                source.Position.value = sourceChest()
                screen!!.editor.pushUpdate()
            }
        }
        step(5) { screen!!.window.showInWorld() }
        step(10) {
            check(mc.screen == null, "show in world closes the editor")
            mc.player!!.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(chestPos))
        }
        step(10) { screenshot("08c_show_in_world") }

        // pictures for the README: the highlight from above, and the controller up close, without tutorial toasts
        lateinit var home: Vec3
        step(5) {
            home = mc.player!!.position()
            mc.tutorial.setStep(net.minecraft.client.tutorial.TutorialSteps.NONE)
            mc.toasts.clear()
            val middle = Vec3.atCenterOf(controllerPos).add(Vec3.atCenterOf(chestPos)).scale(0.5)
            teleport(middle.add(-3.7, 2.4, -3.3))
        }
        step(10) {
            mc.player!!.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(controllerPos).add(Vec3.atCenterOf(chestPos)).scale(0.5).add(0.0, 1.0, 0.0))
            screen?.let { mc.setScreen(null) }
        }
        step(10) {
            mc.options.hideGui = true
            LinkHighlight.show(tile)
        }
        step(10) { screenshot("readme_world") }
        step(5) {
            // in front of the screen (the controller looks west), a little to the side (the chests behind the camera)
            teleport(Vec3.atCenterOf(controllerPos).add(-2.1, 0.5, 1.5))
        }
        step(10) {
            LinkHighlight.hide()
            // the middle of the rack, two blocks tall
            mc.player!!.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(controllerPos).add(0.0, 0.55, 0.0))
        }
        step(10) { screenshot("readme_controller") }
        // the model: it unfolds when placed (as if the player had just placed it), then works; at night it glows
        step(5) { teleport(Vec3.atCenterOf(controllerPos).add(-3.4, 0.9, -2.2)) }
        step(10) {
            mc.player!!.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(controllerPos).add(0.0, 0.5, 0.0))
            val above = mc.level!!.getBlockState(controllerPos.above())
            check(above.`is`(org.cloudea.wirelesslogistics.registry.ModBlocks.CONTROLLER.get()), "the controller stands with its top, above is $above")
            (mc.level!!.getBlockEntity(controllerPos) as org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity).placedAt = mc.level!!.gameTime
        }
        step(10) { screenshot("30_deploy_a") }
        step(6) { screenshot("30_deploy_b") }
        step(6) { screenshot("30_deploy_c") }
        step(30) { screenshot("30_deploy_d") }
        step(5) { screenshot("31_deployed") }
        step(20) { onServer { level -> level.setDayTime(18000) } }
        step(5) { screenshot("32_glow") }
        step(5) {
            onServer { level -> level.setDayTime(6000) }
            mc.options.hideGui = false
            mc.player!!.inventory.selected = 0
            mc.player!!.inventory.setItem(0, net.minecraft.world.item.ItemStack(org.cloudea.wirelesslogistics.registry.ModItems.CONTROLLER.get()))
        }
        step(20) { screenshot("33_item") }
        step(5) { mc.player!!.inventory.setItem(0, net.minecraft.world.item.ItemStack.EMPTY) }
        step(5) {
            mc.options.hideGui = false
            teleport(home)
        }
        step(10) { mc.player!!.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(chestPos)) }
        step(5) { ClientHooks.openControllerScreen(tile) }
        step(20) { check(screen != null, "the editor opens again") }

        // 8z. Live activity: items in the source chest flow, the extract node shows what it moved, links glow
        lateinit var extractNode: ExtractNode
        step(5) {
            extractNode = tile.graph.nodes.filterIsInstance<ExtractNode>().first()
            onServer { level ->
                val chest = level.getBlockEntity(sourceChest()) as net.minecraft.world.level.block.entity.ChestBlockEntity
                chest.setItem(0, net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64))
            }
        }
        // the status comes once a second and the first one after opening is empty
        awaitUntil("the status shows activity", 300) {
            val insertNode = tile.graph.nodes.filterIsInstance<InsertNode>().first()
            screen!!.editor.status.moved(insertNode.id) > 0
        }
        step(0) {
            val status = screen!!.editor.status
            // the extract node fills the buffer only when it is empty, the insert node empties it one item a second
            val insertNode = tile.graph.nodes.filterIsInstance<InsertNode>().first()
            check(status.moved(insertNode.id) > 0, "the insert node shows what it moved (${status.moved(insertNode.id)})")
            check(tile.graph.links.keys.any { status.glow(it) > 0f }, "links that carried events glow")
            check(status.errors == 0, "a working graph has no errors (${status.problems})")
            screenshot("09_activity")
        }

        // The picture of the editor for the README: the whole working graph, centred in the canvas. The view is put
        // back exactly as it was afterwards: the panning first, then the zoom
        var panFromX = 0f
        var panFromY = 0f
        fun panX(id: Int) = ImNodes.getNodeEditorSpacePosX(id) - ImNodes.getNodeGridSpacePosX(id)
        fun panY(id: Int) = ImNodes.getNodeEditorSpacePosY(id) - ImNodes.getNodeGridSpacePosY(id)
        step(2) { inFrame {
            val id = tile.graph.nodes.first().id
            panFromX = panX(id)
            panFromY = panY(id)
            screen!!.editor.setZoom(0.85f)
        } }
        step(3) { inFrame {
            val editor = screen!!.editor
            val ids = tile.graph.nodes.map { it.id }
            val left = ids.minOf { ImNodes.getNodeScreenSpacePosX(it) }
            val top = ids.minOf { ImNodes.getNodeScreenSpacePosY(it) }
            val right = ids.maxOf { ImNodes.getNodeScreenSpacePosX(it) + ImNodes.getNodeDimensionsX(it) }
            val bottom = ids.maxOf { ImNodes.getNodeScreenSpacePosY(it) + ImNodes.getNodeDimensionsY(it) }
            val dx = editor.canvasX + editor.canvasWidth / 2f - (left + right) / 2f
            val dy = editor.canvasY + editor.canvasHeight / 2f - (top + bottom) / 2f
            val id = ids.first()
            ImNodes.editorResetPanning(panX(id) + dx, panY(id) + dy)
        } }
        step(5) { inFrame {
            val editor = screen!!.editor
            val fits = tile.graph.nodes.all {
                ImNodes.getNodeScreenSpacePosX(it.id) >= editor.canvasX &&
                    ImNodes.getNodeScreenSpacePosX(it.id) + ImNodes.getNodeDimensionsX(it.id) <= editor.canvasX + editor.canvasWidth
            }
            check(fits, "the README picture shows the whole graph")
        } }
        // a screenshot taken in a frame task comes before the editor is drawn
        step(2) { screenshot("readme_editor") }
        step(2) { inFrame {
            ImNodes.editorResetPanning(panFromX, panFromY)
            screen!!.editor.setZoom(1f)
        } }

        // 8x. Going to a node puts it in the middle of the canvas
        step(5) { inFrame { screen!!.editor.centerOn(extractNode.id) } }
        step(5) { inFrame {
            val editor = screen!!.editor
            val cx = ImNodes.getNodeScreenSpacePosX(extractNode.id) + ImNodes.getNodeDimensionsX(extractNode.id) / 2f
            val cy = ImNodes.getNodeScreenSpacePosY(extractNode.id) + ImNodes.getNodeDimensionsY(extractNode.id) / 2f
            val dx = cx - (editor.canvasX + editor.canvasWidth / 2f)
            val dy = cy - (editor.canvasY + editor.canvasHeight / 2f)
            check(kotlin.math.abs(dx) < 2f && kotlin.math.abs(dy) < 2f, "going to a node centres it ($dx, $dy)")
            screenshot("08e_centered")
            screen!!.editor.resetView()
        } }

        // 8y. A comment frame around the graph: drawn behind the nodes, its title moves it with the nodes inside
        lateinit var frame: org.cloudea.wirelesslogistics.graph.GraphFrame
        var frameX = 0f
        var nodeX = 0f
        var frameFromX = 0f
        var frameFromY = 0f
        // room above the nodes for the title of the frame
        step(5) { inFrame {
            for (node in tile.graph.nodes) ImNodes.setNodeScreenSpacePos(node.id, ImNodes.getNodeScreenSpacePosX(node.id), ImNodes.getNodeScreenSpacePosY(node.id) + 80f)
        } }
        step(5) { inFrame {
            frame = screen!!.editor.frames.create(tile.graph.nodes.map { it.id }, "Autotest frame")!!
            screen!!.editor.pushUpdate()
        } }
        step(20) {
            val onServer = onServer { level -> (level.getBlockEntity(controllerPos) as ControllerBlockEntity).graph.frames.map { it.title } }.get()
            check(onServer == listOf("Autotest frame"), "the server keeps the frame ($onServer)")
            screenshot("18_frame")
            inFrame {
                frameX = frame.x
                nodeX = ImNodes.getNodeScreenSpacePosX(extractNode.id)
                val (x, y) = screen!!.editor.frames.titlePoint(frame)
                frameFromX = x
                frameFromY = y
                Input.moveTo(x, y)
            }
        }
        step(3) { Input.holding = true }
        for (i in 1..10) step(1) { Input.moveTo(frameFromX + i * 6f, frameFromY + i * 3f) }
        step(3) { Input.holding = false }
        step(10) {
            val current = tile.graph.frames.firstOrNull()
            check(current != null && current.x > frameX, "dragging the title moves the frame (${current?.x} from $frameX)")
            inFrame {
                val moved = ImNodes.getNodeScreenSpacePosX(extractNode.id) - nodeX
                check(kotlin.math.abs(moved - 60f) < 3f, "the nodes inside move with it ($moved px)")
            }
            screenshot("18b_frame_moved")
            Input.ctrl = true
            Input.key(GLFW.GLFW_KEY_Z)
        }
        step(10) {
            Input.ctrl = false
            val current = tile.graph.frames.firstOrNull()
            check(current != null && kotlin.math.abs(current.x - frameX) < 0.5f, "Ctrl+Z puts the frame back (${current?.x} vs $frameX)")
            inFrame {
                check(kotlin.math.abs(ImNodes.getNodeScreenSpacePosX(extractNode.id) - nodeX) < 2f, "and the nodes")
                // the nodes spread out by arranging, the frame goes with them
                ImNodes.clearNodeSelection()
                screen!!.editor.arrangeAll()
            }
        }
        step(10) {
            inFrame {
                val frames = screen!!.editor.frames
                val inside = frames.nodesInside(tile.graph.frames.first()).size
                check(inside == tile.graph.nodes.size, "arranging keeps the nodes in their frame ($inside of ${tile.graph.nodes.size})")
            }
            screenshot("18c_frame_arranged")
            inFrame {
                tile.graph.frames.clear()
                screen!!.editor.pushUpdate()
            }
        }

        // 8w. The analysis: a messy copy of the graph is cleaned up in one change, Ctrl+Z brings the mess back
        var cleanNodes = 0
        step(5) { inFrame {
            cleanNodes = tile.graph.nodes.size
            val source = tile.graph.nodes.filterIsInstance<BlockNode>().first()
            add(TickNode(), 0.7f, 0.7f)
            add(org.cloudea.wirelesslogistics.graph.node.logic.CompareNode(), 0.8f, 0.7f)
            val twin = add(BlockNode(), 0.6f, 0.8f)
            twin.Position.value = source.Position.value
            twin.Face.value = source.Face.value
            tile.graph.link(tile.graph.nodes.filterIsInstance<ExtractNode>().first().InputBlock, twin.Link)
            screen!!.editor.pushUpdate()
            screen!!.window.openOptimizer()
        } }
        step(10) {
            val kinds = screen!!.editor.optimizer.found.map { it.kind }
            check(org.cloudea.wirelesslogistics.graph.optimize.GraphOptimizer.Kind.UNUSED in kinds &&
                org.cloudea.wirelesslogistics.graph.optimize.GraphOptimizer.Kind.DUPLICATE_BLOCKS in kinds, "the analysis finds the mess ($kinds)")
            screenshot("19_optimize")
            inFrame { screen!!.editor.optimizer.applyChecked() }
        }
        step(10) {
            check(tile.graph.nodes.size == cleanNodes, "applying it removes the extra nodes (${tile.graph.nodes.size} vs $cleanNodes)")
            Input.key(GLFW.GLFW_KEY_ESCAPE)
        }
        step(5) {
            Input.ctrl = true
            Input.key(GLFW.GLFW_KEY_Z)
        }
        step(10) {
            Input.ctrl = false
            check(tile.graph.nodes.size == cleanNodes + 3, "Ctrl+Z brings it back in one step (${tile.graph.nodes.size})")
            Input.ctrl = true
            Input.key(GLFW.GLFW_KEY_Y)
        }
        step(10) {
            Input.ctrl = false
            check(tile.graph.nodes.size == cleanNodes, "Ctrl+Y cleans it up again (${tile.graph.nodes.size})")
        }

        // 8v. Live values and the last minute, pause and step, a switched off node with a note, search, align, templates
        lateinit var compare: org.cloudea.wirelesslogistics.graph.node.logic.CompareNode
        val insertOf = { tile.graph.nodes.filterIsInstance<InsertNode>().first() }
        step(5) { inFrame {
            compare = add(org.cloudea.wirelesslogistics.graph.node.logic.CompareNode(), 0.72f, 0.1f)
            tile.graph.link(compare.DoAction, tile.graph.nodes.filterIsInstance<TickNode>().first().OnTick)
            screen!!.editor.pushUpdate()
        } }
        awaitUntil("the server sends what the outputs hold", 300) { screen!!.editor.status.value(compare.Result.id) != null }
        step(0) {
            val status = screen!!.editor.status
            check(status.value(compare.Result.id) is Boolean, "the live value of the compare result (${status.value(compare.Result.id)})")
            check(status.history(insertOf().id).isNotEmpty(), "the last minute of the insert node is recorded")
            inFrame { screen!!.editor.togglePause() }
        }
        awaitUntil("the server pauses the graph", 100) {
            onServer { level -> (level.getBlockEntity(tile.blockPos) as ControllerBlockEntity).graph.paused }.get()
        }
        // a step waits after its action: two whole seconds of status without anything moving
        step(50) {}
        step(0) {
            check(screen!!.editor.status.moved(insertOf().id) == 0L, "paused, nothing moves (${screen!!.editor.status.moved(insertOf().id)})")
            screenshot("20_paused")
            inFrame { screen!!.editor.stepGraph() }
        }
        awaitUntil("a step moves one batch", 100) {
            val status = screen!!.editor.status
            status.moved(insertOf().id) > 0 || status.moved(tile.graph.nodes.filterIsInstance<ExtractNode>().first().id) > 0
        }
        step(5) {
            inFrame {
                screen!!.editor.togglePause()
                screen!!.editor.toggleDisabled(listOf(compare))
                compare.note = "Checks the chest every second"
                screen!!.editor.pushUpdate()
            }
        }
        step(10) {
            val onServer = onServer { level ->
                val node = (level.getBlockEntity(tile.blockPos) as ControllerBlockEntity).graph.findByNodeId(compare.id)
                Triple(node?.disabled, node?.note, (level.getBlockEntity(tile.blockPos) as ControllerBlockEntity).graph.paused)
            }.get()
            check(onServer.first == true && onServer.second == "Checks the chest every second", "switched off with a note on the server ($onServer)")
            check(onServer.third == false, "running again after the pause")
            screenshot("21_disabled_note")
            // search: by the block, by the note
            val search = org.cloudea.wirelesslogistics.client.editor.GraphSearch(screen!!.editor) { tile.graph }
            val chests = search.find("chest")
            // the Compare's note says "chest" too
            check(chests.count { it.node is BlockNode } >= 2 && chests.size == chests.count { it.node is BlockNode } + 1, "searching 'chest' finds the Block Links and the note (${chests.map { it.node.name }})")
            check(search.find("every second").map { it.node.id } == listOf(compare.id), "the note is found")
            val pos = sourceChest()
            check(search.find("${pos.x} ${pos.y} ${pos.z}").any { (it.node as? BlockNode)?.Position?.value == pos }, "coordinates are found")
            screen!!.window.search.type("chest")
            screen!!.editor.searchRequested = true
        }
        step(5) { Input.key(GLFW.GLFW_KEY_DOWN) }
        step(5) {
            check(screen!!.window.search.current == 1, "the down arrow moves the highlight (${screen!!.window.search.current})")
            screenshot("22_find")
            Input.key(GLFW.GLFW_KEY_ENTER)
        }
        step(5) {
            check(!ImGui.isPopupOpen("", imgui.flag.ImGuiPopupFlags.AnyPopupId), "Enter goes to the highlighted node and closes the list")
            screen!!.editor.searchRequested = true
        }
        step(5) { Input.key(GLFW.GLFW_KEY_ESCAPE) }
        step(0) { check(!ImGui.isPopupOpen("", imgui.flag.ImGuiPopupFlags.AnyPopupId), "Escape closes the search") }
        // align the Block Links on their left edges, then take it back
        step(5) { inFrame {
            screen!!.editor.align(org.cloudea.wirelesslogistics.client.editor.GraphEditor.Align.LEFT,
                tile.graph.nodes.filterIsInstance<BlockNode>().map { it.id })
        } }
        step(5) { inFrame {
            val xs = tile.graph.nodes.filterIsInstance<BlockNode>().map { ImNodes.getNodeGridSpacePosX(it.id) }
            check(xs.distinct().size == 1, "aligned on the left edge ($xs)")
            screen!!.editor.undo()
        } }
        // a template of the Compare node: in the palette, pasted with its note
        step(5) { inFrame {
            val text = screen!!.editor.encodeNodes(listOf(compare.id))
            check(text != null && org.cloudea.wirelesslogistics.client.editor.GraphTemplates.save("autotest", text), "the template is saved")
            org.cloudea.wirelesslogistics.client.editor.GraphTemplates.changed()
        } }
        step(5) {
            check("autotest" in org.cloudea.wirelesslogistics.client.editor.GraphTemplates.listCached(), "the template is listed")
            screenshot("23_templates")
            inFrame { screen!!.editor.paste(org.cloudea.wirelesslogistics.client.editor.GraphTemplates.read("autotest")) }
        }
        step(5) {
            val compares = tile.graph.nodes.filterIsInstance<org.cloudea.wirelesslogistics.graph.node.logic.CompareNode>()
            check(compares.size == 2 && compares.all { it.note == "Checks the chest every second" }, "the template pastes the node with its note (${compares.size})")
            org.cloudea.wirelesslogistics.client.editor.GraphTemplates.delete("autotest")
            org.cloudea.wirelesslogistics.client.editor.GraphTemplates.changed()
            inFrame {
                compares.forEach { tile.graph.removeNode(it.id) }
                screen!!.editor.pushUpdate()
            }
        }

        // 8u. Picking blocks in the world: two new chests, picked one after the other, become two Block Links
        val extraChests = listOf(chestPos.west(2), chestPos.west(3))
        var nodesBefore = 0
        step(5) {
            onServer { level -> extraChests.forEach { level.setBlockAndUpdate(it, Blocks.CHEST.defaultBlockState()) } }
            nodesBefore = tile.graph.nodes.size
            inFrame { screen!!.window.pickBlocks() }
        }
        step(10) {
            check(mc.screen == null, "picking blocks closes the editor")
            BlockSelection.testShift = false
            BlockSelection.testCtrl = false
            for (pos in extraChests) {
                mc.player!!.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(pos))
                mc.gameMode!!.startDestroyBlock(pos, net.minecraft.core.Direction.UP)
                mc.gameMode!!.stopDestroyBlock()
            }
        }
        step(10) {
            check(BlockSelection.picked == extraChests.toSet(), "both chests are picked (${BlockSelection.picked})")
            screenshot("24_pick_blocks")
            BlockSelection.finish(onBlock = false)
            BlockSelection.testShift = null
            BlockSelection.testCtrl = null
        }
        awaitUntil("the editor shows the new Block Links", 200) { screen != null && tile.graph.nodes.size == nodesBefore + 2 }
        step(10) {
            val chests = onServer { level -> extraChests.map { level.getBlockState(it).block.descriptionId } }.get()
            check(chests.all { it == "block.minecraft.chest" }, "picking does not break the blocks ($chests)")
            val links = tile.graph.nodes.filterIsInstance<BlockNode>().filter { it.Position.value in extraChests }
            check(links.size == 2, "a Block Link for each picked chest (${links.size})")
            inFrame {
                val others = tile.graph.nodes.filter { it !in links }
                val right = others.maxOf { ImNodes.getNodeScreenSpacePosX(it.id) }
                check(links.all { ImNodes.getNodeScreenSpacePosX(it.id) > right }, "the new nodes are put right of the others")
                val editor = screen!!.editor
                val visible = links.all { ImNodes.getNodeScreenSpacePosX(it.id) in editor.canvasX..editor.canvasX + editor.canvasWidth }
                check(visible, "the view goes to the new nodes (${links.map { ImNodes.getNodeScreenSpacePosX(it.id) to ImNodes.getNodeScreenSpacePosY(it.id) }}, canvas ${editor.canvasX}..${editor.canvasX + editor.canvasWidth})")
            }
        }
        step(5) { screenshot("25_picked_links") }
        step(5) {
            val links = tile.graph.nodes.filterIsInstance<BlockNode>().filter { it.Position.value in extraChests }
            inFrame {
                // the view went to the new nodes, the tests below expect the start view
                screen!!.editor.resetView()
                links.forEach { tile.graph.removeNode(it.id) }
                screen!!.editor.pushUpdate()
            }
            onServer { level -> extraChests.forEach { level.removeBlock(it, false) } }
        }

        // the guide button of the toolbar: the editor gives way to GuideME's screen, and comes back afterwards
        if (org.cloudea.wirelesslogistics.integration.guideme.GuideCompat.isLoaded) {
            step(5) { inFrame { org.cloudea.wirelesslogistics.integration.guideme.GuideCompat.open() } }
            step(20) {
                val opened = mc.screen?.javaClass?.name ?: "none"
                check(opened.startsWith("guideme."), "the guide button opens the guide ($opened)")
                screenshot("08d_guide")
            }
            step(5) { mc.setScreen(null) }
            step(5) { ClientHooks.openControllerScreen(tile) }
            step(20) { check(screen != null, "the editor opens after the guide") }
        }

        // 7. Zoom: the nodes move apart around the center, the view resets with the toolbar
        var distance = 0f
        val nodes = { tile.graph.nodes.take(2).map { it.id } }
        step(5) {
            inFrame {
                val (a, b) = nodes()
                distance = ImNodes.getNodeScreenSpacePosX(b) - ImNodes.getNodeScreenSpacePosX(a)
                screen!!.editor.setZoom(1.5f)
            }
        }
        step(10) {
            inFrame {
                val (a, b) = nodes()
                val zoomed = ImNodes.getNodeScreenSpacePosX(b) - ImNodes.getNodeScreenSpacePosX(a)
                check(screen!!.editor.zoom == 1.5f, "zoom is 150% (${screen!!.editor.zoom})")
                check(kotlin.math.abs(zoomed - distance * 1.5f) < 2f, "zooming scales the distance between nodes ($distance -> $zoomed)")
            }
            screenshot("09_zoomed_in")
        }
        step(5) { inFrame { screen!!.editor.setZoom(0.6f) } }
        step(10) { screenshot("10_zoomed_out") }
        step(5) { inFrame { screen!!.editor.setZoom(1f) } }

        // 8. A small window: the side panels float over the canvas and open on demand
        step(5) { GLFW.glfwSetWindowSize(mc.window.window, 960, 600) }
        step(20) {
            check(screen!!.window.compact, "a 960 px window switches to the compact layout")
            check(screen!!.editor.canvasWidth > width * 0.9f, "the canvas takes the whole width (${screen!!.editor.canvasWidth} of $width)")
            screenshot("11_compact")
            inFrame { screen!!.window.togglePalette() }
        }
        step(10) {
            check(screen!!.window.floatingPalette, "the palette floats over the canvas")
            screenshot("12_compact_palette")
            GLFW.glfwSetWindowSize(mc.window.window, 1600, 900)
        }
        step(20) { check(!screen!!.window.compact, "a big window docks the panels again") }
        // 8t. Ctrl + click adds a node to the selection and takes it out again, a plain click starts anew.
        // The mouse goes over the node a few frames before the click, as a real one does.
        val tickOf = { tile.graph.nodes.filterIsInstance<TickNode>().first() }
        val extractOf = { tile.graph.nodes.filterIsInstance<ExtractNode>().first() }
        var placesBefore = emptyList<Pair<Float, Float>>()
        fun clickTitle(node: () -> org.cloudea.wirelesslogistics.graph.node.Node, ctrl: Boolean) {
            var x = 0f
            var y = 0f
            step(3) { inFrame { val r = nodeRect(node().id); x = r[0] + 40f; y = r[1] + 8f; Input.moveTo(x, y) } }
            step(5) { Input.ctrl = ctrl; Input.click(GLFW.GLFW_MOUSE_BUTTON_LEFT, x, y) }
            step(0) { Input.ctrl = false }
        }
        step(5) { inFrame { ImNodes.clearNodeSelection(); screen!!.editor.clearPicked() } }
        step(5) { inFrame { placesBefore = tile.graph.nodes.map { ImNodes.getNodeGridSpacePosX(it.id) to ImNodes.getNodeGridSpacePosY(it.id) } } }
        clickTitle(tickOf, false)
        clickTitle(extractOf, true)
        clickTitle(insertOf, true)
        step(0) {
            val selected = screen!!.editor.selectedNodes.toSet()
            check(selected == setOf(tickOf().id, extractOf().id, insertOf().id), "Ctrl + click selects several nodes ($selected)")
            inFrame {
                val after = tile.graph.nodes.map { ImNodes.getNodeGridSpacePosX(it.id) to ImNodes.getNodeGridSpacePosY(it.id) }
                check(after == placesBefore, "clicks move nothing ($placesBefore -> $after)")
            }
            screenshot("26_ctrl_select")
        }
        clickTitle(extractOf, true)
        step(0) {
            val selected = screen!!.editor.selectedNodes.toSet()
            check(selected == setOf(tickOf().id, insertOf().id), "Ctrl + click again takes it out ($selected)")
        }
        clickTitle(extractOf, false)
        step(0) {
            val selected = screen!!.editor.selectedNodes.toSet()
            check(selected == setOf(extractOf().id), "a plain click selects only that node ($selected)")
        }
        step(5) { inFrame { screen!!.editor.clearPicked(); ImNodes.clearNodeSelection() } }

        // 8a. Shift + drag snaps a node to the grid
        var dragged = -1
        var fromX = 0f
        var fromY = 0f
        step(5) {
            val node = tile.graph.nodes.minBy { it.id }
            dragged = node.id
            inFrame {
                fromX = ImNodes.getNodeScreenSpacePosX(node.id) + 120f
                fromY = ImNodes.getNodeScreenSpacePosY(node.id) + 15f
                log("drag from grid ${ImNodes.getNodeGridSpacePosX(node.id)}, ${ImNodes.getNodeGridSpacePosY(node.id)} at screen $fromX, $fromY")
                Input.moveTo(fromX, fromY)
            }
        }
        step(3) { screenshot("08a_before_drag"); Input.holding = true; Input.shift = true }
        for (i in 1..10) step(1) { Input.moveTo(fromX + i * 3.7f, fromY + i * 2.3f) }
        step(5) {
            inFrame {
                val grid = ImNodes.getStyle().gridSpacing
                val x = ImNodes.getNodeGridSpacePosX(dragged)
                val y = ImNodes.getNodeGridSpacePosY(dragged)
                fun onGrid(v: Float) = kotlin.math.abs(v / grid - kotlin.math.round(v / grid)) < 0.01f
                screenshot("08a_after_drag")
                check(onGrid(x) && onGrid(y), "shift + drag puts the node on the grid ($x, $y, grid $grid)")
            }
            Input.holding = false
            Input.shift = false
        }
        step(5) { inFrame { screen!!.editor.pushUpdate() } }

        // 8b. Copy and paste: the whole graph doubles with its links, a forged clipboard changes nothing
        var before = 0
        var linksBefore = 0
        step(5) {
            before = tile.graph.nodes.size
            linksBefore = tile.graph.links.size
            inFrame {
                ImNodes.clearNodeSelection()
                screen!!.editor.copySelection()
            }
        }
        step(5) {
            check(mc.keyboardHandler.clipboard.startsWith("wirelesslogistics:graph:"), "the graph is on the clipboard")
            inFrame { screen!!.editor.paste() }
        }
        step(20) {
            check(tile.graph.nodes.size == before * 2, "paste adds a copy of every node (${tile.graph.nodes.size} of ${before * 2})")
            check(tile.graph.links.size == linksBefore * 2, "and of every link (${tile.graph.links.size} of ${linksBefore * 2})")
            check(tile.graph.nodes.map { it.id }.toSet().size == tile.graph.nodes.size, "pasted nodes get their own ids")
            screenshot("08e_pasted")
        }
        step(5) {
            val size = tile.graph.nodes.size
            val valid = mc.keyboardHandler.clipboard
            val forged = listOf(
                "hello",                                                       // not ours
                "wirelesslogistics:graph:1:" + "A".repeat(64),                 // broken data
                "wirelesslogistics:graph:1:" + java.util.Base64.getEncoder().encodeToString(
                    valid.substringAfter("wirelesslogistics:graph:1:").let { java.util.Base64.getDecoder().decode(it) }
                        .let { bytes -> forgeType(bytes) }),                    // a node type that does not exist
            )
            for (text in forged) {
                mc.keyboardHandler.clipboard = text
                inFrame { screen!!.editor.paste() }
                check(tile.graph.nodes.size == size, "a forged clipboard adds nothing (${text.take(30)}...)")
            }
            mc.keyboardHandler.clipboard = valid
        }
        step(5) {
            // back to the graph the next steps expect
            val extra = tile.graph.nodes.sortedBy { it.id }.drop(before).map { it.id }
            extra.forEach(tile.graph::removeNode)
            inFrame { screen!!.editor.pushUpdate() }
        }
        step(20) { check(tile.graph.nodes.size == before, "pasted nodes removed again") }

        // 8c. Saving the graph to a file and loading it back, a hand-edited file changes nothing
        val presets = org.cloudea.wirelesslogistics.client.editor.GraphPresets
        var savedNodes = 0
        var savedLinks = 0
        step(5) {
            savedNodes = tile.graph.nodes.size
            savedLinks = tile.graph.links.size
            inFrame { check(presets.save("autotest graph", screen!!.editor.encodeAll()!!), "the graph is saved to a file") }
        }
        step(5) {
            check("autotest graph" in presets.list(), "the saved graph is listed")
            check(presets.cleanName("../../evil") == "evil", "a file name cannot leave the graphs folder")
            inFrame { screen!!.editor.paste(presets.read("autotest graph"), replace = false) }
        }
        step(20) { check(tile.graph.nodes.size == savedNodes * 2, "Add puts the saved nodes next to the graph") }
        step(5) { inFrame { screen!!.editor.paste(presets.read("autotest graph"), replace = true) } }
        step(20) {
            check(tile.graph.nodes.size == savedNodes && tile.graph.links.size == savedLinks,
                "Replace loads exactly the saved graph (${tile.graph.nodes.size} nodes, ${tile.graph.links.size} links)")
            presets.save("forged", "wirelesslogistics:graph:1:" + java.util.Base64.getEncoder().encodeToString(
                forgeType(java.util.Base64.getDecoder().decode(presets.read("autotest graph")!!.substringAfter("wirelesslogistics:graph:1:")))))
            inFrame { screen!!.editor.paste(presets.read("forged"), replace = true) }
        }
        step(20) {
            check(tile.graph.nodes.size == savedNodes, "a forged file neither loads nor clears the graph")
            presets.delete("forged")
            presets.delete("autotest graph")
            check(presets.list().none { it == "forged" || it == "autotest graph" }, "saved graphs can be deleted")
        }

        // 8d. The example graphs of the load menu paste whole, with all their links
        val examples = org.cloudea.wirelesslogistics.client.editor.ExampleGraphs
        var kept: String? = null
        step(5) { inFrame { kept = screen!!.editor.encodeAll() } }
        for (example in examples.available) {
            step(5) { inFrame {
                val (text, columns) = examples.encodeWithColumns(tile, example, 1f)
                screen!!.editor.pasteExample(text, columns, replace = true)
            } }
            step(20) {
                val expected = org.cloudea.wirelesslogistics.client.editor.ExampleGraphs.Builder(org.cloudea.wirelesslogistics.graph.Graph(tile)).apply(example.build)
                check(tile.graph.nodes.size == expected.nodes.size && tile.graph.links.size == expected.graph.links.size,
                    "the example '${example.key}' loads (${tile.graph.nodes.size} of ${expected.nodes.size} nodes, " +
                        "${tile.graph.links.size} of ${expected.graph.links.size} links)")
            }
            step(5) { screenshot("15_example_${example.key}") }
            // scattered at random, the arrange button lays the example out again: no overlaps, links go right
            step(5) { inFrame {
                val random = java.util.Random(example.key.hashCode().toLong())
                val editor = screen!!.editor
                for (node in tile.graph.nodes) ImNodes.setNodeScreenSpacePos(
                    node.id,
                    editor.canvasX + random.nextFloat() * editor.canvasWidth * 0.8f,
                    editor.canvasY + random.nextFloat() * editor.canvasHeight * 0.8f
                )
            } }
            step(5) { screenshot("16_scattered_${example.key}") }
            step(5) { inFrame { screen!!.editor.arrangeAll() } }
            step(10) { inFrame {
                val rects = tile.graph.nodes.associate { node ->
                    val x = ImNodes.getNodeScreenSpacePosX(node.id)
                    val y = ImNodes.getNodeScreenSpacePosY(node.id)
                    node.id to floatArrayOf(x, y, x + ImNodes.getNodeDimensionsX(node.id), y + ImNodes.getNodeDimensionsY(node.id))
                }
                val overlaps = rects.entries.sumOf { (a, ra) ->
                    rects.entries.count { (b, rb) -> a < b && ra[0] < rb[2] && rb[0] < ra[2] && ra[1] < rb[3] && rb[1] < ra[3] }
                }
                check(overlaps == 0, "arranged '${example.key}': no nodes overlap ($overlaps)")
                val backwards = tile.graph.links.values.count { (input, output) ->
                    val to = tile.graph.findByInputId(input)!!.parent.id
                    val from = tile.graph.findByOutputId(output)!!.parent.id
                    rects.getValue(from)[0] >= rects.getValue(to)[0]
                }
                check(backwards == 0, "arranged '${example.key}': every link goes to the right ($backwards backwards)")
            } }
            step(5) { screenshot("17_arranged_${example.key}") }
        }
        step(5) { inFrame { screen!!.editor.paste(kept, replace = true) } }
        step(20) { check(tile.graph.nodes.size == savedNodes, "the graph is back after the examples") }

        // 8e. Item search: the picker of a Filter writes an id, an escaped name or a tag, depending on the match mode
        lateinit var filter: FilterNode
        fun pick(query: String, match: String, expect: (String) -> Boolean, picture: String? = null) {
            step(5) {
                inFrame {
                    filter.Match.value = FilterNode.MATCH_MODES.indexOf(match)
                    ItemPicker.popupRect = null
                    ItemPicker.openQuery = query
                    ItemPicker.openRequest = filter.NameRegex.id
                }
            }
            step(10) {
                check(ItemPicker.popupRect != null, "the item search opens for a Filter matching by $match")
                if (picture != null) guideImage(picture, nodeRect(filter.id), ItemPicker.popupRect)
            }
            step(5) { Input.key(GLFW.GLFW_KEY_ENTER) }
            step(10) {
                val value = filter.NameRegex.value as? String ?: ""
                check(expect(value), "searching '$query' by $match picks the right value ('$value')")
            }
        }
        step(5) {
            inFrame {
                tile.graph.nodes.map { it.id }.forEach(tile.graph::removeNode)
                filter = add(FilterNode(), 0.1f, 0.1f)
                screen!!.editor.setZoom(1f)
            }
        }
        pick("minecraft:iron_ingot", FilterNode.ID, { it == "minecraft:iron_ingot" }, "item_search")
        pick("minecraft:iron_ingot", FilterNode.NAME, {
            it == ItemPicker.escape(net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT).hoverName.string)
        })
        pick("minecraft:iron_ingot", FilterNode.ITEM, { it == "minecraft:iron_ingot" })
        pick("ingots/iron", FilterNode.TAG, { it.startsWith("#") && it.endsWith("ingots/iron") })
        // the best fit first: "coal" is the tag of coals, not of charcoal dust; the name of an item finds its tags
        pick("coal", FilterNode.TAG, { it == "#minecraft:coals" })
        step(1) {
            val byName = ItemPicker.search(ItemPicker.Kind.ITEM_TAG, "charcoal")
            check("#minecraft:coals" in byName, "an item's name finds the tags it is in (${byName.take(5)})")
        }
        // nothing found: Enter keeps the pattern as it was (the tag picked just before)
        pick("zzzz no such item", FilterNode.TAG, { it == "#minecraft:coals" })
        step(5) { Input.key(GLFW.GLFW_KEY_ESCAPE) }

        // what is at hand comes first: the player's inventory and the blocks linked to the filter
        step(5) {
            onServer { level ->
                val chest = level.getBlockEntity(sourceChest()) as net.minecraft.world.level.block.entity.ChestBlockEntity
                chest.setItem(5, net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.APPLE, 7))
                level.server.playerList.players.first().inventory.add(net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_CARROT, 3))
            }
            inFrame {
                val block = add(BlockNode(), 0.1f, 0.5f)
                block.Position.value = sourceChest()
                val extract = add(ExtractNode(), 0.3f, 0.5f)
                tile.graph.link(extract.InputBlock, block.Link)
                tile.graph.link(filter.FilterIn, extract.Filter)
                screen!!.editor.pushUpdate()
                filter.Match.value = FilterNode.MATCH_MODES.indexOf(FilterNode.ID)
            }
        }
        step(10) { inFrame { ItemPicker.openQuery = ""; ItemPicker.openRequest = filter.NameRegex.id } }
        step(30) {
            val answer = ItemPicker.blocksAnswer(filter.id)
            check(answer?.entries?.any { it.stack.item == net.minecraft.world.item.Items.APPLE && it.count == 7 } == true,
                "the server says what the linked chest holds (${answer?.entries?.map { "${it.stack.item} x${it.count}" }})")
            val first = ItemPicker.search(ItemPicker.Kind.ITEM_ID, "", filter.id).take(40)
            check("minecraft:apple" in first && "minecraft:golden_carrot" in first, "items at hand come first (${first.take(8)})")
            check(ItemPicker.search(ItemPicker.Kind.ITEM_ID, "apple", filter.id).first() == "minecraft:apple", "and win a search")
            val tagged = ItemPicker.search(ItemPicker.Kind.ITEM_ID, "#minecraft:coals", filter.id)
            check(tagged.toSet() == setOf("minecraft:coal", "minecraft:charcoal"), "#tag finds the items of a tag ($tagged)")
            val byMod = ItemPicker.search(ItemPicker.Kind.ITEM_ID, "@minecraft carrot", filter.id)
            check(byMod.isNotEmpty() && byMod.all { it.startsWith("minecraft:") }, "@mod keeps the items of a mod (${byMod.take(5)})")
            val tags = ItemPicker.search(ItemPicker.Kind.ITEM_TAG, "", filter.id).take(30)
            screenshot("item_search_near")
            log("tags at hand: ${tags.take(10)}")
            // a Filter of an Extract Fluid node offers fluids, of an Extract Chemical node chemicals
            val fluids = org.cloudea.wirelesslogistics.graph.node.fluids.ExtractFluidNode()
            tile.graph.addNode(fluids)
            val fluidFilter = FilterNode()
            tile.graph.addNode(fluidFilter)
            tile.graph.link(fluidFilter.FilterIn, fluids.Filter)
            check(ItemPicker.kindOf(fluidFilter.NameRegex) == ItemPicker.Kind.FLUID_NAME, "the filter of a fluid node names fluids (${ItemPicker.kindOf(fluidFilter.NameRegex)})")
            check(ItemPicker.search(ItemPicker.Kind.FLUID_ID, "water").firstOrNull() == "minecraft:water", "the fluid search finds water")
            val palette = org.cloudea.wirelesslogistics.client.editor.NodePalette.byCategory
            check(palette["fluids"]?.any { it.name == "Filter" } == true, "the palette shows the Filter among the fluid nodes")
            check("#minecraft:lava" in ItemPicker.search(ItemPicker.Kind.FLUID_TAG, "lava"), "and fluid tags")
            val chemicals = ItemPicker.search(ItemPicker.Kind.CHEMICAL_ID, "hydrogen")
            check(!net.neoforged.fml.ModList.get().isLoaded("mekanism") || "mekanism:hydrogen" in chemicals, "the chemical search finds hydrogen ($chemicals)")
            tile.graph.removeNode(fluidFilter.id)
            tile.graph.removeNode(fluids.id)
        }
        // the first Escape leaves the search field, the second closes the list
        step(5) { Input.key(GLFW.GLFW_KEY_ESCAPE) }
        step(5) { Input.key(GLFW.GLFW_KEY_ESCAPE) }
        // only the filter again, as the steps below expect
        step(5) { inFrame {
            tile.graph.nodes.filter { it.id != filter.id }.map { it.id }.forEach(tile.graph::removeNode)
            screen!!.editor.pushUpdate()
        } }
        // the server's copy of the graph comes back: the click below must not land while the editor takes it in
        step(20) {}

        // 8f'. The sidebar: a selected node shows its card, a duplicate keeps the settings
        step(5) {
            inFrame {
                val r = nodeRect(filter.id)
                Input.click(GLFW.GLFW_MOUSE_BUTTON_LEFT, r[0] + 40f, r[1] + 8f)
            }
        }
        step(10) {
            check(screen!!.editor.selectedNodes.contentEquals(intArrayOf(filter.id)), "a click on the title selects the filter")
            screenshot("13_sidebar_filter")
            inFrame { screen!!.editor.duplicate(listOf(filter)) }
        }
        step(10) {
            val copies = tile.graph.nodes.filterIsInstance<FilterNode>()
            check(copies.size == 2 && copies.all { it.NameRegex.value == filter.NameRegex.value }, "Duplicate adds a copy with the same pattern")
            // one node: "Pasted 1 node" / "Вставлен 1 узел", never "1 nodes"
            val lang = org.cloudea.wirelesslogistics.client.editor.EditorLang
            val expected = lang.count("paste.done", 1)
            check(screen!!.editor.message == expected && !expected.contains("nodes") && !expected.contains("узлов"),
                "the message counts in the right form (${screen!!.editor.message})")
            val ru = listOf(1, 2, 5, 11, 12, 21, 22, 25, 111, 112, 0).map { lang.pluralForm(it.toLong(), "ru_ru") }
            check(ru == listOf("one", "few", "many", "many", "many", "one", "few", "many", "many", "many", "many"), "Russian plural forms ($ru)")
            val en = listOf(0, 1, 2, 21).map { lang.pluralForm(it.toLong(), "en_us") }
            check(en == listOf("other", "one", "other", "other"), "English plural forms ($en)")
            check(!org.cloudea.wirelesslogistics.client.editor.EditorLang.description("reactor").contains("Format error"),
                "descriptions with a % sign show as written")
        }

        // 8g. The item search of an ME node asks the server what the network holds
        if (org.cloudea.wirelesslogistics.integration.ae2.AE2Compat.isLoaded) meSearch()

        // 8h. Drag a node from the palette onto the canvas: it lands where it is dropped, a drop elsewhere adds nothing
        var filtersBefore = 0
        var dropX = 0f
        var dropY = 0f
        fun dragFilter(toX: () -> Float, toY: () -> Float) {
            step(5) {
                filtersBefore = tile.graph.nodes.count { it is FilterNode }
                val (x, y) = org.cloudea.wirelesslogistics.client.editor.NodePalette.rowPositions["filter"] ?: return@step fail("the palette shows Filter")
                Input.moveTo(x, y)
            }
            step(3) { Input.holding = true }
            step(3) { Input.moveTo(canvasX(0.2f), canvasY(0.6f)) }
            step(3) {
                dropX = toX()
                dropY = toY()
                Input.moveTo(dropX, dropY)
            }
            step(5) { check(org.cloudea.wirelesslogistics.client.editor.NodePalette.dragging != null, "the palette row is being dragged") }
        }
        dragFilter({ canvasX(0.55f) }, { canvasY(0.6f) })
        step(3) { screenshot("14_palette_drag") }
        step(3) { Input.holding = false }
        step(10) {
            val filters = tile.graph.nodes.filterIsInstance<FilterNode>()
            check(filters.size == filtersBefore + 1, "a drop on the canvas adds the node (${filters.size} filters)")
            val dropped = filters.maxBy { it.id }
            inFrame {
                val x = ImNodes.getNodeScreenSpacePosX(dropped.id)
                val y = ImNodes.getNodeScreenSpacePosY(dropped.id)
                check(kotlin.math.abs(x - dropX) < 60f && kotlin.math.abs(y - dropY) < 40f, "the node lands under the mouse ($x,$y for $dropX,$dropY)")
            }
            check(org.cloudea.wirelesslogistics.client.editor.NodePalette.dragging == null, "the drag ends with the drop")
        }
        // back over the palette: no node
        dragFilter({ org.cloudea.wirelesslogistics.client.editor.NodePalette.rowPositions["filter"]!!.first }, { canvasY(0.9f) })
        step(3) { Input.holding = false }
        step(10) {
            check(tile.graph.nodes.count { it is FilterNode } == filtersBefore, "a drop outside the canvas adds nothing")
        }

        // 8f. Pictures for the guide: the reactor regulator of the Logic page, on real Draconic blocks
        if (org.cloudea.wirelesslogistics.integration.draconic.DraconicCompat.isLoaded) reactorRegulatorImage()

        // 9. Gallery: every node type on the canvas without overlaps, and the properties of each one, so the
        // screenshots show whether everything fits (run with ru_ru and en_us)
        gallery("1600", 1600, 900)
        gallery("1280", 1280, 720)
        step(5) { GLFW.glfwSetWindowSize(mc.window.window, 1600, 900) }

        step(20) {
            screen?.onClose()
            finish()
        }
    }

    private fun finish() {
        log("== ${if (failures == 0) "PASSED" else "FAILED ($failures)"} ==")
        File(mc.gameDirectory, "autotest-report.txt").writeText(report.toString())
        Input.uninstall()
        mc.stop()
    }

    /** Nodes of the gallery, by page, and where each one goes on its page **/
    private val galleryPages = ArrayList<List<Node>>()
    private val galleryPositions = HashMap<Int, Pair<Float, Float>>()

    private fun gallery(name: String, windowWidth: Int, windowHeight: Int) {
        step(5) { GLFW.glfwSetWindowSize(mc.window.window, windowWidth, windowHeight) }
        step(20) {
            inFrame {
                val graph = tile.graph
                graph.nodes.map { it.id }.forEach(graph::removeNode)
                for (type in ModNodes.all) {
                    val node = type.create()
                    graph.addNode(node)
                    ImNodes.setNodeScreenSpacePos(node.id, canvasX(0.02f), canvasY(0.02f))
                }
                screen!!.window.showPalette = true
                screen!!.window.showProperties = true
            }
        }
        step(5) {
            inFrame {
                // a row layout with the sizes imnodes measured last frame
                galleryPages.clear()
                galleryPositions.clear()
                val editor = screen!!.editor
                val gap = 24f
                val left = editor.canvasX + gap
                val top = editor.canvasY + gap
                var x = left
                var y = top
                var rowHeight = 0f
                var page = ArrayList<Node>()
                for (node in tile.graph.nodes.sortedBy { it.id }) {
                    val w = ImNodes.getNodeDimensionsX(node.id)
                    val h = ImNodes.getNodeDimensionsY(node.id)
                    check(w < editor.canvasWidth * 0.6f, "${node.name} is not too wide (${w.toInt()} px)")
                    if (x + w > editor.canvasX + editor.canvasWidth - gap) {
                        x = left
                        y += rowHeight + gap
                        rowHeight = 0f
                    }
                    if (y + h > editor.canvasY + editor.canvasHeight - gap && page.isNotEmpty()) {
                        galleryPages += page
                        page = ArrayList()
                        x = left
                        y = top
                        rowHeight = 0f
                    }
                    page += node
                    galleryPositions[node.id] = x to y
                    x += w + gap
                    rowHeight = maxOf(rowHeight, h)
                }
                if (page.isNotEmpty()) galleryPages += page
                log("gallery $name: ${tile.graph.nodes.size} nodes on ${galleryPages.size} pages")
            }
        }
        for (page in 0 until 4) {
            step(3) { if (page < galleryPages.size) inFrame { showGalleryPage(page) } }
            step(5) { if (page < galleryPages.size) screenshot("g${name}_page$page") }
        }
        // properties of every node type: select it by clicking its title
        for (index in ModNodes.all.indices) {
            step(3) {
                val node = tile.graph.nodes.sortedBy { it.id }.getOrNull(index) ?: return@step
                val page = galleryPages.indexOfFirst { node in it }
                if (page >= 0) inFrame { showGalleryPage(page) }
            }
            step(3) {
                val node = tile.graph.nodes.sortedBy { it.id }.getOrNull(index) ?: return@step
                val (x, y) = galleryPositions[node.id] ?: return@step
                Input.click(GLFW.GLFW_MOUSE_BUTTON_LEFT, x + 30f, y + 8f)
            }
            step(5) {
                val node = tile.graph.nodes.sortedBy { it.id }.getOrNull(index) ?: return@step
                screenshot("g${name}_props_${ModNodes.typeOf(node)?.key}")
            }
        }
    }

    private fun showGalleryPage(page: Int) {
        for ((index, nodes) in galleryPages.withIndex()) for (node in nodes) {
            val (x, y) = galleryPositions[node.id] ?: continue
            if (index == page) ImNodes.setNodeScreenSpacePos(node.id, x, y)
            else ImNodes.setNodeScreenSpacePos(node.id, x + 20_000f, y)
        }
    }

    private val width: Float get() = IntArray(1).also { w -> GLFW.glfwGetWindowSize(mc.window.window, w, IntArray(1)) }[0].toFloat()
    private val height: Float get() = IntArray(1).also { h -> GLFW.glfwGetWindowSize(mc.window.window, IntArray(1), h) }[0].toFloat()

    /** A point of the node canvas, as fractions of its size (the side panels are not part of it) */
    private fun canvasX(fraction: Float): Float = screen!!.editor.let { it.canvasX + it.canvasWidth * fraction }
    private fun canvasY(fraction: Float): Float = screen!!.editor.let { it.canvasY + it.canvasHeight * fraction }

    /** Renders the controller item at 512 x 512 on a transparent background into guide-images/icon.png **/
    private fun renderIcon() {
        val size = 512
        val target = com.mojang.blaze3d.pipeline.TextureTarget(size, size, true, Minecraft.ON_OSX)
        target.setClearColor(0f, 0f, 0f, 0f)
        target.clear(Minecraft.ON_OSX)
        target.bindWrite(true)
        com.mojang.blaze3d.systems.RenderSystem.backupProjectionMatrix()
        val modelView = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack()
        modelView.pushMatrix()
        try {
            com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(
                org.joml.Matrix4f().setOrtho(0f, 16f, 16f, 0f, 1000f, 21000f), com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z)
            modelView.translation(0f, 0f, -11000f)
            com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix()
            com.mojang.blaze3d.platform.Lighting.setupFor3DItems()
            val graphics = net.minecraft.client.gui.GuiGraphics(mc, mc.renderBuffers().bufferSource())
            graphics.renderItem(net.minecraft.world.item.ItemStack(ModBlocks.CONTROLLER.get()), 0, 0)
            graphics.flush()
        } finally {
            modelView.popMatrix()
            com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix()
            com.mojang.blaze3d.systems.RenderSystem.restoreProjectionMatrix()
        }
        val file = File(mc.gameDirectory, "guide-images/icon.png")
        file.parentFile.mkdirs()
        com.mojang.blaze3d.platform.NativeImage(size, size, false).use { image ->
            com.mojang.blaze3d.systems.RenderSystem.bindTexture(target.colorTextureId)
            image.downloadTexture(0, false)
            image.flipY()
            image.writeToFile(file)
        }
        target.destroyBuffers()
        mc.mainRenderTarget.bindWrite(true)
        log("icon ${file.name}")
    }

    /** x, y, width, height of a node on the screen **/
    private fun nodeRect(id: Int) = floatArrayOf(
        ImNodes.getNodeScreenSpacePosX(id), ImNodes.getNodeScreenSpacePosY(id),
        ImNodes.getNodeDimensionsX(id), ImNodes.getNodeDimensionsY(id),
    )

    /**
     * Saves the part of the window around [rects] (x, y, width, height in imgui units) as guide-images/<name>_<lang>.png,
     * to be copied into the guide.
     */
    private fun guideImage(name: String, vararg rects: FloatArray?) {
        val boxes = rects.filterNotNull()
        if (boxes.isEmpty()) return
        val margin = 16f
        val target = mc.mainRenderTarget
        val scale = target.width / ImGui.getIO().displaySizeX
        val left = ((boxes.minOf { it[0] } - margin) * scale).toInt().coerceIn(0, target.width - 1)
        val top = ((boxes.minOf { it[1] } - margin) * scale).toInt().coerceIn(0, target.height - 1)
        val right = ((boxes.maxOf { it[0] + it[2] } + margin) * scale).toInt().coerceIn(left + 1, target.width)
        val bottom = ((boxes.maxOf { it[1] + it[3] } + margin) * scale).toInt().coerceIn(top + 1, target.height)
        val language = mc.languageManager.selected
        val file = File(mc.gameDirectory, "guide-images/${name}_$language.png")
        file.parentFile.mkdirs()
        Screenshot.takeScreenshot(target).use { full ->
            com.mojang.blaze3d.platform.NativeImage(right - left, bottom - top, false).use { part ->
                full.copyRect(part, left, top, 0, 0, right - left, bottom - top, false, false)
                part.writeToFile(file)
            }
        }
        log("guide image ${file.name} ${right - left}x${bottom - top}")
    }

    /** An ME network next to the controller with iron and water in it, searched from an ME Craft node **/
    private fun meSearch() {
        fun energy() = controllerPos.offset(4, 0, -9)
        fun drive() = controllerPos.offset(5, 0, -9)
        fun ae2(id: String) = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("ae2", id))
        lateinit var craft: org.cloudea.wirelesslogistics.integration.ae2.MeCraftNode
        // the integrated server is paused behind the editor, and AE2 builds its networks in server ticks
        step(5) { screen?.onClose() }
        step(5) {
            onServer { level ->
                level.setBlockAndUpdate(energy(), ae2("creative_energy_cell").defaultBlockState())
                level.setBlockAndUpdate(drive(), ae2("drive").defaultBlockState())
                val drive = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, drive(), null)!!
                for ((slot, cell) in listOf("item_storage_cell_1k", "fluid_storage_cell_1k").withIndex()) {
                    drive.insertItem(slot, net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("ae2", cell))), false)
                }
            }
        }
        step(40) {
            onServer { level ->
                val host = appeng.api.networking.GridHelper.getNodeHost(level, drive())
                val grid = net.minecraft.core.Direction.entries.firstNotNullOfOrNull { host?.getGridNode(it) }?.grid ?: return@onServer "no grid"
                val storage = grid.storageService.inventory
                val source = org.cloudea.wirelesslogistics.integration.ae2.MeNetwork.source
                storage.insert(appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.IRON_INGOT), 250, appeng.api.config.Actionable.MODULATE, source)
                storage.insert(appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.REDSTONE), 64, appeng.api.config.Actionable.MODULATE, source)
                storage.insert(appeng.api.stacks.AEFluidKey.of(net.minecraft.world.level.material.Fluids.WATER), 4000, appeng.api.config.Actionable.MODULATE, source)
                "stored"
            }.whenComplete { result, error -> log("ME network for the search: ${result ?: error}") }
        }
        step(10) { ClientHooks.openControllerScreen(tile) }
        step(20) {
            inFrame {
                val graph = tile.graph
                graph.nodes.map { it.id }.forEach(graph::removeNode)
                screen!!.editor.setZoom(1f)
                val block = add(BlockNode(), 0.05f, 0.1f).apply { Position.value = drive() }
                craft = add(org.cloudea.wirelesslogistics.integration.ae2.MeCraftNode(), 0.35f, 0.1f)
                graph.link(craft.Network, block.Link)
                screen!!.editor.pushUpdate()
            }
        }
        step(20) {
            inFrame {
                ItemPicker.popupRect = null
                ItemPicker.openQuery = ""
                ItemPicker.openRequest = craft.Item.id
            }
        }
        step(40) {
            val answer = ItemPicker.networkAnswer(craft.id)
            check(answer != null && answer.online, "the server answers what the ME network holds ($answer)")
            check(answer?.entries?.any { it.id == "minecraft:iron_ingot" && it.amount == 250L } == true, "the answer has the 250 iron ingots")
            check(answer?.entries?.any { it.id == "minecraft:water" && it.fluid } == true, "and the water")
            guideImage("me_search", nodeRect(craft.id), ItemPicker.popupRect)
        }
        step(5) { Input.key(GLFW.GLFW_KEY_ENTER) }
        step(10) {
            // the network's biggest stock comes first
            check(craft.Item.value == "minecraft:iron_ingot", "Enter picks what the network holds most of (${craft.Item.value})")
            onServer { level -> listOf(energy(), drive()).forEach { level.removeBlock(it, false) } }
        }
    }

    /** The reactor regulator of the guide's Logic page, laid out in columns and saved as a guide image **/
    private fun reactorRegulatorImage() {
        val columns = ArrayList<List<Node>>()
        fun base() = controllerPos.offset(-6, 0, -6)
        val blocks = listOf("reactor_core", "creative_op_capacitor", "reactor_injector", "reactor_stabilizer", "energy_core")
        step(5) {
            onServer { level ->
                for ((index, id) in blocks.withIndex()) {
                    val block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("draconicevolution", id))
                    level.setBlockAndUpdate(base().east(index * 2), block.defaultBlockState())
                }
                blocks.indices.joinToString { level.getBlockState(base().east(it * 2)).block.descriptionId }
            }.whenComplete { placed, error -> log("draconic blocks for the picture: ${placed ?: error}") }
            // the integrated server is paused behind the editor and sends no block changes: the client gets them here
            for ((index, id) in blocks.withIndex()) {
                val block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("draconicevolution", id))
                mc.level!!.setBlock(base().east(index * 2), block.defaultBlockState(), 3)
            }
        }
        step(10) {
            inFrame {
                val graph = tile.graph
                graph.nodes.map { it.id }.forEach(graph::removeNode)
                screen!!.window.showPalette = false
                screen!!.window.showProperties = false
                fun <T : Node> n(node: T): T = node.also(graph::addNode)
                fun block(index: Int, face: net.minecraft.core.Direction? = null) = n(BlockNode()).apply {
                    Position.value = base().east(index * 2)
                    if (face != null) Face.value = face
                }
                fun math(op: String, a: Float? = null, b: Float? = null) = n(MathNode()).apply {
                    Operator.value = MathNode.OPERATORS.indexOf(op)
                    if (a != null) A.value = a
                    if (b != null) B.value = b
                }
                val tick = n(TickNode()).apply { Rate.value = 5 }
                val core = block(0)
                val feed = block(1)
                val injector = block(2, net.minecraft.core.Direction.UP)
                val stabilizer = block(3)
                val energyCore = block(4)
                val reactor = n(ReactorNode())
                val compare = n(CompareNode()).apply { Operator.value = CompareNode.OPERATORS.indexOf("lt"); B.value = 20 }
                val shutdown = n(ReactorControlNode())
                val fieldRate = math("mul", b = 10f)
                val inject = n(MoveOpNode())
                val generated = math("mul", b = 5f)
                val error = math("sub", a = 8000f)
                val stepNode = math("mul", b = 100f)
                val sum = math("add")
                val rate = math("max", b = 0f)
                val extract = n(MoveOpNode())
                graph.link(reactor.DoAction, tick.OnTick)
                graph.link(reactor.Reactor, core.Link)
                graph.link(fieldRate.DoAction, reactor.PassEvent)
                graph.link(fieldRate.A, reactor.FieldDrain)
                graph.link(inject.DoAction, fieldRate.PassEvent)
                graph.link(inject.Rate, fieldRate.Result)
                graph.link(inject.From, feed.Link)
                graph.link(inject.To, injector.Link)
                graph.link(generated.DoAction, inject.PassEvent)
                graph.link(generated.A, reactor.Generation)
                graph.link(error.DoAction, generated.PassEvent)
                graph.link(error.B, reactor.Temperature)
                graph.link(stepNode.DoAction, error.PassEvent)
                graph.link(stepNode.A, error.Result)
                graph.link(sum.DoAction, stepNode.PassEvent)
                graph.link(sum.A, generated.Result)
                graph.link(sum.B, stepNode.Result)
                graph.link(rate.DoAction, sum.PassEvent)
                graph.link(rate.A, sum.Result)
                graph.link(extract.DoAction, rate.PassEvent)
                graph.link(extract.Rate, rate.Result)
                graph.link(extract.From, stabilizer.Link)
                graph.link(extract.To, energyCore.Link)
                graph.link(compare.DoAction, extract.PassEvent)
                graph.link(compare.A, reactor.Field)
                graph.link(shutdown.DoAction, compare.WhenTrue)
                graph.link(shutdown.Reactor, core.Link)
                columns.clear()
                columns += listOf(tick, core, feed)
                columns += listOf(reactor, generated, injector)
                columns += listOf(fieldRate, inject, error)
                columns += listOf(stepNode, sum, rate)
                columns += listOf(extract, stabilizer, energyCore)
                columns += listOf(compare, shutdown)
                for (node in graph.nodes) ImNodes.setNodeScreenSpacePos(node.id, canvasX(0.02f), canvasY(0.02f))
                screen!!.editor.setZoom(0.75f)
            }
        }
        step(10) {
            inFrame {
                // columns with the sizes imnodes measured last frame
                val gapX = 36f
                val gapY = 20f
                var x = canvasX(0f) + 24f
                for (column in columns) {
                    var y = canvasY(0f) + 24f
                    for (node in column) {
                        ImNodes.setNodeScreenSpacePos(node.id, x, y)
                        y += ImNodes.getNodeDimensionsY(node.id) + gapY
                    }
                    x += column.maxOf { ImNodes.getNodeDimensionsX(it.id) } + gapX
                }
            }
        }
        step(10) {
            val rects = tile.graph.nodes.map { nodeRect(it.id) }
            val editor = screen!!.editor
            check(rects.all { it[0] + it[2] <= editor.canvasX + editor.canvasWidth && it[1] + it[3] <= editor.canvasY + editor.canvasHeight },
                "the reactor regulator fits on the canvas")
            guideImage("reactor_regulator", *rects.toTypedArray())
        }
        step(5) {
            inFrame {
                screen!!.editor.setZoom(1f)
                screen!!.window.showPalette = true
                screen!!.window.showProperties = true
            }
            onServer { level -> for (index in blocks.indices) level.removeBlock(base().east(index * 2), false) }
            for (index in blocks.indices) mc.level!!.removeBlock(base().east(index * 2), false)
        }
    }

    /** Creates a node like the "add node" menu does, at a fraction of the canvas */
    private fun <T : Node> add(node: T, x: Float, y: Float): T {
        tile.graph.addNode(node)
        ImNodes.setNodeScreenSpacePos(node.id, canvasX(x), canvasY(y))
        return node
    }

    /** Runs inside the next imgui frame of the editor, with its node editor context active */
    private fun inFrame(task: () -> Unit) {
        val current = screen ?: return fail("no editor open for a frame task")
        current.editor.frameTasks.add(task)
    }

    private fun <T> onServer(task: (net.minecraft.server.level.ServerLevel) -> T): CompletableFuture<T> {
        val server = mc.singleplayerServer!!
        return server.submit<T> { task(server.overworld()) }
    }

    /** A clipboard graph with the type of its first node replaced by one that does not exist **/
    private fun forgeType(compressed: ByteArray): ByteArray {
        val root = net.minecraft.nbt.NbtIo.readCompressed(java.io.ByteArrayInputStream(compressed), net.minecraft.nbt.NbtAccounter.unlimitedHeap())
        root.getList("nodes", 10).getCompound(0).putString("type", "give_me_diamonds")
        val out = java.io.ByteArrayOutputStream()
        net.minecraft.nbt.NbtIo.writeCompressed(root, out)
        return out.toByteArray()
    }

    /** Moves the player on the server, the client follows **/
    private fun teleport(to: Vec3) {
        onServer { level ->
            val player = level.players().first()
            player.teleportTo(level, to.x, to.y, to.z, player.yRot, player.xRot)
        }
    }

    private fun screenshot(name: String) {
        Screenshot.grab(mc.gameDirectory, "wl_$name.png", mc.mainRenderTarget) { }
        log("screenshot wl_$name.png")
    }

    private fun check(condition: Boolean, what: String) {
        if (condition) log("PASS $what") else fail(what)
    }

    private fun fail(what: String) {
        failures++
        log("FAIL $what")
    }

    private fun log(line: String) {
        report.appendLine(line)
        println("[autotest] $line")
    }

    /**
     * Virtual mouse/keyboard fed into imgui through [Gui.inputHook], independent of the window focus.
     */
    private object Input {
        private var x = -1f
        private var y = -1f
        private val buttonFrames = IntArray(5)
        private val keyFrames = HashMap<Int, Int>()

        init {
            Gui.inputHook = ::apply
        }

        fun click(button: Int, x: Float, y: Float) {
            this.x = x
            this.y = y
            buttonFrames[button] = 3
        }

        fun key(key: Int) {
            keyFrames[key] = 3
        }

        /** Left button held down (a drag) while true **/
        var holding = false
        var shift = false
        var ctrl = false

        fun moveTo(x: Float, y: Float) {
            this.x = x
            this.y = y
        }

        fun uninstall() {
            Gui.inputHook = null
        }

        private fun apply() {
            val io = ImGui.getIO()
            if (x >= 0) io.setMousePos(x, y)
            io.keyShift = shift
            io.keyCtrl = ctrl
            for (button in buttonFrames.indices) {
                io.setMouseDown(button, buttonFrames[button] > 1 || (button == 0 && holding))
                if (buttonFrames[button] > 0) buttonFrames[button]--
            }
            for ((key, frames) in keyFrames.entries.toList()) {
                io.setKeysDown(key, frames > 1)
                if (frames <= 1) keyFrames.remove(key) else keyFrames[key] = frames - 1
            }
        }
    }
}
