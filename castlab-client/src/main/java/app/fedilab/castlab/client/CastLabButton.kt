package app.fedilab.castlab.client

import android.app.AlertDialog
import android.content.Context
import android.util.AttributeSet
import android.widget.ImageView
import android.widget.Toast

/**
 * A cast button that follows the session and picks a receiver.
 */
class CastLabButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ImageView(context, attrs, defStyleAttr), CastLabClient.Listener {

    /** Called once a receiver is connected */
    fun interface MediaProvider {
        fun castOn(client: CastLabClient)
    }

    private var client: CastLabClient? = null
    private var provider: MediaProvider? = null
    private var devices: List<CastDevice> = emptyList()
    private var connecting = false
    private var connected = false

    init {
        scaleType = ScaleType.CENTER_INSIDE
        adjustViewBounds = true
        setImageResource(R.drawable.ic_castlab_idle)
        isClickable = true
        isFocusable = true
        contentDescription = context.getString(R.string.castlab_cast)
        setOnClickListener { onPressed() }
    }

    /**
     * Without one the button only connects and disconnects
     */
    fun setMediaProvider(provider: MediaProvider?) {
        this.provider = provider
    }

    fun attach(client: CastLabClient) {
        this.client = client
        client.addListener(this)
        connected = client.isConnected()
        refresh()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        client?.removeListener(this)
    }

    override fun onConnected(apiVersion: Int) = refresh()

    override fun onDisconnected() {
        connected = false
        connecting = false
        refresh()
    }

    override fun onState(state: CastState) {
        val opened = state.connected && !connected
        connected = state.connected
        if (state.connected) connecting = false
        refresh()
        if (opened) client?.let { provider?.castOn(it) }
    }

    override fun onDevices(devices: List<CastDevice>) {
        this.devices = devices
        if (connecting) showPicker()
    }

    override fun onCommand(command: CastCommand) = Unit

    private fun onPressed() {
        val bound = client
        if (bound == null || !CastLab.isInstalled(context)) {
            CastLab.openInstallPage(context)
            return
        }
        if (connected) showRunning(bound) else startPicking(bound)
    }

    private fun startPicking(bound: CastLabClient) {
        // Discovery fails until CastLab has been launched once
        if (!bound.startDiscovery()) {
            Toast.makeText(context, R.string.castlab_open_first, Toast.LENGTH_LONG).show()
            return
        }
        devices = bound.devices()
        connecting = true
        refresh()
        showPicker()
    }

    private var picker: AlertDialog? = null
    private var rebuilding = false

    private fun showPicker() {
        val bound = client ?: return
        // Dismissing to rebuild the list is not a user cancel
        rebuilding = true
        picker?.dismiss()
        rebuilding = false

        val names: Array<CharSequence> =
            devices.map { "${it.name}, ${it.protocol}" as CharSequence }.toTypedArray()
        val builder = AlertDialog.Builder(context).setTitle(R.string.castlab_pick)

        if (names.isEmpty()) {
            builder.setMessage(R.string.castlab_searching)
        } else {
            builder.setItems(names) { _, index ->
                bound.connect(devices[index].id)
                bound.stopDiscovery()
                connecting = false
            }
        }

        val dialog = builder.create()
        dialog.setOnDismissListener {
            if (rebuilding) return@setOnDismissListener
            picker = null
            connecting = false
            bound.stopDiscovery()
            refresh()
        }
        dialog.show()
        picker = dialog
    }

    private fun showRunning(bound: CastLabClient) {
        val builder = AlertDialog.Builder(context)
            .setTitle(bound.deviceName())
        provider?.let { source ->
            builder.setNeutralButton(R.string.castlab_send) { _, _ -> source.castOn(bound) }
        }
        builder
            .setPositiveButton(R.string.castlab_stop) { _, _ ->
                bound.disconnect()
                connected = false
                refresh()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun refresh() {
        setImageResource(
            when {
                connected -> R.drawable.ic_castlab_connected
                connecting -> R.drawable.ic_castlab_connecting
                else -> R.drawable.ic_castlab_idle
            }
        )
    }
}
