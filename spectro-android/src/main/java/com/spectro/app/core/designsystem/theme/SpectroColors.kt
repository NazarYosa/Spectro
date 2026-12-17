package com.spectro.app.core.designsystem.theme

// Compose state and runtime
import androidx.compose.runtime.Immutable
// UI styling and utilities
import androidx.compose.ui.graphics.Color

// Colors that depend on the theme but are not part of the Material color scheme
@Immutable
data class SpectroColors(
    // Text and icons over images and gradients
    val onMedia: Color,
    // Dark fade under text over images
    val mediaScrim: Color,
    // Filled accent controls, darker than the accent so the white text stays readable
    val accentFill: Color,
    val onAccentFill: Color,
    // Surface for bars and sheets that sit above the background
    val elevated: Color,
    // Top bar of the Google sign in page, over the cutout and with the back button
    val loginBar: Color,
    // Background of the bottom navigation bar and of the side rail
    val navBar: Color,
    // Base of the mini player, which sits over the content and keeps its own color
    val miniPlayer: Color,
    // Round play button over a cover, and the dark that fades over the covers of the speed dial
    val playButton: Color,
    val tileScrim: Color,
    // Ring of the song progress around the cover of the mini player, its track, and the cover shown while there is no picture
    val playerRing: Color,
    val playerRingTrack: Color,
    val coverPlaceholder: Color,
    // Cyan of the expanded player, the red of a liked song, and the shadow under text over pictures
    val playerAccent: Color,
    val playerLiked: Color,
    val textShadow: Color,
    // Camera that marks the cover of a video
    val videoBadge: Color,
    // Push pin that marks what is pinned to the speed dial
    val pinBadge: Color,
    // Background of the filter chips and of the search field, a step apart from the surfaces so it shows over the glow
    val chip: Color,
    // Veil of the filters of the Home, faint so the glow shows through, white glass on the light theme
    val filterChip: Color,
    // Veil of the cards of the menus, a faint step of the text color over the sheet
    val menuCard: Color,
    // An item of a chart that went up
    val chartUp: Color,
    // Highlight color for badges and primary accents
    val host: Color,
    // How well the device reaches the internet, well and badly, none is the error color of the scheme
    val connectionGood: Color,
    val connectionWeak: Color,
    // How much of an episode was heard
    val episodeProgress: Color,
    // Loading placeholders and the light that sweeps over them
    val skeleton: Color,
    val skeletonHighlight: Color,
    // Icon of an unselected navigation item
    val navUnselected: Color,
    // Icon and name of the selected navigation item
    val navSelected: Color,
    // Soft glow at the top of full screens, blending from one side to the other
    val glowStart: Color,
    val glowEnd: Color,
    // Brand gradient from blue to violet to red, on the profile ring
    val gradientStart: Color,
    val gradientMiddle: Color,
    val gradientEnd: Color,
    // Main buttons, blue fading to a darker blue
    val buttonStart: Color,
    val buttonEnd: Color
)

// Extra colors of the dark theme (Spatial Obsidian & Prism Glass: Electric Cyan, Prism Indigo, Coral Rose)
val DarkSpectroColors = SpectroColors(
    onMedia = OnFilled,
    mediaScrim = Color(0xCC07080D),
    accentFill = Color(0xFF182235),
    onAccentFill = OnFilled,
    elevated = Color(0xFF121624),
    playButton = Color(0xB307080D),
    tileScrim = Color(0xFF07080D),
    playerRing = Color(0xFF22D3EE),
    playerRingTrack = Color(0x26F8FAFC),
    coverPlaceholder = Color(0xFF141928),
    playerAccent = Color(0xFF22D3EE),
    playerLiked = Color(0xFFFB7185),
    textShadow = Color(0xFF000000),
    videoBadge = Color(0xFF818CF8),
    pinBadge = Color(0xFF22D3EE),
    loginBar = Color(0xFF0B0E17),
    navBar = Color(0xE6101422),
    miniPlayer = Color(0xEB151A2B),
    chip = Color(0xFF1B2236),
    filterChip = Color(0xB3171D2E),
    menuCard = Color(0xFF141928),
    chartUp = Color(0xFF22D3EE),
    host = Color(0xFFFBBF24),
    connectionGood = Color(0xFF10B981),
    connectionWeak = Color(0xFFFBBF24),
    episodeProgress = Color(0xFF22D3EE),
    skeleton = Color(0xFF1A2033),
    skeletonHighlight = Color(0xFF2B3554),
    navUnselected = Color(0xFF8E9BB0),
    navSelected = Color(0xFF22D3EE),
    glowStart = Color(0x2422D3EE),
    glowEnd = Color(0x22818CF8),
    gradientStart = Color(0xFF22D3EE),
    gradientMiddle = Color(0xFF818CF8),
    gradientEnd = Color(0xFFFB7185),
    buttonStart = Color(0xFF22D3EE),
    buttonEnd = Color(0xFF6366F1)
)

// Extra colors of the light theme
val LightSpectroColors = SpectroColors(
    onMedia = OnFilled,
    mediaScrim = Color(0x990F172A),
    accentFill = LightAccent,
    onAccentFill = OnFilled,
    elevated = Color(0xFFFFFFFF),
    playButton = Color(0x990F172A),
    tileScrim = Color(0xFF0F172A),
    playerRing = Color(0xFF0891B2),
    playerRingTrack = Color(0x1A0F172A),
    coverPlaceholder = Color(0xFFE2E8F0),
    playerAccent = Color(0xFF0891B2),
    playerLiked = Color(0xFFE11D48),
    textShadow = Color(0xFF000000),
    videoBadge = Color(0xFF4F46E5),
    pinBadge = Color(0xFF0891B2),
    loginBar = Color(0xFFFFFFFF),
    navBar = Color(0xF2FFFFFF),
    miniPlayer = Color(0xF5FFFFFF),
    chip = Color(0xFFE2E8F0),
    filterChip = Color(0xCCFFFFFF),
    menuCard = Color(0x0D0F172A),
    chartUp = Color(0xFF0891B2),
    host = Color(0xFFD97706),
    connectionGood = Color(0xFF059669),
    connectionWeak = Color(0xFFD97706),
    episodeProgress = Color(0xFF0891B2),
    skeleton = Color(0xFFD8DFEC),
    skeletonHighlight = Color(0xFFF1F5F9),
    navUnselected = Color(0xFF64748B),
    navSelected = Color(0xFF0891B2),
    glowStart = Color(0x180891B2),
    glowEnd = Color(0x164F46E5),
    gradientStart = Color(0xFF0891B2),
    gradientMiddle = Color(0xFF4F46E5),
    gradientEnd = Color(0xFFE11D48),
    buttonStart = Color(0xFF0891B2),
    buttonEnd = Color(0xFF4F46E5)
)
