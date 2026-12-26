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
import kotlin.system.exitProcess

class App : Application() {
    override fun init() {
        developmentRun = try {
            DevelopmentRun.prepare(parameters.raw)
        } catch (exception: Exception) {
            System.err.println("Cannot prepare the requested run: ${exception.message}")
            exitProcess(2)
        }

        acquireInstanceLock()
    }

    override fun start(primaryStage: Stage) {
        if (instanceLock == null) {
            showInstanceLockFailure()
            return
        }

        SingletonRegistry.global.installShutdownHook()

        appHostServices = hostServices
        appScenePane = AnchorPane()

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

        if (developmentRun?.mode == DevelopmentRun.Mode.AUTO) {
            val password = checkNotNull(developmentRun?.password)
            check(!IOManager.isFirstRun && IOManager.authenticate(password)) {
                "Could not authenticate with the development fixture"
            }
            Logger.addInfo("Authenticated with the development fixture")
            switchToMain.set(true)
            return
        }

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

    // Property may never be used if the application is closed before the login or first-run
    // screen is completed, so it is lazily initialized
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

    override fun stop() =
        try {
            SingletonRegistry.global.shutdownAll()
        } finally {
            closeInstanceLock()
        }

    private fun showInstanceLockFailure() {
        val failure = checkNotNull(instanceLockFailure)
        val message = buildString {
            append(ObservableResourceFactory.getValue(failure.messageKey))
            failure.details?.takeIf { it.isNotBlank() }?.let {
                append("\n\n")
                append(it)
            }
        }

        Alert(failure.alertType).apply {
            title = APP_NAME
            headerText = null
            contentText = message
            showAndWait()
        }
        Platform.exit()
    }

    companion object {
        private const val INSTANCE_LOCK_FILE = ".instance.lock"

        private data class InstanceLockFailure(
            val alertType: Alert.AlertType,
            val messageKey: String,
            val details: String? = null
        )

        private var instanceLock: SingleInstanceLock? = null
        private var instanceLockFailure: InstanceLockFailure? = null
        private var developmentRun: DevelopmentRun? = null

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

        @JvmStatic
        lateinit var appHostServices: HostServices
            private set

        @JvmStatic
        lateinit var appScenePane: Pane
            private set

        @JvmStatic
        fun main(args: Array<String>) = Application.launch(App::class.java, *args)

        private fun acquireInstanceLock() {
            instanceLockFailure = null
            try {
                instanceLock = SingleInstanceLock.tryAcquire(AppConfig.basePath.resolve(INSTANCE_LOCK_FILE))
                if (instanceLock == null) {
                    instanceLockFailure = InstanceLockFailure(Alert.AlertType.INFORMATION, "instance_lock.already_running")
                }
            } catch (exception: IOException) {
                instanceLockFailure = InstanceLockFailure(
                    Alert.AlertType.ERROR,
                    "instance_lock.verification_error",
                    exception.message
                )
            } catch (exception: SecurityException) {
                instanceLockFailure = InstanceLockFailure(
                    Alert.AlertType.ERROR,
                    "instance_lock.access_error",
                    exception.message
                )
            }
        }

        private fun closeInstanceLock() {
            val lock = instanceLock ?: return
            instanceLock = null
            lock.close()
        }
    }
}
