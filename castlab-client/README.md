# castlab-client

Casts the pictures and videos your app shows to a TV, through CastLab. Your app
keeps the screen, CastLab handles the receiver in the background.

## Setup

The library is not published yet, so point at the folder in `settings.gradle`.

```groovy
include ':castlab-client'
project(':castlab-client').projectDir = file('path/to/castlab-client')
```

```groovy
dependencies {
    implementation project(':castlab-client')
}
```

The manifest needs nothing, the library declares the `<queries>` entry itself.

## Binding

Bind in `onCreate` and unbind in `onDestroy`. Unbinding when the screen is
hidden would cut the notification buttons off from your app.

```kotlin
class GalleryActivity : Activity(), CastLabClient.Listener {

    private lateinit var castlab: CastLabClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        castlab = CastLabClient(this, this)
        castlab.bind()
    }

    override fun onDestroy() {
        super.onDestroy()
        castlab.unbind()
    }
}
```

`bind` returns false when CastLab is not installed.

## Listener

```kotlin
override fun onConnected(apiVersion: Int) {}
override fun onDisconnected() {}
override fun onState(state: CastState) {}        // connected, device, media, isPlaying, volume, position, duration
override fun onDevices(devices: List<CastDevice>) {}
override fun onCommand(command: CastCommand) {}  // PREVIOUS or NEXT, pressed in the casting notification
```

## CastLabButton

A view that opens the receiver picker when nothing is connected, and offers to
stop or send the current media otherwise. Put it in a layout and attach the
client.

```xml
<app.fedilab.castlab.client.CastLabButton
    android:id="@+id/castButton"
    android:layout_width="48dp"
    android:layout_height="48dp" />
```

```kotlin
findViewById<CastLabButton>(R.id.castButton).apply {
    attach(castlab)
    setMediaProvider { client -> client.cast(currentPicture, "image/jpeg", "beach.jpg") {} }
}
```

The media provider is called as soon as a receiver is connected, and from the
dialog while one is. Without it the button only opens and closes sessions.

When CastLab is missing the button opens its install page. When CastLab has
never been launched, discovery fails and a toast asks to open it once.

## cast

```kotlin
castlab.cast(picture, "image/jpeg", "beach.jpg") { result ->
    when (result) {
        CastResult.SENT -> {}
        CastResult.NO_SESSION -> shareToCastLab(picture)
        CastResult.NOT_INSTALLED -> CastLab.openInstallPage(this)
        else -> {}
    }
}
```

The file is read through a descriptor off the main thread, and the callback
runs on the main thread.

`NO_SESSION` means no receiver is connected. Either show the picker through
`CastLabButton`, or hand the media to CastLab, which opens on its receiver
list.

```kotlin
private fun shareToCastLab(picture: Uri) {
    val intent = Intent(Intent.ACTION_SEND)
        .setPackage(CastLab.PACKAGE)
        .setType("image/jpeg")
        .putExtra(Intent.EXTRA_STREAM, picture)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    startActivity(intent)
}
```

An optional `PendingIntent` reopens your app from the casting notification
instead of CastLab.

## castUri

A media the TV can reach over `http` or `https` is sent as an address. Nothing
is downloaded or copied.

```kotlin
castlab.castUri("https://example.org/clip.mp4", "video/mp4", "clip.mp4")
```

## castTracks

For sources where video and audio are separate tracks. The library writes a
DASH manifest describing both and sends it through `cast`.

```kotlin
castlab.castTracks(
    CastTrack(videoUrl, "video/mp4", "avc1.64001f", 1_200_000, 1280, 720, "0-739", "740-2359"),
    CastTrack(audioUrl, "audio/mp4", "mp4a.40.2", 130_000),
    "My video",
    durationSeconds
) { result -> }
```

Pass the byte ranges of the init and index sections, receivers do not look for
the index themselves.

## setArtwork

The picture shown in the casting notification. Call it after a cast, with a
url or a local uri.

```kotlin
castlab.setArtwork(thumbnailUri)
```

## Playlists

CastLab plays one media at a time. Previous and next from the casting
notification arrive in `onCommand`, and your app sends the neighbour.

```kotlin
class Album(private val castlab: CastLabClient, private val items: List<Uri>) {

    private var index = 0

    fun castCurrent() {
        val item = items[index]
        castlab.cast(item, typeOf(item), nameOf(item)) {}
    }

    fun move(step: Int) {
        index = (index + step + items.size) % items.size
        castCurrent()
    }
}

override fun onCommand(command: CastCommand) {
    album.move(if (command == CastCommand.NEXT) 1 else -1)
}
```

The same call arrives when the autoplay delay set in CastLab elapses. Your own
previous and next buttons should call `move` too, so both paths agree.

If your app is killed, the media stays on the TV but nobody answers the
notification. On relaunch, `onState` carries the name of what plays, match it
against your list to restore the index.

## Picking a receiver without the button

```kotlin
castlab.startDiscovery()
// receivers arrive in onDevices, the ones already known arrive at once
castlab.connect(device.id)
castlab.stopDiscovery()
```

`stopDiscovery` stops it for everyone, so call it once connected and never when
your screen closes.

## Playback

`play`, `pause`, `seek`, `setVolume`, `mute` and `disconnect` are plain calls.
Playback belongs to CastLab once casting starts.

## More

[docs/INTEGRATION.md](../docs/INTEGRATION.md) describes the AIDL service
underneath. [samples/gallery-demo](../samples/gallery-demo) is a working app
that uses everything above.
