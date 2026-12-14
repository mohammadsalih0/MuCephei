package com.mucephei.app.ui.screens.oasis

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.glassPill
import com.mucephei.app.ui.components.floatingBacking
import com.mucephei.app.ui.components.glassAccent

/**
 * The open tabs as a row of glass chips sitting right above the bottom toolbar, so switching,
 * closing and opening tabs happens in the thumb zone instead of in a dialog at the top.
 */
@Composable
fun OasisTabStrip(
    tabs: List<BrowserTab>,
    activeTabId: String,
    onSelect: (BrowserTab) -> Unit,
    onClose: (BrowserTab) -> Unit,
    onNew: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = glassAccent()
    val state = rememberLazyListState()
    LaunchedEffect(activeTabId, tabs.size) {
        val i = tabs.indexOfFirst { it.id == activeTabId }
        if (i >= 0) state.animateScrollToItem(i)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        LazyRow(
            state = state,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            itemsIndexed(tabs, key = { _, t -> t.id }) { _, tab ->
                val active = tab.id == activeTabId
                val host = tab.url.removePrefix("https://").removePrefix("http://").removePrefix("www.").substringBefore('/')
                val label = when {
                    tab.url.isBlank() -> "Speed Dial"
                    tab.title.isNotBlank() && tab.title != "Web" -> tab.title
                    else -> host
                }
                val shape = RoundedCornerShape(16.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .width(136.dp)
                        .height(36.dp)
                        .floatingBacking(16.dp)
                        .glassPill(cornerRadius = 16.dp, emphasis = if (active) 0.9f else 0.3f, tint = accent)
                        .clip(shape)
                        .then(if (active) Modifier.border(1.5.dp, accent, shape) else Modifier)
                        .clickable { onSelect(tab) }
                        .padding(start = 12.dp, end = 4.dp)
                ) {
                    Text(
                        text = label,
                        style = HandwritingTypography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (active) 1f else 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    run {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onClose(tab) }
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Close tab",
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .floatingBacking(18.dp)
                .glassPill(cornerRadius = 18.dp, emphasis = 0.6f, tint = accent)
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onNew)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "New tab", tint = accent, modifier = Modifier.size(20.dp))
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisTabStripPreview() {
    OasisTabStrip(
        tabs = listOf(com.mucephei.app.ui.screens.oasis.BrowserTab(url = "https://example.com", title = "Example"), com.mucephei.app.ui.screens.oasis.BrowserTab()),
        activeTabId = "preview-id",
        onSelect = {},
        onClose = {},
        onNew = {}
    )
}
