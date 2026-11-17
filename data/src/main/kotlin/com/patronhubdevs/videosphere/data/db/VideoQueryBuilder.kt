package com.patronhubdevs.videosphere.data.db

import com.patronhubdevs.videosphere.core.model.LibraryQuery
import com.patronhubdevs.videosphere.core.model.SortDirection
import com.patronhubdevs.videosphere.core.model.SortField

/** Pure SQL assembly (no Android types) so it can be validated against a real SQLite in tests. */
object VideoQueryBuilder {
    class Built(val sql: String, val args: List<Any>)

    fun build(q: LibraryQuery): Built {
        val where = mutableListOf<String>()
        val args = mutableListOf<Any>()
        val hiddenAllowed = q.includeHidden && q.folderKey != null
        if (!hiddenAllowed) {
            where += "folderKey NOT IN (SELECT key FROM hidden)"
            where += "uri NOT IN (SELECT key FROM hidden)"
        }
        q.folderKey?.let { where += "folderKey = ?"; args += it }
        val term = q.search.trim()
        if (term.isNotEmpty()) {
            where += "displayName LIKE ? ESCAPE '\\'"
            args += "%" + escapeLike(term) + "%"
        }
        val dir = if (q.sort.direction == SortDirection.ASC) "ASC" else "DESC"
        // Column names come from a closed enum, never from user input.
        val order = when (q.sort.field) {
            SortField.NAME -> "displayName COLLATE NOCASE $dir"
            SortField.SIZE -> "sizeBytes $dir"
            SortField.DATE -> "dateModifiedSec $dir"
            SortField.DURATION -> "durationMs $dir"
        }
        val sql = buildString {
            append("SELECT * FROM videos")
            if (where.isNotEmpty()) append(" WHERE ").append(where.joinToString(" AND "))
            append(" ORDER BY ").append(order).append(", uri ASC")
        }
        return Built(sql, args)
    }

    fun escapeLike(s: String): String =
        s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
}
