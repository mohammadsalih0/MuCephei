package com.mucephei.app.ui.dialogs

import com.mucephei.app.ui.components.GlassPanel
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mucephei.app.theme.AppLauncherIcon
import com.mucephei.app.theme.GarnetStarExplorer
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.theme.MuCepheiStarAnimation
import com.mucephei.app.theme.sketchyBorder

/**
 * Serene "About" Dialog for MuCephei:
 * - App version & official GitHub repository link
 * - A living, animated portrait of Mu Cephei (the Garnet Star) drawn entirely in Compose
 * - Calm description paragraph
 * - Italic dedication pinned at the bottom, always visible
 */

@Composable
fun AboutDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    // Read once, not on every recomposition.
    val appVersion = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }

    var showExplorer by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { shown = true }
    val linkOpener = com.mucephei.app.ui.components.LocalLinkOpener.current
    val garnetBrush = Brush.horizontalGradient(listOf(Color(0xFFFFB38A), Color(0xFFE5502F), Color(0xFFFFC46B)))

    // The full-screen star is only built when asked for: it draws every frame and is heavy.
    if (showExplorer) {
        GarnetStarExplorer(onClose = { showExplorer = false })
    }

    Dialog(onDismissRequest = onDismiss) {
        com.mucephei.app.util.HideStatusBarInDialog()
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(tween(550)) + scaleIn(initialScale = 0.94f, animationSpec = tween(550))
        ) {
            GlassPanel(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Only this part scrolls. The dedication below sits outside it, so it is always on screen.
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .padding(start = 20.dp, end = 20.dp, top = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Dialog Header with Garnet Star Emblem
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AppLauncherIcon(size = 40.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "MuCephei",
                                        style = HandwritingTypography.headlineMedium.copy(brush = garnetBrush)
                                    )
                                    Text(
                                        text = "Version $appVersion",
                                        style = HandwritingTypography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                }
                            }

                            IconButton(onClick = onDismiss) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close",
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // GitHub Repository Link Button
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                                .clickable {
                                    try {
                                        val intent = Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://github.com/mohammadsalih0/MuCephei")
                                        )
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        e.printStackTrace()
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Code,
                                contentDescription = "GitHub Repository",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "https://github.com/mohammadsalih0/MuCephei",
                                style = HandwritingTypography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Living portrait of Mu Cephei (replaces the old photograph)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .border(1.5.dp, garnetBrush, RoundedCornerShape(18.dp))
                                .clickable { showExplorer = true }
                        ) {
                            // Holds still while the full-screen explorer is open on top of it.
                            MuCepheiStarAnimation(modifier = Modifier.fillMaxSize(), animate = !showExplorer)
                            Text(
                                text = "Tap to explore \u2726",
                                style = HandwritingTypography.labelSmall,
                                color = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.40f))
                                    .border(1.dp, Color(0xFFFFB38A).copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(start = 14.dp, bottom = 10.dp)
                            ) {
                                Text(
                                    text = "\u03BC Cephei",
                                    style = HandwritingTypography.titleSmall,
                                    color = Color.White.copy(alpha = 0.92f)
                                )
                                Text(
                                    text = "Herschel's Garnet Star \u00B7 red supergiant",
                                    style = HandwritingTypography.labelSmall,
                                    color = Color.White.copy(alpha = 0.65f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Gradient rule with a small star in the middle
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Box(modifier = Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFFF8F6B).copy(alpha = 0.6f)))))
                            Text("  \u2726  ", style = HandwritingTypography.labelMedium, color = Color(0xFFFFB38A))
                            Box(modifier = Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(listOf(Color(0xFFFF8F6B).copy(alpha = 0.6f), Color.Transparent))))
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "Mu Cephei, Herschel's Garnet Star, is a red supergiant in the constellation Cepheus and one of the " +
                                    "largest stars we know. In 1783 William Herschel described it as \u201Ca very fine deep garnet colour\u201D, " +
                                    "and the name stayed. It swells and fades over months, a slow, quiet heartbeat against the dark of space. " +
                                    "This app carries its name as a small promise: warm, steady, and made to last.",
                            style = HandwritingTypography.bodyMedium.copy(
                                lineHeight = 22.sp,
                                textAlign = TextAlign.Center
                            ),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // Coordinates: a link that opens the star in the WorldWide Telescope, inside Oasis
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFFFF8F6B).copy(alpha = 0.10f))
                                .border(1.dp, Color(0xFFFF8F6B).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .clickable {
                                    com.mucephei.app.ui.components.openLink(
                                        context, linkOpener,
                                        "https://worldwidetelescope.org/webclient/#/place=19.262&ra=21.72500&dec=58.78000&fov=0.23438"
                                    )
                                    onDismiss()
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text("\u2726", color = Color(0xFFFFB38A), style = HandwritingTypography.labelLarge)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "RA 21h 43m 30.5s  \u00B7  Dec +58\u00B0 46\u2032 48\u2033",
                                    style = HandwritingTypography.labelMedium.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline),
                                    color = Color(0xFFFFB38A)
                                )
                                Text(
                                    text = "Open in the WorldWide Telescope",
                                    style = HandwritingTypography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Same coordinates, opened in Cosmoscope (the sky atlas) through its own link format:
                        // cosmoscope://sky?ra=<degrees>&dec=<degrees>&fov=<degrees>&survey=<dss2|desi|decaps>&name=<label>
                        // RA 21h 43m 30.46s = 325.8769 degrees; Dec +58 46 48.2 = +58.7801 degrees (ICRS J2000).
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFFFF8F6B).copy(alpha = 0.10f))
                                .border(1.dp, Color(0xFFFF8F6B).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .clickable {
                                    val opened = com.mucephei.app.link.CosmoscopeLinks.openSky(
                                        context,
                                        com.mucephei.app.link.CosmoscopeLinks.skyUri(
                                            raDeg = 325.8769, decDeg = 58.7801, fovDeg = 1.5, survey = "dss2", name = "Mu Cephei"
                                        )
                                    )
                                    if (opened) onDismiss()
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text("\u2726", color = Color(0xFFFFB38A), style = HandwritingTypography.labelLarge)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Open in Cosmoscope",
                                    style = HandwritingTypography.labelMedium.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline),
                                    color = Color(0xFFFFB38A)
                                )
                                Text(
                                    text = "Same place, in the sky atlas",
                                    style = HandwritingTypography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    // Pinned dedication: always visible at the bottom of the dialog, no scrolling needed.
                    Text(
                        text = "for Ushiro no Shoumen Daare",
                        style = HandwritingTypography.bodyLarge.copy(
                            fontStyle = FontStyle.Italic,
                            fontSize = 11.sp,
                            letterSpacing = 1.sp,
                            textAlign = TextAlign.Center
                        ),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.80f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp)
                    )
                }
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun AboutDialogPreview() {
    AboutDialog(onDismiss = {})
}