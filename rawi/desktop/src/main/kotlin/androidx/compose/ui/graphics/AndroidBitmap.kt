package androidx.compose.ui.graphics

/** Android's Bitmap.asImageBitmap, for screens shared with the Android app. */
fun android.graphics.Bitmap.asImageBitmap(): ImageBitmap = image.toComposeImageBitmap()
