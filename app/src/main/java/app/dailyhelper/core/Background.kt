package app.dailyhelper.core

import android.os.Looper

/** Runs [block] on a background thread when called from the main thread, otherwise right away. */
fun offMain(block: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) Thread(block).start() else block()
}
