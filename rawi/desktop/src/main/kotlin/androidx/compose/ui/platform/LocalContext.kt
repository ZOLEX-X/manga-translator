package androidx.compose.ui.platform

import androidx.compose.runtime.staticCompositionLocalOf
import io.github.zolexx.rawi.Rawi

/** Android's LocalContext, for screens shared with the Android app: on the desktop it's the app. */
val LocalContext = staticCompositionLocalOf<android.content.Context> { Rawi.app }
