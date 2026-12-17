package io.github.zolexx.rawi.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.fragment.app.FragmentActivity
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
