package net.vanviegen.immichframe

import java.io.File

/**
 * Readies the frame to be unplugged where it can't power off by itself: with root (a `su` on the device), all
 * filesystems are synced and made read-only, so cutting the power can't corrupt them.
 */
object PowerOff {
    val available get() = System.getenv("PATH").orEmpty().split(':').any { File(it, "su").exists() }

    /** Throws with what went wrong where the filesystems could not all be made read-only. */
    fun halt() {
        // Commands go in on stdin, as the `su` flavours (AOSP's, Magisk's, SuperSU's) differ in their arguments.
        // Sysrq's emergency remount makes filesystems read-only even with files open for writing.
        val su = ProcessBuilder("su").redirectErrorStream(true).start()
        su.outputStream.bufferedWriter().use { it.write("sync && echo u > /proc/sysrq-trigger\n") }
        val out = su.inputStream.bufferedReader().readText().trim()
        if (su.waitFor() != 0) error(out.ifEmpty { "su failed (exit code ${su.exitValue()})" })
        // The kernel remounts in the background: wait until no block device is mounted writable.
        var writable = emptyList<String>()
        repeat(20) {
            writable = File("/proc/mounts").readLines().map { it.split(' ') }
                .filter { it[0].startsWith("/dev/block/") && "rw" in it[3].split(',') }.map { it[1] }
            if (writable.isEmpty()) return
            Thread.sleep(500)
        }
        error("Still writable: ${writable.joinToString()}")
    }
}
