/*
    Password Manager: Manages accounts given by user with encrypted password.
    Copyright (C) 2022-2026  Francesco Marras (2004marras@gmail.com)

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see https://www.gnu.org/licenses/gpl-3.0.html.
 */
package password.manager.app.base

import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.DosFileAttributeView
import java.util.concurrent.atomic.AtomicBoolean

/** Holds an operating-system file lock for the lifetime of the application. */
internal class SingleInstanceLock private constructor(
    private val channel: FileChannel,
    private val lock: FileLock
) : AutoCloseable {
    private val closed = AtomicBoolean()

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        channel.use { lock.release() }
    }

    companion object {
        /** Returns null when another process already holds the lock. */
        @JvmStatic
        fun tryAcquire(lockFile: Path): SingleInstanceLock? {
            val absoluteLockFile = lockFile.toAbsolutePath()
            absoluteLockFile.parent?.let { Files.createDirectories(it) }

            val channel = FileChannel.open(absoluteLockFile, CREATE, WRITE)
            var channelTransferred = false

            try {
                // Try setting the hidden attribute when the filesystem provider supports DOS attributes (by default on NTFS, FAT, etc.).
                // Support on Linux/macOS is not guaranteed, as far as I'm aware (though it actually works on some systems, for example on Debian 13 with ext4 and OpenJDK).
                try {
                    Files.getFileAttributeView(absoluteLockFile, DosFileAttributeView::class.java)
                        ?.setHidden(true)
                } catch (_: IOException) {
                    // If it fails whatever, too bad. Application will work just fine.
                }

                val fileLock = try {
                    channel.tryLock()
                } catch (_: OverlappingFileLockException) {
                    null
                }

                if (fileLock == null) return null

                val instanceLock = SingleInstanceLock(channel, fileLock)
                channelTransferred = true
                return instanceLock
            } finally {
                if (!channelTransferred) channel.close()
            }
        }
    }
}
