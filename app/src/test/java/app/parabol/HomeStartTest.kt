package app.parabol

import app.parabol.data.HomeStart
import app.parabol.data.LiveStream
import app.parabol.data.UserInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeStartTest {
    private val fav = "fav"
    private fun ch(id: Int, group: String) = LiveStream(name = "c$id", streamId = id, categoryId = group)
    private val channels = listOf(ch(1, "a"), ch(2, "a"), ch(3, "b"), ch(4, "b"), ch(4, "b"))

    private fun start(group: String?, id: Int?, favorites: Set<String> = emptySet(), visible: List<String> = listOf("a", "b")) =
        HomeStart.session(group, id, channels, channels.filter { "live:${it.streamId}" in favorites }.distinctBy { it.streamId }, visible, fav)

    @Test fun lastChannelInItsGroup() {
        val s = start("b", 4)!!
        assertEquals("b", s.groupId)
        assertEquals(listOf(3, 4), s.channels.map { it.streamId })
        assertEquals(1, s.index)
    }

    @Test fun lastChannelFromFavorites() {
        val s = start(fav, 3, setOf("live:1", "live:3"))!!
        assertEquals(fav, s.groupId)
        assertEquals(1, s.index)
    }

    @Test fun movedChannelIsFoundInItsNewGroup() = assertEquals("b", start("a", 3)!!.groupId)

    @Test fun goneOrHiddenChannelFallsBack() {
        assertEquals(1, start("a", 99, setOf("live:1"))!!.channels[0].streamId)
        assertEquals("a", start("b", 3, visible = listOf("a"))!!.groupId)
        assertEquals("b", start(null, null, visible = listOf("empty", "b"))!!.groupId)
        assertNull(start(null, null, visible = emptyList()))
    }

    @Test fun connectionFree() {
        assertTrue(HomeStart.connectionFree(UserInfo()))
        assertTrue(HomeStart.connectionFree(UserInfo(maxConnections = "1", activeConnections = "0")))
        assertFalse(HomeStart.connectionFree(UserInfo(maxConnections = "1", activeConnections = "1")))
        assertTrue(HomeStart.connectionFree(UserInfo(maxConnections = "0", activeConnections = "3")))
    }
}
