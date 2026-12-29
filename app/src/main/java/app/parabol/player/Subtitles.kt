package app.parabol.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import app.parabol.R

/** Which subtitles movies and series start with; the player's own button still changes them. */
@OptIn(UnstableApi::class)
enum class SubtitleChoice(val label: Int, val language: String? = null, private val names: Regex? = null) {
    /** As the movie itself says, usually none. */
    AUTO(R.string.subtitles_auto),
    DUTCH(R.string.subtitles_dutch, "nl", Regex("nederlands|dutch|vlaams|flemish|\\b(nl|nld|dut)\\b", RegexOption.IGNORE_CASE)),
    ENGLISH(R.string.subtitles_english, "en", Regex("engels|english|\\b(en|eng)\\b", RegexOption.IGNORE_CASE)),
    OFF(R.string.subtitles_off);

    /** For a player that is about to start. */
    fun applyTo(player: Player) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, this == OFF)
            .setPreferredTextLanguage(language)
            .build()
    }

    /**
     * Corrects what the player chose by itself, once the tracks of a movie are known: many files
     * name the language only in the title of the track, or mark the one with just the signs as default.
     */
    fun correct(player: Player, tracks: Tracks) {
        val (group, index) = best(tracks) ?: return
        if (group.isTrackSelected(index)) return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
            .build()
    }

    internal fun best(tracks: Tracks): Pair<Tracks.Group, Int>? {
        if (language == null) return null
        return tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
            .flatMap { group -> (0 until group.length).filter { group.isTrackSupported(it) }.map { group to it } }
            .filter { (group, i) -> matches(group.getTrackFormat(i)) }
            .minByOrNull { (group, i) -> penalty(group.getTrackFormat(i)) }
    }

    private fun matches(format: Format): Boolean {
        val said = format.language?.substringBefore('-')
        return if (said == null || said == C.LANGUAGE_UNDETERMINED) names?.containsMatchIn(format.label.orEmpty()) == true
        else said == language
    }

    /** Only the foreign parts, or meant for the hard of hearing: better than nothing. */
    private fun penalty(format: Format): Int {
        val label = format.label.orEmpty()
        val forced = format.selectionFlags and C.SELECTION_FLAG_FORCED != 0 || FORCED.containsMatchIn(label)
        val hearing = format.roleFlags and C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND != 0 || HEARING.containsMatchIn(label)
        return (if (forced) 2 else 0) + (if (hearing) 1 else 0)
    }

    companion object {
        private val FORCED = Regex("forced|geforceerd|signs", RegexOption.IGNORE_CASE)
        private val HEARING = Regex("\\b(sdh|cc|hi)\\b|slechthorend", RegexOption.IGNORE_CASE)

        fun of(name: String?) = values().firstOrNull { it.name == name } ?: AUTO
    }
}
