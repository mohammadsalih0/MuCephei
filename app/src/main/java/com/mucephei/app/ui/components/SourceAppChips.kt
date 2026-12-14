package com.mucephei.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.util.ShareSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One round button for an app that notes were shared from. Tapping it filters Capsule to that app's notes. */
@Composable
fun SourceAppChip(pkg: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val label = remember(pkg) { ShareSource.label(context, pkg) }
    val icon by produceState<ImageBitmap?>(initialValue = null, pkg) {
        value = withContext(Dispatchers.IO) { ShareSource.loadIcon(context, pkg) }
    }
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (selected) 0.22f else 0.10f))
            .border(if (selected) 1.5.dp else 0.75.dp, if (selected) primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f), CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Notes shared from $label" },
        contentAlignment = Alignment.Center
    ) {
        val bmp = icon
        if (bmp != null) {
            Image(bitmap = bmp, contentDescription = null, modifier = Modifier.size(if (selected) 17.dp else 20.dp).clip(CircleShape))
        } else {
            Text(
                text = label.take(1).uppercase(),
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun SourceAppChipPreview() {
    SourceAppChip(
        pkg = "Preview",
        selected = true,
        onClick = {}
    )
}
