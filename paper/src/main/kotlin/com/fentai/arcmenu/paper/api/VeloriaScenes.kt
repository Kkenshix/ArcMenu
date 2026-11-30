package com.fentai.arcmenu.paper.api

import com.fentai.arcmenu.api.*
import com.fentai.arcmenu.core.model.*
import com.fentai.arcmenu.paper.runtime.MenuSessions
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import java.util.UUID
import java.util.function.BiConsumer

/** ArcMenu runtime entry point for the Veloria Network integration. */
class VeloriaScenes internal constructor(private val api: ArcMenuApi, private val sessions: MenuSessions) {
    private val pending = mutableMapOf<UUID, BiConsumer<String, Array<Any>>>()
    private val modes = mutableSetOf<Boolean>()
    private val canvas = Canvas(450.0, 252.0, 140.0, 1.12)

    fun open(owner: Plugin, player: Player, scroll: Boolean, callback: BiConsumer<String, Array<Any>>): Boolean {
        val id = if (scroll) "veloria:scroll" else "veloria:screen"
        if (modes.add(scroll)) {
            val options = ArcMenuApplicationOptions.builder()
                .canvas(ArcMenuCanvas(canvas.width, canvas.height, canvas.pixelsPerBlock, canvas.distance))
                .captureMouseScroll(scroll).inheritCanvas(false).build()
            api.registerApplication(owner, id, options) { context ->
                val input = requireNotNull(pending[context.player.uniqueId])
                object : ArcMenuApplicationSession() {
                    override fun onSurfaceChanged(event: ArcMenuSurfaceEvent) = input.accept("surface", emptyArray())
                    override fun onPointerMove(event: ArcMenuPointerMoveEvent) {
                        val point = event.point
                        input.accept("move", arrayOf(point?.x ?: Double.NaN, point?.y?.unaryMinus() ?: Double.NaN))
                    }
                    override fun onActivate(event: ArcMenuActivateEvent) {
                        val point = event.point ?: return
                        input.accept("click", arrayOf(point.x, -point.y, event.button == ArcMenuPointerButton.LEFT, event.sneaking))
                    }
                    override fun onScroll(event: ArcMenuScrollEvent) {
                        val point = event.point
                        input.accept("scroll", arrayOf(event.steps, point?.x ?: 0.0, point?.y?.unaryMinus() ?: 0.0))
                    }
                    override fun onClose(event: ArcMenuApplicationCloseEvent) = input.accept("close", emptyArray())
                }
            }
        }
        pending[player.uniqueId] = callback
        return try {
            api.setPointerMode(player, ArcMenuPointerMode.MOUSE)
            api.openApplication(player, id, listOf())
        } finally {
            pending.remove(player.uniqueId)
        }
    }

    fun close(player: Player) {
        if (api.activeApplication(player)?.startsWith("veloria:") == true) sessions.closeAnimatedApplication(player)
    }

    fun pulse(player: Player, buttonId: String) = sessions.pulseApplication(player, buttonId)

    /** Each row carries id, x, y, depth, width, height, scale and a component/item/ARGB value. */
    fun present(player: Player, rows: List<Array<Any>>, transition: Boolean) {
        val elements = mutableListOf<VisualNode>()
        val labels = linkedMapOf<String, Component>()
        val items = linkedMapOf<String, ItemStack>()
        for (row in rows) {
            val id = row[0] as String
            val position = Vec3((row[1] as Number).toDouble(), -(row[2] as Number).toDouble(), (row[3] as Number).toDouble())
            val scale = (row[6] as Number).toDouble()
            val rotation = if (row.size >= 9) (row[8] as Number).toDouble() else 0.0
            val properties = NodeProperties(id, Transform(position, Vec3(z = rotation)))
            when (val value = row[7]) {
                is Component -> {
                    elements += TextNode(properties, "", scale * 8)
                    labels[id] = value
                }
                is ItemStack -> {
                    elements += ItemNode(NodeProperties(id, Transform(position, scaleX = scale * 140,
                        scaleY = scale * 140, scaleZ = scale * 140)), value.type.name)
                    items[id] = value
                }
                is Int -> elements += RectangleNode(properties, (row[4] as Number).toDouble(), (row[5] as Number).toDouble(), value)
            }
        }
        sessions.presentApplication(player, MenuDefinition("veloria-screen", canvas, elements, emptyList()), labels, items, transition)
    }
}
