package app.parabol.data

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject

/** Picture and sound of a stream, as the provider lists it or as the player receives it. */
data class MediaQuality(
    val width: Int = 0,
    val height: Int = 0,
    /** "HDR", "HLG" or "Dolby Vision"; null for normal color or when unknown. */
    val hdr: String? = null,
    /** Codec name ("eac3") or mime type ("audio/eac3"). */
    val audioCodec: String? = null,
    val channels: Int = 0
) {
    /** By width or height: wide-screen movies have fewer lines than their class suggests. */
    val video: String? get() = when {
        width <= 0 && height <= 0 -> null
        width >= 3200 || height >= 1700 -> "4K"
        width >= 2200 || height >= 1300 -> "1440p"
        width >= 1800 || height >= 1000 -> "Full HD"
        width >= 1200 || height >= 700 -> "HD"
        else -> "SD"
    }

    val audio: String? get() {
        val codec = audioCodec.orEmpty().lowercase().substringAfter('/')
        val name = when {
            codec.isBlank() -> null
            "eac3-joc" in codec -> "Dolby Atmos"
            "eac3" in codec -> "Dolby Digital Plus"
            "ac3" in codec -> "Dolby Digital"
            "ac4" in codec -> "Dolby AC-4"
            "true-hd" in codec || "truehd" in codec -> "Dolby TrueHD"
            "dts" in codec || codec == "dca" -> "DTS"
            "aac" in codec || "mp4a" in codec -> "AAC"
            "opus" in codec -> "Opus"
            "flac" in codec -> "FLAC"
            codec == "mp2" || codec == "mpeg-l2" -> "MP2"
            codec == "mp3" || codec == "mpeg" -> "MP3"
            else -> null
        }
        val layout = when {
            channels <= 0 -> null
            channels == 1 -> "mono"
            channels == 2 -> "stereo"
            channels == 6 -> "5.1"
            channels == 8 -> "7.1"
            else -> "$channels ch"
        }
        return listOfNotNull(name, layout).joinToString(" ").ifEmpty { null }
    }

    val labels: List<String> get() = listOfNotNull(video, hdr, audio)
}

/** What a movie, series or episode is about. Everything can be missing: providers fill in very different parts. */
data class TitleInfo(
    val plot: String? = null,
    val genre: String? = null,
    val year: String? = null,
    val minutes: Int = 0,
    /** Score from 0 to 10 as listed by the provider, which doesn't say where it comes from. */
    val score: Double? = null,
    val cast: String? = null,
    val director: String? = null,
    val backdrop: String? = null,
    val image: String? = null,
    val quality: MediaQuality? = null
) {
    /** [image] in a size that fits a row of a list. TMDB pictures are otherwise many times larger. */
    val smallImage: String? get() = image?.replace(tmdbSize, "$1w300/")

    companion object {
        private val tmdbSize = Regex("^(https?://image\\.tmdb\\.org/t/p/)[^/]+/")

        /** The "info" part of a get_vod_info answer; null when the provider sends nothing usable. */
        fun ofMovie(response: JsonElement?): TitleInfo? =
            of(response?.takeIf { it.isJsonObject }?.asJsonObject?.get("info"))

        fun ofSeries(info: SeriesInfoDetail?): TitleInfo? = info?.let { of(Gson().toJsonTree(it)) }

        /** Providers mix text, numbers, lists and empty lists in the same field, so nothing is assumed here. */
        fun of(info: JsonElement?): TitleInfo? {
            val o = info?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
            val video = o.part("video")
            val audio = o.part("audio")
            val quality = MediaQuality(
                width = video?.number("width")?.toInt() ?: 0,
                height = video?.number("height")?.toInt() ?: 0,
                hdr = when (video?.text("color_transfer")) {
                    "smpte2084" -> "HDR"
                    "arib-std-b67" -> "HLG"
                    else -> null
                },
                audioCodec = audio?.text("codec_name"),
                channels = audio?.number("channels")?.toInt() ?: 0
            )
            return TitleInfo(
                plot = o.text("plot", "description"),
                genre = o.text("genre"),
                year = o.text("releasedate", "release_date", "releaseDate", "year")
                    ?.let { Regex("(19|20)\\d\\d").find(it)?.value },
                minutes = minutes(o),
                score = o.number("rating")?.takeIf { it > 0 && it <= 10 },
                cast = o.text("cast", "actors"),
                director = o.text("director"),
                backdrop = o.text("backdrop_path")?.takeIf { it.startsWith("http") },
                image = o.text("movie_image", "cover_big", "cover")?.takeIf { it.startsWith("http") },
                quality = quality.takeIf { it.labels.isNotEmpty() }
            )
        }

        private fun minutes(o: JsonObject): Int {
            o.number("duration_secs")?.takeIf { it >= 60 }?.let { return (it / 60).toInt() }
            val clock = o.text("duration")?.split(":")?.map { it.trim().toIntOrNull() ?: return 0 }
            if (clock?.size == 3) return clock[0] * 60 + clock[1]
            return o.number("episode_run_time", "runtime")?.toInt()?.coerceAtLeast(0) ?: 0
        }

        private fun JsonObject.part(name: String) = get(name)?.takeIf { it.isJsonObject }?.asJsonObject

        /** The first of [names] that holds text; of a list its first entry. */
        private fun JsonObject.text(vararg names: String): String? = names.firstNotNullOfOrNull { name ->
            val value = get(name)?.let { if (it.isJsonArray) it.asJsonArray.firstOrNull() else it }
            value?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("n/a", true) && !it.equals("null", true) }
        }

        private fun JsonObject.number(vararg names: String): Double? =
            text(*names)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() }
    }
}
