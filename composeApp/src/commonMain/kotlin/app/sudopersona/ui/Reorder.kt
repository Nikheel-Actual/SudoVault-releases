package app.sudopersona.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.sudopersona.platform.Platform

/** How you pick up a row of a [ReorderableColumn] to move it. */
enum class DragFrom {
    /** By the ⠿ handle in the row (for rows that have their own buttons and boxes). */
    HANDLE,

    /**
     * By the whole row (small rows like the side bar). Clicks still work, because a drag only starts
     * once the pointer moves. On phones it starts after you press and hold, so swiping still scrolls.
     */
    ROW,
}

/**
 * A column whose rows you can drag into a new order (with a mouse or a finger).
 * [content] gets the row and a ready-made drag handle to put in it (not used with [DragFrom.ROW]).
 * [onReorder] runs once with the new order when you let go.
 */
@Composable
fun <T> ReorderableColumn(
    items: List<T>,
    key: (T) -> Any,
    onReorder: (List<T>) -> Unit,
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    dragFrom: DragFrom = DragFrom.HANDLE,
    content: @Composable (item: T, handle: @Composable () -> Unit) -> Unit,
) {
    var order by remember(items) { mutableStateOf(items) }
    var dragging by remember { mutableStateOf<Any?>(null) }
    var offset by remember { mutableStateOf(0f) }
    val heights = remember { mutableStateMapOf<Any, Int>() }
    val gapPx = with(LocalDensity.current) { spacing.toPx() }
    val latestItems by rememberUpdatedState(items)
    val latestOnReorder by rememberUpdatedState(onReorder)
    val touch = Platform.deviceKind.clientId == "mobile"

    /** Dragging for row [k]. Mouse and handle drags start right away; whole-row drags on phones need a press and hold. */
    fun Modifier.dragGestures(k: Any, longPress: Boolean): Modifier = pointerInput(k, longPress) {
        val start: (Offset) -> Unit = {
            dragging = k
            offset = 0f
        }
        val end: () -> Unit = {
            dragging = null
            offset = 0f
            if (order.map(key) != latestItems.map(key)) latestOnReorder(order)
        }
        val cancel: () -> Unit = {
            dragging = null
            offset = 0f
            order = latestItems
        }
        val drag: (PointerInputChange, Offset) -> Unit = { change, amount ->
            change.consume()
            offset += amount.y
            val idx = order.indexOfFirst { key(it) == k }
            if (offset > 0 && idx in 0 until order.lastIndex) {
                val next = heights[key(order[idx + 1])] ?: 0
                if (offset > next / 2f) {
                    order = order.toMutableList().apply { add(idx + 1, removeAt(idx)) }
                    offset -= next + gapPx
                }
            } else if (offset < 0 && idx > 0) {
                val prev = heights[key(order[idx - 1])] ?: 0
                if (-offset > prev / 2f) {
                    order = order.toMutableList().apply { add(idx - 1, removeAt(idx)) }
                    offset += prev + gapPx
                }
            }
        }
        if (longPress) {
            detectDragGesturesAfterLongPress(onDragStart = start, onDragEnd = end, onDragCancel = cancel, onDrag = drag)
        } else {
            detectDragGestures(onDragStart = start, onDragEnd = end, onDragCancel = cancel, onDrag = drag)
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing)) {
        order.forEach { item ->
            val k = key(item)
            key(k) {
                val isDragged = dragging == k
                val handle: @Composable () -> Unit = {
                    if (dragFrom == DragFrom.HANDLE) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .semantics { contentDescription = "Drag to Reorder" }
                                .dragGestures(k, longPress = false),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("⠿", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Box(
                    Modifier
                        .onGloballyPositioned { heights[k] = it.size.height }
                        .then(if (dragFrom == DragFrom.ROW) Modifier.dragGestures(k, longPress = touch) else Modifier)
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragged) offset else 0f
                            shadowElevation = if (isDragged) 12f else 0f
                            alpha = if (isDragged) 0.95f else 1f
                        },
                ) { content(item, handle) }
            }
        }
    }
}

