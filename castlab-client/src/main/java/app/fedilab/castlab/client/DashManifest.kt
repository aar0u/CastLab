package app.fedilab.castlab.client

data class CastTrack @JvmOverloads constructor(
    val url: String,
    val mimeType: String,
    val codec: String,
    val bitrate: Int,
    val width: Int = 0,
    val height: Int = 0,
    val initRange: String? = null,
    val indexRange: String? = null
)

/**
 * On-demand DASH manifest for one video and one audio track
 */
internal object DashManifest {

    fun of(video: CastTrack, audio: CastTrack, durationSeconds: Int): String = """
<?xml version="1.0" encoding="UTF-8"?>
<MPD xmlns="urn:mpeg:dash:schema:mpd:2011"
     profiles="urn:mpeg:dash:profile:isoff-on-demand:2011"
     type="static"
     mediaPresentationDuration="PT${durationSeconds}S"
     minBufferTime="PT1.5S">
  <Period>
${adaptationSet(video, "video")}
${adaptationSet(audio, "audio")}
  </Period>
</MPD>
""".trimStart()

    private fun adaptationSet(track: CastTrack, kind: String): String {
        val size = if (kind == "video" && track.width > 0) {
            " width=\"${track.width}\" height=\"${track.height}\""
        } else {
            ""
        }
        val channels = if (kind == "audio") {
            "\n        <AudioChannelConfiguration " +
                "schemeIdUri=\"urn:mpeg:dash:23003:3:audio_channel_configuration:2011\" value=\"2\"/>"
        } else {
            ""
        }
        return """    <AdaptationSet mimeType="${track.mimeType}" contentType="$kind" subsegmentAlignment="true">
      <Representation id="$kind" codecs="${track.codec}" bandwidth="${track.bitrate}"$size>$channels
        <BaseURL>${escape(track.url)}</BaseURL>
${segmentBase(track)}
      </Representation>
    </AdaptationSet>"""
    }

    /**
     * Without ranges the receiver has to find the index itself, most do not
     */
    private fun segmentBase(track: CastTrack): String {
        val index = usable(track.indexRange) ?: return "        <SegmentBase/>"
        val initialization = usable(track.initRange)?.let {
            "\n          <Initialization range=\"$it\"/>"
        } ?: ""
        return """        <SegmentBase indexRange="$index">$initialization
        </SegmentBase>"""
    }

    /**
     * A range ending at zero is empty and breaks the document
     */
    private fun usable(range: String?): String? {
        val end = range?.substringAfterLast('-')?.toIntOrNull() ?: return null
        return if (end > 0) range else null
    }

    private fun escape(url: String): String = url
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
