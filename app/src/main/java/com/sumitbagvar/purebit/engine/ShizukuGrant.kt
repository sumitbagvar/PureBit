package com.sumitbagvar.purebit.engine

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import rikka.shizuku.Shizuku

/** Uses Shizuku once, on the phone itself, to grant what would otherwise need a computer. */
object ShizukuGrant {

    enum class Step { NOT_INSTALLED, NOT_RUNNING, NOT_ALLOWED, READY, DONE }

    fun step(c: Context): Step = when {
        EverywhereService.hasShizukuGrant(c) -> Step.DONE
        runCatching { c.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0) }.isFailure -> Step.NOT_INSTALLED
        !runCatching { Shizuku.pingBinder() }.getOrDefault(false) -> Step.NOT_RUNNING
        runCatching { Shizuku.checkSelfPermission() }.getOrDefault(-1) != PackageManager.PERMISSION_GRANTED -> Step.NOT_ALLOWED
        else -> Step.READY
    }

    fun ask() {
        runCatching { Shizuku.requestPermission(7) }
    }

    /** Blocking; call off the main thread. */
    fun grant(c: Context): Boolean {
        run("pm", "grant", c.packageName, "android.permission.DUMP")
        // Also spares the "start recording?" question every time.
        run("appops", "set", c.packageName, "PROJECT_MEDIA", "allow")
        return EverywhereService.hasShizukuGrant(c)
    }

    private fun run(vararg command: String) = try {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        ).apply { isAccessible = true }
        (m.invoke(null, command, null, null) as Process).waitFor()
    } catch (e: Exception) {
        Log.w("PureBit", "shizuku: $e")
        -1
    }
}
