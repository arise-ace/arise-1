package com.arise.rcn1

import android.app.Application
import com.arise.rcn1.controller.ControllerHub
import com.arise.rcn1.mapping.ProfileStore
import com.arise.rcn1.output.GamepadOutput

class App : Application() {
    lateinit var store: ProfileStore private set
    lateinit var hub: ControllerHub private set
    lateinit var gamepad: GamepadOutput private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        store = ProfileStore(this)
        hub = ControllerHub(this, store)
        gamepad = GamepadOutput(this, hub)
        hub.sinks += gamepad
        hub.start()
    }

    companion object {
        lateinit var instance: App private set
    }
}
