@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.chanflow.app

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.captionBarIgnoringVisibility
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.tappableElementIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Top inset for bars and text. A transparent status bar can report a zero
 * status-bar inset while the clock and camera cutout are still drawn over the
 * window, so this reserves the bar's space even when the system marks it hidden.
 */
@Composable
internal fun Modifier.safeTop(): Modifier = windowInsetsPadding(
    WindowInsets.statusBarsIgnoringVisibility
        .union(WindowInsets.displayCutout)
        .union(WindowInsets.captionBarIgnoringVisibility)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
)

/** Bottom inset for the navigation bar, the gesture handle, the cutout, and the keyboard. */
@Composable
internal fun Modifier.safeBottom(): Modifier = windowInsetsPadding(
    WindowInsets.navigationBarsIgnoringVisibility
        .union(WindowInsets.displayCutout)
        .union(WindowInsets.captionBarIgnoringVisibility)
        .union(WindowInsets.tappableElementIgnoringVisibility)
        .union(WindowInsets.mandatorySystemGestures.only(WindowInsetsSides.Bottom))
        .union(WindowInsets.ime)
        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
)

@Composable
internal fun Modifier.safeControls(): Modifier = safeTop().safeBottom()
