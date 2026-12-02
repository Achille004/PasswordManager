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

import org.panteleyev.jpackage.ImageType
import org.panteleyev.jpackage.JPackageTask
import org.gradle.plugins.signing.Sign
import org.gradle.plugins.signing.SigningExtension

// Precompiled script plugin applied with id("app-installers")
// Builds the native installers for the current OS with jpackage:
//   readyAllJars -> jpackage_APP_IMAGE -> jpackage_<TYPE> -> collectInstallers -> [platform-specific signing]
// Intermediate outputs live in build/jpackage (which the jpackage plugin cleans by itself),
// only the final, renamed installers are copied to compiled/installers/<os>.
// To only print the jpackage command lines run with -Djpackage.dryRun=true

plugins {
    id("application")
    id("signing")
}

val appConfig = AppBuildConfig(project)

val appImageDir = layout.buildDirectory.dir("jpackage/appimage/${appConfig.name}")
val signedAppImageDir = layout.buildDirectory.dir("jpackage/appimage-signed/${appConfig.name}")
val installersDir = appConfig.compileDir.dir("installers/${PackagingUtils.osDirName}")
val installerBaseName = "${appConfig.name.replace(" ", "")}-${appConfig.version}-${System.getProperty("os.arch")}"

// Use the same GPG configuration as the portable archive signing tasks.
val gpgExists = PackagingUtils.findOnPath("gpg") != null
val legacyPgpCredentialsExist = listOf("signing.keyId", "signing.password", "signing.secretKeyRingFile")
    .all { project.hasProperty(it) }
val gpgCommandCredentialsExist = project.hasProperty("signing.gnupg.keyName") ||
        project.hasProperty("signing.gnupg.passphrase")
val useGpgCmdSigner = gpgExists && !legacyPgpCredentialsExist && gpgCommandCredentialsExist
val gpgSignable = legacyPgpCredentialsExist || useGpgCmdSigner

configure<SigningExtension> {
    if (useGpgCmdSigner) useGpgCmd()
}

// #region Windows code signing

// Configured through Gradle properties, preferably in ~/.gradle/gradle.properties (see gradle.properties)
val windowsSigningEnabled = PackagingUtils.isWindows &&
        providers.gradleProperty("windowsSigning.enabled").map { it.toBoolean() }.getOrElse(false)
val installerAppImageDir = if (windowsSigningEnabled) signedAppImageDir else appImageDir

fun SignWindowsExecutables.configureSigning() {
    group = DISTRIBUTION_GROUP

    signtool = providers.gradleProperty("windowsSigning.signtool")
    certificateThumbprint = providers.gradleProperty("windowsSigning.certificateThumbprint")
    providers.gradleProperty("windowsSigning.certificateFile").orNull?.let { certificateFile = File(it) }
    certificatePassword = providers.gradleProperty("windowsSigning.certificatePassword")
    providers.gradleProperty("windowsSigning.timestampUrl").orNull?.let { timestampUrl = it }
}

// #endregion

// #region Packaging tasks

fun JPackageTask.configureCommon() {
    group = DISTRIBUTION_GROUP

    appName = appConfig.name
    appVersion = appConfig.version
    appDescription = appConfig.name
    copyright = "© ${appConfig.vendor}"
    vendor = appConfig.vendor

    windows { icon = appConfig.resourceDir.file("icon.ico") }
    linux { icon = appConfig.resourceDir.file("icon.png") }
    mac { icon = appConfig.resourceDir.file("icon.icns") }
}

// Sync (instead of Copy) removes the jars of outdated dependencies, which would otherwise end up in the module path
val readyAllJars = tasks.register<Sync>("readyAllJars") {
    group = BUILD_GROUP
    description = "Collects the application jar and its runtime dependencies for jpackage."

    from(configurations.named("runtimeClasspath"))
    from(tasks.named("jar"))
    into(layout.buildDirectory.dir("jars"))
}

val jpackageAppImage = tasks.register<JPackageTask>("jpackage_APP_IMAGE") {
    configureCommon()
    description = "Builds the application image, which all the installers are built from."

    type = ImageType.APP_IMAGE
    destination = layout.buildDirectory.dir("jpackage/appimage")

    module = "password.manager.app/password.manager.app.App"
    modulePaths.from(readyAllJars)
    javaOptions = listOf("-Dfile.encoding=UTF-8") + appConfig.defaultJvmArgs

    // Bundle the same JDK (toolchain) the app is compiled with, not the one running Gradle
    runtimeImage = javaLauncher.map { it.metadata.installationPath }

    windows { winConsole = appConfig.debugMode }
}

// Signs the launcher inside the app image, so that the installed executable is signed too
val signAppImage = tasks.register<SignWindowsExecutables>("signAppImage") {
    configureSigning()
    description = "Signs the Windows launcher of the application image."
    enabled = windowsSigningEnabled

    dependsOn(jpackageAppImage)
    sourceDirectory.set(appImageDir)
    destinationDirectory.set(signedAppImageDir)
}

