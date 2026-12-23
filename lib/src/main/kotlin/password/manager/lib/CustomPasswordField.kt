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
package password.manager.lib

import javafx.beans.property.BooleanProperty
import javafx.scene.control.PasswordField
import javafx.scene.input.Clipboard
import javafx.scene.input.ClipboardContent

abstract class CustomPasswordField : PasswordField() {
    abstract val readableProperty: BooleanProperty

    // Convenience property transparently delegating to the underlying JavaFX property.
    var isReadable: Boolean
        get() = readableProperty.get()
        set(value) {
            // Use inequality to avoid unnecessary updates
            // (concurrent updates are not checked, but they only cause a harmless re-assignment)
            if (value != readableProperty.get()) readableProperty.set(value)
        }

    fun toggleReadable() {
        isReadable = !isReadable
    }

    // Simulate TextInputControl's copy()
    override fun copy() {
        if (!isReadable) return

        val selected = selectedText
        if (selected.isNotEmpty()) {
            Clipboard.getSystemClipboard().setContent(
                ClipboardContent().apply { putString(selected) }
            )
        }
    }

    // Simulate TextInputControl's cut()
    override fun cut() {
        if (!isReadable) return

        copy()
        val range = selection
        deleteText(range.start, range.end)
    }
}