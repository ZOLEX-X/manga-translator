package io.github.zolexx.rawi.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import eu.kanade.tachiyomi.source.preferenceKey
import io.github.zolexx.rawi.R
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.work.UpdateWorker

// What screens shared with the Windows app do differently per platform. The desktop module has a file
// with the same functions.

@Composable
fun rawiMark(): Painter = painterResource(R.drawable.ic_rawi_mark)

/** Shows hidden library lists, after a fingerprint or screen lock check when the phone has one. */
fun unlockHiddenLists(context: Context) {
    val activity = context as? FragmentActivity
    if (activity == null || !Auth.available(activity)) {
        Rawi.library.showHidden.value = true
    } else {
        Auth.authenticate(activity, "Show hidden lists") { Rawi.library.showHidden.value = true }
    }
}

fun checkForNewChapters(context: Context) = UpdateWorker.checkNow(context)

/** Holds a scrolling list. The PC build draws a scroll bar at its right edge; phones scroll by touch. */
@Composable
fun ScrollBox(state: LazyListState, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Box(modifier) { content() }

@Composable
fun ScrollBox(state: LazyGridState, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Box(modifier) { content() }

/** A sideways list. The PC build adds a scroll bar under it and turns it with the mouse wheel. */
@Composable
fun SideRow(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    spacing: Dp = 8.dp,
    content: LazyListScope.() -> Unit,
) = LazyRow(modifier, contentPadding = contentPadding, horizontalArrangement = Arrangement.spacedBy(spacing), content = content)

/** The cover size slider of the cover grids. Desktop only for now; phones keep the default size. */
@Composable fun CoverSizeControl() {}

/** A source's settings screen, filled in by its extension; values go to the source's own preferences. */
@android.annotation.SuppressLint("RestrictedApi")
fun sourcePreferenceScreen(context: Context, source: eu.kanade.tachiyomi.source.ConfigurableSource): androidx.preference.PreferenceScreen {
    val manager = androidx.preference.PreferenceManager(context)
    manager.sharedPreferencesName = source.preferenceKey()
    return manager.createPreferenceScreen(context).also(source::setupPreferenceScreen)
}

/** This device's name, shown on the other device after a sync. */
fun deviceName(): String = listOf(android.os.Build.MANUFACTURER, android.os.Build.MODEL)
    .distinct().joinToString(" ").replaceFirstChar { it.uppercase() }
