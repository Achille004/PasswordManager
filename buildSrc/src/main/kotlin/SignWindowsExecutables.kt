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

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.IgnoreEmptyDirectories
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import kotlin.text.split

/**
 * Signs Windows executables and installers with `signtool.exe` (Windows SDK).
 * When [sourceDirectory] and [destinationDirectory] are set, the source tree is copied before signing.
 *
 * The certificate is chosen, in order of priority, from:
 * 1. a PFX file ([certificateFile], optionally with [certificatePassword]);
 * 2. a certificate in the Windows store, selected by SHA-1 [certificateThumbprint];
 * 3. the best certificate available in the Windows store (`/a`).
 *
 * In-place signing has no outputs and always runs. Copy-and-sign mode declares the signed directory as output.
 */
@DisableCachingByDefault(because = "Authenticode signatures depend on local credentials and timestamp services")
abstract class SignWindowsExecutables : DefaultTask() {

    @get:InputFiles
    @get:IgnoreEmptyDirectories
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val files: ConfigurableFileCollection

    /** Optional source image to copy before signing, keeping the original jpackage output unchanged. */
    @get:InputDirectory
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceDirectory: DirectoryProperty

    /** Output directory used together with [sourceDirectory] for incremental copy-and-sign. */
    @get:OutputDirectory
    @get:Optional
    abstract val destinationDirectory: DirectoryProperty

    /** Explicit path to signtool.exe; when absent it is searched in PATH and in the Windows SDK. */
    @get:Input
    @get:Optional
    abstract val signtool: Property<String>

    @get:Input
    @get:Optional
    abstract val certificateThumbprint: Property<String>

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val certificateFile: RegularFileProperty

    /** Kept out of the task inputs so that it never ends up in Gradle's metadata. */
    @get:Internal
    abstract val certificatePassword: Property<String>

    @get:Input
    abstract val timestampUrl: Property<String>

    init {
        @Suppress("HttpUrlsUsage") // Digicert timestamp server requires HTTP, not HTTPS
        timestampUrl.convention("http://timestamp.digicert.com")
        onlyIf("signtool is only available on Windows") { PackagingUtils.isWindows }
        onlyIf("there are files or a source directory to sign") {
            sourceDirectory.isPresent || files.files.isNotEmpty()
        }
    }

    @TaskAction
    fun sign() {
        val tool = signtool.orNull ?: locateSigntool()
            ?: throw GradleException(
                "signtool.exe not found: install the Windows SDK or set the 'windowsSigning.signtool' property"
            )

        val certificateArgs = when {
            certificateFile.isPresent -> buildList {
                add("/f"); add(certificateFile.get().asFile.absolutePath)
                certificatePassword.orNull?.let { add("/p"); add(it) }
            }
            certificateThumbprint.isPresent -> listOf("/sha1", certificateThumbprint.get())
            else -> listOf("/a")
        }

        val source = sourceDirectory.orNull?.asFile
        val destination = destinationDirectory.orNull?.asFile
        if ((source == null) != (destination == null)) {
            throw GradleException("sourceDirectory and destinationDirectory must be set together")
        }

        val filesToSign = if (source != null && destination != null) {
            if (!source.isDirectory) throw GradleException("App image directory not found: ${source.absolutePath}")
            if (destination.exists()) {
                destination.walkTopDown().filter(File::isFile).forEach { file ->
                    if (!file.canWrite() && !file.setWritable(true)) {
                        throw GradleException("Could not make ${file.absolutePath} writable before replacing the signed app image")
                    }
                }
                if (!destination.deleteRecursively()) {
                    throw GradleException("Could not clear signed app image directory: ${destination.absolutePath}")
                }
            }
            source.copyRecursively(destination, overwrite = true)
            destination.listFiles().orEmpty().filter { it.isFile && it.extension.equals("exe", ignoreCase = true) }
        } else {
            files.files.sorted()
        }

        filesToSign.forEach { file ->
            logger.lifecycle("Signing ${file.name}")

            // Some packaging tools (notably WiX) produce read-only executables.
            // Signing modifies the file in place, so clear the read-only attribute first.
            if (!file.canWrite()) {
                if (!file.setWritable(true)) {
                    throw GradleException("Could not make ${file.absolutePath} writable before signing")
                }
                logger.lifecycle("  Was read-only, removed attribute")
            }

            val command = buildList {
                addAll(listOf(tool, "sign"))
                addAll(certificateArgs)
                addAll(listOf("/fd", "SHA256", "/tr", timestampUrl.get(), "/td", "SHA256", file.absolutePath))
            }

            val process = ProcessBuilder(command).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            if (process.waitFor() != 0) {
                throw GradleException("signtool failed to sign ${file.absolutePath}:\n$output")
            }
            logger.info(output)
        }
    }

    private fun locateSigntool(): String? {
        // Try to locate signtool.exe on the PATH first.
        PackagingUtils.findOnPath("signtool")?.let { return it.absolutePath }

        // Default Windows SDK layout: <Program Files>\Windows Kits\10\bin\<version>\<arch>\signtool.exe
        val arch = if ("aarch64" in System.getProperty("os.arch")) "arm64" else "x64"
        return listOfNotNull(System.getenv("ProgramFiles(x86)"), System.getenv("ProgramFiles"))
            .map { File(it, "Windows Kits/10/bin") }
            .flatMap { it.listFiles()?.toList().orEmpty() }
            .map { File(it, "$arch/signtool.exe") }
            .filter(File::isFile)
            .maxWithOrNull(compareBy(VERSION_COMPARATOR) { it.parentFile.parentFile.name })
            ?.absolutePath
    }

    private companion object {
        fun String.toIntOrZero() = toIntOrNull() ?: 0

        fun getVersionNumbers(str: String, vararg delimiters: Char) =
            str.split(*delimiters).map { it.toIntOrZero() }

        fun <T> List<T>.getOrElse(index: Int, defaultValue: T) =
            getOrNull(index) ?: defaultValue

        /** Compares SDK version folders like "10.0.22621.0" numerically. */
        val VERSION_COMPARATOR = Comparator<String> { a, b ->
            val leftVerNums = getVersionNumbers(a, '.')
            val rightVerNums = getVersionNumbers(b, '.')

            (0 until maxOf(leftVerNums.size, rightVerNums.size))
                .map { verNumIndex: Int ->
                    val leftVerNum = leftVerNums.getOrElse(verNumIndex, 0)
                    val rightVerNum = rightVerNums.getOrElse(verNumIndex, 0)
                    leftVerNum.compareTo(rightVerNum)
                }
                .firstOrNull { it != 0 } ?: 0
        }
    }
}
