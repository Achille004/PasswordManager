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

import org.gradle.api.tasks.JavaExec
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

object AppBuildConstants {
    const val MODULE_NAME = "password.manager.app"
    const val MAIN_CLASS_NAME = "password.manager.app.App"
}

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

val modulePatchPaths = tasks.named<KotlinCompile>("compileKotlin")
    .flatMap(KotlinCompile::destinationDirectory)
    .let { dirProv: Provider<Directory> ->
        val kotlinClassesDir = dirProv.get().asFile
        val resourcesDir = sourceSets.main.get().output.resourcesDir
        files(kotlinClassesDir, resourcesDir).asPath
    }
// JPMS sees module-info.class in classes/java/main, so patch in Kotlin classes and resources.
val appModulePatchArgument = "--patch-module=${AppBuildConstants.MODULE_NAME}=$modulePatchPaths"

// Enable the CLI on the regular run task only in debug builds. Packaged JARs never receive these JVM properties.
tasks.named<JavaExec>("run") {
    jvmArgs(appConfig.defaultJvmArgs)
    jvmArgs(appModulePatchArgument)
    if (appConfig.debugMode) {
        systemProperty("app.development.testMode.enabled", "true")
        systemProperty("app.development.projectRoot", rootProject.layout.projectDirectory.asFile.absolutePath)
    }
}

// A dedicated development task avoids having to toggle debugMode for every manual run.
tasks.register<JavaExec>("debugRun") {
    group = "application"
    description = "Runs the application with development options enabled."

    dependsOn(tasks.named("classes"))
    classpath = sourceSets.main.get().runtimeClasspath
    mainModule.set(AppBuildConstants.MODULE_NAME)
    mainClass.set(AppBuildConstants.MAIN_CLASS_NAME)
    modularity.inferModulePath.set(true)
    workingDir = rootProject.projectDir
    jvmArgs(appConfig.defaultJvmArgs)
    jvmArgs(appModulePatchArgument)

    systemProperty("app.development.testMode.enabled", "true")
    systemProperty("app.development.projectRoot", rootProject.layout.projectDirectory.asFile.absolutePath)
}

application {
    // Define the main class for the application.
    mainModule = AppBuildConstants.MODULE_NAME
    mainClass = AppBuildConstants.MAIN_CLASS_NAME

    // JVM arguments
    applicationDefaultJvmArgs = appConfig.defaultJvmArgs
}

tasks.jar {
    archiveBaseName.set(rootProject.name)
    // Development fixtures are never shipped in the application JAR, including debug JARs.
    exclude("development/**", "test-data/**", "app-build.properties")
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
    description = "Assembles all distribution artifacts (portable and installer packages)."

    dependsOn(tasks.named("assemblePortables"))
    dependsOn(tasks.named("assembleInstallers"))
}
