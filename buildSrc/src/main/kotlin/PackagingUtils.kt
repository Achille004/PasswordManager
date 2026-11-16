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

import org.apache.tools.ant.taskdefs.condition.Os
import org.panteleyev.jpackage.ImageType
import org.panteleyev.jpackage.ImageType.*
import java.io.File

object PackagingUtils {
    val isWindows: Boolean = Os.isFamily(Os.FAMILY_WINDOWS)
    val isMac: Boolean = Os.isFamily(Os.FAMILY_MAC)
    val isUnix: Boolean = Os.isFamily(Os.FAMILY_UNIX) && !isMac

    /** Name of the per-OS directory the installers are collected into. */
    val osDirName: String = when {
        isWindows -> "windows"
        isUnix -> "linux"
        isMac -> "mac"
        else -> "other"
    }

    /** Installer types jpackage can build on the current OS (the app image is always built). */
    val installerTypes: List<ImageType> = when {
        isWindows -> listOf(EXE, MSI)
        isUnix -> listOf(DEB, RPM)
        isMac -> listOf(DMG, PKG)
        else -> emptyList()
    }

    /** External tools jpackage needs to build the given type; any one of them is enough. */
    private fun requiredTools(type: ImageType): List<String> = when (type) {
        EXE, MSI -> listOf("wix", "candle") // WiX 4+ or WiX 3
        DEB -> listOf("dpkg-deb")
        RPM -> listOf("rpmbuild")
        else -> emptyList()
    }

    fun isToolAvailableFor(type: ImageType): Boolean {
        val tools = requiredTools(type)
        return tools.isEmpty() || tools.any { findOnPath(it) != null }
    }

    /** Looks up an executable in PATH, without spawning any process. */
    fun findOnPath(executable: String): File? {
        // On Windows, the executable may have a .exe, .cmd or .bat extension.
        val names = 
            if (isWindows) listOf(executable, "$executable.exe", "$executable.cmd", "$executable.bat")
            else listOf(executable)

        return System.getenv("PATH").orEmpty()
            .split(File.pathSeparator)
            .filter { it.isNotBlank() }
            .flatMap { dir -> names.map { File(dir, it) } }
            .firstOrNull { it.isFile && it.canExecute() }
    }
}
