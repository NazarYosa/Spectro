package com.spectro.app.core.navigation

// Compose animation and layouts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
// Material 3 components
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
// Compose state and runtime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
// UI styling and utilities
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
// Project resources
import com.spectro.app.core.designsystem.theme.SpectroMotion
import com.spectro.app.core.designsystem.theme.SpectroTheme

// Floating glass pill bar at the bottom with the main destinations
@Composable
fun SpectroNavBar(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val dimens = SpectroTheme.dimens
    val pillShape = RoundedCornerShape(28.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = NavBarDimens.GroupMaxWidth)
                .fillMaxWidth()
                .shadow(elevation = 16.dp, shape = pillShape, clip = false)
                .clip(pillShape)
                .background(SpectroTheme.colors.navBar)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), pillShape)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(dimens.spaceExtraSmall),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MainTab.entries.forEach { tab ->
                NavBarItem(
                    tab = tab,
                    selected = tab == selected,
                    onClick = { onSelect(tab) },
                    modifier = Modifier
                        .weight(1f)
                        .height(NavBarDimens.Height)
                )
            }
        }
    }
}

// Icon and name with an animated pill highlight when selected
@Composable
fun NavBarItem(
    tab: MainTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true
) {
    val tint by animateColorAsState(
        targetValue = if (selected) SpectroTheme.colors.navSelected else SpectroTheme.colors.navUnselected,
        animationSpec = tween(durationMillis = SpectroMotion.IconScaleMillis),
        label = "NavBarItemTint"
    )
    val pillBg by animateColorAsState(
        targetValue = if (selected) SpectroTheme.colors.navSelected.copy(alpha = 0.14f) else Color.Transparent,
        animationSpec = tween(durationMillis = SpectroMotion.IconScaleMillis),
        label = "NavBarItemBg"
    )
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.05f else SpectroMotion.UnselectedIconScale,
        animationSpec = tween(durationMillis = SpectroMotion.IconScaleMillis),
        label = "NavBarItemScale"
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(pillBg)
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = if (showLabel) null else stringResource(tab.labelRes),
            tint = tint,
            modifier = Modifier
                .size(NavBarDimens.IconSize)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
        )

        if (showLabel) {
            Text(
                text = stringResource(tab.labelRes),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
