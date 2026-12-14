// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.CRC32

/** A large file found in shared storage. */
class BigFile(val file: File, val size: Long, val modified: Long, val type: FileType)

/** Files with exactly the same content. [files] is sorted oldest first: the oldest is the one to keep. */
class DupGroup(val size: Long, val files: List<File>) {
    /** Space that goes away when all but one copy are deleted. */
    val wasted: Long get() = size * (files.size - 1)
}

/**
 * Finders for the files a cleaner cannot guess: big files and duplicates. They only look, never delete;
 * the person picks what goes. Pure java.io, so they are unit tested on the JVM.
 */
object Files {
    private const val MAX_DEPTH = 24
    private const val MAX_VISITS = 1_000_000
    private const val SAMPLE = 32 * 1024

    private fun isLinkOrOdd(parentCanon: File, f: File): Boolean = Fs.isLink(parentCanon, f)

    /**
     * Walks [root] and calls [onFile] for every regular file. Symbolic links are skipped, and so is the
     * top-level Android folder (other apps' private data). [skipHidden] also skips folders starting with a dot.
     */
    private fun walk(
        root: File,
        skipHidden: Boolean,
        cancel: () -> Boolean,
        visited: (Int) -> Unit,
        onFile: (File) -> Unit,
    ) {
        var visits = 0
        val stack = ArrayList<Pair<File, Int>>()
        stack.add(root to 0)
        while (stack.isNotEmpty()) {
            if (cancel()) return
            val (dir, depth) = stack.removeAt(stack.size - 1)
            val canon = try {
                dir.canonicalFile
            } catch (_: IOException) {
                continue
            }
            val kids = dir.listFiles() ?: continue
            for (k in kids) {
                if (++visits > MAX_VISITS) return
                if (visits % 400 == 0) visited(visits)
                if (k.isDirectory) {
                    if (depth == 0 && k.name.equals("Android", ignoreCase = true)) continue
                    if (skipHidden && k.name.startsWith(".")) continue
                    if (depth < MAX_DEPTH && !isLinkOrOdd(canon, k)) stack.add(k to depth + 1)
                } else if (k.isFile) {
                    onFile(k)
                }
            }
        }
    }

    /** The [limit] biggest files of at least [minSize] bytes, biggest first. */
    fun big(root: File, minSize: Long, limit: Int, cancel: () -> Boolean, visited: (Int) -> Unit): List<BigFile> {
        val out = ArrayList<BigFile>()
        walk(root, false, cancel, visited) { f ->
            val len = f.length()
            if (len >= minSize && !f.name.startsWith(".trashed-")) out.add(BigFile(f, len, f.lastModified(), Rules.fileType(f.name)))
        }
        out.sortByDescending { it.size }
        return if (out.size > limit) ArrayList(out.subList(0, limit)) else out
    }

    /**
     * Groups of identical files of at least [minSize] bytes, the most wasteful first.
     * Same size, then same head/middle/tail checksum, then a full SHA-1 to be sure: two files are only
     * reported as copies when every byte matches.
     */
    fun duplicates(root: File, minSize: Long, limit: Int, cancel: () -> Boolean, visited: (Int) -> Unit): List<DupGroup> {
        val bySize = HashMap<Long, MutableList<File>>()
        walk(root, true, cancel, visited) { f ->
            val len = f.length()
            if (len >= minSize) bySize.getOrPut(len) { ArrayList() }.add(f)
        }
        val groups = ArrayList<DupGroup>()
        for ((size, same) in bySize) {
            if (same.size < 2) continue
            if (cancel()) return emptyList()
            val bySample = HashMap<Long, MutableList<File>>()
            for (f in same) {
                val s = sampleSum(f, size) ?: continue
                bySample.getOrPut(s) { ArrayList() }.add(f)
            }
            for (cand in bySample.values) {
                if (cand.size < 2) continue
                val byHash = HashMap<String, MutableList<File>>()
                for (f in cand) {
                    if (cancel()) return emptyList()
                    val h = fullHash(f, cancel) ?: continue
                    byHash.getOrPut(h) { ArrayList() }.add(f)
                }
                for (g in byHash.values) {
                    if (g.size >= 2) groups.add(DupGroup(size, g.sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.path })))
                }
            }
        }
        groups.sortByDescending { it.wasted }
        return if (groups.size > limit) ArrayList(groups.subList(0, limit)) else groups
    }

    /** CRC of the first, middle and last [SAMPLE] bytes. Cheap way to rule out most non-copies. */
    private fun sampleSum(f: File, size: Long): Long? = try {
        RandomAccessFile(f, "r").use { raf ->
            val crc = CRC32()
            val buf = ByteArray(SAMPLE)
            for (pos in longArrayOf(0L, (size / 2 - SAMPLE / 2).coerceAtLeast(0L), (size - SAMPLE).coerceAtLeast(0L))) {
                raf.seek(pos)
                val n = raf.read(buf)
                if (n > 0) crc.update(buf, 0, n)
            }
            crc.value
        }
    } catch (_: IOException) {
        null
    }

    private fun fullHash(f: File, cancel: () -> Boolean): String? = try {
        val md = MessageDigest.getInstance("SHA-1")
        f.inputStream().use { ins ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                if (cancel()) return null
                val n = ins.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (_: IOException) {
        null
    }
}
