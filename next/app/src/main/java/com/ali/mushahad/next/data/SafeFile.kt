package com.ali.mushahad.next.data

import java.io.File

/**
 * Small files that must not be lost: each save keeps the one before it as «.bak»,
 * and a file that turns out damaged is read from there instead of starting empty.
 */
object SafeFile {
    fun write(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        if (f.length() > 2) f.renameTo(bak(f)) // «[]» isn't worth keeping
        tmp.renameTo(f)
    }

    /** null = there's nothing saved (or both copies are damaged). */
    fun <T : Any> read(f: File, parse: (String) -> T): T? {
        for (x in listOf(f, bak(f))) {
            if (!x.exists()) continue
            try { return parse(x.readText()) } catch (_: Exception) { }
        }
        return null
    }

    private fun bak(f: File) = File(f.parentFile, f.name + ".bak")
}
