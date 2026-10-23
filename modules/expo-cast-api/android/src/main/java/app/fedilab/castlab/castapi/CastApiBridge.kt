package app.fedilab.castlab.castapi

import android.os.RemoteCallbackList
import android.util.Log
import app.fedilab.castlab.api.ICastStateCallback

/**
 * Shared point between the bound service and the JavaScript side
 */
object CastApiBridge {

    const val EVENT_COMMAND = "onCastCommand"

    const val RELAYED = "relayed"
    const val OWNER_LOST = "owner-lost"
    const val NOT_OWNED = "not-owned"

    const val EVENT_CAST = "onCastRequest"

    private const val NO_STATE = """{"connected":false}"""
    private const val NO_DEVICE = "[]"

    @Volatile
    private var module: CastApiModule? = null

    @Volatile
    var connected: Boolean = false
        private set

    @Volatile
    var deviceName: String = ""
        private set

    @Volatile
    var state: String = NO_STATE
        private set

    // Compared with the media playing to tell whether a caller still owns the session
    @Volatile
    private var requestedMedia: String = ""

    @Volatile
    private var currentMedia: String = ""

    @Volatile
    var devices: String = NO_DEVICE
        private set

    private const val TAG = "CastApiBridge"

    private val callbacks = RemoteCallbackList<ICastStateCallback>()

    fun attach(instance: CastApiModule) {
        module = instance
    }

    fun detach(instance: CastApiModule) {
        if (module === instance) {
            module = null
            reset()
        }
    }

    /**
     * The sockets close with the activity, so the session is gone whatever JS last published
     */
    fun reset() {
        requestedMedia = ""
        devices = NO_DEVICE
        publish(false, "", "", NO_STATE)
    }

    /**
     * A caller may only drive a session the user has already established
     */
    fun isReady(): Boolean = module != null && connected

    fun readyState(): String = "engine=${module != null} connected=$connected"

    fun publish(connected: Boolean, deviceName: String, media: String, state: String) {
        if (connected != this.connected) Log.i(TAG, "connected $connected, device $deviceName")
        if (media != this.currentMedia) Log.i(TAG, "playing $media, requested $requestedMedia")
        this.connected = connected
        this.deviceName = deviceName
        this.currentMedia = media
        this.state = state
        broadcast(state)
    }

    fun ownsSession(): Boolean = requestedMedia.isNotEmpty() && requestedMedia == currentMedia

    fun relay(command: String): String {
        if (!ownsSession()) {
            Log.i(TAG, "$command not owned, requested $requestedMedia, playing $currentMedia")
            return NOT_OWNED
        }
        if (broadcastCommand(command) > 0) return RELAYED
        Log.i(TAG, "$command lost its caller, session released")
        // A caller that cannot answer releases the session
        requestedMedia = ""
        return OWNER_LOST
    }

    fun publishDevices(devices: String) {
        this.devices = devices
        broadcastDevices(devices)
    }

    fun register(callback: ICastStateCallback?) {
        if (callback == null) return
        callbacks.register(callback)
        // The caller gets what is known without waiting for the next change
        try {
            callback.onStateChanged(state)
            callback.onDevicesChanged(devices)
        } catch (_: Exception) {
        }
    }

    fun unregister(callback: ICastStateCallback?) {
        if (callback != null) callbacks.unregister(callback)
    }

    /**
     * Only needs the app running, unlike a command which needs a session
     */
    fun request(name: String, value: Any?): Boolean {
        val target = module ?: return false
        target.emit(EVENT_COMMAND, mapOf("command" to name, "value" to value))
        return true
    }

    fun command(name: String, value: Any?): Boolean {
        val target = module ?: return false
        if (!connected) return false
        target.emit(EVENT_COMMAND, mapOf("command" to name, "value" to value))
        return true
    }

    fun requestCast(uri: String, mimeType: String, name: String, title: String): Boolean {
        val target = module ?: return false
        if (!connected) return false
        val item = mapOf("uri" to uri, "name" to name, "mimeType" to mimeType, "title" to title)
        target.emit(EVENT_CAST, mapOf("items" to listOf(item)))
        requestedMedia = name
        return true
    }

    @Synchronized
    private fun broadcastDevices(devices: String) {
        val count = callbacks.beginBroadcast()
        for (index in 0 until count) {
            try {
                callbacks.getBroadcastItem(index).onDevicesChanged(devices)
            } catch (_: Exception) {
            }
        }
        callbacks.finishBroadcast()
    }

    @Synchronized
    private fun broadcastCommand(command: String): Int {
        var reached = 0
        val count = callbacks.beginBroadcast()
        for (index in 0 until count) {
            try {
                callbacks.getBroadcastItem(index).onCommand(command)
                reached++
            } catch (_: Exception) {
            }
        }
        callbacks.finishBroadcast()
        return reached
    }

    @Synchronized
    private fun broadcast(state: String) {
        val count = callbacks.beginBroadcast()
        for (index in 0 until count) {
            try {
                callbacks.getBroadcastItem(index).onStateChanged(state)
            } catch (_: Exception) {
            }
        }
        callbacks.finishBroadcast()
    }
}
