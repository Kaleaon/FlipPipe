/*
 * SPDX-FileCopyrightText: 2026 FlipPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.player.playqueue

import android.content.Context
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Maybe
import io.reactivex.rxjava3.schedulers.Schedulers
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class PlayQueueSnapshotStore(private val filesDir: File) {
    constructor(context: Context) : this(context.filesDir)

    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val snapshotFile: File
        get() = File(filesDir, SNAPSHOT_FILE_NAME)

    val tempFile: File
        get() = File(filesDir, TEMP_FILE_NAME)

    @Throws(IOException::class)
    fun save(snapshot: PlayQueueSnapshot) {
        synchronized(lock) {
            if (!filesDir.exists() && !filesDir.mkdirs()) {
                throw IOException("Failed to create snapshot directory: ${filesDir.absolutePath}")
            }

            val encoded = json.encodeToString(PlayQueueSnapshot.serializer(), snapshot)
            val tmp = tempFile
            try {
                FileOutputStream(tmp).use { fos ->
                    fos.write(encoded.toByteArray(Charsets.UTF_8))
                    fos.flush()
                    fos.fd.sync()
                }
                if (!tmp.renameTo(snapshotFile)) {
                    throw IOException(
                        "Failed to atomically rename ${tmp.name} to ${snapshotFile.name}"
                    )
                }
            } catch (e: IOException) {
                tmp.delete()
                throw e
            }
        }
    }

    fun saveAsync(snapshot: PlayQueueSnapshot): Completable {
        return Completable.fromAction { save(snapshot) }
            .subscribeOn(Schedulers.io())
    }

    fun load(): PlayQueueSnapshot? {
        synchronized(lock) {
            val file = snapshotFile
            if (!file.exists()) {
                return null
            }

            return try {
                val raw = file.readText(Charsets.UTF_8)
                val snapshot = json.decodeFromString(PlayQueueSnapshot.serializer(), raw)
                if (snapshot.schemaVersion != PlayQueueSnapshot.CURRENT_SCHEMA_VERSION ||
                    snapshot.items.isEmpty()
                ) {
                    file.delete()
                    null
                } else {
                    snapshot
                }
            } catch (_: SerializationException) {
                file.delete()
                null
            } catch (_: IllegalArgumentException) {
                file.delete()
                null
            } catch (_: IOException) {
                file.delete()
                null
            }
        }
    }

    fun loadAsync(): Maybe<PlayQueueSnapshot> {
        return Maybe.fromCallable { load() }
            .subscribeOn(Schedulers.io())
    }

    fun delete() {
        synchronized(lock) {
            if (snapshotFile.exists()) {
                snapshotFile.delete()
            }
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    fun deleteAsync(): Completable {
        return Completable.fromAction { delete() }
            .subscribeOn(Schedulers.io())
    }

    companion object {
        const val SNAPSHOT_FILE_NAME = "active_play_queue.json"
        const val TEMP_FILE_NAME = "active_play_queue.json.tmp"
    }
}
