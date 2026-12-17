package com.spectro.app.core.navigation

// UI styling and utilities
import androidx.compose.ui.unit.dp

// Sizes of the floating pill navigation bar and of the side rail used in landscape
object NavBarDimens {
    // Height of the floating pill bar without the system bars
    val Height = 58.dp

    // Widest the group of items gets, so the icons stay together on wide screens
    val GroupMaxWidth = 380.dp

    // Size of the icon of an item when selected
    val IconSize = 20.dp

    // Width of the area with the icons, and of the whole rail when there is no camera cutout
    val RailIconAreaWidth = 64.dp
    val RailDefaultWidth = 72.dp

    // How much of the cutout the rail does not add to its width, tuned by eye on the old Spectro
    val RailCameraReduction = 16.dp

    // Height of each item and the space between them
    val RailItemHeight = 48.dp
    val RailItemSpacing = 4.dp

    // No inset
    val NoInset = 0.dp
}
