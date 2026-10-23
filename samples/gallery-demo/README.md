# Gallery demo

A small gallery that casts pictures and videos to a TV, built on
[`castlab-client`](../../castlab-client).

Media comes from the system picker, nothing is bundled.

## What it shows

- Casting a picture or a video while the app keeps the screen
- The cast button from the library, with its receiver picker
- Sending the user to install CastLab when it is missing
- Opening CastLab on its receiver list when no session exists yet
- Finding receivers and connecting to one without leaving the app
- Browsing the gallery from the casting notification, previous and next
- Reopening the app from the notification instead of CastLab
- Casting a video by its web address, without downloading it
- Giving the casting notification a picture of its own
- Casting separate video and audio tracks through a DASH manifest
- Play, pause, volume and disconnect

## Build and install

There is no Gradle wrapper, the repository keeps binaries out. Build with a
Gradle 9 install.

```
gradle installDebug
```

Or generate a wrapper, it is ignored by git.

```
gradle wrapper --gradle-version 9.0.0
./gradlew installDebug
```

CastLab must be installed on the same phone and opened once.

## Try it

1. Tap Pick pictures or videos and choose a few.
2. Tap Discover, pick a receiver in the list, then Connect.
3. Tap Cast selected. It appears on the TV and the sample keeps the screen.
4. Tap next or previous in the casting notification. The sample sends the
   neighboring item on its own.
5. Tap the notification itself, the sample comes back, not CastLab.
6. Select a picture and tap Use selected picture as artwork, the notification
   shows it.
7. Fill the two track fields, byte ranges after `#` as `init/index`, and tap
   Cast both tracks. Codecs and bitrates are fixed in the sample, `yt-dlp -j`
   gives urls to try and the `sidx` box of each file gives the ranges.
