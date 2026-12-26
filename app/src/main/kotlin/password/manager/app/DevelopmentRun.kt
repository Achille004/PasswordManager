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
package password.manager.app

import password.manager.app.Utils.formatNow
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class DevelopmentRun(val mode: Mode, val password: String?) {
    internal enum class Mode(val argument: String) {
        EMPTY("empty"),
        MANUAL("manual"),
        AUTO("auto");

        companion object {
            private val allValues = entries.joinToString { it.argument }

            @Throws(IllegalArgumentException::class)
            fun fromArgument(other: String): Mode {
                return entries.firstOrNull { it.argument == other.lowercase(Locale.ROOT) }
                    ?: throw IllegalArgumentException("Unknown test mode '$other'. Valid values: $allValues.")
            }
        }
    }

    companion object {
        private const val ARGUMENT = "--test-mode"
        private const val DEFAULT_FIXTURE_NAME = "ManualTestPassword.json"
        private val TEST_FIXTURE_DIRECTORY = Path.of(
            "app", "src", "development", "resources", "test-data"
        )
        private const val TEST_RUNS_DIRECTORY = "test-runs"
        private const val DATA_FILE_NAME = "data.json"
        private const val BASE_PATH_PROPERTY = "app.config.basePath"
        private const val TEST_MODE_ENABLED_PROPERTY = "app.development.testMode.enabled"
        private const val PROJECT_ROOT_PROPERTY = "app.development.projectRoot"

        private val RUN_NAME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.ROOT)

        /**
         * Creates an isolated profile before IOManager is initialized. Gradle supplies the
         * development-only properties, and the fixture remains outside the application JAR.
         */
        fun prepare(arguments: List<String>): DevelopmentRun? {
            if (arguments.isEmpty()) return null

            require(System.getProperty(TEST_MODE_ENABLED_PROPERTY) == "true") {
                "--test-mode is available only through :app:debugRun or :app:run -PdebugMode=true."
            }

            require(arguments.size == 2 && arguments[0] == ARGUMENT) {
                "Expected exactly: $ARGUMENT <empty|manual[:fixture]|auto[:fixture]>"
            }

            val modeValues = arguments[1].split(':')
            require(modeValues.size <= 2) {
                "Expected exactly one optional fixture selector after the test mode"
            }

            val modeArgument = modeValues[0]
            val fixtureSelector = modeValues.getOrNull(1)

            val mode = Mode.fromArgument(modeArgument)

            if (fixtureSelector != null) {
                require(fixtureSelector.isNotBlank()) { "The fixture name after ':' cannot be empty" }
                require(mode != Mode.EMPTY) { "The empty mode does not accept a fixture name" }
            }

            val projectRootValue = System.getProperty(PROJECT_ROOT_PROPERTY)
                ?.takeIf(String::isNotBlank)
                ?: throw IllegalStateException("The development project root was not provided by Gradle")

            val projectRoot = Path.of(projectRootValue).toAbsolutePath().normalize()
            val fixture = if (mode == Mode.EMPTY) {
                null
            } else {
                val fixtureName = fixtureSelector?.let(::fixtureFileName) ?: DEFAULT_FIXTURE_NAME
                val fixturePath = projectRoot.resolve(TEST_FIXTURE_DIRECTORY).resolve(fixtureName)
                fixturePath.takeIf(Files::isRegularFile)
                    ?: throw IllegalStateException("Development fixture not found: $fixturePath")
            }
            val basePath = createRunDirectory(projectRoot, mode, fixture?.fileName?.toString())

            val password = fixture?.let { fixturePath ->
                val fixtureName = fixturePath.fileName.toString()
                val fixturePassword = fixtureName.substringBeforeLast('.')
                Files.copy(fixturePath, basePath.resolve(DATA_FILE_NAME))
                fixturePassword
            }

            // AppConfig and IOManager are first accessed after Application.init().
            System.setProperty(BASE_PATH_PROPERTY, basePath.toString())
            System.err.println("Development profile: $basePath")

            return DevelopmentRun(mode, password)
        }

        private fun fixtureFileName(selector: String): String {
            val fileName = if (selector.endsWith(".json", ignoreCase = true)) selector else "$selector.json"
            require(File.separatorChar !in fileName && File.pathSeparatorChar !in fileName && fileName != ".json") {
                "Fixture selector must be a JSON file name without a path"
            }
            return fileName
        }

        private fun createRunDirectory(projectRoot: Path, mode: Mode, fileName: String?): Path {
            val testRunsRoot = projectRoot.resolve(TEST_RUNS_DIRECTORY)
            Files.createDirectories(testRunsRoot)

            val runName = RUN_NAME_FORMAT.formatNow()
            var candidate = testRunsRoot.resolve(runName)

            // If the run name already exists, append a suffix to avoid overwriting previous runs.
            var suffix = 1
            while (Files.exists(candidate)) {
                candidate = testRunsRoot.resolve("$runName-$suffix")
                suffix++
            }

            // Write the mode and optional fixture name to a file for reference.
            val result = Files.createDirectory(candidate)
            val modeFile = result.resolve("MODE.txt")
            Files.writeString(modeFile, mode.name + (fileName?.let { " ($it)" } ?: ""))

            return result
        }
    }
}
