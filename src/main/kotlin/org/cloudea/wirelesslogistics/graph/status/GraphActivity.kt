package org.cloudea.wirelesslogistics.graph.status

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap

/**
 * What a graph did since the last status (see [org.cloudea.wirelesslogistics.network.packet.GraphStatusPacket]):
 * events per link and per node, and how much each node moved (items, mB or FE). Only recorded while somebody has
 * the editor open, a graph without viewers has no recorder and pays nothing.
 */
class GraphActivity {
    val links = Int2IntOpenHashMap()
    val events = Int2IntOpenHashMap()
    val moved = Int2LongOpenHashMap()

    fun link(linkId: Int, nodeId: Int) {
        links.addTo(linkId, 1)
        events.addTo(nodeId, 1)
    }

    fun moved(nodeId: Int, amount: Int) {
        if (amount > 0) moved.addTo(nodeId, amount.toLong())
    }

    fun clear() {
        links.clear()
        events.clear()
        moved.clear()
    }
}
