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

// Precompiled script plugin applied with id("app-portables")
// Builds the portable archives (no bundled runtime) and, when gpg is configured, their .asc signatures.

plugins {
    id("application")
    id("signing")
}

val appConfig = AppBuildConfig(project)

// #region GPG signing

val gpgExists = PackagingUtils.findOnPath("gpg") != null
val legacyPgpCredentialsExist = listOf("signing.keyId", "signing.password", "signing.secretKeyRingFile")
    .all { project.hasProperty(it) }
val gpgCommandCredentialsExist = project.hasProperty("signing.gnupg.keyName") ||
        project.hasProperty("signing.gnupg.passphrase")
val useGpgCmdSigner = gpgExists && !legacyPgpCredentialsExist && gpgCommandCredentialsExist
val gpgSignable = legacyPgpCredentialsExist || useGpgCmdSigner

signing {
    if (gpgSignable) {
        if (useGpgCmdSigner) useGpgCmd()
        sign(tasks["distZip"], tasks["distTar"])
    }
}

// #endregion

val portableDistDir = appConfig.compileDir.dir("portables")

// Sync (instead of Copy) removes the archives of previous versions
listOf("Tar", "Zip").forEach { kind ->
    tasks.register<Sync>("assemblePortable$kind") {
        group = DISTRIBUTION_GROUP
        description = "Collects the portable ${kind.lowercase()} archive and its signature, if any."

        from(tasks.named("dist$kind"))
        if (gpgSignable) from(tasks.named("signDist$kind"))
        into(portableDistDir.dir(kind.lowercase()))
    }
}

tasks.register("assemblePortables") {
    group = DISTRIBUTION_GROUP
    description = "Builds all the portable archives."

    dependsOn(tasks.named("assemblePortableTar"), tasks.named("assemblePortableZip"))

    // Local copies, so that the action does not capture the script (configuration cache)
    val signed = gpgSignable
    val reason = if (!gpgExists) "gpg executable not found in PATH" else "gpg signing properties missing"
    doLast {
        if (!signed) logger.warn("Portable archives were NOT signed: $reason")
    }
}
