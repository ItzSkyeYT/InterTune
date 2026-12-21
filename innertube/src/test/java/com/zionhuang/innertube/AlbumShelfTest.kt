package com.zionhuang.innertube

import com.zionhuang.innertube.models.response.BrowseResponse
import com.zionhuang.innertube.pages.AlbumShelf
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The row of albums under an album's songs has the title YouTube gives it (#311). Offline.
 *
 * Every row there was called "Other versions". YouTube's is, for an album that has some (MPREb_dDFLAnEcWVu, see
 * AlbumPageFallbackTest). MPREb_s27b9Eis9DC has none, and its row is "Releases for you", albums by other artists: its
 * answer of 1 Dec 2026, signed out in English, with only the fields the parser reads, one song and two albums of the row.
 */
@OptIn(ExperimentalSerializationApi::class)
class AlbumShelfTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private fun raw(id: String): String = javaClass.getResource("/album/$id.json")!!.readText()

    private fun shelf(id: String, raw: String = raw(id)): AlbumShelf? =
        YouTube.albumPage(id, json.decodeFromString<BrowseResponse>(raw), listedSongs = null).shelf

    @Test
    fun `an album's other versions are called that`() {
        val shelf = shelf("MPREb_dDFLAnEcWVu")!!
        assertEquals("Other versions", shelf.title)
        assertEquals(listOf("Five More Hours"), shelf.albums.map { it.title })
    }

    @Test
    fun `other artists' albums are not called other versions`() {
        val shelf = shelf("MPREb_s27b9Eis9DC")!!
        assertEquals("Releases for you", shelf.title)
        assertEquals(listOf("Memories - Anohana Kokosake SONG COLLECTION", "ムスビメ"), shelf.albums.map { it.title })
        assertFalse(shelf.albums.any { album -> album.artists.orEmpty().any { it.name == "YOASOBI" } })
    }

    @Test
    fun `the title is in the language YouTube answers in`() {
        val french = raw("MPREb_s27b9Eis9DC").replace("Releases for you", "Sorties pour vous")
        assertEquals("Sorties pour vous", shelf("MPREb_s27b9Eis9DC", french)?.title)
    }

    @Test
    fun `an album listed twice in the row is in it once`() {
        val twice = raw("MPREb_s27b9Eis9DC").replace("MPREb_Fwf6qdpoRPR", "MPREb_upG68PI7DlD")
        assertEquals(listOf("MPREb_upG68PI7DlD"), shelf("MPREb_s27b9Eis9DC", twice)!!.albums.map { it.id })
    }

    @Test
    fun `an album with no row, or a row with no title, has none`() {
        assertNull(shelf("MPREb_hLZFwxCac4p"))
        val noTitle = raw("MPREb_s27b9Eis9DC").replace("Releases for you", " ")
        assertTrue(noTitle != raw("MPREb_s27b9Eis9DC"))
        assertNull(shelf("MPREb_s27b9Eis9DC", noTitle))
    }
}
