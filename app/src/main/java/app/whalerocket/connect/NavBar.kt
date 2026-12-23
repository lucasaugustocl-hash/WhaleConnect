package app.whalerocket.connect

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Borda do item ativo: os mesmos tons da barra lateral do PC, por tema. */
private fun activeBorder(themeId: String): Color = when (themeId) {
    "futuristic" -> Color.White.copy(alpha = 0.35f)
    "ocean" -> Color(0xFF38BDF8).copy(alpha = 0.35f)
    "light" -> Color(0xFF059669).copy(alpha = 0.25f)
    else -> Color.White.copy(alpha = 0.12f)
}

/**
 * Barra inferior no estilo da barra lateral do PC: ilha flutuante, borda fina e
 * uma pílula que desliza até o item ativo.
 */
@Composable
fun WcNavBar(selected: Tab, onSelect: (Tab) -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            Modifier.widthIn(max = 560.dp).fillMaxWidth()
                .shadow(12.dp, shape)
                .clip(shape)
                .background(WcColors.Card)
                .border(1.dp, WcColors.Stroke, shape)
                .padding(5.dp),
        ) {
            val tabs = Tab.values()
            val itemWidth = maxWidth / tabs.size
            val pillX by animateDpAsState(
                targetValue = itemWidth * selected.ordinal,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                label = "pilula",
            )
            val pill = RoundedCornerShape(13.dp)
            Box(
                Modifier.offset(x = pillX).width(itemWidth).height(56.dp)
                    .clip(pill)
                    .background(WcColors.Subtle)
                    .border(1.dp, activeBorder(WcColors.current.id), pill),
            )
            Row(Modifier.fillMaxWidth().height(56.dp)) {
                tabs.forEach { tab ->
                    val active = tab == selected
                    val iconTint by animateColorAsState(
                        targetValue = if (active) WcColors.AccentText else WcColors.Muted,
                        animationSpec = tween(180),
                        label = "navIconTint",
                    )
                    val labelTint by animateColorAsState(
                        targetValue = if (active) WcColors.Text else WcColors.Muted,
                        animationSpec = tween(180),
                        label = "navLabelTint",
                    )
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(pill)
                            .selectable(selected = active, role = Role.Tab, onClick = { onSelect(tab) }),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            tab.icon.icon(strong = active),
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(21.dp),
                        )
                        Text(
                            tab.label,
                            color = labelTint,
                            fontSize = 10.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp),
                        )
                    }
                }
            }
        }
    }
}
