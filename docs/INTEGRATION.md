# Casting from another app

CastLab can be driven by another Android app through a bound AIDL service. The
calling app sends a photo, a video or an audio file to the connected receiver,
and controls playback, without CastLab ever coming to the foreground.

This is meant for apps that already show media of their own, a gallery or a
music player, and want casting without implementing FCast or DLNA, and without
running a local HTTP server.

Nothing here replaces `ACTION_SEND`. Sharing to CastLab still works and still
opens the app, which is the right behavior when the user picks CastLab from the
share sheet. The service is for the case where a session is already running.

## What you need

The simplest way in is [`castlab-client`](../castlab-client), a small library
that carries the contract, binds the service, and hands back typed devices and
state. It also merges the `<queries>` entry every consumer needs, so there is
nothing to add to the manifest.

```groovy
dependencies {
    implementation project(':castlab-client')
}
```

The rest of this page describes the service itself, which the library mirrors
one to one. Everything below applies whether it is called through the library or
directly.

To talk to the service without the library, enable AIDL in the module.

```groovy
android {
    buildFeatures {
        aidl true
    }
}
```

Copy the two contract files into `src/main/aidl/app/fedilab/castlab/api/`,
keeping the package and the file names. Both sides must generate from the same
sources, so copy them rather than rewriting them.

- [`ICastService.aidl`](../api/aidl/app/fedilab/castlab/api/ICastService.aidl)
- [`ICastStateCallback.aidl`](../api/aidl/app/fedilab/castlab/api/ICastStateCallback.aidl)

Then declare the package, otherwise Android 11 and later hide CastLab from the
app and every call below fails as if it were not installed.

```xml
<queries>
    <package android:name="app.fedilab.castlab" />
</queries>
```

## Binding

The bind action is the interface name, and the target package is
`app.fedilab.castlab`.

```kotlin
val intent = Intent("app.fedilab.castlab.api.ICastService")
    .setPackage("app.fedilab.castlab")

context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
```

To find out whether CastLab is installed at all, without binding:

```kotlin
val available = context.packageManager.queryIntentServices(intent, 0).isNotEmpty()
```

## Staying bound

Stay bound for as long as you want to drive the session, not only while your
screen is visible. This is the easiest mistake to make.

If you unbind in `onStop`, your callback is unregistered as soon as the user
leaves your app. The previous and next buttons of the notification then reach
nobody, and CastLab releases the session. Sending a media file still works,
because those calls go the other way, so the problem is easy to miss.

For a single activity, bind in `onCreate` and unbind in `onDestroy`.

```kotlin
override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    client.bind()
}

override fun onDestroy() {
    super.onDestroy()
    client.unbind()
}
```

If your activity can be destroyed while the cast goes on, bind from a service of
your own instead. The rule does not change, the binding has to live as long as
you want to own the buttons.

Handle `onBindingDied` as well. When CastLab is updated or reinstalled, Android
drops the binding and never restores it. The service reference can still look
usable while CastLab no longer holds the callback. Unbind and bind again.

```kotlin
override fun onBindingDied(name: ComponentName?) {
    context.unbindService(this)
    bind()
}
```

## Sending a media file

`cast` takes an open file descriptor, so no content URI permission is involved.
Open the descriptor from your own resolver and let CastLab read it.

```kotlin
val service = ICastService.Stub.asInterface(binder)

if (service.isConnected()) {
    context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
        service.cast(descriptor, mimeType, displayName, returnIntent)
    }
} else {
    // No receiver selected yet, so let the user pick one in CastLab
    context.startActivity(shareIntent)
}
```

`isConnected` is the whole decision. It returns true only when the user has
already connected a receiver in CastLab, so the media can be sent silently. When
it returns false, fall back to your existing `ACTION_SEND`. That path opens
CastLab, which is expected, since the user has to choose a device anyway.

Call this off the main thread. The descriptor is copied while the call runs, so
a large video takes as long as the copy.

`returnIntent` is optional and may be null. When you pass one, the casting
notification opens your app instead of CastLab, so the user comes back to the
screen the media was picked from.

```kotlin
val returnIntent = PendingIntent.getActivity(
    context,
    0,
    Intent(context, ViewerActivity::class.java),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
)
```

### Media already on the web

A media reachable over HTTP is sent as a url, and the receiver fetches it
itself. Nothing is read, copied or served by CastLab, so a large file costs
nothing.

