package com.smalljelly.melob

import com.smalljelly.melob.data.repository.customFolderPrefixForDocumentId
import com.smalljelly.melob.data.repository.customFolderScopeForDocumentId
import com.smalljelly.melob.data.repository.customFolderScopeMatches
import com.smalljelly.melob.data.repository.exactLyricsSidecarCandidates
import com.smalljelly.melob.data.repository.folderMatchesPrefix
import com.smalljelly.melob.data.repository.isSupportedAudioDocument
import com.smalljelly.melob.data.repository.lyricsSourceOrder
import com.smalljelly.melob.data.repository.stableDocumentTrackId
import com.smalljelly.melob.data.repository.stableMediaStoreTrackId
import com.smalljelly.melob.model.LyricsFormat
import com.smalljelly.melob.model.LyricsFormatPriority
import com.smalljelly.melob.model.LyricsSource
import com.smalljelly.melob.model.LyricsSourcePriority
import com.smalljelly.melob.model.ScanStatus
import com.smalljelly.melob.ui.screen.library.shouldKeepMusicPullRefreshing
import com.smalljelly.melob.ui.viewmodel.shouldEmitScanCompletion
import com.smalljelly.melob.ui.viewmodel.shouldEmitScanNoChanges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yukonga.miuix.kmp.basic.RefreshState

class MusicScanLogicTest {
    @Test
    fun startupScanAndLaterNonGestureScansNeverRequestIndicatorExpansion() {
        val statuses = listOf(
            ScanStatus.Scanning,
            ScanStatus.Scanning,
            ScanStatus.Success(12),
            ScanStatus.Scanning,
            ScanStatus.Success(12),
        )

        assertEquals(
            List(statuses.size) { false },
            statuses.map { shouldKeepMusicPullRefreshing(it, RefreshState.Idle) },
        )
    }

    @Test
    fun aRealPullCanJoinStartupScanningAndRemainActiveUntilCompletion() {
        val states = listOf(
            RefreshState.Idle,
            RefreshState.Pulling,
            RefreshState.ThresholdReached,
            RefreshState.Refreshing,
        )

        assertEquals(
            listOf(false, true, true, true),
            states.map { shouldKeepMusicPullRefreshing(ScanStatus.Scanning, it) },
        )
        assertFalse(shouldKeepMusicPullRefreshing(ScanStatus.Success(12), RefreshState.Refreshing))
    }

    @Test
    fun completedFailedAndFastPullScansCannotLatchOrReplayTheIndicator() {
        val terminalStatuses = listOf(
            ScanStatus.Success(12),
            ScanStatus.Error("Read failed"),
            ScanStatus.PermissionRequired,
            ScanStatus.Idle,
        )

        for (status in terminalStatuses) {
            assertTrue(shouldKeepMusicPullRefreshing(ScanStatus.Scanning, RefreshState.Refreshing))
            assertFalse(shouldKeepMusicPullRefreshing(status, RefreshState.Refreshing))
            assertFalse(shouldKeepMusicPullRefreshing(status, RefreshState.RefreshComplete))
            assertFalse(shouldKeepMusicPullRefreshing(status, RefreshState.Idle))
            assertFalse(shouldKeepMusicPullRefreshing(ScanStatus.Scanning, RefreshState.Idle))
        }
    }

    @Test
    fun primaryDocumentTreeMapsToMediaStoreRelativePrefix() {
        assertEquals(
            "/Music/Albums",
            customFolderPrefixForDocumentId("primary:Music/Albums", sdkInt = 29),
        )
        assertEquals(
            "/storage/emulated/0/Music/Albums",
            customFolderPrefixForDocumentId("primary:Music/Albums", sdkInt = 28),
        )
        assertNull(customFolderPrefixForDocumentId("1234-5678:Music", sdkInt = 29))
    }

    @Test
    fun customFolderMatchesOnlyTheFolderAndItsDescendants() {
        assertTrue(
            folderMatchesPrefix(
                rawPath = "Music/Albums/",
                includesFileName = false,
                prefix = "/Music",
            ),
        )
        assertTrue(
            folderMatchesPrefix(
                rawPath = "/storage/emulated/0/Music/song.flac",
                includesFileName = true,
                prefix = "/storage/emulated/0/Music",
            ),
        )
        assertFalse(
            folderMatchesPrefix(
                rawPath = "Podcasts/",
                includesFileName = false,
                prefix = "/Music",
            ),
        )
        assertFalse(
            folderMatchesPrefix(
                rawPath = "Music2/song.flac",
                includesFileName = false,
                prefix = "/Music",
            ),
        )
    }

