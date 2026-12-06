package com.kinetism.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kinetism.ui.theme.AtkinsonNext
import com.kinetism.ui.theme.Kin

/** One destination of a [KinTabBar]. [badge] shows a count (unread messages) when above zero. */
@Immutable
data class TabItem(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val badge: Int = 0,
)

private val TabLabel = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp)

/**
 * The bottom tab bar (DESIGN.md): on the canvas under a hairline, the chosen tab in teal on a
 * tinted pill, the others muted. Every tab has an icon and a word.
 */
@Composable
fun KinTabBar(
    items: List<TabItem>,
    selected: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = Kin.palette
    val indicator = palette.primary.copy(alpha = palette.tint).compositeOver(palette.canvas)
    Column(modifier) {
        HorizontalDivider(color = palette.hairline)
        NavigationBar(containerColor = palette.canvas, contentColor = palette.muted, tonalElevation = 0.dp) {
            for (item in items) {
                NavigationBarItem(
                    selected = item.key == selected,
                    onClick = { onSelect(item.key) },
                    icon = {
                        Box {
                            Icon(item.icon, contentDescription = null, modifier = Modifier.size(24.dp))
                            if (item.badge > 0) CountBadge(item.badge, Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-6).dp))
                        }
                    },
                    label = { Text(item.label, style = TabLabel) },
                    modifier = Modifier.semantics { if (item.badge > 0) contentDescription = "${item.label}, ${item.badge} unread" },
                    colors =
                    NavigationBarItemDefaults.colors(
                        selectedIconColor = palette.primary,
                        selectedTextColor = palette.primary,
                        indicatorColor = indicator,
                        unselectedIconColor = palette.muted,
                        unselectedTextColor = palette.muted,
                    ),
                )
            }
        }
    }
}

/** A small count on the attention colour (unread messages). Decorative: its owner says the count. */
@Composable
fun CountBadge(
    count: Int,
    modifier: Modifier = Modifier,
) {
    val palette = Kin.palette
    val onAttention = if (palette.isDark) Color(0xFF1A0E00) else Color.White
    Box(
        modifier
            .heightIn(min = 20.dp)
            .widthIn(min = 20.dp)
            .background(palette.attention, RoundedCornerShape(10.dp))
            .padding(horizontal = 5.dp)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(if (count > 9) "9+" else count.toString(), color = onAttention, style = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 14.sp))
    }
}

/**
 * Round 44 dp header button on the raised surface (the bell). The touch area is the full 48 dp
 * minimum; [badge] counts unread items and is part of [contentDescription]'s owner text.
 */
@Composable
fun RoundIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: Int = 0,
) {
    Box(modifier) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(44.dp).semantics { this.contentDescription = contentDescription },
            shape = CircleShape,
            color = Kin.SurfaceHi,
            contentColor = Kin.Text,
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp)) }
        }
        if (badge > 0) CountBadge(badge, Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp))
    }
}

/** A person's initial in a raised circle, in teal; tappable when [onClick] is set. */
@Composable
fun Avatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    onClick: (() -> Unit)? = null,
    contentDescription: String? = null,
) {
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    val style = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = if (size < 44.dp) 16.sp else 18.sp)
    val described = Modifier.semantics { contentDescription?.let { this.contentDescription = it } }
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier.size(size).then(described), shape = CircleShape, color = Kin.SurfaceHi, contentColor = Kin.Accent) {
            Box(contentAlignment = Alignment.Center) { Text(initial, style = style, textAlign = TextAlign.Center) }
        }
    } else {
        Box(
            modifier.size(size).background(Kin.SurfaceHi, CircleShape).then(if (contentDescription == null) Modifier.clearAndSetSemantics {} else described),
            contentAlignment = Alignment.Center,
        ) {
            Text(initial, style = style, color = Kin.Accent, textAlign = TextAlign.Center)
        }
    }
}

/**
 * A row of mutually exclusive choices on a raised track (Week · Month · All): the chosen one
 * sits on a surface pill. At least 48 dp tall to tap. [marked] options carry a small dot after
 * their word (the affected arm); [describe] gives the words a screen reader hears instead.
 */
@Composable
fun <T> SegmentedTabs(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    marked: (T) -> Boolean = { false },
    describe: ((T) -> String)? = null,
) {
    val palette = Kin.palette
    Row(
        modifier
            .fillMaxWidth()
            .background(palette.raised, RoundedCornerShape(24.dp))
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (option in options) {
            val on = option == selected
            Row(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .then(if (on) Modifier.background(palette.surface).border(1.dp, palette.hairline, RoundedCornerShape(20.dp)) else Modifier)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(option) })
                    .then(if (describe != null) Modifier.semantics { contentDescription = describe(option) } else Modifier),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label(option),
                    color = if (on) palette.text else palette.muted,
                    style = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp),
                )
                if (marked(option)) {
                    Box(Modifier.padding(start = 6.dp).size(7.dp).background(if (on) palette.text else palette.muted, CircleShape))
                }
            }
        }
    }
}