```kotlin
service.castUri(
    "https://example.org/clip.mp4",
    "video/mp4",
    "clip.mp4",
    returnIntent
)
```

Only `http` and `https` are accepted. A local path is refused, CastLab will not
read a location the caller hands it. Send local media through `cast` and its
file descriptor, which is what the descriptor is for.

### Media split in two tracks

Adaptive sources keep picture and sound apart, so no single address plays both.
The service takes a manifest describing the two, sent through `cast` like any
other file, with the type `application/dash+xml`.

Writing that manifest is what [`castlab-client`](../castlab-client) does with
`castTracks`.

## Picking a receiver

When nothing is connected, a caller can run the discovery itself instead of
sending the user to CastLab.

```kotlin
service.startDiscovery()
```

Receivers arrive through `onDevicesChanged` on the callback, as a JSON array,
and `devices()` returns the current list at any time.

Your callback also receives that list as soon as it registers, so a receiver
CastLab already knows about shows up without asking for anything. Run a
discovery when the list comes back empty, or to refresh it.

```json
[
  { "id": "uuid:1234", "name": "Living room TV", "protocol": "fcast" }
]
```

Connect with the id of the one the user picked, then stop the discovery.

```kotlin
service.connect(deviceId)
service.stopDiscovery()
```

`stopDiscovery` stops the discovery for everyone, CastLab and any other app
included, since there is only one. Call it right after connecting and nowhere
else. In particular never call it when your screen goes away, or you cut a
search the user started somewhere else.

This only works while CastLab is running, since the service alone cannot start
the app engine. On a cold CastLab every call returns false or an empty list, and
the `ACTION_SEND` fallback stays the way in. Always keep it.

## Controlling playback

Every control returns true when the command was accepted, false when no session
is running.

| Method | Notes |
| --- | --- |
| `play()` | |
| `pause()` | |
| `seek(int positionSeconds)` | Seconds, not milliseconds |
| `setVolume(float volume)` | `0.0` to `1.0` |
| `mute(boolean muted)` | |
| `disconnect()` | Ends the session with the receiver |

## Following the session

`state()` returns the current state as a JSON object, and `registerCallback`
pushes it again on every change. A callback receives the current state as soon
as it registers, so there is no need to poll first.

```json
{
  "connected": true,
  "device": "Living room TV",
  "media": "1234_photo.jpg",
  "position": 12,
  "duration": 0,
  "isPlaying": true,
  "volume": 0.5,
  "muted": false,
  "progress": 0
}
```

Unregister and unbind when you are done with the session, not when your screen
goes away. See [Staying bound](#staying-bound).

## Notification buttons

While the media playing is the one you sent, the previous and next buttons of
the casting notification are handed back to you through `onCommand`, with
`"previous"` or `"next"`. Your app decides what comes next in its own list and
sends it with another `cast` call.

```kotlin
override fun onCommand(command: String) {
    when (command) {
        "next" -> castNextItem()
        "previous" -> castPreviousItem()
    }
}
```

Play, pause, stop and the seek bar stay with CastLab, since it owns the media
session. Do not publish a `MediaSession` of your own for the same playback, or
the user ends up with two competing notifications.

## When CastLab is missing

`bind` returns false when nothing can answer, and so does every call after it.
Rather than leaving the user with a dead button, send them to the F-Droid page.

```kotlin
if (!CastLab.isInstalled(context)) {
    CastLab.openInstallPage(context)
}
```

Every F-Droid client registers for that address, F-Droid Basic and the forks
included, so the one the user has takes it. A browser opens the page otherwise,
and the page carries the APK.

## Versioning

`apiVersion()` returns `1` today. The contract is append only, new methods are
added at the end and existing ones never change, so a client built against an
older version keeps working. Check the version before calling anything added
after version 1.

## What to expect

- CastLab must be running with a connected receiver. `isConnected` tells you.
- The media is copied into CastLab's cache, then served over its local HTTP
  server. Copies are cleaned up automatically.
- Casting from your app leaves CastLab in the background. The user sees the
  casting notification, which is also how they come back.
- The service is exported without a permission, so any installed app can drive a
  session the user has already established. Nothing is possible before the user
  connects a receiver.

## A working example

[`samples/gallery-demo`](../samples/gallery-demo) is a small gallery that covers
everything above, from binding to the notification buttons. It builds on its own
with `gradle installDebug` and is the quickest way to check an integration
against a real receiver.
