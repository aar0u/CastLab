package app.fedilab.castlab.sample

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import app.fedilab.castlab.client.CastCommand
import app.fedilab.castlab.client.CastDevice
import app.fedilab.castlab.client.CastLab
import app.fedilab.castlab.client.CastLabButton
import app.fedilab.castlab.client.CastLabClient
import app.fedilab.castlab.client.CastResult
import app.fedilab.castlab.client.CastState
import app.fedilab.castlab.client.CastTrack

class MainActivity : Activity(), CastLabClient.Listener {

    private lateinit var client: CastLabClient
    private lateinit var status: TextView
    private lateinit var preview: ImageView
    private lateinit var deviceSpinner: Spinner
    private lateinit var remoteUrl: EditText
    private lateinit var videoUrl: EditText
    private lateinit var audioUrl: EditText
    private lateinit var tracksDuration: EditText
    private lateinit var volume: SeekBar
    private var draggingVolume = false

    private val deviceIds = mutableListOf<String>()
    private val items = mutableListOf<Uri>()
    private var index = 0
    private var apiVersion = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // The window draws behind the system bars from API 35
        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard))
            insets
        }
        WindowCompat.getInsetsController(window, root).run {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        status = findViewById(R.id.status)
        preview = findViewById(R.id.preview)
        deviceSpinner = findViewById(R.id.devices)
        remoteUrl = findViewById(R.id.remoteUrl)
        videoUrl = findViewById(R.id.videoUrl)
        audioUrl = findViewById(R.id.audioUrl)
        tracksDuration = findViewById(R.id.tracksDuration)

        findViewById<Button>(R.id.pick).setOnClickListener { pickMedia() }
        findViewById<Button>(R.id.discover).setOnClickListener { client.startDiscovery() }
        findViewById<Button>(R.id.connect).setOnClickListener { connectSelected() }
        findViewById<Button>(R.id.disconnect).setOnClickListener { client.disconnect() }
        findViewById<Button>(R.id.cast).setOnClickListener { castCurrent() }
        findViewById<Button>(R.id.previous).setOnClickListener { browse(-1) }
        findViewById<Button>(R.id.next).setOnClickListener { browse(1) }
        findViewById<Button>(R.id.castRemote).setOnClickListener { castRemote() }
        findViewById<Button>(R.id.setArtwork).setOnClickListener { setArtwork() }
        findViewById<Button>(R.id.castTracks).setOnClickListener { castTracks() }
        findViewById<Button>(R.id.openInCastLab).setOnClickListener { openInCastLab() }
        findViewById<Button>(R.id.play).setOnClickListener { client.play() }
        findViewById<Button>(R.id.pause).setOnClickListener { client.pause() }

        volume = findViewById(R.id.volume)
        volume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {}
            override fun onStartTrackingTouch(bar: SeekBar?) {
                draggingVolume = true
            }
            override fun onStopTrackingTouch(bar: SeekBar?) {
                draggingVolume = false
                client.setVolume((bar?.progress ?: 0) / 100f)
            }
        })

        client = CastLabClient(this, this)
        // The notification buttons cannot reach an activity that unbinds when hidden
        if (!client.bind()) {
            status.text = "CastLab is not installed"
        }
        findViewById<CastLabButton>(R.id.castButton).attach(client)
        showCurrent()
    }

    override fun onDestroy() {
        super.onDestroy()
        client.unbind()
    }

    private fun pickMedia() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        try {
            startActivityForResult(intent, PICK_MEDIA)
        } catch (e: Exception) {
            Toast.makeText(this, "No picker on this device", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_MEDIA || resultCode != RESULT_OK || data == null) return

        val picked = mutableListOf<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (position in 0 until clip.itemCount) picked.add(clip.getItemAt(position).uri)
        } else {
            data.data?.let { picked.add(it) }
        }

        if (picked.isEmpty()) return
        items.clear()
        items.addAll(picked)
        index = 0
        showCurrent()
    }

    override fun onConnected(apiVersion: Int) {
        this.apiVersion = apiVersion
        report()
    }

    override fun onDisconnected() {
        deviceIds.clear()
        deviceSpinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, emptyList<String>()
        )
        status.text = "Service lost"
    }

    override fun onState(state: CastState) {
        syncIndex(state.media)
        syncVolume(state.volume)
        report(state)
    }

    private fun syncVolume(level: Float) {
        if (draggingVolume) return
        if (level in 0f..1f) volume.progress = (level * 100).toInt()
    }

    /**
     * A relaunched caller picks its position back up from the media being cast
     */
    private fun syncIndex(media: String) {
        if (media.isEmpty()) return

        // The staged copy keeps the sent name as suffix
        val position = items.indexOfFirst { media.endsWith(staged(displayName(it))) }
        if (position >= 0 && position != index) {
            index = position
            showCurrent()
        }
    }

    override fun onDevices(devices: List<CastDevice>) {
        deviceIds.clear()
        devices.forEach { deviceIds.add(it.id) }
        val names = devices.map { "${it.name}, ${it.protocol}" }
        deviceSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
    }

    override fun onCommand(command: CastCommand) {
        move(if (command == CastCommand.PREVIOUS) -1 else 1)
        castCurrent()
    }

    private fun connectSelected() {
        val position = deviceSpinner.selectedItemPosition
        if (position in deviceIds.indices) client.connect(deviceIds[position])
    }

    private fun browse(step: Int) {
        move(step)
        if (client.isConnected()) castCurrent()
    }

    private fun move(step: Int) {
        if (items.isEmpty()) return
        index = (index + step + items.size) % items.size
        showCurrent()
    }

    private fun showCurrent() {
        val uri = current()
        report()
        preview.setImageDrawable(null)
        preview.visibility = View.GONE
        if (uri == null) return

        if (typeOf(uri).startsWith("video/")) {
            showVideoFrame(uri)
            return
        }
        preview.setImageURI(uri)
        preview.visibility = View.VISIBLE
    }

    private fun showVideoFrame(uri: Uri) {
        Thread {
            val retriever = MediaMetadataRetriever()
            val frame = try {
                retriever.setDataSource(this, uri)
                retriever.getFrameAtTime(0)
            } catch (e: Exception) {
                null
            } finally {
                retriever.release()
            }
            runOnUiThread {
                if (frame == null || uri != current()) return@runOnUiThread
                preview.setImageBitmap(frame)
                preview.visibility = View.VISIBLE
            }
        }.start()
    }

    private fun castCurrent() {
        val uri = current()
        if (uri == null) {
            Toast.makeText(this, "Pick media first", Toast.LENGTH_SHORT).show()
            return
        }
        val type = typeOf(uri)
        val name = displayName(uri)
        client.cast(uri, type, name, returnIntent()) { result -> report(result, name) }
    }

    private fun report(result: CastResult, name: String) {
        val message = when (result) {
            CastResult.SENT -> "Casting $name"
            CastResult.NO_SESSION -> "Connect to a receiver first"
            CastResult.NOT_BOUND -> "Not bound to CastLab"
            CastResult.REFUSED -> "CastLab refused this media"
            CastResult.NOT_INSTALLED -> "CastLab is not installed"
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        if (result == CastResult.NOT_INSTALLED) CastLab.openInstallPage(this)
    }

    private fun castRemote() {
        val url = remoteUrl.text.toString().trim()
        if (url.isEmpty()) {
            Toast.makeText(this, "Enter a url first", Toast.LENGTH_SHORT).show()
            return
        }

        val name = url.substringAfterLast('/').substringBefore('?').ifEmpty { "remote" }
        val extension = name.substringAfterLast('.', "").lowercase()
        // MimeTypeMap does not know streaming manifests
        val type = when (extension) {
            "mpd" -> "application/dash+xml"
            "m3u8" -> "application/vnd.apple.mpegurl"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "video/mp4"
        }
        report(client.castUri(url, type, name, returnIntent()), name)
    }

    private fun setArtwork() {
        val uri = current()
        if (uri == null || !typeOf(uri).startsWith("image/")) {
            Toast.makeText(this, "Pick a picture first", Toast.LENGTH_SHORT).show()
            return
        }
        val message = if (client.setArtwork(uri)) "Artwork sent" else "Artwork refused"
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun castTracks() {
        val video = track(videoUrl, "video/mp4", "avc1.64001f", 1_200_000, 1280, 720)
        val audio = track(audioUrl, "audio/mp4", "mp4a.40.2", 130_000)
        if (video == null || audio == null) {
            Toast.makeText(this, "Enter both track urls first", Toast.LENGTH_SHORT).show()
            return
        }
        val duration = tracksDuration.text.toString().toIntOrNull() ?: 600
        client.castTracks(video, audio, "Two tracks", duration, returnIntent()) { result ->
            report(result, "two tracks")
        }
    }

    /**
     * Byte ranges ride in the fragment, video.mp4#0-739/740-2359
     */
    private fun track(
        field: EditText,
        mimeType: String,
        codec: String,
        bitrate: Int,
        width: Int = 0,
        height: Int = 0
    ): CastTrack? {
        val text = field.text.toString().trim()
        if (text.isEmpty()) return null
        val ranges = text.substringAfter('#', "").split('/')
        return CastTrack(
            text.substringBefore('#'), mimeType, codec, bitrate, width, height,
            ranges.getOrNull(0)?.ifEmpty { null }, ranges.getOrNull(1)?.ifEmpty { null }
        )
    }

    /**
     * Share intent path, without the library
     */
    private fun openInCastLab() {
        val uri = current()
        if (uri == null) {
            Toast.makeText(this, "Pick media first", Toast.LENGTH_SHORT).show()
            return
        }
        share(uri, typeOf(uri))
    }

    /**
     * The fallback every integration needs, since a cold CastLab answers nothing
     */
    private fun share(uri: Uri, mimeType: String) {
        val intent = Intent(Intent.ACTION_SEND)
            .setPackage(CASTLAB)
            .setType(mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send(intent)
    }

    private fun send(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "CastLab is not installed", Toast.LENGTH_SHORT).show()
            CastLab.openInstallPage(this)
        }
    }

    private fun returnIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun current(): Uri? = items.getOrNull(index)

    private fun typeOf(uri: Uri): String = contentResolver.getType(uri) ?: "application/octet-stream"

    private fun displayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getString(0)
            }
        return uri.lastPathSegment ?: "media"
    }

    /**
     * The same cleaning CastLab applies before staging
     */
    private fun staged(name: String): String =
        name.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")

    private fun report(state: CastState? = null) {
        val item = current()?.let { "${index + 1}/${items.size} ${displayName(it)}" } ?: "nothing picked"
        val session = state?.let {
            "connected ${it.connected}, device ${it.device.ifEmpty { "none" }}, " +
                "playing ${it.isPlaying}, volume ${(it.volume * 100).toInt()}%"
        } ?: "connected ${client.isConnected()}"
        status.text = "api $apiVersion\n$session\n$item"
    }

    companion object {
        private const val PICK_MEDIA = 1
        private const val CASTLAB = "app.fedilab.castlab"
    }
}
