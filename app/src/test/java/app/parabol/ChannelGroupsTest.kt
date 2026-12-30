package app.parabol

import app.parabol.data.Category
import app.parabol.data.ChannelGroups
import app.parabol.data.ChannelGroups.Own
import app.parabol.data.ChannelName
import app.parabol.data.LiveStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelGroupsTest {
    @Test fun onlyTheName() {
        mapOf(
            "NL | NPO 1 FHD" to "NPO 1", "NL: RTL 4 HD" to "RTL 4", "NL - SBS 6 4K" to "SBS 6", "NLD| Veronica HEVC" to "Veronica",
            "|NL| NPO 2 ᴴᴰ" to "NPO 2", "[NL] RTL 7 [FHD]" to "RTL 7", "NL ┃ Ziggo Sport 2 FHD (Backup)" to "Ziggo Sport 2",
            "NL | ESPN 3 | UHD" to "ESPN 3", "NL NPO 3 1080p 50fps" to "NPO 3", "◉ NL | Net 5 RAW" to "Net 5", "RTL Zᴿᴬᵂ" to "RTL Z",
            "AR: Al Aoula HD" to "Al Aoula", "MA | 2M Maroc SD" to "2M Maroc", "Discovery Channel HD NL" to "Discovery Channel",
            "4K-NPO 1" to "NPO 1", "4K NPO 1" to "NPO 1", "[4K] RTL 4" to "RTL 4", "UHD | RTL 7" to "RTL 7", "FHD: SBS 6 HD" to "SBS 6",
            "NL-4K-Ziggo Sport" to "Ziggo Sport", "NL | 4K | NPO 1" to "NPO 1", "4K-NL: NPO 2" to "NPO 2", "NL4K NPO 3" to "NPO 3",
            "ᵁᴴᴰ NPO 1" to "NPO 1", "Ziggo Sport 4K 1" to "Ziggo Sport 1", "NL | Full HD NPO 1" to "NPO 1", "NL | ID | FHD" to "ID",
            "4K • RTL 5 • HDR" to "RTL 5", "2160p NPO 1" to "NPO 1", "VIP | NPO 1" to "NPO 1", "NL: 4K-NPO 1 (NL)" to "NPO 1",
            // Real names stay whole.
            "4K" to "4K", "VIP Sports" to "VIP Sports", "BBC Two HD" to "BBC Two",
            "NPO 1 Extra" to "NPO 1 Extra", "TV 5 Monde" to "TV 5 Monde", "BBC One" to "BBC One", "Viaplay TV+" to "Viaplay TV+",
            "24Kitchen" to "24Kitchen", "Film1 Premiere" to "Film1 Premiere", "HD" to "HD", "BE | Eén HD" to "Eén", "SD | X" to "X",
            "PPV 1: Ajax - PSV 20:00" to "PPV 1: Ajax - PSV 20:00", "AR | السعودية HD" to "السعودية"
        ).forEach { (raw, clean) -> assertEquals(raw, clean, ChannelName.clean(raw)) }
    }

    private val groups = listOf("NL | Algemeen", "UK | Sports", "NL | Sport", "AR | Maroc", "AR | Islamic", "PPV Events", "IN | Hindi", "NL | XXX", "NL | Radio")
        .mapIndexed { i, n -> Category("$i", n) }
    private var next = 0
    private fun ch(group: Int, name: String, epg: String? = null) = LiveStream(name = name, streamId = ++next, categoryId = "$group", epgChannelId = epg)
    private fun build(vararg c: LiveStream) = ChannelGroups.build(groups, c.toList()) { it.name }
    private fun names(l: app.parabol.data.LiveLineup, own: Own) = l.channels.filter { it.categoryId == own.id }.map { it.name }

    @Test fun fourGroups() {
        val l = build(
            ch(8, "NL | Radio 2"), ch(0, "##### NEDERLAND #####"), ch(0, "NL | NPO 1 HD"), ch(0, "NL | RTL 4 FHD"),
            ch(1, "UK | Sky Sports 1"), ch(2, "NL | Ziggo Sport"), ch(0, "NL | ESPN 1 HD"),
            ch(3, "2M HD"), ch(3, "MA | Al Aoula"), ch(4, "AR | Makkah TV"), ch(4, "AR | Iqraa"), ch(4, "AR | Saudi Quran HD"),
            ch(5, "PPV 1: Bokser A - Bokser B"), ch(6, "IN | Star Plus"), ch(7, "NL | Naughty")
        )!!
        assertEquals(listOf("DUTCH", "SPORT", "PPV", "ARABIC"), l.groups.map { it.categoryName })
        assertEquals(listOf("NPO 1", "RTL 4", "Radio 2"), names(l, Own.DUTCH))
        assertEquals(listOf("Ziggo Sport", "ESPN 1", "Sky Sports 1"), names(l, Own.SPORT))
        assertEquals(listOf("PPV 1: Bokser A - Bokser B"), names(l, Own.PPV))
        assertEquals(listOf("2M", "Al Aoula", "Makkah TV", "Saudi Quran"), names(l, Own.ARABIC))
        assertEquals(listOf(1, 2, 3), l.channels.filter { it.categoryId == Own.DUTCH.id }.map { it.num })
    }

    @Test fun everyQualityOnceWithTheOthersInReserve() {
        val sd = ch(0, "NL | NPO 1 SD", "npo1"); val uhd = ch(0, "NL | NPO 1 4K", "npo1"); val fhd = ch(0, "NL | NPO1 FHD", "npo1")
        val bare = ch(0, "NL | RTL 4 FHD"); val guide = ch(0, "NL | RTL 4 HD", "rtl4")
        val l = build(sd, uhd, fhd, bare, guide)!!
        assertEquals("Full HD, with the guide of the other one", listOf(fhd.streamId, bare.streamId), l.channels.map { it.streamId })
        assertEquals(mapOf(bare.streamId to guide.streamId), l.guides)
        assertEquals(listOf(uhd.streamId, sd.streamId), l.alternatives[fhd.streamId])
    }

    @Test fun groupsForOneQualityJoinTheDutchOnes() {
        val all = groups + Category("20", "4K | UHD") + Category("21", "NL | FHD 1080P")
        val list = listOf(ch(0, "NL | NPO 1 HD"), ch(20, "4K-NPO 1"), ch(21, "NPO1"), ch(21, "NPO 1 FHD"), ch(20, "4K-Kanal 9"))
        val l = ChannelGroups.build(all, list) { it.name }!!
        assertEquals(listOf("NPO 1"), l.channels.map { it.name })
        assertEquals(3, l.alternatives.values.single().size)
        assertEquals(list[3].streamId, l.channels.single().streamId)
    }

    @Test fun measuredBeatsTheName() {
        val q = ChannelName::quality; val m = ChannelName::measured
        assert(m(1080) > m(2160) && m(2160) > q("NPO 1 FHD") && q("NPO 1 FHD") > q("NPO 1 4K") && q("NPO 1 4K") > q("NPO 1"))
        assert(q("NPO 1") > m(720)) // may well be sharper
        assert(m(720) > q("NPO 1 HD") && q("NPO 1 HD") > m(576)) // won't be
    }

    @Test fun sameNameInTwoCountries() {
        val l = build(ch(2, "NL | ESPN 1"), ch(1, "UK | ESPN 1"))!!
        assertEquals(listOf("ESPN 1", "ESPN 1 (UK)"), names(l, Own.SPORT))
    }

    @Test fun othersKeepTheirOwnGroups() = assertNull(build(ch(6, "IN | Star Plus"), ch(1, "UK | Sky Sports 1")))

    @Test fun wordsThatOnlyLookLikeSport() {
        val l = build(ch(0, "NL | Transport TV"), ch(0, "NL | Paspoort"), ch(0, "NL | 24Kitchen"))!!
        assertEquals(3, names(l, Own.DUTCH).size)
    }

    @Test fun manyChannelsAreQuick() {
        val list = List(30_000) { ch(it % 9, "NL | Zender $it FHD") }.toTypedArray()
        val start = System.nanoTime()
        build(*list)
        val ms = (System.nanoTime() - start) / 1_000_000
        println("LINEUP $ms ms")
        assert(ms < 5_000)
    }
}
