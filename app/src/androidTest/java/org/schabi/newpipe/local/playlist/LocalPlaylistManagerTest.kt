package org.schabi.newpipe.local.playlist

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.playlist.model.PlaylistEntity
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.testUtil.TestDatabase
import org.schabi.newpipe.testUtil.TrampolineSchedulerRule

class LocalPlaylistManagerTest {

    private lateinit var manager: LocalPlaylistManager
    private lateinit var database: AppDatabase
    private lateinit var preferences: SharedPreferences

    @get:Rule
    val trampolineScheduler = TrampolineSchedulerRule()

    @Before
    fun setup() {
        database = TestDatabase.createReplacingNewPipeDatabase()
        manager = LocalPlaylistManager(database)
        preferences = ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences(TEST_PREFS_NAME, Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
    }

    @After
    fun cleanUp() {
        preferences.edit().clear().commit()
        database.close()
    }

    private fun testStream(url: String, title: String = "title"): StreamEntity {
        return StreamEntity(
            serviceId = 1,
            url = url,
            title = title,
            streamType = StreamType.VIDEO_STREAM,
            duration = 1,
            uploader = "uploader",
            uploaderUrl = "https://newpipe.net/"
        )
    }

    @Test
    fun createPlaylist() {
        val NEWPIPE_URL = "https://newpipe.net/"
        val stream = StreamEntity(
            serviceId = 1,
            url = NEWPIPE_URL,
            title = "title",
            streamType = StreamType.VIDEO_STREAM,
            duration = 1,
            uploader = "uploader",
            uploaderUrl = NEWPIPE_URL
        )

        val result = manager.createPlaylist("name", listOf(stream))

        // This should not behave like this.
        // Currently list of all stream ids is returned instead of playlist id
        result.test().await().assertValue(listOf(1L))
    }

    @Test
    fun createPlaylist_emptyPlaylistMustReturnEmpty() {
        val result = manager.createPlaylist("name", emptyList())

        // This should not behave like this.
        // It should throw an error because currently the result is null
        result.test().await().assertComplete()
        manager.getPlaylists().test().awaitCount(1).assertValue(mutableListOf())
    }

    @Test()
    fun createPlaylist_nonExistentStreamsAreUpserted() {
        val stream = StreamEntity(
            serviceId = 1,
            url = "https://newpipe.net/",
            title = "title",
            streamType = StreamType.VIDEO_STREAM,
            duration = 1,
            uploader = "uploader",
            uploaderUrl = "https://newpipe.net/"
        )
        database.streamDAO().insert(stream)
        val upserted = StreamEntity(
            serviceId = 1,
            url = "https://newpipe.net/2",
            title = "title2",
            streamType = StreamType.VIDEO_STREAM,
            duration = 1,
            uploader = "uploader",
            uploaderUrl = "https://newpipe.net/"
        )

        val result = manager.createPlaylist("name", listOf(stream, upserted))

        result.test().await().assertComplete()
        database.streamDAO().getAll().test().awaitCount(1).assertValue(listOf(stream, upserted))
    }

    @Test
    fun toggleFavoriteStream_createsFavoritesPlaylistOnFirstPress() {
        val stream = testStream("https://newpipe.net/fav1", "Favorite 1")

        val added = manager.toggleFavoriteStream(preferences, "Favorites", stream).blockingGet()

        assertThat(added).isTrue()
        val storedId = preferences.getLong(LocalPlaylistManager.FAVORITES_PLAYLIST_ID_KEY, -1L)
        assertThat(storedId).isGreaterThan(0L)
        val playlists = manager.getPlaylists().blockingFirst()
        assertThat(playlists).hasSize(1)
        assertThat(playlists[0].uid).isEqualTo(storedId)
        assertThat(playlists[0].orderingName).isEqualTo("Favorites")
        assertThat(playlists[0].streamCount).isEqualTo(1L)
        assertThat(manager.getPlaylistStreams(storedId).blockingFirst())
            .extracting<String> { it.streamEntity.url }
            .containsExactly("https://newpipe.net/fav1")
    }

    @Test
    fun toggleFavoriteStream_togglesAddAndRemoveWithoutDuplicatesAndUpdatesThumbnail() {
        val stream = testStream("https://newpipe.net/fav1", "Favorite 1")

        assertThat(manager.toggleFavoriteStream(preferences, "Favorites", stream).blockingGet())
            .isTrue()
        val favoritesId = preferences.getLong(LocalPlaylistManager.FAVORITES_PLAYLIST_ID_KEY, -1L)
        val initialThumbId = manager.getPlaylistThumbnailStreamId(favoritesId)
        assertThat(initialThumbId).isGreaterThan(0L)

        // Second toggle removes the track and resets automatic thumbnail to DEFAULT_THUMBNAIL_ID
        assertThat(manager.toggleFavoriteStream(preferences, "Favorites", stream).blockingGet())
            .isFalse()
        assertThat(manager.getPlaylistStreams(favoritesId).blockingFirst()).isEmpty()
        assertThat(manager.getPlaylistThumbnailStreamId(favoritesId))
            .isEqualTo(PlaylistEntity.DEFAULT_THUMBNAIL_ID)

        // Third toggle adds it back once without duplicates and restores automatic thumbnail
        assertThat(manager.toggleFavoriteStream(preferences, "Favorites", stream).blockingGet())
            .isTrue()
        val streams = manager.getPlaylistStreams(favoritesId).blockingFirst()
        assertThat(streams).hasSize(1)
        assertThat(streams[0].streamEntity.url).isEqualTo("https://newpipe.net/fav1")
        assertThat(manager.getPlaylistThumbnailStreamId(favoritesId)).isEqualTo(initialThumbId)
    }

    @Test
    fun toggleStreamInPlaylist_removesAllPreExistingDuplicateJoinRows() {
        val first = testStream("https://newpipe.net/dup1", "Track 1")
        val second = testStream("https://newpipe.net/dup2", "Track 2")
        manager.createPlaylist("My Playlist", listOf(first)).blockingGet()
        val playlistId = manager.getPlaylists().blockingFirst()[0].uid

        // Simulate pre-existing duplicate rows from earlier appendToPlaylist calls
        manager.appendToPlaylist(playlistId, listOf(first, second, first)).blockingGet()
        assertThat(manager.getPlaylistStreams(playlistId).blockingFirst()).hasSize(4)

        // Toggling `first` removes all three duplicate join rows while keeping `second`
        val added = manager.toggleStreamInPlaylist(playlistId, first).blockingGet()

        assertThat(added).isFalse()
        val remaining = manager.getPlaylistStreams(playlistId).blockingFirst()
        assertThat(remaining).hasSize(1)
        assertThat(remaining[0].streamEntity.url).isEqualTo("https://newpipe.net/dup2")
        assertThat(manager.getPlaylistThumbnailStreamId(playlistId))
            .isEqualTo(remaining[0].streamEntity.uid)
    }

    @Test
    fun toggleFavoriteStream_recoversAfterFavoritesPlaylistIsDeleted() {
        val stream1 = testStream("https://newpipe.net/rec1", "Track 1")
        val stream2 = testStream("https://newpipe.net/rec2", "Track 2")

        assertThat(manager.toggleFavoriteStream(preferences, "Favorites", stream1).blockingGet())
            .isTrue()
        val originalId = preferences.getLong(LocalPlaylistManager.FAVORITES_PLAYLIST_ID_KEY, -1L)

        // Delete the Favorites playlist directly as Bookmarks would
        database.playlistDAO().deletePlaylist(originalId)
        assertThat(manager.getPlaylists().blockingFirst()).isEmpty()

        // Next favorite toggle detects the missing UID and creates a fresh Favorites playlist
        assertThat(manager.toggleFavoriteStream(preferences, "Favorites", stream2).blockingGet())
            .isTrue()
        val recreatedId = preferences.getLong(LocalPlaylistManager.FAVORITES_PLAYLIST_ID_KEY, -1L)
        assertThat(recreatedId).isNotEqualTo(originalId)
        assertThat(recreatedId).isGreaterThan(0L)
        val streams = manager.getPlaylistStreams(recreatedId).blockingFirst()
        assertThat(streams).hasSize(1)
        assertThat(streams[0].streamEntity.url).isEqualTo("https://newpipe.net/rec2")
    }

    companion object {
        private const val TEST_PREFS_NAME = "local_playlist_manager_test_prefs"
    }
}
