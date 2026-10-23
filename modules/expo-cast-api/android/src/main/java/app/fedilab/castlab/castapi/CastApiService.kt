package app.fedilab.castlab.castapi

import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Binder
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.Log
import android.webkit.MimeTypeMap
import app.fedilab.castlab.api.ICastService
import app.fedilab.castlab.api.ICastStateCallback
import java.io.File
import java.io.FileOutputStream

/**
 * Lets another app drive a session without CastLab in the foreground
 */
class CastApiService : Service() {

    private val binder = object : ICastService.Stub() {

        override fun apiVersion(): Int = API_VERSION

        override fun isConnected(): Boolean = CastApiBridge.isReady()

        override fun deviceName(): String = CastApiBridge.deviceName

        override fun state(): String = CastApiBridge.state

        /**
         * Runs on a binder thread, so the copy blocks the caller rather than the app
         */
        override fun cast(
            media: ParcelFileDescriptor?,
            mimeType: String?,
            displayName: String?,
            returnIntent: PendingIntent?
        ): Boolean {
            if (media == null) return false
            if (!CastApiBridge.isReady()) {
                Log.i(TAG, "Cast refused, ${CastApiBridge.readyState()}")
                closeQuietly(media)
                return false
            }

            val type = if (mimeType.isNullOrEmpty()) DEFAULT_TYPE else mimeType
            val file = receive(media, displayName, type) ?: return false
            val caller = packageManager.getNameForUid(Binder.getCallingUid()) ?: "an unknown app"
            Log.i(TAG, "$caller asked to cast ${file.name}")

            val readable = displayName?.substringAfterLast('/') ?: file.name
            val accepted =
                CastApiBridge.requestCast(Uri.fromFile(file).toString(), type, file.name, readable)
            if (accepted) {
                publishArtwork("")
                publishReturnIntent(returnIntent)
            } else {
                file.delete()
            }
            return accepted
        }

        override fun play(): Boolean = CastApiBridge.command("play", null)

        override fun pause(): Boolean = CastApiBridge.command("pause", null)

        override fun seek(positionSeconds: Int): Boolean = CastApiBridge.command("seek", positionSeconds)

        override fun setVolume(volume: Float): Boolean =
            CastApiBridge.command("setVolume", volume.coerceIn(0f, 1f).toDouble())

        override fun mute(muted: Boolean): Boolean = CastApiBridge.command("mute", muted)

        override fun disconnect(): Boolean = CastApiBridge.command("disconnect", null)

        override fun registerCallback(callback: ICastStateCallback?) = CastApiBridge.register(callback)

        override fun unregisterCallback(callback: ICastStateCallback?) = CastApiBridge.unregister(callback)

        override fun startDiscovery(): Boolean = CastApiBridge.request("startDiscovery", null)

        override fun stopDiscovery(): Boolean = CastApiBridge.request("stopDiscovery", null)

        override fun devices(): String = CastApiBridge.devices

        override fun connect(deviceId: String?): Boolean =
            if (deviceId.isNullOrEmpty()) false else CastApiBridge.request("connect", deviceId)

        override fun setArtwork(url: String?, image: ParcelFileDescriptor?): Boolean {
            if (!url.isNullOrEmpty() && isRemote(url)) {
                publishArtwork(url)
                return true
            }
            if (image == null) {
                publishArtwork("")
                return true
            }

            val file = receive(image, "artwork", "image/jpeg") ?: return false
            publishArtwork(Uri.fromFile(file).toString())
            return true
        }

        /**
         * Nothing is copied here, the receiver fetches the media itself
         */
        override fun castUri(
            url: String?,
            mimeType: String?,
            displayName: String?,
            returnIntent: PendingIntent?
        ): Boolean {
            if (url.isNullOrEmpty() || !isRemote(url)) {
                Log.i(TAG, "Cast refused, only http and https are accepted")
                return false
            }
            if (!CastApiBridge.isReady()) {
                Log.i(TAG, "Cast refused, ${CastApiBridge.readyState()}")
                return false
            }

            val type = if (mimeType.isNullOrEmpty()) DEFAULT_TYPE else mimeType
            val name = uniqueName(displayName ?: url.substringAfterLast('/'), type)
            val caller = packageManager.getNameForUid(Binder.getCallingUid()) ?: "an unknown app"
            Log.i(TAG, "$caller asked to cast $name from a url")

            val readable = displayName?.substringAfterLast('/') ?: name
            val accepted = CastApiBridge.requestCast(url, type, name, readable)
            if (accepted) {
                publishArtwork("")
                publishReturnIntent(returnIntent)
            }
            return accepted
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    /**
     * An empty uri clears the artwork
     */
    private fun publishArtwork(uri: String) {
        val intent = Intent(ACTION_SET_ARTWORK)
            .setComponent(ComponentName(packageName, MEDIA_SERVICE))
            .putExtra(EXTRA_ARTWORK_URI, uri)
        try {
            startService(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Could not hand the artwork over: ${e.message}")
        }
    }

    /**
     * Sent by name so this module stays independent of the notification one
     */
    private fun publishReturnIntent(returnIntent: PendingIntent?) {
        val intent = Intent(ACTION_SET_RETURN_INTENT)
            .setComponent(ComponentName(packageName, MEDIA_SERVICE))
            .putExtra(EXTRA_RETURN_INTENT, returnIntent)
        try {
            startService(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Could not hand the return intent over: ${e.message}")
        }
    }

    /**
     * The descriptor only lives for the duration of the call, so the media is copied first
     */
    private fun receive(media: ParcelFileDescriptor, displayName: String?, mimeType: String): File? {
        val inbox = File(cacheDir, INBOX).apply { mkdirs() }
        purge(inbox)

        val file = File(inbox, uniqueName(displayName, mimeType))
        return try {
            ParcelFileDescriptor.AutoCloseInputStream(media).use { input ->
                FileOutputStream(file).use { output -> input.copyTo(output) }
            }
            file
        } catch (e: Exception) {
            Log.w(TAG, "Could not read the shared media: ${e.message}")
            file.delete()
            null
        }
    }

    /**
     * The app copies the media into its webroot, so this one is only a staging copy
     */
    private fun purge(inbox: File) {
        val deadline = System.currentTimeMillis() - KEEP_MS
        inbox.listFiles()?.forEach { file ->
            if (file.lastModified() < deadline) file.delete()
        }
    }

    private fun uniqueName(displayName: String?, mimeType: String): String {
        val cleaned = (displayName ?: "")
            .substringAfterLast('/')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifEmpty { FALLBACK_NAME }
        val named = if (cleaned.contains('.')) cleaned else cleaned + extensionFor(mimeType)
        return "${System.nanoTime()}_$named"
    }

    private fun extensionFor(mimeType: String): String {
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
        return if (extension.isNullOrEmpty()) "" else ".$extension"
    }

    private fun closeQuietly(media: ParcelFileDescriptor) {
        try {
            media.close()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val TAG = "CastApiService"
        private const val INBOX = "castapi"
        private const val FALLBACK_NAME = "shared"
        private const val DEFAULT_TYPE = "application/octet-stream"
        private const val KEEP_MS = 10 * 60 * 1000L
        private const val API_VERSION = 1

        /**
         * A caller must not hand over a path it does not own
         */
        private fun isRemote(url: String): Boolean =
            url.startsWith("http://", true) || url.startsWith("https://", true)
        private const val MEDIA_SERVICE = "app.fedilab.castlab.mediaforeground.MediaForegroundService"
        private const val ACTION_SET_ARTWORK =
            "app.fedilab.castlab.mediaforeground.SET_ARTWORK"
        private const val EXTRA_ARTWORK_URI = "artworkUri"
        private const val ACTION_SET_RETURN_INTENT = "app.fedilab.castlab.mediaforeground.SET_RETURN_INTENT"
        private const val EXTRA_RETURN_INTENT = "returnIntent"
    }
}
