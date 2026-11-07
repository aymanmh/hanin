/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * Fallback light scheme derived from the icon masters (`docs/brand/`): navy `#1F2133` for
 * primary text/actions, warm cream surfaces, deep rose secondary and amber tertiary accents.
 * Dynamic color stays on for API 31+; these values are used only when it is disabled.
 */
private val FallbackLightColors =
    lightColorScheme(
        primary = Color(0xFF1F2133),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFE9B8),
        onPrimaryContainer = Color(0xFF2A1A00),
        inversePrimary = Color(0xFFF4B266),
        secondary = Color(0xFF6E3A45),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFBD9DF),
        onSecondaryContainer = Color(0xFF3A0B16),
        tertiary = Color(0xFF7A4B00),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFDDB3),
        onTertiaryContainer = Color(0xFF2A1800),
        background = Color(0xFFFFF8F2),
        onBackground = Color(0xFF1F2133),
        surface = Color(0xFFFFF8F2),
        onSurface = Color(0xFF1F2133),
        surfaceVariant = Color(0xFFF2E2CF),
        onSurfaceVariant = Color(0xFF4E4538),
        inverseSurface = Color(0xFF1F2133),
        inverseOnSurface = Color(0xFFF5E9DA),
        error = Color(0xFFB3261E),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFF9DEDC),
        onErrorContainer = Color(0xFF410E0B),
        outline = Color(0xFF6F6253),
        outlineVariant = Color(0xFF7A6A57),
        surfaceBright = Color(0xFFFFF8F2),
        surfaceDim = Color(0xFFE5D6C8),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFF3E9),
        surfaceContainer = Color(0xFFF8EADF),
        surfaceContainerHigh = Color(0xFFF2E3D5),
        surfaceContainerHighest = Color(0xFFEBDCCC),
    )

/**
 * Fallback dark scheme: the navy tile as the surface, light amber primary and light rose
 * secondary/tertiary. Dynamic color stays on for API 31+; these are the disabled-colour values.
 */
private val FallbackDarkColors =
    darkColorScheme(
        primary = Color(0xFFFFD88A),
        onPrimary = Color(0xFF3A2A00),
        primaryContainer = Color(0xFF5A4300),
        onPrimaryContainer = Color(0xFFFFE9B8),
        inversePrimary = Color(0xFF5A3E00),
        secondary = Color(0xFFE8B4BE),
        onSecondary = Color(0xFF4A1B25),
        secondaryContainer = Color(0xFF6B2A38),
        onSecondaryContainer = Color(0xFFFFD9E0),
        tertiary = Color(0xFFF4B266),
        onTertiary = Color(0xFF3D2600),
        tertiaryContainer = Color(0xFF5A3A00),
        onTertiaryContainer = Color(0xFFFFDDB3),
        background = Color(0xFF1F2133),
        onBackground = Color(0xFFF5E9DA),
        surface = Color(0xFF1F2133),
        onSurface = Color(0xFFF5E9DA),
        surfaceVariant = Color(0xFF3B3240),
        onSurfaceVariant = Color(0xFFDCC9B8),
        inverseSurface = Color(0xFFF5E9DA),
        inverseOnSurface = Color(0xFF1F2133),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFFB09C85),
        outlineVariant = Color(0xFF95836E),
        surfaceBright = Color(0xFF3A3B50),
        surfaceDim = Color(0xFF141521),
        surfaceContainerLowest = Color(0xFF151621),
        surfaceContainerLow = Color(0xFF1B1C2A),
        surfaceContainer = Color(0xFF252738),
        surfaceContainerHigh = Color(0xFF2B2D40),
        surfaceContainerHighest = Color(0xFF303246),
    )

@Composable
fun SemanticPhotoSearchTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme =
        when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val context = LocalContext.current
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }

            darkTheme -> {
                FallbackDarkColors
            }

            else -> {
                FallbackLightColors
            }
        }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
