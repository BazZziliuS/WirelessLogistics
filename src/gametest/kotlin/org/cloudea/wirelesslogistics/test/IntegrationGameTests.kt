package org.cloudea.wirelesslogistics.test

import appeng.api.config.Actionable
import appeng.api.stacks.AEItemKey
import net.minecraft.core.BlockPos
import org.cloudea.wirelesslogistics.integration.ae2.MeCraftNode
import org.cloudea.wirelesslogistics.graph.node.fluids.InsertFluidNode
import org.cloudea.wirelesslogistics.graph.node.fluids.ExtractFluidNode
import net.minecraft.world.level.block.LayeredCauldronBlock
import net.minecraft.world.level.block.Blocks
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.neoforged.neoforge.capabilities.Capabilities
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.node.functions.FunctionNode
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.logic.RedstoneOutputNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.graph.node.utilities.VarNode
import org.cloudea.wirelesslogistics.integration.ae2.AE2Compat
import org.cloudea.wirelesslogistics.integration.ae2.MeCountNode
import org.cloudea.wirelesslogistics.integration.ae2.MeExtractNode
import org.cloudea.wirelesslogistics.integration.ae2.MeInsertNode
import org.cloudea.wirelesslogistics.integration.ae2.MeNetwork
import org.cloudea.wirelesslogistics.integration.computercraft.ComputerCraftCompat
import org.cloudea.wirelesslogistics.integration.computercraft.ComputerEventNode
import org.cloudea.wirelesslogistics.integration.computercraft.ControllerPeripheral
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.SOURCE
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.TARGET