val installerTasks = PackagingUtils.installerTypes.map { t ->
    tasks.register<JPackageTask>("jpackage_$t") {
        configureCommon()
        description = "Builds the $t installer."

        onlyIf("the tool required to build $t is available") {
            PackagingUtils.isToolAvailableFor(t).also { available ->
                if (!available) Logging.getLogger("jpackage").warn("Skipping $t installer: the required tool is not in PATH")
            }
        }

        dependsOn(jpackageAppImage)
        if (windowsSigningEnabled) dependsOn(signAppImage)

        type = t
        destination = layout.buildDirectory.dir("jpackage/${t.name.lowercase()}")
        appImage = installerAppImageDir.map { it.asFile.absolutePath }
        inputs.dir(installerAppImageDir)

        aboutUrl = "https://github.com/Achille004/PasswordManager"
        licenseFile = appConfig.resourceDir.file("license.txt")

        windows {
            winDirChooser = true
            winHelpUrl = "https://github.com/Achille004/PasswordManager/issues"
            winMenu = true
            winMenuGroup = appConfig.vendor
            winShortcut = true
            winShortcutPrompt = true
        }

        linux {
            linuxAppCategory = "security"
            linuxDebMaintainer = "2004marras@gmail.com"
            linuxMenuGroup = appConfig.vendor
            linuxRpmLicenseType = "GPLv3"
            linuxShortcut = true
        }

        mac {
            macAppCategory = "security"
            macAppStore = false
            macPackageName = appConfig.name
            macPackageIdentifier = appConfig.name.replace(" ", "") + "-" + appConfig.version
            macSigningKeyUserName = appConfig.vendor
        }
    }
}

// Sync (instead of Copy) removes the installers of previous versions
val collectInstallers = tasks.register<Sync>("collectInstallers") {
    group = BUILD_GROUP
    description = "Copies the installers to ${installersDir.asFile}, renamed as <AppName>-<version>-<arch>.<ext>."

    val availableInstallerTasks = installerTasks.filterIndexed { index, _ ->
        PackagingUtils.isToolAvailableFor(PackagingUtils.installerTypes[index])
    }
    from(availableInstallerTasks)
    into(installersDir)

    // Local copy, so that the closure does not capture the script (configuration cache)
    val baseName = installerBaseName
    rename { fileName -> "$baseName.${fileName.substringAfterLast('.')}" }
}

// Every platform signs the final files in compiled/installers/<os>.
val signWindowsInstallers = tasks.register<SignWindowsExecutables>("signWindowsInstallers") {
    configureSigning()
    description = "Signs the collected Windows installers."
    enabled = windowsSigningEnabled

    dependsOn(collectInstallers)
    files.from(fileTree(installersDir) { include("*.exe", "*.msi") })
}

// Register the package signing tasks during plugin configuration. Registering tasks from
// signLinuxInstallers' configuration action is too late when Gradle is resolving the
// signInstallers dependency graph.
val linuxPackageSigningTasks = if (gpgSignable) {
    PackagingUtils.installerTypes
        .filter { it == ImageType.DEB || it == ImageType.RPM }
        .map { type ->
            val extension = type.name.lowercase()
            val packageFile = installersDir.file("$installerBaseName.$extension").asFile
            tasks.register<Sign>("signLinux${extension.replaceFirstChar { it.uppercase() }}") {
                group = DISTRIBUTION_GROUP
                description = "Signs the Linux .$extension package with GPG."
                dependsOn(collectInstallers)
                onlyIf("the .$extension package was built") { packageFile.isFile }
                sign(packageFile)
            }
        }
} else {
    emptyList()
}

// GPG creates detached .asc signatures alongside the collected Linux packages.
val signLinuxInstallers = tasks.register("signLinuxInstallers") {
    group = DISTRIBUTION_GROUP
    description = "Signs the collected Linux packages with GPG."

    if (gpgSignable) {
        dependsOn(linuxPackageSigningTasks)
    } else {
        doLast {
            val reason = if (!legacyPgpCredentialsExist && !gpgExists) "gpg executable not found in PATH" else "GPG signing properties missing"
            logger.warn("Linux packages were NOT signed: $reason")
        }
    }
}

// Shared lifecycle task for the platform-specific signing implementations.
val signInstallers = tasks.register("signInstallers") {
    group = DISTRIBUTION_GROUP
    description = "Signs the collected installers when signing is configured."

    dependsOn(collectInstallers)
    if (PackagingUtils.isWindows && windowsSigningEnabled) dependsOn(signWindowsInstallers)
    if (PackagingUtils.isUnix) dependsOn(signLinuxInstallers)
}

tasks.register("assembleInstallers") {
    group = DISTRIBUTION_GROUP
    description = "Builds all the installers available for the current OS" + when {
        PackagingUtils.isWindows && windowsSigningEnabled -> " and signs them with Windows signing tools."
        PackagingUtils.isUnix && gpgSignable -> " and signs them with GPG."
        else -> "."
    }

    dependsOn(signInstallers)
}

// #endregion
