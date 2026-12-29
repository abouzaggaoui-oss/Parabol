package app.parabol.data

import com.google.gson.TypeAdapter
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter

/** A movie or series the provider added lately. */
data class NewTitle(val isMovie: Boolean, val id: Int, val name: String, val image: String?, val added: Long) {
    val key: String get() = (if (isMovie) "vod:" else "series:") + id
}

object NewTitles {
    /** Of each kind, so a provider that adds hundreds of episodes a day doesn't push out every movie. */
    private const val EACH = 15

    fun newest(movies: List<VodStream>, series: List<SeriesStream>, nowSeconds: Long): List<NewTitle> {
        fun List<NewTitle>.top() = filter { it.added in 1..nowSeconds + 86_400 && !Surprise.isAdult(it.name) }
            .sortedByDescending { it.added }
            .asSequence()
            // The same movie often comes in several languages and qualities at once.
            .distinctBy { TitleText.clean(it.name).lowercase() }
            .take(EACH).toList()
        return (movies.map { NewTitle(true, it.streamId, it.name, it.streamIcon, it.added) }.top() +
            series.map { NewTitle(false, it.seriesId, it.name, it.cover, it.added) }.top())
            .sortedByDescending { it.added }
    }
}

/** Seconds since 1970, sent as text or number. Anything else counts as unknown instead of failing the whole list. */
class EpochAdapter : TypeAdapter<Long>() {
    override fun write(out: JsonWriter, value: Long?) { out.value(value) }
    override fun read(reader: JsonReader): Long = when (reader.peek()) {
        JsonToken.STRING, JsonToken.NUMBER -> reader.nextString().toDoubleOrNull()?.toLong() ?: 0
        else -> { reader.skipValue(); 0 }
    }
}
