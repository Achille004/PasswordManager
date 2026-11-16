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

import org.gradle.api.Project
import org.gradle.api.file.Directory

const val BUILD_GROUP = "build"
const val DISTRIBUTION_GROUP = "distribution"

/**
 * Common configuration shared by the app build script and the packaging script plugins.
 * Values are read from gradle.properties.
 */
class AppBuildConfig(private val project: Project) {
    fun getProjectProperty(name: String): String = project.providers.gradleProperty(name).get()

    val name: String = getProjectProperty("appName")
    val version: String = getProjectProperty("appVersion")
    val vendor: String = getProjectProperty("appVendor")
    val debugMode: Boolean = getProjectProperty("debugMode").toBoolean()

    // https://github.com/controlsfx/controlsfx/wiki/Using-ControlsFX-with-JDK-9-and-above
    val defaultJvmArgs: List<String> = listOf(
        "--enable-native-access=javafx.graphics",
        "--add-exports", "javafx.base/com.sun.javafx.event=org.controlsfx.controls",
        "-Dapp.name=$name",
        "-Dapp.version=$version"
    )

    val resourceDir: Directory = project.layout.projectDirectory.dir("src/main/resources")

    // Final distributables; tasks writing here create their output directories by themselves
    val compileDir: Directory = project.rootProject.layout.projectDirectory.dir("compiled")
}
