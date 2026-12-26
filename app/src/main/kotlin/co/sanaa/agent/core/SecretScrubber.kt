package co.sanaa.agent.core

import android.database.Cursor
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase

/**
 * Generic secret scrub over an existing SQLite database. Walks EVERY user table and
 * EVERY text column (discovered from sqlite_master + PRAGMA table_info, so future
 * tables are covered automatically) and rewrites secret-shaped content to the stable
 * redaction marker. Identity columns that legitimately carry long digit runs (phone
 * numbers) are redacted with credential-shape rules only, so contact identity
 * survives while embedded PIN/OTP/key material is still removed.
 */
object SecretScrubber {

    /** Columns whose values are phone/key identity, not free text. */
    private val IDENTITY_COLUMN_HINTS = listOf(
        "normalized_phone", "contact_number", "contact_key", "aliases_json", "phone",
        "idempotency_key", "content_hash",
    )

    /** Applied to the whole database; returns the number of scrubbed cells. */
    fun scrub(db: SQLiteDatabase, vault: CredentialVault? = null): Int {
        var scrubbed = 0
        val changedRows=mutableSetOf<String>()
        val changedColumns=mutableSetOf<String>()
        var completed=false
        var rowCountComplete=true
        try {
        val tables = db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_metadata'",
            null,
        ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
        val columnsByTable = tables.associateWith { table -> textColumnsOf(db, table).orEmpty() }
        // Exact configured credentials used to be decrypted through Android
        // Keystore once for every database cell (O(cells × credentials)). On a
        // mature employee ledger that held AgentRuntime's singleton lock long
        // enough to ANR the UI and accessibility service. Apply each secret once
        // per text column in SQLite, then run the generic shape scrub normally.
        if (vault != null) {
            vault.forEachKnownSecret { id, secret ->
                val marker = "[REDACTED:CREDENTIAL:$id]"
                for ((table, columns) in columnsByTable) {
                    for ((column, isIdentity) in columns) {
                        if (isIdentity) continue
                        val changed = runCatching {
                            val candidateRows=runCatching { db.rawQuery("SELECT rowid FROM ${quote(table)} WHERE ${quote(column)} IS NOT NULL AND instr(${quote(column)}, ?) > 0",arrayOf(secret)).use { c -> buildList {while(c.moveToNext())add("$table:${c.getLong(0)}")} } }.getOrNull()
                            db.execSQL(
                                "UPDATE ${quote(table)} SET ${quote(column)} = REPLACE(${quote(column)}, ?, ?) " +
                                    "WHERE ${quote(column)} IS NOT NULL AND instr(${quote(column)}, ?) > 0",
                                arrayOf<Any>(secret, marker, secret),
                            )
                            DatabaseUtils.longForQuery(db, "SELECT changes()", null).toInt().also { if(it>0) {if(candidateRows==null)rowCountComplete=false else changedRows.addAll(candidateRows)} }
                        }.getOrDefault(0)
                        scrubbed += changed
                        if(changed>0)changedColumns.add("$table.$column")
                    }
                }
            }
        }
        for ((table, textColumns) in columnsByTable) {
            for ((column, isIdentity) in textColumns) {
                // WITHOUT ROWID tables fail the rowid query inside scrubColumn and are
                // skipped honestly; every production table is a normal rowid table.
                scrubbed += scrubColumn(db, table, "rowid", column, isIdentity) { rowId ->
                    changedRows.add("$table:$rowId");changedColumns.add("$table.$column")
                }
            }
        }
        completed=true
        return scrubbed
        } finally {
            android.util.Log.i("SecretScrubber", "completed=$completed; changed_rows=${changedRows.size}; row_count_complete=$rowCountComplete; cell_updates=$scrubbed; columns=${changedColumns.sorted().joinToString(",")}")
        }
    }

    /** (column name, isIdentity) pairs for every TEXT-typed column; null when the table vanished. */
    private fun textColumnsOf(db: SQLiteDatabase, table: String): List<Pair<String, Boolean>>? = runCatching {
        db.rawQuery("PRAGMA table_info(${quote(table)})", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(cursor.getColumnIndexOrThrow("name"))
                    val type = cursor.getString(cursor.getColumnIndexOrThrow("type")).uppercase()
                    if ("TEXT" in type || "VARCHAR" in type || "CLOB" in type) {
                        add(name to ((table == "side_effect_transactions" && name == "target") || (table == "contacts" && name in setOf("id", "display_name")) ||
                            IDENTITY_COLUMN_HINTS.any { hint -> name.contains(hint, ignoreCase = true) }))
                    }
                }
            }
        }
    }.getOrNull()

    private fun rowidColumnOf(db: SQLiteDatabase, table: String): String = "rowid"

    private fun scrubColumn(
        db: SQLiteDatabase,
        table: String,
        rowidColumn: String,
        column: String,
        isIdentity: Boolean,
        changed: (String)->Unit,
    ): Int {
        val updates = mutableListOf<Pair<String, String>>() // rowid -> redacted value
        val readable = runCatching {
            db.rawQuery(
                "SELECT ${quote(rowidColumn)}, ${quote(column)} FROM ${quote(table)} WHERE ${quote(column)} IS NOT NULL",
                null,
            ).use { cursor: Cursor ->
                while (cursor.moveToNext()) {
                    val rowId = cursor.getString(0)
                    val value = cursor.getString(1) ?: continue
                    // This is a typed owner-confirmed identity mapping. A digest
                    // can contain phone-shaped digit runs; it is not free text.
                    if (table == "meta" && column in setOf("key", "value") &&
                        isGroupIdentityMapping(db, rowId)) continue
                    val redacted = redactValue(value, isIdentity)
                    if (redacted != value) updates += rowId to redacted
                }
            }
            true
        }.getOrDefault(false)
        if (!readable) return 0
        var applied = 0
        for ((rowId, redacted) in updates) {
            val written = runCatching {
                db.execSQL(
                    "UPDATE ${quote(table)} SET ${quote(column)} = ? WHERE ${quote(rowidColumn)} = ?",
                    arrayOf<Any>(redacted, rowId),
                )
                DatabaseUtils.longForQuery(db,"SELECT changes()",null)>0
            }.getOrDefault(false)
            if (written) {applied++;changed(rowId)}
        }
        return applied
    }

    private fun redactValue(value: String, isIdentity: Boolean): String =
        if (isIdentity) Redactor.redactCredentialShapes(value) else Redactor.redact(value)

    private fun isGroupIdentityMapping(db: SQLiteDatabase, rowId: String): Boolean =
        db.rawQuery("SELECT key,value FROM meta WHERE rowid=?", arrayOf(rowId)).use { row ->
            if (!row.moveToFirst()) false else {
                val key = row.getString(0)
                val value = row.getString(1)
                key.startsWith("owner_group_duplicate:") && groupIdentity(key.removePrefix("owner_group_duplicate:")) && groupIdentity(value)
            }
        }

    private fun groupIdentity(value: String): Boolean = value.matches(Regex("wa-origin:[a-f0-9]{64}|dir-[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"))

    private fun quote(identifier: String): String = "\"" + identifier.replace("\"", "\"\"") + "\""
}
