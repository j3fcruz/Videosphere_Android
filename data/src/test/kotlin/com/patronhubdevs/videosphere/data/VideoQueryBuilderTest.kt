package com.patronhubdevs.videosphere.data

import com.patronhubdevs.videosphere.core.model.LibraryQuery
import com.patronhubdevs.videosphere.core.model.SortDirection
import com.patronhubdevs.videosphere.core.model.SortField
import com.patronhubdevs.videosphere.core.model.SortOrder
import com.patronhubdevs.videosphere.data.db.VideoQueryBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoQueryBuilderTest {
    @Test fun `default query hides hidden folders and videos and sorts newest first`() {
        val b = VideoQueryBuilder.build(LibraryQuery())
        assertTrue(b.sql.contains("folderKey NOT IN (SELECT key FROM hidden)"))
        assertTrue(b.sql.contains("uri NOT IN (SELECT key FROM hidden)"))
        assertTrue(b.sql.contains("ORDER BY dateModifiedSec DESC"))
        assertTrue(b.args.isEmpty())
    }

    @Test fun `search term is bound as a parameter and wildcards are escaped`() {
        val b = VideoQueryBuilder.build(LibraryQuery(search = "50%_off\\x'; DROP TABLE videos;--"))
        assertFalse("user text must never be inlined into SQL", b.sql.contains("DROP"))
        assertEquals(1, b.args.size)
        assertEquals("%50\\%\\_off\\\\x'; DROP TABLE videos;--%", b.args[0])
    }

    @Test fun `includeHidden only applies together with a folder key`() {
        assertTrue(VideoQueryBuilder.build(LibraryQuery(includeHidden = true)).sql.contains("NOT IN (SELECT key FROM hidden)"))
        val opened = VideoQueryBuilder.build(LibraryQuery(folderKey = "ms:1", includeHidden = true))
        assertFalse(opened.sql.contains("NOT IN (SELECT key FROM hidden)"))
        assertEquals(listOf<Any>("ms:1"), opened.args)
    }

    @Test fun `every sort field and direction produces a deterministic order`() {
        for (f in SortField.entries) for (d in SortDirection.entries) {
            val sql = VideoQueryBuilder.build(LibraryQuery(sort = SortOrder(f, d))).sql
            assertTrue("$f $d", sql.endsWith(", uri ASC"))
            assertTrue(sql.contains(if (d == SortDirection.ASC) " ASC," else " DESC,"))
        }
    }

    @Test fun `blank search adds no filter`() {
        assertTrue(VideoQueryBuilder.build(LibraryQuery(search = "   ")).args.isEmpty())
    }
}