/**
 * A grid ([columns] in each row) whose boxes you can drag into a new order. With a mouse it starts
 * as soon as you move; on phones after you press and hold (so swiping still scrolls). Clicks still
 * work. The dragged box follows the pointer, and the others move out of the way.
 * [onReorder] runs once with the new order when you let go.
 */
@Composable
fun <T> ReorderableGrid(
    items: List<T>,
    key: (T) -> Any,
    columns: Int,
    onReorder: (List<T>) -> Unit,
    modifier: Modifier = Modifier,
    spacing: Dp = 16.dp,
    content: @Composable (item: T) -> Unit,
) {
    var order by remember(items) { mutableStateOf(items) }
    var dragging by remember { mutableStateOf<Any?>(null) }
    /** Where the dragged box was when the drag started, and how far the pointer has moved since. */
    var startAt by remember { mutableStateOf(Offset.Zero) }
    var moved by remember { mutableStateOf(Offset.Zero) }
    val bounds = remember { mutableStateMapOf<Any, Rect>() }
    /** Where the dragged box was just before its last swap (empty when not waiting for the boxes to be measured again). */
    var staleSlot by remember { mutableStateOf<Offset?>(null) }
    val latestItems by rememberUpdatedState(items)
    val latestOnReorder by rememberUpdatedState(onReorder)
    val touch = Platform.deviceKind.clientId == "mobile"

    fun Modifier.dragGestures(k: Any): Modifier = pointerInput(k) {
        val start: (Offset) -> Unit = {
            staleSlot = null
            dragging = k
            startAt = bounds[k]?.topLeft ?: Offset.Zero
            moved = Offset.Zero
        }
        val end: () -> Unit = {
            dragging = null
            moved = Offset.Zero
            if (order.map(key) != latestItems.map(key)) latestOnReorder(order)
        }
        val cancel: () -> Unit = {
            dragging = null
            moved = Offset.Zero
            order = latestItems
        }
        val drag: (PointerInputChange, Offset) -> Unit = { change, amount ->
            change.consume()
            moved += amount
            val slot = bounds[k]
            // After a swap, wait until the boxes are measured again, or old positions would swap them right back.
            if (slot != null && slot.topLeft != staleSlot) {
                staleSlot = null
                val center = startAt + moved + Offset(slot.width / 2, slot.height / 2)
                val target = order.indexOfFirst { key(it) != k && bounds[key(it)]?.contains(center) == true }
                if (target >= 0) {
                    val from = order.indexOfFirst { key(it) == k }
                    order = order.toMutableList().apply { add(target, removeAt(from)) }
                    staleSlot = slot.topLeft
                }
            }
        }
        if (touch) detectDragGesturesAfterLongPress(onDragStart = start, onDragEnd = end, onDragCancel = cancel, onDrag = drag)
        else detectDragGestures(onDragStart = start, onDragEnd = end, onDragCancel = cancel, onDrag = drag)
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing)) {
        order.chunked(columns.coerceAtLeast(1)).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                row.forEach { item ->
                    val k = key(item)
                    key(k) {
                        val isDragged = dragging == k
                        Box(
                            Modifier
                                .weight(1f)
                                // Measured before the drag is added, so this is the box's spot, not where it's drawn.
                                .onGloballyPositioned { bounds[k] = Rect(it.positionInRoot(), it.size.toSize()) }
                                .dragGestures(k)
                                .zIndex(if (isDragged) 1f else 0f)
                                .graphicsLayer {
                                    if (isDragged) {
                                        val slot = bounds[k]?.topLeft ?: startAt
                                        translationX = startAt.x + moved.x - slot.x
                                        translationY = startAt.y + moved.y - slot.y
                                    }
                                    shadowElevation = if (isDragged) 16f else 0f
                                    alpha = if (isDragged) 0.95f else 1f
                                },
                        ) { content(item) }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A little space after a handle at the start of a row. */
val HandlePad = Modifier.padding(end = 4.dp)
