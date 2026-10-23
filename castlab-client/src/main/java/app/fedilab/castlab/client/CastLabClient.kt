package app.fedilab.castlab.client

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import app.fedilab.castlab.api.ICastService
import app.fedilab.castlab.api.ICastStateCallback
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class CastDevice(val id: String, val name: String, val protocol: String)

data class CastState(
    val connected: Boolean,
    val device: String,
    val media: String,
    val position: Int,
    val duration: Int,
    val isPlaying: Boolean,
    val volume: Float,
    val muted: Boolean
)

/** Previous and next from the casting notification */
enum class CastCommand { PREVIOUS, NEXT }

enum class CastResult {
    SENT,
    NOT_INSTALLED,
    NOT_BOUND,
    NO_SESSION,
    REFUSED
}

fun interface CastCallback {
    fun onResult(result: CastResult)
}

/**
 * Drives a CastLab session from another app.
 */
class CastLabClient(private val context: Context, private val listener: Listener) {

    interface Listener {
        fun onConnected(apiVersion: Int)
        fun onDisconnected()
        fun onState(state: CastState)
        fun onDevices(devices: List<CastDevice>)
        fun onCommand(command: CastCommand)
    }

    private val main = Handler(Looper.getMainLooper())
    private var service: ICastService? = null
    private val extras = mutableListOf<Listener>()

    /** For views such as CastLabButton */
    fun addListener(listener: Listener) {
        if (!extras.contains(listener)) extras.add(listener)
    }

    fun removeListener(listener: Listener) {
        extras.remove(listener)
    }

    private fun everyone(): List<Listener> = listOf(listener) + extras

    var apiVersion: Int = 0
        private set

