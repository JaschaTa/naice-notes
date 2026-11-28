package com.jt.naicenotes.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jt.naicenotes.R
import com.jt.naicenotes.data.entity.Section
import com.jt.naicenotes.ui.theme.Brand

/** Wash behind every tile's glyph, as in the PWA's `.tile` (22% of the coral). */
private const val TILE_WASH_ALPHA = 0.22f

/**
 * A section's tile: its emoji, or its name's first letter in coral, on a ~22% wash of the brand
 * coral. One look for both, in every place a section is drawn (rail, header toggle, move picker,
 * section dialog, widget quick-add, voice review), so a section is recognised rather than read.
 * The home-screen widget draws the same thing in RemoteViews (`ClassicWidgetRenderer.renderTile`).
 *
 * [active] adds the rail's selection ring: a 1.5dp line of on-surface 2dp outside the tile, the
 * gap showing whatever is behind it. [shared] adds the person marker at the bottom-right, ringed
 * in [backdrop] so it reads as sitting on top of the tile.
 */
@Composable
fun SectionTile(
    section: Section,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    corner: Dp = 13.dp,
    emojiSize: TextUnit = 22.sp,
    letterSize: TextUnit = 16.sp,
    letterWeight: FontWeight = FontWeight.ExtraBold,
    active: Boolean = false,
    shared: Boolean = false,
    markerSize: Dp = 18.dp,
    backdrop: Color = MaterialTheme.colorScheme.surface,
) {
    val brand = Brand.colors
    val ring = MaterialTheme.colorScheme.onSurface
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (active) {
                    Modifier.drawBehind {
                        val stroke = 1.5.dp.toPx()
                        // Centre of the ring line: the 2dp gap plus half the line.
                        val out = 2.dp.toPx() + stroke / 2
                        drawRoundRect(
                            color = ring,
                            topLeft = Offset(-out, -out),
                            size = Size(this.size.width + 2 * out, this.size.height + 2 * out),
                            cornerRadius = CornerRadius(corner.toPx() + out),
                            style = Stroke(width = stroke),
                        )
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .background(brand.accent.copy(alpha = TILE_WASH_ALPHA)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = section.glyph,
                style = if (section.hasEmoji) {
                    TextStyle(fontSize = emojiSize)
                } else {
                    TextStyle(fontSize = letterSize, fontWeight = letterWeight)
                },
                color = if (section.hasEmoji) Color.Unspecified else brand.accentInk,
            )
        }
        if (shared) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = markerSize * 5 / 18, y = markerSize * 5 / 18)
                    .size(markerSize + 3.dp)
                    .clip(CircleShape)
                    .background(backdrop)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface)
                    .semantics { contentDescription = "Shared" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_people),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(markerSize * 11 / 18),
                )
            }
        }
    }
}

