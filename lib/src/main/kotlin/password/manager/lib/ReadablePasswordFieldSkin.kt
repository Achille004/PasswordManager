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
import javafx.beans.property.SimpleBooleanProperty
import javafx.beans.value.ChangeListener
import javafx.scene.Cursor
import javafx.scene.control.Button
import javafx.scene.control.PasswordField
import javafx.scene.control.skin.TextFieldSkin
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import password.manager.lib.Utils.toggle

open class ReadablePasswordFieldSkin @JvmOverloads constructor(
    control: CustomPasswordField,
    initialReadable: Boolean = false
) : TextFieldSkin(control) {
    private val readable: BooleanProperty = SimpleBooleanProperty(initialReadable)

    private val actionIcon = ImageView().apply {
        isPreserveRatio = true
        isFocusTraversable = false

        image = (if (readable.get()) Icons.HIDDEN else Icons.SHOWING).image
    }
    private val actionButton = Button().apply {
        graphic = actionIcon
        styleClass.add("readable-password-toggle")
        isFocusTraversable = true
        isPickOnBounds = true
        isManaged = false

        cursor = Cursor.HAND
        accessibleText = if (readable.get()) "Hide password" else "Show password"

        onAction = { event ->
            readable.toggle()
            event.consume()
        }
    }

    private val readableListener: ChangeListener<Boolean> = {_, _, isReadable: Boolean ->
        actionIcon.image = (if (isReadable) Icons.HIDDEN else Icons.SHOWING).image
        actionButton.accessibleText = if (isReadable) "Hide password" else "Show password"
        control.text = control.text // Get-and-Set to trigger masking. Although not pretty, it's the best way to do it.
        control.end()
    }

    init {
        children.add(actionButton)
        readable.addListener(readableListener)
    }

    @Suppress("UNNECESSARY_SAFE_CALL")
    override fun maskText(txt: String?): String? {
        val isReadable = readable?.get() ?: false
        return txt ?.let {
            if (skinnable is PasswordField && !isReadable) super.maskText(it)
            else it
        }
    }

    @Suppress("UNNECESSARY_SAFE_CALL")
    override fun layoutChildren(x: Double, y: Double, w: Double, h: Double) {
        // h is the smaller text-content area; use the full control height for the toggle.
        val buttonSize = snapSizeX(minOf(skinnable.height, w))
        val graphicSize = snapSizeX(buttonSize * 0.9)

        val adjustedW = (w - buttonSize * 0.9)
        val adjustedH = (h - buttonSize) / 2

        // Reserve the button's square area on the right for the text-field content.
        super.layoutChildren(x, y, adjustedW.coerceAtLeast(0.0), h)

        val buttonX = snapPositionX(x + adjustedW)
        val buttonY = snapPositionY(y + adjustedH)

        actionIcon?.fitWidth = graphicSize
        actionIcon?.fitHeight = graphicSize
        actionButton?.resizeRelocate(buttonX, buttonY, buttonSize, buttonSize)
    }

    @Suppress("UNNECESSARY_SAFE_CALL")
    override fun dispose() {
        readable?.removeListener(readableListener)
        actionButton?.onAction = null
        super.dispose()
    }

    private enum class Icons(path: String) {
        SHOWING("/icons/open-eye.png"),
        HIDDEN("/icons/closed-eye.png");

        val image: Image = Image(Utils.getResourceUrl(path).toExternalForm())
    }

    ///// CUSTOM PASSWORD FIELD METHODS //////
    fun readableProperty() = readable
}
