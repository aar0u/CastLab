package app.fedilab.castlab.castapi

import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

class CastApiModule : Module() {

    override fun definition() = ModuleDefinition {
        Name("ExpoCastApi")

        Events(CastApiBridge.EVENT_COMMAND, CastApiBridge.EVENT_CAST)

        OnCreate {
            CastApiBridge.attach(this@CastApiModule)
        }

        OnDestroy {
            CastApiBridge.detach(this@CastApiModule)
        }

        OnActivityDestroys {
            CastApiBridge.reset()
        }

        Function("publishState") { connected: Boolean, deviceName: String, media: String, state: String ->
            CastApiBridge.publish(connected, deviceName, media, state)
        }

        Function("publishDevices") { devices: String ->
            CastApiBridge.publishDevices(devices)
        }

        Function("relayCommand") { command: String ->
            CastApiBridge.relay(command)
        }
    }

    internal fun emit(name: String, body: Map<String, Any?>) = sendEvent(name, body)
}