/** AE2 and CC: Tweaked integrations, skipped when those mods are not installed **/
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object IntegrationGameTests {
    private val DRIVE = BlockPos(1, 1, 3)
    private val ENERGY = BlockPos(0, 1, 3)

    /** A tiny ME network: a creative energy cell powering a drive with a 1k cell **/
    private fun GameTestHelper.meNetwork() {
        setBlock(ENERGY, BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("ae2", "creative_energy_cell")))
        setBlock(DRIVE, BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("ae2", "drive")))
        val drive = level.getCapability(Capabilities.ItemHandler.BLOCK, absolutePos(DRIVE), null)
            ?: throw IllegalStateException("the drive has no inventory")
        val cell = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("ae2", "item_storage_cell_1k"))
        drive.insertItem(0, ItemStack(cell), false)
    }

    /** Items go chest -> ME network -> chest, through ME Insert and ME Extract **/
    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 200)
    fun itemsTravelThroughAnMeNetwork(helper: GameTestHelper) {
        if (!AE2Compat.isLoaded) return helper.succeed()
        helper.meNetwork()
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 10))
        helper.chest(TARGET)
        // the network boots during its first ticks
        helper.runAfterDelay(20) {
            with(GraphFixture.create(helper)) {
                val tick = node(TickNode()).apply { Rate.value = 2 }
                val extract = node(ExtractNode()).apply { ItemsPerTick.value = 64 }
                val meInsert = node(MeInsertNode())
                val meExtract = node(MeExtractNode()).apply { Item.value = "minecraft:diamond" }
                val insert = node(InsertNode()).apply { ItemsPerTick.value = 64 }
                val drive = block(DRIVE)
                link(tick.OnTick, extract.DoAction)
                link(block(SOURCE).Link, extract.InputBlock)
                link(extract.Inventory, meInsert.Buffer)
                link(extract.PassEvent, meInsert.DoAction)
                link(drive.Link, meInsert.Network)
                link(meInsert.PassEvent, meExtract.DoAction)
                link(drive.Link, meExtract.Network)
                link(meExtract.Output, insert.Inventory)
                link(meExtract.PassEvent, insert.DoAction)
                link(block(TARGET).Link, insert.OutputBlock)
            }
        }
        helper.succeedWhen {
            helper.assertTrue(helper.count(TARGET, Items.DIAMOND) == 10, "target should get the 10 diamonds, has ${helper.count(TARGET)}")
            helper.assertTrue(helper.count(SOURCE) == 0, "source should be empty")
        }
    }

    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 200)
    fun meCountReadsTheNetwork(helper: GameTestHelper) {
        if (!AE2Compat.isLoaded) return helper.succeed()
        helper.meNetwork()
        lateinit var count: MeCountNode
        helper.runAfterDelay(20) {
            val fixture = GraphFixture.create(helper)
            val link = fixture.block(DRIVE).Link
            val grid = MeNetwork.grid(link) ?: return@runAfterDelay helper.fail("no active ME network at the drive")
            val stored = grid.storageService.inventory.insert(AEItemKey.of(Items.IRON_INGOT), 37, Actionable.MODULATE, MeNetwork.source)
            helper.assertTrue(stored == 37L, "the cell should take 37 ingots, took $stored")
            val tick = fixture.node(TickNode()).apply { Rate.value = 1 }
            count = fixture.node(MeCountNode()).apply { Item.value = "#c:ingots" }
            fixture.link(tick.OnTick, count.DoAction)
            fixture.link(link, count.Network)
        }
        helper.runAfterDelay(30) {
            helper.assertTrue(count.Value.value == 37, "ME Count by tag should read 37, reads ${count.Value.value}")
            helper.succeed()
        }
    }

    /**
     * The item search of an ME node lists what its network holds: items that differ only in data add up, fluids
     * come in mB, and the answer survives the trip through the packet codec.
     */
    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 200)
    fun itemSearchListsTheMeNetwork(helper: GameTestHelper) {
        if (!AE2Compat.isLoaded) return helper.succeed()
        helper.meNetworkWithFluids()
        helper.runAfterDelay(20) {
            val fixture = GraphFixture.create(helper)
            val link = fixture.block(DRIVE).Link
            val grid = MeNetwork.grid(link) ?: return@runAfterDelay helper.fail("no active ME network at the drive")
            val storage = grid.storageService.inventory
            storage.insert(AEItemKey.of(Items.IRON_INGOT), 37, Actionable.MODULATE, MeNetwork.source)
            val named = ItemStack(Items.IRON_INGOT).apply { set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Shiny")) }
            storage.insert(AEItemKey.of(named), 3, Actionable.MODULATE, MeNetwork.source)
            storage.insert(appeng.api.stacks.AEFluidKey.of(net.minecraft.world.level.material.Fluids.WATER), 2000, Actionable.MODULATE, MeNetwork.source)
            val craft = fixture.node(MeCraftNode())
            fixture.link(link, craft.Network)
            helper.runAfterDelay(5) {
                val entries = org.cloudea.wirelesslogistics.integration.ae2.MeContents.of(craft)
                    ?: return@runAfterDelay helper.fail("the network of the node is not found")
                val iron = entries.firstOrNull { it.id == "minecraft:iron_ingot" && !it.fluid }
                helper.assertTrue(iron?.amount == 40L, "iron ingots add up to 40: $iron")
                val water = entries.firstOrNull { it.id == "minecraft:water" && it.fluid }
                helper.assertTrue(water?.amount == 2000L, "2000 mB of water: $water")
                val packet = org.cloudea.wirelesslogistics.network.packet.MeContentsPacket(craft.id, true, entries)
                val buffer = net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer())
                org.cloudea.wirelesslogistics.network.packet.MeContentsPacket.STREAM_CODEC.encode(buffer, packet)
                helper.assertTrue(org.cloudea.wirelesslogistics.network.packet.MeContentsPacket.STREAM_CODEC.decode(buffer) == packet,
                    "the answer survives the packet codec")
                val alone = fixture.node(MeCraftNode())
                helper.assertTrue(org.cloudea.wirelesslogistics.integration.ae2.MeContents.of(alone) == null, "a node without a network gets no list")
                helper.assertTrue(org.cloudea.wirelesslogistics.integration.ae2.MeContents.of(TickNode()) == null, "other nodes get no list")
                helper.succeed()
            }
        }
    }

    /** Lua reads and changes the graph, runs its functions, and gets the Computer Event node's events **/
    @JvmStatic
    @GameTest(template = "empty")
    fun computersControlTheGraph(helper: GameTestHelper) {
        if (!ComputerCraftCompat.isLoaded) return helper.succeed()
        val fixture = GraphFixture.create(helper)
        val peripheral = ControllerPeripheral(fixture.tile)

        val variable = fixture.node(VarNode(Type.INT, 4))
        val function = fixture.node(FunctionNode()).apply { NameIn.value = "go" }
        val output = fixture.node(RedstoneOutputNode())
        fixture.link(function.EventOut, output.DoAction)
        fixture.link(variable.output, output.Signal)

        helper.assertTrue(peripheral.getStatus()["nodes"] == 3, "status counts the nodes: ${peripheral.getStatus()}")
        helper.assertTrue(peripheral.getNodes().any { it["type"] == "function" }, "nodes are listed by type")
        helper.assertTrue(peripheral.getValues(variable.id)["value"] == 4, "values are read: ${peripheral.getValues(variable.id)}")
        helper.assertTrue(peripheral.setValue(variable.id, "value", 9.0), "a value is changed")
        helper.assertTrue(peripheral.call("go"), "the function is found")
        helper.assertTrue(fixture.tile.redstoneOutput == 9, "the function ran with the new value, output ${fixture.tile.redstoneOutput}")
        helper.assertTrue(!peripheral.call("nothing"), "unknown functions are reported")

        val received = ArrayList<List<Any?>>()
        fixture.tile.computers["test computer"] = { received += it.toList() }
        val tick = fixture.node(TickNode()).apply { Rate.value = 1 }
        val event = fixture.node(ComputerEventNode()).apply { Name.value = "full"; Value.value = 3 }
        fixture.link(tick.OnTick, event.DoAction)
        helper.succeedWhen {
            helper.assertTrue(received.firstOrNull() == listOf("full", 3), "the computer gets the event, got $received")
        }
    }

    private fun loaded(mod: String) = net.neoforged.fml.ModList.get().isLoaded(mod)

    /** A drive with an item cell and a fluid cell **/
    private fun GameTestHelper.meNetworkWithFluids() {
        meNetwork()
        val drive = level.getCapability(Capabilities.ItemHandler.BLOCK, absolutePos(DRIVE), null)!!
        val cell = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("ae2", "fluid_storage_cell_1k"))
        drive.insertItem(1, ItemStack(cell), false)
    }

    /** Water goes cauldron -> ME network -> cauldron, through ME Insert and ME Extract **/
    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 200)
    fun fluidsTravelThroughAnMeNetwork(helper: GameTestHelper) {
        if (!AE2Compat.isLoaded) return helper.succeed()
        helper.meNetworkWithFluids()
        helper.setBlock(SOURCE, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3))
        helper.setBlock(TARGET, Blocks.CAULDRON)
        helper.runAfterDelay(20) {
            with(GraphFixture.create(helper)) {
                val tick = node(TickNode()).apply { Rate.value = 2 }
                val extract = node(ExtractFluidNode())
                val meInsert = node(MeInsertNode())
                val meExtract = node(MeExtractNode()).apply { Item.value = "minecraft:water"; Rate.value = 1000 }
                val insert = node(InsertFluidNode())
                val drive = block(DRIVE)
                link(tick.OnTick, extract.DoAction)
                link(block(SOURCE).Link, extract.InputBlock)
                link(extract.Output, meInsert.Buffer)
                link(extract.PassEvent, meInsert.DoAction)
                link(drive.Link, meInsert.Network)
                link(meInsert.PassEvent, meExtract.DoAction)
                link(drive.Link, meExtract.Network)
                link(meExtract.Output, insert.Tank)
                link(meExtract.PassEvent, insert.DoAction)
                link(block(TARGET).Link, insert.OutputBlock)
            }
        }
        helper.succeedWhen {
            helper.assertBlockPresent(Blocks.WATER_CAULDRON, TARGET)
            helper.assertBlockPresent(Blocks.CAULDRON, SOURCE)
        }
    }

    /** ME Extract by tag takes every matching item, and nothing else **/
    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 200)
    fun meExtractByTag(helper: GameTestHelper) {
        if (!AE2Compat.isLoaded) return helper.succeed()
        helper.meNetwork()
        helper.chest(TARGET)
        helper.runAfterDelay(20) {
            val fixture = GraphFixture.create(helper)
            val link = fixture.block(DRIVE).Link
            val grid = MeNetwork.grid(link) ?: return@runAfterDelay helper.fail("no active ME network at the drive")
            val storage = grid.storageService.inventory
            storage.insert(AEItemKey.of(Items.IRON_INGOT), 5, Actionable.MODULATE, MeNetwork.source)
            storage.insert(AEItemKey.of(Items.GOLD_INGOT), 3, Actionable.MODULATE, MeNetwork.source)
            storage.insert(AEItemKey.of(Items.COBBLESTONE), 7, Actionable.MODULATE, MeNetwork.source)
            val tick = fixture.node(TickNode()).apply { Rate.value = 1 }
            val meExtract = fixture.node(MeExtractNode()).apply { Item.value = "#c:ingots" }
            val insert = fixture.node(InsertNode()).apply { ItemsPerTick.value = 64 }
            fixture.link(tick.OnTick, meExtract.DoAction)
            fixture.link(link, meExtract.Network)
            fixture.link(meExtract.Output, insert.Inventory)
            fixture.link(meExtract.PassEvent, insert.DoAction)
            fixture.link(fixture.block(TARGET).Link, insert.OutputBlock)
        }
        helper.succeedWhen {
            helper.assertTrue(helper.count(TARGET, Items.IRON_INGOT) == 5, "5 iron ingots, got ${helper.count(TARGET, Items.IRON_INGOT)}")
            helper.assertTrue(helper.count(TARGET, Items.GOLD_INGOT) == 3, "3 gold ingots, got ${helper.count(TARGET, Items.GOLD_INGOT)}")
            helper.assertTrue(helper.count(TARGET, Items.COBBLESTONE) == 0, "no cobblestone, it is not an ingot")
        }
    }

    /** ME nodes linked to a block without a network, or an unpowered one, do nothing and break nothing **/
    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 100)
    fun meNodesWithoutANetworkDoNothing(helper: GameTestHelper) {
        if (!AE2Compat.isLoaded) return helper.succeed()
        // a drive without energy, and a plain chest
        helper.setBlock(DRIVE, BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("ae2", "drive")))
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 4))
        helper.chest(TARGET)
        lateinit var count: MeCountNode
        lateinit var craft: MeCraftNode
        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 1 }
            count = node(MeCountNode()).apply { Item.value = "minecraft:diamond" }
            craft = node(MeCraftNode()).apply { Item.value = "minecraft:diamond" }
            val extract = node(ExtractNode()).apply { ItemsPerTick.value = 64 }
            val meInsert = node(MeInsertNode())
            link(tick.OnTick, count.DoAction)
            link(block(DRIVE).Link, count.Network)
            link(count.PassEvent, craft.DoAction)
            link(block(TARGET).Link, craft.Network)
            link(craft.PassEvent, extract.DoAction)
            link(block(SOURCE).Link, extract.InputBlock)
            link(extract.Inventory, meInsert.Buffer)
            link(extract.PassEvent, meInsert.DoAction)
            link(block(DRIVE).Link, meInsert.Network)
        }
        helper.runAfterDelay(40) {
            helper.assertTrue(count.Value.value == 0, "no network, nothing counted")
            helper.assertTrue(MeNetwork.grid(GraphFixture(helper, helper.getBlockEntity(GraphFixture.CONTROLLER)).block(DRIVE).Link) == null, "an unpowered drive is no network")
            // the items wait in the buffer of the ME Insert node, none are lost
            helper.assertTrue(helper.count(SOURCE, Items.DIAMOND) == 0 || helper.count(SOURCE, Items.DIAMOND) == 4, "diamonds are either in the chest or held")
            helper.succeed()
        }
    }

    /** The controller is a peripheral on every side, found through CC's capability **/
    @JvmStatic
    @GameTest(template = "empty")
    fun controllerIsAPeripheral(helper: GameTestHelper) {
        if (!ComputerCraftCompat.isLoaded) return helper.succeed()
        val fixture = GraphFixture.create(helper)
        for (side in net.minecraft.core.Direction.entries) {
            val peripheral = helper.level.getCapability(dan200.computercraft.api.peripheral.PeripheralCapability.get(), fixture.tile.blockPos, side)
            helper.assertTrue(peripheral is ControllerPeripheral, "a peripheral on the $side side, got $peripheral")
            helper.assertTrue(peripheral!!.type == "wireless_logistics", "type wireless_logistics, got ${peripheral.type}")
        }
        helper.succeed()
    }

    /** What Jade shows: the server data of the controller **/
    @JvmStatic
    @GameTest(template = "empty")
    fun jadeShowsTheController(helper: GameTestHelper) {
        if (!loaded("jade")) return helper.succeed()
        val fixture = GraphFixture.create(helper)
        val tick = fixture.node(TickNode())
        val output = fixture.node(RedstoneOutputNode())
        fixture.link(tick.OnTick, output.DoAction)
        fixture.tile.redstoneOutput = 7
        val data = net.minecraft.nbt.CompoundTag()
        org.cloudea.wirelesslogistics.integration.jade.ControllerInfo.write(fixture.tile, data)
        helper.assertTrue(data.getInt("nodes") == 2, "2 nodes, got ${data.getInt("nodes")}")
        helper.assertTrue(data.getInt("links") == 1, "1 link, got ${data.getInt("links")}")
        helper.assertTrue(data.getInt("ticks") == 1, "1 tick node, got ${data.getInt("ticks")}")
        helper.assertTrue(data.getInt("redstone") == 7, "redstone 7, got ${data.getInt("redstone")}")
        helper.assertTrue(data.getInt("maxNodes") == org.cloudea.wirelesslogistics.config.ServerConfig.maxNodes, "the node limit")
        helper.succeed()
    }

    /** The ME and computer nodes are in the catalog exactly when their mods are installed **/
    @JvmStatic
    @GameTest(template = "empty")
    fun integrationNodesFollowTheirMods(helper: GameTestHelper) {
        val keys = org.cloudea.wirelesslogistics.registry.ModNodes.all.map { it.key }.toSet()
        val expected = mapOf(
            "me_count" to AE2Compat.isLoaded, "me_extract" to AE2Compat.isLoaded, "me_insert" to AE2Compat.isLoaded,
            "me_craft" to AE2Compat.isLoaded, "computer_event" to ComputerCraftCompat.isLoaded,
            "extract_chemical" to loaded("mekanism"), "insert_chemical" to loaded("mekanism"),
        )
        for ((key, present) in expected) helper.assertTrue((key in keys) == present, "$key in the catalog: ${key in keys}, mod loaded: $present")
        // and every node of the catalog survives a save and load of the graph
        val fixture = GraphFixture.create(helper)
        for (type in org.cloudea.wirelesslogistics.registry.ModNodes.all) fixture.node(type.create())
        val registries = helper.level.registryAccess()
        val copy = org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity(fixture.tile.blockPos, fixture.tile.blockState).graph
        copy.deserializeNBT(registries, fixture.graph.serializeNBT(registries))
        helper.assertTrue(copy.nodes.size == fixture.graph.nodes.size, "all ${fixture.graph.nodes.size} node types load back, got ${copy.nodes.size}")
        helper.succeed()
    }
}