    @Test
    fun secondaryStorageTreeMatchesOnlyItsOwnMediaStoreVolume() {
        val scope = requireNotNull(
            customFolderScopeForDocumentId("1234-5678:Music/Albums", sdkInt = 29),
        )

        assertEquals("1234-5678", scope.volumeName)
        assertEquals("/Music/Albums", scope.folderPrefix)
        assertTrue(
            customFolderScopeMatches(
                scope = scope,
                volumeName = "1234-5678",
                rawPath = "Music/Albums/Live/",
                includesFileName = false,
                sdkInt = 29,
            ),
        )
        assertFalse(
            customFolderScopeMatches(
                scope = scope,
                volumeName = "external_primary",
                rawPath = "Music/Albums/Live/",
                includesFileName = false,
                sdkInt = 29,
            ),
        )
    }

    @Test
    fun safFallbackRecognizesAudioMimeTypesAndReferenceExtensions() {
        assertTrue(isSupportedAudioDocument("track.bin", "audio/x-custom"))
        assertTrue(isSupportedAudioDocument("track.ape", "application/octet-stream"))
        assertTrue(isSupportedAudioDocument("track.OPUS", null))
        assertFalse(isSupportedAudioDocument("cover.jpg", "image/jpeg"))
    }

    @Test
    fun directDocumentTrackIdsAreStableAndSeparatedFromMediaStoreIds() {
        val first = stableDocumentTrackId("content://documents/tree/primary%3AMusic/one.flac")
        val repeated = stableDocumentTrackId("content://documents/tree/primary%3AMusic/one.flac")
        val second = stableDocumentTrackId("content://documents/tree/primary%3AMusic/two.flac")

        assertEquals(first, repeated)
        assertTrue(first < 0L)
        assertTrue(second < 0L)
        assertFalse(first == second)
    }

    @Test
    fun secondaryVolumeTrackIdsDoNotCollideWithPrimaryRows() {
        assertEquals(42L, stableMediaStoreTrackId("external_primary", 42L))
        val secondary = stableMediaStoreTrackId("1234-5678", 42L)

        assertTrue(secondary > 0L)
        assertFalse(secondary == 42L)
        assertEquals(secondary, stableMediaStoreTrackId("1234-5678", 42L))
        assertFalse(secondary == stableMediaStoreTrackId("8765-4321", 42L))
    }

    @Test
    fun onlyExplicitUnchangedScansRequestNoChangesFeedback() {
        assertTrue(
            shouldEmitScanNoChanges(
                libraryChanged = false,
                notifyIfUnchanged = true,
            ),
        )
        assertFalse(
            shouldEmitScanNoChanges(
                libraryChanged = true,
                notifyIfUnchanged = true,
            ),
        )
        assertFalse(
            shouldEmitScanNoChanges(
                libraryChanged = false,
                notifyIfUnchanged = false,
            ),
        )
    }

    @Test
    fun onlyExplicitChangedScansRequestCompletionFeedback() {
        assertTrue(
            shouldEmitScanCompletion(
                libraryChanged = true,
                notifyUser = true,
            ),
        )
        assertFalse(
            shouldEmitScanCompletion(
                libraryChanged = false,
                notifyUser = true,
            ),
        )
        assertFalse(
            shouldEmitScanCompletion(
                libraryChanged = true,
                notifyUser = false,
            ),
        )
    }

    @Test
    fun sidecarCandidatesRequireTheExactAudioFileStem() {
        assertEquals(
            listOf(
                "Song Name.lrc" to LyricsFormat.LRC,
                "Song Name.ttml" to LyricsFormat.TTML,
            ),
            exactLyricsSidecarCandidates("Song Name.flac"),
        )
        assertEquals(
            listOf(
                "Song Name.ttml" to LyricsFormat.TTML,
                "Song Name.lrc" to LyricsFormat.LRC,
            ),
            exactLyricsSidecarCandidates(
                audioFileName = "Song Name.flac",
                formatPriority = LyricsFormatPriority.TTML,
            ),
        )
        assertFalse(
            exactLyricsSidecarCandidates("Song Name.flac")
                .any { (name, _) -> name == "Song Name (1).lrc" },
        )
        assertTrue(exactLyricsSidecarCandidates("Album/Song Name.flac").isEmpty())
        assertTrue(exactLyricsSidecarCandidates("Album\\Song Name.flac").isEmpty())
    }

    @Test
    fun lyricSourcePriorityKeepsTheOtherSourceAsFallback() {
        assertEquals(
            listOf(LyricsSource.EMBEDDED, LyricsSource.SIDECAR),
            lyricsSourceOrder(LyricsSourcePriority.EMBEDDED),
        )
        assertEquals(
            listOf(LyricsSource.SIDECAR, LyricsSource.EMBEDDED),
            lyricsSourceOrder(LyricsSourcePriority.SIDECAR),
        )
    }
}
