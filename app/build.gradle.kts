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

import org.gradle.api.tasks.WriteProperties

plugins {
    id("common-buildscript")

    // Packaging tasks and utilities (precompiled script plugins in buildSrc, order matters)
    id("app-portables")
    id("app-installers")
}

dependencies {
    implementation(project(":lib"))
}

val appConfig = AppBuildConfig(project)

// Generate build-time feature flags as a task output so resource processing remains configuration-cache safe.
val generateAppBuildProperties = tasks.register<WriteProperties>("generateAppBuildProperties") {
    destinationFile.set(layout.buildDirectory.file("generated/app-resources/app-build.properties"))
    property("cli.password.enabled", appConfig.debugMode.toString())
}

tasks.processResources {
    from(generateAppBuildProperties)
}

application {
    // Define the main class for the application.
    mainModule = "password.manager.app"
    mainClass = "password.manager.app.App"

    // JVM arguments
    applicationDefaultJvmArgs = appConfig.defaultJvmArgs
}

tasks.jar {
    archiveBaseName.set(rootProject.name)
    manifest {
        attributes(
            "Implementation-Title" to appConfig.name,
            "Main-Class" to "password.manager.app.App"
        )
    }
}

///// Packaging tasks and utilities /////

tasks.register("assembleAll") {
    group = DISTRIBUTION_GROUP
    dependsOn(tasks.named("assemblePortables"))
    dependsOn(tasks.named("assembleInstallers"))
}
