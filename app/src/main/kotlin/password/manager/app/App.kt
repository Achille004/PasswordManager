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

import javafx.application.Application
import javafx.application.HostServices
import javafx.application.Platform
import javafx.beans.property.BooleanProperty
import javafx.beans.property.SimpleBooleanProperty
import javafx.scene.Node
import javafx.scene.Scene
import javafx.scene.control.Alert
import javafx.scene.image.Image
import javafx.scene.layout.AnchorPane
import javafx.scene.layout.Pane
import javafx.stage.Stage
import password.manager.app.base.SingleInstanceLock
import password.manager.app.controllers.FirstRunController
import password.manager.app.controllers.LoginController
import password.manager.app.controllers.MainController
import password.manager.app.singletons.IOManager
import password.manager.app.singletons.Logger
import password.manager.app.singletons.ObservableResourceFactory
import password.manager.app.singletons.SingletonRegistry
import java.io.IOException
import java.util.Properties

class App : Application() {
    private var instanceLock: SingleInstanceLock? = null

    override fun start(primaryStage: Stage) {
        SingletonRegistry.global.installShutdownHook()

        instanceLock = acquireInstanceLock()
        if (instanceLock == null) return

        appHostServices = hostServices
        appScenePane = AnchorPane()
        appParameters = parameters

        appScenePane.setMinSize(MIN_WIDTH.toDouble(), MIN_HEIGHT.toDouble())
        appScenePane.stylesheets.addAll(ROOT_STYLESHEET, AUTOCOMPLETION_STYLESHEET)

        primaryStage.title = APP_NAME
        primaryStage.icons.add(Image(MAIN_ICON))
        primaryStage.setOnCloseRequest { Platform.exit() }
        primaryStage.setScene(Scene(appScenePane, MIN_WIDTH.toDouble(), MIN_HEIGHT.toDouble()))

        startApp()
        primaryStage.show()

        // Set actual 900x600 as stage sizes contain also window decorations
        primaryStage.minWidth = primaryStage.width
        primaryStage.minHeight = primaryStage.height
        primaryStage.isResizable = true
    }

    private fun startApp() {
        // Start up background services
        val locale = IOManager.userPreferences.localeProperty()
        ObservableResourceFactory.bindLocaleProperty(locale)

        if (CLI_PASSWORD_ARGUMENT_ENABLED) readParameters()

        val pane = Utils.loadFxml(
            if (IOManager.isFirstRun) FirstRunController(switchToMain)
            else LoginController(switchToMain)
        ) as Pane

        setFullyResizable(pane)

        appScenePane.children.apply {
            clear()
            add(pane)
        }
    }

    private val switchToMain: BooleanProperty by lazy {
        SimpleBooleanProperty(false).apply {
            // Add the panel-switching listener
            addListener { _, _, newValue: Boolean? ->
                if (newValue != true) return@addListener

                val mainController = MainController()
                val mainPane = Utils.loadFxml(mainController) as Pane

                setFullyResizable(mainPane)

                appScenePane.children.clear()
                appScenePane.children.add(mainPane)
                mainController.mainTitleAnimation()
            }
        }
    }

    private fun setFullyResizable(child: Node) {
        AnchorPane.setTopAnchor(child, 0.0)
        AnchorPane.setBottomAnchor(child, 0.0)
        AnchorPane.setLeftAnchor(child, 0.0)
        AnchorPane.setRightAnchor(child, 0.0)
    }

    private fun readParameters() {
        val params = appParameters.raw
        Logger.addDebug("Found %d parameters", params.size)

        if (!IOManager.isFirstRun && params.size > 1 && ("-p" == params[0] || "--password" == params[0])) {
            Logger.addInfo("Trying to authenticate via arguments")
            if (IOManager.authenticate(params[1])) {
                Logger.addInfo("Correct password, skipping login")
                switchToMain.set(true)
                return  // Exit early
            }

            Logger.addInfo("Incorrect password, redirecting to login")
        }
    }

    override fun stop() =
        try {
            SingletonRegistry.global.shutdownAll()
        } finally {
            instanceLock?.close()
            instanceLock = null
        }

    private fun acquireInstanceLock(): SingleInstanceLock? {
        var alertType = Alert.AlertType.INFORMATION
        var messageKey = "instance_lock.already_running"
        var details: String? = null

        val lock = try {
            SingleInstanceLock.tryAcquire(AppConfig.basePath.resolve(INSTANCE_LOCK_FILE))
        } catch (exception: IOException) {
            alertType = Alert.AlertType.ERROR
            messageKey = "instance_lock.verification_error"
            details = exception.message
            null
        } catch (exception: SecurityException) {
            alertType = Alert.AlertType.ERROR
            messageKey = "instance_lock.access_error"
            details = exception.message
            null
        }

        if (lock != null) return lock

        val message = buildString {
            append(ObservableResourceFactory.getValue(messageKey))
            details?.takeIf { it.isNotBlank() }?.let {
                append("\n\n")
                append(it)
            }
        }

        Alert(alertType).apply {
            title = APP_NAME
            headerText = null
            contentText = message
            showAndWait()
        }
        Platform.exit()
        return null
    }

    companion object {
        private const val INSTANCE_LOCK_FILE = "instance.lock"

        @JvmField
        val APP_NAME: String = System.getProperty("app.name", "Password Manager")
        @JvmField
        val APP_VERSION: String = System.getProperty("app.version", "3.1.2")

        val ROOT_STYLESHEET: String = Utils.getResourceUrl("/fxml/css/root.css").toExternalForm()
        val AUTOCOMPLETION_STYLESHEET: String = Utils.getResourceUrl("/fxml/css/auto-completion.css").toExternalForm()
        val CUSTOMPOPUP_STYLESHEET: String = Utils.getResourceUrl("/fxml/css/custom-popup.css").toExternalForm()

        // Keep as String to prevent crashing when JavaFX is not available (e.g., during build processes)
        val MAIN_ICON: String = Utils.getResourceUrl("/icon.png").toExternalForm()

        private const val MIN_WIDTH = 900
        private const val MIN_HEIGHT = 600

        private val CLI_PASSWORD_ARGUMENT_ENABLED: Boolean by lazy {
            App::class.java.getResourceAsStream("/app-build.properties")?.use { input ->
                Properties().apply { load(input) }
                    .getProperty("cli.password.enabled")
                    ?.toBoolean()
            } ?: false
        }

        @JvmStatic
        lateinit var appHostServices: HostServices
            private set

        @JvmStatic
        lateinit var appScenePane: Pane
            private set

        @JvmStatic
        lateinit var appParameters: Parameters
            private set

        @JvmStatic
        fun main(args: Array<String>) = launch(App::class.java, *args)
    }
}
