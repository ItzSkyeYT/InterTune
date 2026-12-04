/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import android.content.ContentResolver
import android.content.ContentValues
import android.database.CharArrayBuffer
import android.database.ContentObserver
import android.database.Cursor
import android.database.DataSetObserver
import android.database.sqlite.SQLiteTransactionListener
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.util.Pair
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteProgram
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.SupportSQLiteStatement
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.Types
import java.util.Locale

/**
 * Just enough of Android's database over JDBC for the oldest migrations, which were written against it: the hand-written
 * ones (MIGRATION_14_15 to MIGRATION_16_17) and the auto migrations' specs that read with a cursor. Run through Room's own
 * SupportSQLiteConnection, as the phone runs them. What they need on an empty database, and no more: statements, queries
 * read into memory, transactions. ContentValues is Android's stub in a JVM test, with nothing in it to read, so an insert
 * made with it (12 to 13's two InnerTune playlists, made even on an empty database) is kept in [skippedInserts] and left
 * out: it writes a row, not the layout these tests compare, and the test says which ones it expects.
 */
class JdbcSupportDatabase(private val db: Connection) : SupportSQLiteDatabase {

    private class Rows(private val names: Array<String>, private val rows: List<Array<Any?>>) : Cursor {
        private var at = -1
        private var closed = false
        private fun value(i: Int): Any? = rows[at][i]

        override fun getCount() = rows.size
        override fun getPosition() = at
        override fun move(offset: Int) = moveToPosition(at + offset)
        override fun moveToPosition(position: Int): Boolean {
            at = position.coerceIn(-1, rows.size)
            return at in rows.indices
        }
        override fun moveToFirst() = moveToPosition(0)
        override fun moveToLast() = moveToPosition(rows.size - 1)
        override fun moveToNext() = moveToPosition(at + 1)
        override fun moveToPrevious() = moveToPosition(at - 1)
        override fun isFirst() = at == 0 && rows.isNotEmpty()
        override fun isLast() = at == rows.size - 1 && rows.isNotEmpty()
        override fun isBeforeFirst() = rows.isEmpty() || at == -1
        override fun isAfterLast() = rows.isEmpty() || at == rows.size
        override fun getColumnIndex(columnName: String) = names.indexOfFirst { it.equals(columnName, ignoreCase = true) }
        override fun getColumnIndexOrThrow(columnName: String) = getColumnIndex(columnName).also { require(it >= 0) { "no column $columnName" } }
        override fun getColumnName(columnIndex: Int) = names[columnIndex]
        override fun getColumnNames() = names
        override fun getColumnCount() = names.size
        override fun getBlob(columnIndex: Int) = value(columnIndex) as ByteArray?
        override fun getString(columnIndex: Int) = value(columnIndex)?.toString()
        override fun copyStringToBuffer(columnIndex: Int, buffer: CharArrayBuffer?) = throw UnsupportedOperationException()
        override fun getShort(columnIndex: Int) = (value(columnIndex) as Number?)?.toShort() ?: 0
        override fun getInt(columnIndex: Int) = (value(columnIndex) as Number?)?.toInt() ?: 0
        override fun getLong(columnIndex: Int) = (value(columnIndex) as Number?)?.toLong() ?: 0L
        override fun getFloat(columnIndex: Int) = (value(columnIndex) as Number?)?.toFloat() ?: 0f
        override fun getDouble(columnIndex: Int) = (value(columnIndex) as Number?)?.toDouble() ?: 0.0
        override fun getType(columnIndex: Int) = when (value(columnIndex)) {
            null -> Cursor.FIELD_TYPE_NULL
            is Long, is Int -> Cursor.FIELD_TYPE_INTEGER
            is Double, is Float -> Cursor.FIELD_TYPE_FLOAT
            is ByteArray -> Cursor.FIELD_TYPE_BLOB
            else -> Cursor.FIELD_TYPE_STRING
        }
        override fun isNull(columnIndex: Int) = value(columnIndex) == null
        @Deprecated("Deprecated in Java") override fun deactivate() {}
        @Deprecated("Deprecated in Java") override fun requery() = false
        override fun close() { closed = true }
        override fun isClosed() = closed
        override fun registerContentObserver(observer: ContentObserver?) {}
        override fun unregisterContentObserver(observer: ContentObserver?) {}
        override fun registerDataSetObserver(observer: DataSetObserver?) {}
        override fun unregisterDataSetObserver(observer: DataSetObserver?) {}
        override fun setNotificationUri(cr: ContentResolver?, uri: Uri?) {}
        override fun getNotificationUri(): Uri? = null
        override fun getWantsAllOnMoveCalls() = false
        override fun setExtras(extras: Bundle?) {}
        override fun getExtras(): Bundle? = null
        override fun respond(extras: Bundle?): Bundle? = null
    }

    /** Bindings as a statement or a query collects them, by 1-based index. */
    private open class Bound : SupportSQLiteProgram {
        val args = HashMap<Int, Any?>()
        override fun bindNull(index: Int) { args[index] = null }
        override fun bindLong(index: Int, value: Long) { args[index] = value }
        override fun bindDouble(index: Int, value: Double) { args[index] = value }
        override fun bindString(index: Int, value: String) { args[index] = value }
        override fun bindBlob(index: Int, value: ByteArray) { args[index] = value }
        override fun clearBindings() = args.clear()
        override fun close() {}
    }

    private fun PreparedStatement.bind(args: Map<Int, Any?>) {
        for ((i, v) in args) if (v == null) setNull(i, Types.NULL) else setObject(i, v)
    }

