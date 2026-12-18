package it.uvd.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Visible keyboard focus: 2 dp ring in the accent colour. Put it BEFORE the focusable modifier. */
@Composable
fun Modifier.focusRing(shape: Shape): Modifier {
    var focused by remember { mutableStateOf(false) }
    val ring = Uvd.colors.ac
    return onFocusChanged { focused = it.hasFocus }
        .then(if (focused && FocusVisible.keyboard) Modifier.border(2.dp, ring, shape) else Modifier)
}

/** "Focus visible": the ring shows after keyboard navigation, never after a mouse click or a touch (it looked like a stray box). */
object FocusVisible { var keyboard by mutableStateOf(false) }

private val NAV_KEYS = setOf(Key.Tab, Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)

/** On the app root: a navigation key turns the ring on, any pointer press turns it off. */
fun Modifier.trackFocusVisible(): Modifier =
    onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown && it.key in NAV_KEYS) FocusVisible.keyboard = true; false }
        .pointerInput(Unit) {
            awaitPointerEventScope { while (true) { if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) FocusVisible.keyboard = false } }
        }

/** Focus target of the link field on Scarica; AppShell requests it on Ctrl+L. */
val LocalLinkFocus = staticCompositionLocalOf { FocusRequester() }

/** Screen readers announce changes of this node's text (row status, inline results). */
fun Modifier.live(): Modifier = semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }

/** Thin progress bar exposing "label" and its fraction to screen readers. */
@Composable
fun UvdBar(fraction: Float, label: String, modifier: Modifier = Modifier) {
    val c = Uvd.colors
    val f = fraction.coerceIn(0f, 1f)
    Box(
        modifier.fillMaxWidth().height(4.dp).clip(UvdShapes.pill).background(c.tr)
            .semantics { contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(f, 0f..1f) },
    ) { Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(c.ac)) }
}

/** Big filled call-to-action. The ring sits outside the fill (an accent ring on an accent fill would be invisible). */
@Composable
fun UvdPrimaryButton(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Uvd.colors
    Row(
        modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.5f).focusRing(UvdShapes.control).padding(3.dp)
            .heightIn(min = Uvd.metrics.primary).background(c.ac, UvdShapes.control)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = c.on)
        Text(text, style = UvdType.primaryButton, color = c.on)
    }
}

@Composable
fun UvdButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, tonal: Boolean = false,
    enabled: Boolean = true,
) {
    val c = Uvd.colors
    val shape = UvdShapes.control
    Row(
        modifier.alpha(if (enabled) 1f else 0.5f).heightIn(min = Uvd.metrics.button).focusRing(shape)
            .then(if (tonal) Modifier else Modifier.border(BorderStroke(1.dp, c.bi), shape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (tonal) Modifier.background(c.pc, shape) else Modifier)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = if (tonal) c.tx else c.ac)
        Text(text, style = UvdType.button, color = if (tonal) c.tx else c.ac)
    }
}

@Composable
fun UvdIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val size = Uvd.metrics.button
    Box(
        modifier.size(size).focusRing(UvdShapes.control).border(1.dp, Uvd.colors.bi, UvdShapes.control)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(16.dp), tint = Uvd.colors.ac) }
}

@Composable
fun UvdTextField(
    value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier,
    leading: ImageVector? = null, description: String = placeholder,
) {
    val c = Uvd.colors
    BasicTextField(
        value, onValueChange, singleLine = true,
        textStyle = UvdType.body.copy(color = c.tx), cursorBrush = SolidColor(c.tx),
        modifier = modifier.focusRing(UvdShapes.control).semantics { contentDescription = description },
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = Uvd.metrics.field)
                    .border(1.dp, c.bi, UvdShapes.control).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leading != null) Icon(leading, null, Modifier.size(18.dp), tint = c.mu)
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(placeholder, style = UvdType.body, color = c.mu, maxLines = 1)
                    inner()
                }
            }
        },
    )
}

/** Panel: one surface level, hairline border, no card-in-card. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = Uvd.colors
    Column(modifier.background(c.sf, UvdShapes.panel).border(1.dp, c.bd, UvdShapes.panel), content = content)
}

/** Drop-down list: a bordered field showing the choice, a menu with the options (value to label), optional [detail] second line per option. */
@Composable
internal fun Select(
    value: String, options: List<Pair<String, String>>, enabled: Boolean, description: String, modifier: Modifier, onSelect: (String) -> Unit,
    detail: (String) -> String? = { null },
) {
    val c = Uvd.colors
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.5f).heightIn(min = Uvd.metrics.field).focusRing(UvdShapes.control)
                .border(1.dp, c.bi, UvdShapes.control).clip(UvdShapes.control).testTag("select-$description")
                .clickable(enabled = enabled, role = Role.DropdownList) { open = true }
                .semantics { contentDescription = description; stateDescription = options.firstOrNull { it.first == value }?.second ?: value }.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(options.firstOrNull { it.first == value }?.second ?: value, Modifier.weight(1f), c.tx, style = UvdType.body)
            Icon(UvdIcons.ChevronDown, null, Modifier.size(18.dp), tint = c.mu)
        }
        DropdownMenu(open, { open = false }) {
            for ((v, label) in options) DropdownMenuItem({
                Column {
                    Text(label, style = UvdType.body, color = c.tx)
                    detail(v)?.takeIf { it.isNotEmpty() }?.let { Text(it, style = UvdType.secondary, color = c.mu) }
                }
            }, { onSelect(v); open = false })
        }
    }
}