    private val callback = object : ICastStateCallback.Stub() {
        override fun onStateChanged(state: String?) {
            val parsed = parseState(state ?: return)
            main.post { everyone().forEach { it.onState(parsed) } }
        }

        override fun onCommand(command: String?) {
            val parsed = if (command == "previous") CastCommand.PREVIOUS else CastCommand.NEXT
            main.post { everyone().forEach { it.onCommand(parsed) } }
        }

        override fun onDevicesChanged(devices: String?) {
            val parsed = parseDevices(devices ?: "[]")
            main.post { everyone().forEach { it.onDevices(parsed) } }
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val bound = ICastService.Stub.asInterface(binder)
            service = bound
            try {
                bound.registerCallback(callback)
                apiVersion = bound.apiVersion()
                everyone().forEach { it.onConnected(apiVersion) }
            } catch (e: Exception) {
                Log.w(TAG, "Could not register: ${e.message}")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            everyone().forEach { it.onDisconnected() }
        }

        /**
         * Happens when CastLab is reinstalled
         */
        override fun onBindingDied(name: ComponentName?) {
            service = null
            try {
                context.unbindService(this)
            } catch (e: Exception) {
                Log.w(TAG, "Could not drop the dead binding: ${e.message}")
            }
            bind()
        }
    }

    /**
     * False when CastLab is not installed
     */
    fun bind(): Boolean {
        if (!CastLab.isInstalled(context)) return false
        val intent = Intent(BIND_ACTION).setPackage(CastLab.PACKAGE)
        return context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }

    fun unbind() {
        try {
            service?.unregisterCallback(callback)
            context.unbindService(connection)
        } catch (e: Exception) {
            Log.w(TAG, "Could not unbind: ${e.message}")
        }
        service = null
    }

    fun isConnected(): Boolean = call { it.isConnected() } ?: false

    fun deviceName(): String = call { it.deviceName() } ?: ""

    fun devices(): List<CastDevice> = parseDevices(call { it.devices() } ?: "[]")

    fun state(): CastState? = call { it.state() }?.let { parseState(it) }

    fun startDiscovery() = call { it.startDiscovery() } ?: false

    /**
     * Stops the discovery for everyone
     */
    fun stopDiscovery() = call { it.stopDiscovery() } ?: false

    fun connect(deviceId: String) = call { it.connect(deviceId) } ?: false

    fun play() = call { it.play() } ?: false

    fun pause() = call { it.pause() } ?: false

    fun seek(positionSeconds: Int) = call { it.seek(positionSeconds) } ?: false

    fun setVolume(volume: Float) = call { it.setVolume(volume) } ?: false

    fun mute(muted: Boolean) = call { it.mute(muted) } ?: false

    fun disconnect() = call { it.disconnect() } ?: false

    /**
     * Reads the file off the main thread, the callback runs on it
     */
    @JvmOverloads
    fun cast(
        uri: Uri,
        mimeType: String,
        displayName: String,
        returnIntent: PendingIntent? = null,
        result: CastCallback
    ) {
        val bound = service
        if (bound == null) {
            result.onResult(refusalWithoutService())
            return
        }
        Thread {
            val answer = try {
                val accepted = context.contentResolver.openFileDescriptor(uri, "r")
                    ?.use { descriptor ->
                        bound.cast(descriptor, mimeType, displayName, returnIntent)
                    } ?: false
                if (accepted) CastResult.SENT else refusal()
            } catch (e: Exception) {
                Log.w(TAG, "Cast failed: ${e.message}")
                CastResult.REFUSED
            }
            main.post { result.onResult(answer) }
        }.start()
    }

    /**
     * The receiver fetches the url itself
     */
    @JvmOverloads
    fun castUri(
        url: String,
        mimeType: String,
        displayName: String,
        returnIntent: PendingIntent? = null
    ): CastResult {
        if (service == null) return refusalWithoutService()
        val accepted = call { it.castUri(url, mimeType, displayName, returnIntent) } ?: false
        return if (accepted) CastResult.SENT else refusal()
    }

    /**
     * Joins separate video and audio tracks in a DASH manifest
     */
    @JvmOverloads
    fun castTracks(
        video: CastTrack,
        audio: CastTrack,
        displayName: String,
        durationSeconds: Int,
        returnIntent: PendingIntent? = null,
        result: CastCallback
    ) {
        val manifest = try {
            File(context.cacheDir, "castlab-tracks.mpd").apply {
                writeText(DashManifest.of(video, audio, durationSeconds))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not write the manifest: ${e.message}")
            result.onResult(CastResult.REFUSED)
            return
        }

        val name = if (displayName.endsWith(".mpd")) displayName else "$displayName.mpd"
        cast(Uri.fromFile(manifest), "application/dash+xml", name, returnIntent, result)
    }

    /**
     * Picture of the casting notification
     */
    fun setArtwork(url: String): Boolean {
        return call { it.setArtwork(url, null) } ?: false
    }

    fun setArtwork(uri: Uri): Boolean {
        return try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                call { it.setArtwork("", descriptor) } ?: false
            } ?: false
        } catch (e: Exception) {
            Log.w(TAG, "Artwork failed: ${e.message}")
            false
        }
    }

    private fun refusalWithoutService(): CastResult =
        if (CastLab.isInstalled(context)) CastResult.NOT_BOUND else CastResult.NOT_INSTALLED

    private fun refusal(): CastResult =
        if (isConnected()) CastResult.REFUSED else CastResult.NO_SESSION

    private fun <T> call(block: (ICastService) -> T): T? {
        val bound = service ?: return null
        return try {
            block(bound)
        } catch (e: Exception) {
            Log.w(TAG, "Call failed: ${e.message}")
            null
        }
    }

    private fun parseDevices(json: String): List<CastDevice> = try {
        val array = JSONArray(json)
        (0 until array.length()).map { position ->
            val device = array.getJSONObject(position)
            CastDevice(
                device.optString("id"),
                device.optString("name"),
                device.optString("protocol")
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun parseState(json: String): CastState = try {
        val state = JSONObject(json)
        CastState(
            state.optBoolean("connected"),
            state.optString("device"),
            state.optString("media"),
            state.optInt("position"),
            state.optInt("duration"),
            state.optBoolean("isPlaying"),
            state.optDouble("volume", 0.0).toFloat(),
            state.optBoolean("muted")
        )
    } catch (e: Exception) {
        CastState(false, "", "", 0, 0, false, 0f, false)
    }

    companion object {
        const val BIND_ACTION = "app.fedilab.castlab.api.ICastService"

        private const val TAG = "CastLabClient"
    }
}
