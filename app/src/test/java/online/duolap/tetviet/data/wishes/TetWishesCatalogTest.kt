package online.duolap.tetviet.data.wishes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TetWishesCatalogTest {

    @Test
    fun `every non-all category has curated wishes`() {
        val categories = WishAudienceCategory.entries.filter { it != WishAudienceCategory.ALL }
        categories.forEach { category ->
            val items = TetWishesCatalog.filter(category, "", isEnglish = false)
            assertTrue("Danh mục ${category.id} phải có ít nhất 1 lời chúc", items.isNotEmpty())
        }
    }

    @Test
    fun `search supports vietnamese without diacritics`() {
        val results = TetWishesCatalog.filter(
            category = WishAudienceCategory.ALL,
            query = "ong ba",
            isEnglish = false
        )
        assertTrue(results.isNotEmpty())
        assertTrue(results.any { it.id == "par_1" })
        assertTrue(results.any { it.category == WishAudienceCategory.PARENTS })
        assertTrue(
            results.all {
                online.duolap.tetviet.data.wishing.WishContentFilter.normalize(it.contentVi).contains("ong ba")
            }
        )
    }

    @Test
    fun `category filter scopes search results`() {
        val results = TetWishesCatalog.filter(
            category = WishAudienceCategory.FUNNY,
            query = "ca phe",
            isEnglish = false
        )
        assertEquals(1, results.size)
        assertEquals(WishAudienceCategory.FUNNY, results.first().category)
    }

    @Test
    fun `english filter searches english content`() {
        val results = TetWishesCatalog.filter(
            category = WishAudienceCategory.ALL,
            query = "drip coffee",
            isEnglish = true
        )
        assertEquals(1, results.size)
        assertFalse(results.first().contentEn.isBlank())
    }
}