    /** Runs [sql]; what it returns, if anything, read whole. A statement that returns nothing is an empty cursor. */
    private fun read(sql: String, args: Map<Int, Any?>): Cursor = db.prepareStatement(sql).use { st ->
        st.bind(args)
        if (!st.execute()) return Rows(emptyArray(), emptyList())
        st.resultSet.use { rs ->
            val n = rs.metaData.columnCount
            val names = Array(n) { rs.metaData.getColumnLabel(it + 1) }
            val rows = buildList { while (rs.next()) add(Array(n) { rs.getObject(it + 1) }) }
            Rows(names, rows)
        }
    }

    override fun compileStatement(sql: String): SupportSQLiteStatement = object : Bound(), SupportSQLiteStatement {
        override fun execute() { db.prepareStatement(sql).use { it.bind(args); it.execute() } }
        override fun executeUpdateDelete(): Int = db.prepareStatement(sql).use { it.bind(args); it.executeUpdate() }
        override fun executeInsert(): Long = db.prepareStatement(sql).use { it.bind(args); it.executeUpdate(); -1L }
        override fun simpleQueryForLong(): Long = read(sql, args).let { it.moveToFirst(); it.getLong(0) }
        override fun simpleQueryForString(): String? = read(sql, args).let { it.moveToFirst(); it.getString(0) }
    }

    private var depth = 0
    private var failed = false
    private var succeeded = false

    override fun beginTransaction() {
        if (depth++ == 0) { db.autoCommit = false; failed = false }
        succeeded = false
    }
    override fun beginTransactionNonExclusive() = beginTransaction()
    override fun beginTransactionWithListener(transactionListener: SQLiteTransactionListener) = beginTransaction()
    override fun beginTransactionWithListenerNonExclusive(transactionListener: SQLiteTransactionListener) = beginTransaction()
    override fun setTransactionSuccessful() { succeeded = true }
    override fun endTransaction() {
        if (!succeeded) failed = true
        succeeded = false
        if (--depth == 0) {
            if (failed) db.rollback() else db.commit()
            db.autoCommit = true
        }
    }
    override fun inTransaction() = depth > 0
    override val isDbLockedByCurrentThread: Boolean get() = depth > 0
    override fun yieldIfContendedSafely() = false
    override fun yieldIfContendedSafely(sleepAfterYieldDelayMillis: Long) = false

    override var version: Int
        get() = read("PRAGMA user_version", emptyMap()).let { it.moveToFirst(); it.getInt(0) }
        set(value) { execSQL("PRAGMA user_version = $value") }
    override val maximumSize: Long get() = Long.MAX_VALUE
    override fun setMaximumSize(numBytes: Long): Long = numBytes
    override var pageSize: Long
        get() = read("PRAGMA page_size", emptyMap()).let { it.moveToFirst(); it.getLong(0) }
        set(value) { execSQL("PRAGMA page_size = $value") }

    override fun query(query: String): Cursor = read(query, emptyMap())
    override fun query(query: String, bindArgs: Array<out Any?>): Cursor = read(query, bindArgs.withIndex().associate { it.index + 1 to it.value })
    override fun query(query: SupportSQLiteQuery): Cursor = Bound().let { b -> query.bindTo(b); read(query.sql, b.args) }
    override fun query(query: SupportSQLiteQuery, cancellationSignal: CancellationSignal?): Cursor = query(query)

    /** The tables of the inserts made with ContentValues, left out (see the class). */
    val skippedInserts = ArrayList<String>()

    override fun insert(table: String, conflictAlgorithm: Int, values: ContentValues): Long {
        skippedInserts += table
        return -1L
    }
    override fun delete(table: String, whereClause: String?, whereArgs: Array<out Any?>?): Int =
        db.prepareStatement("DELETE FROM $table" + (whereClause?.let { " WHERE $it" } ?: "")).use { st ->
            whereArgs?.forEachIndexed { i, v -> st.setObject(i + 1, v) }
            st.executeUpdate()
        }
    override fun update(table: String, conflictAlgorithm: Int, values: ContentValues, whereClause: String?, whereArgs: Array<out Any?>?): Int =
        throw UnsupportedOperationException("ContentValues is Android's stub here")

    override fun execSQL(sql: String) { db.createStatement().use { it.execute(sql) } }
    override fun execSQL(sql: String, bindArgs: Array<out Any?>) {
        db.prepareStatement(sql).use { st -> bindArgs.forEachIndexed { i, v -> st.setObject(i + 1, v) }; st.execute() }
    }

    override val isReadOnly: Boolean get() = false
    override val isOpen: Boolean get() = !db.isClosed
    override fun needUpgrade(newVersion: Int) = newVersion > version
    override val path: String? get() = null
    override fun setLocale(locale: Locale) {}
    override fun setMaxSqlCacheSize(cacheSize: Int) {}
    override fun setForeignKeyConstraintsEnabled(enabled: Boolean) = execSQL("PRAGMA foreign_keys = ${if (enabled) "ON" else "OFF"}")
    override fun enableWriteAheadLogging() = false
    override fun disableWriteAheadLogging() {}
    override val isWriteAheadLoggingEnabled: Boolean get() = false
    override val attachedDbs: List<Pair<String, String>>? get() = null
    override val isDatabaseIntegrityOk: Boolean
        get() = read("PRAGMA integrity_check", emptyMap()).let { it.moveToFirst(); it.getString(0) == "ok" }

    override fun close() = db.close()
}
