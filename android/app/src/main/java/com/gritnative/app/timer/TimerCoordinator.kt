package com.gritnative.app.timer

import android.content.Context
import android.util.Log
import com.gritnative.app.data.Store
import com.gritnative.app.data.StoreRepository

/** Keeps the foreground service and the fallback alarm in step with the store. */
object TimerCoordinator {
    private const val TAG = "GritTimer"

    fun sync(context: Context, store: Store = StoreRepository.currentStore) {
        val timer = store.timer
        val running = timer?.running == true
        // A paused session still needs the service while the floating bubble
        // is on screen, so its play button can resume it without reopening the app.
        val bubble = FloatingBubbleWindow.isWanted(context, store, StoreRepository.currentSettings)
        if (running || bubble) {
            runCatching { FocusTimerService.start(context) }
                .onFailure { Log.w(TAG, "Could not start the timer service", it) }
            if (running) AlarmScheduler.schedule(context, timer) else AlarmScheduler.cancel(context)
        } else {
            runCatching { FocusTimerService.stop(context) }
            AlarmScheduler.cancel(context)
        }
    }
}
