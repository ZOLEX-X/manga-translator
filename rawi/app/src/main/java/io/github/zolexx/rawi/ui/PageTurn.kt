package io.github.zolexx.rawi.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex

/*
 * Book-like page turns. The page on top turns about its spine (the left edge for left-to-right reading,
 * the right edge for manga) and uncovers the next page, which lies still underneath and darkens while covered.
 */

/**
 * One page of a book. [offset] is how far it has turned: 0 lying flat and shown, from 0 to 1 turning away,
 * 1 turned; from 0 to -1 it lies underneath the page that turns (as Compose pagers count pages).
 * In a pager, [inPager] cancels the pager's own slide so the pages stay stacked.
 */
fun Modifier.bookPage(offset: () -> Float, rtl: Boolean, inPager: Boolean = false): Modifier =
    graphicsLayer {
        val o = offset()
        val inPlay = o > -1f && o < 1f
        // Pages out of play keep the pager's place off screen, so they never catch a tap meant for the shown page.
        if (inPager && inPlay) translationX = (if (rtl) -o else o) * size.width
        alpha = if (inPlay) 1f else 0f
        if (o > 0f) {
            transformOrigin = TransformOrigin(if (rtl) 1f else 0f, 0.5f)
            // Away from the reader: turned towards the camera, a wide page would swell past the screen.
            rotationY = (if (rtl) -90f else 90f) * o
        }
    }
        .background(Color.Black)
        .drawWithContent {
            drawContent()
            val o = offset()
            val shade = if (o > 0f) o * 0.3f else (-o).coerceAtMost(1f) * 0.45f
            if (shade > 0f) drawRect(Color.Black.copy(alpha = shade))
        }

/** Keeps the page that is turning above the one underneath; give it to each page of a pager. */
fun Modifier.bookOrder(turning: Boolean): Modifier = zIndex(if (turning) 1f else 0f)

/**
 * Shows [page] and, when it changes, turns from the old page to it like a book: forward turns the old page
 * away, back brings the new page down over the old one. With [enabled] off, pages change without it.
 * [content] draws one page and gives the turn modifier to the box that turns: a box the size of the drawn
 * page, so it turns about the page's own edge.
 */
@Composable
fun PageTurn(page: Int, enabled: Boolean, rtl: Boolean, modifier: Modifier = Modifier, content: @Composable (page: Int, turn: Modifier) -> Unit) {
    var shown by remember { mutableIntStateOf(page) }
    var from by remember { mutableIntStateOf(page) }
    val turn = remember { Animatable(1f) }
    LaunchedEffect(page, enabled) {
        if (page == shown) return@LaunchedEffect
        // Back to the start before the pages swap, so the new page never shows for a frame too soon.
        if (enabled) turn.snapTo(0f)
        from = if (enabled) shown else page
        shown = page
        if (!enabled) return@LaunchedEffect
        turn.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
        from = shown
    }
    val forward = shown > from
    val turning = from != shown
    // The page that turns is drawn last, so it lies on top.
    val pages = when {
        !turning -> listOf(shown)
        forward -> listOf(shown, from)
        else -> listOf(from, shown)
    }
    Box(modifier) {
        for (p in pages) key(p) {
            val offset = {
                val t = turn.value
                when {
                    !turning -> 0f
                    forward -> if (p == from) t else t - 1f
                    else -> if (p == shown) 1f - t else -t
                }
            }
            content(p, Modifier.bookPage(offset, rtl))
        }
    }
}
