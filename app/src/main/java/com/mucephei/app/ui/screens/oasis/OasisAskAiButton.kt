package com.mucephei.app.ui.screens.oasis

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.glassPill
import com.mucephei.app.ui.components.AppIcons
import com.mucephei.app.ui.components.glassAccent
import com.mucephei.app.ui.components.floatingBacking

/**
 * The floating "Ask AI" pill shown over a web page. Tapping it does exactly what the
 * "Ask AI about this page" menu item does; the caller supplies that as [onClick].
 *
 * Uses the shared [glassPill] look (frosted fill, rim light and glow in the wallpaper-derived
 * accent), which falls back to a flat tonal fill when Glassify is switched off.
 */
@Composable
fun OasisAskAiButton(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = glassAccent()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.85f),
        exit = fadeOut() + scaleOut(targetScale = 0.85f),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .height(46.dp)
                .floatingBacking(23.dp, alpha = 0.96f)
                .glassPill(cornerRadius = 23.dp, emphasis = 0.9f, tint = accent)
                .clip(RoundedCornerShape(23.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp)
        ) {
            Icon(
                imageVector = AppIcons.Sparkles,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Ask AI",
                style = HandwritingTypography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisAskAiButtonPreview() {
    OasisAskAiButton(
        visible = true,
        onClick = {}
    )
}
