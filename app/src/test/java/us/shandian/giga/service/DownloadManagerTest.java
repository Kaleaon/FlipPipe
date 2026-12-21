package us.shandian.giga.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.util.Log;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.schabi.newpipe.streams.io.StoredDirectoryHelper;
import org.schabi.newpipe.streams.io.StoredFileHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import us.shandian.giga.get.DownloadMission;
import us.shandian.giga.get.FinishedMission;
import us.shandian.giga.get.Mission;
import us.shandian.giga.get.sqlite.FinishedMissionStore;
import us.shandian.giga.util.Utility;

public class DownloadManagerTest {

    private static final long TIMEOUT_MS = 5000L;

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    private MockedStatic<Log> mainThreadLogMock;

    @Before
    public void setUp() {
        mainThreadLogMock = Mockito.mockStatic(Log.class);
    }

    @After
    public void tearDown() {
        if (mainThreadLogMock != null) {
            mainThreadLogMock.close();
        }
    }

    private static ExecutorService createTestIoExecutor() {
        return Executors.newSingleThreadExecutor(r -> new Thread(() -> {
            try (MockedStatic<Log> ignored = Mockito.mockStatic(Log.class)) {
                r.run();
            }
        }, "DownloadManager-IO"));
    }

    private static FinishedMission createFinishedMission(final long timestamp,
                                                         final boolean existsOnDisk,
                                                         final long fileLength) {
        final StoredFileHelper storage = mock(StoredFileHelper.class);
        when(storage.equals(storage)).thenReturn(true);
        when(storage.existsAsFile()).thenReturn(existsOnDisk);
        when(storage.length()).thenReturn(fileLength);
        when(storage.getName()).thenReturn("file_" + timestamp + ".mp4");
        when(storage.isInvalid()).thenReturn(false);
        final Uri uri = mock(Uri.class);
        when(uri.toString()).thenReturn("file:///downloads/file_" + timestamp + ".mp4");
        when(storage.getUri()).thenReturn(uri);

        final FinishedMission mission = new FinishedMission();
        mission.timestamp = timestamp;
        mission.source = "https://example.com/" + timestamp;
        mission.length = fileLength;
        mission.kind = 'v';
        mission.storage = storage;
        return mission;
    }

    private static DownloadMission createSerializablePendingMission(final long timestamp,
                                                                    final boolean finished) {
        final StoredFileHelper storage = new StoredFileHelper(
                null, "pending_" + timestamp + ".mp4", "audio/mp4", DownloadManager.TAG_AUDIO);
        final DownloadMission mission = new DownloadMission(
                new String[]{"https://example.com/stream/" + timestamp},
                storage,
                'a',
                null);
        mission.timestamp = timestamp;
        mission.source = "https://example.com/watch?v=" + timestamp;
        mission.length = 1024L;
        mission.errCode = DownloadMission.ERROR_PROGRESS_LOST;
        if (finished) {
            mission.current = mission.urls.length;
        }
        return mission;
    }

    @Test
    public void constructorPerformsZeroDiskOrSqliteIoOnMainThread() {
        final FinishedMissionStore store = mock(FinishedMissionStore.class);
        final AtomicBoolean videoLoaded = new AtomicBoolean(false);
        final AtomicBoolean audioLoaded = new AtomicBoolean(false);
        final AtomicBoolean pendingDirResolved = new AtomicBoolean(false);

        final DownloadManager manager = new DownloadManager(
                store,
                null,
                () -> {
                    videoLoaded.set(true);
                    return mock(StoredDirectoryHelper.class);
                },
                () -> {
                    audioLoaded.set(true);
                    return mock(StoredDirectoryHelper.class);
                },
                () -> {
                    pendingDirResolved.set(true);
                    return temporaryFolder.getRoot();
                },
                createTestIoExecutor());

        try {
            assertFalse(manager.isInitialized());
            assertFalse(videoLoaded.get());
            assertFalse(audioLoaded.get());
            assertFalse(pendingDirResolved.get());
            verify(store, never()).loadFinishedMissions();
        } finally {
            manager.shutdownAndAwaitTermination(TIMEOUT_MS);
        }
    }

    @Test
    public void asyncInitializationLoadsMissionsOffLockOnIoThread() throws Exception {
        final Thread mainThread = Thread.currentThread();
        final File pendingDir = temporaryFolder.newFolder("pending_init");

        // Seed 20 pending serialized DownloadMission files (19 pending + 1 already finished)
        for (int i = 0; i < 19; i++) {
            final DownloadMission pending = createSerializablePendingMission(1000L + i, false);
            final File meta = new File(pendingDir, String.valueOf(pending.timestamp));
            Utility.writeToFile(meta, pending);
        }
        final DownloadMission finishedPending = createSerializablePendingMission(2000L, true);
        final File finishedMeta = new File(pendingDir, String.valueOf(finishedPending.timestamp));
        Utility.writeToFile(finishedMeta, finishedPending);

        // Seed 200 finished missions (190 existing, 10 missing on disk)
        final ArrayList<FinishedMission> seededFinished = new ArrayList<>(200);
        for (int i = 0; i < 200; i++) {
            seededFinished.add(createFinishedMission(3000L + i, i >= 10, 4096L));
        }

        final FinishedMissionStore store = mock(FinishedMissionStore.class);
        final AtomicReference<DownloadManager> managerRef = new AtomicReference<>();
        final AtomicBoolean lockHeldDuringIo = new AtomicBoolean(false);
        final AtomicBoolean ranOnMainThread = new AtomicBoolean(false);

        when(store.loadFinishedMissions()).thenAnswer(invocation -> {
            if (Thread.currentThread() == mainThread) {
                ranOnMainThread.set(true);
            }
            if (Thread.holdsLock(managerRef.get())) {
                lockHeldDuringIo.set(true);
            }
            return new ArrayList<>(seededFinished);
        });
        doAnswer(invocation -> {
            if (Thread.currentThread() == mainThread) {
                ranOnMainThread.set(true);
            }
            if (Thread.holdsLock(managerRef.get())) {
                lockHeldDuringIo.set(true);
            }
            return null;
        }).when(store).deleteMission(any(Mission.class));
        doAnswer(invocation -> {
            if (Thread.currentThread() == mainThread) {
                ranOnMainThread.set(true);
            }
            if (Thread.holdsLock(managerRef.get())) {
                lockHeldDuringIo.set(true);
            }
            return null;
        }).when(store).addFinishedMission(any(DownloadMission.class));

        final StoredDirectoryHelper videoStorage = mock(StoredDirectoryHelper.class);
        final StoredDirectoryHelper audioStorage = mock(StoredDirectoryHelper.class);

        final DownloadManager manager = new DownloadManager(
                store,
                null,
                () -> {
                    if (Thread.currentThread() == mainThread) {
                        ranOnMainThread.set(true);
                    }
                    return videoStorage;
                },
                () -> {
                    if (Thread.currentThread() == mainThread) {
                        ranOnMainThread.set(true);
                    }
                    return audioStorage;
                },
                () -> {
                    if (Thread.currentThread() == mainThread) {
                        ranOnMainThread.set(true);
                    }
                    return pendingDir;
                },
                createTestIoExecutor());
        managerRef.set(manager);

        try {
            final CountDownLatch initLatch = new CountDownLatch(1);
            manager.whenInitialized(initLatch::countDown);

            manager.startInitialization(null);
            assertTrue(initLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
            assertTrue(manager.isInitialized());

            assertFalse("No disk/SQLite I/O may run on main thread", ranOnMainThread.get());
            assertFalse("DownloadManager lock must not be held during I/O", lockHeldDuringIo.get());
            assertEquals(videoStorage, manager.mMainStorageVideo);
            assertEquals(audioStorage, manager.mMainStorageAudio);

            // 10 missing finished missions deleted, 1 finished-pending added
            verify(store, times(10)).deleteMission(any(Mission.class));
            verify(store, times(1)).addFinishedMission(any(DownloadMission.class));
            assertFalse("Migrated finished metadata file should be deleted", finishedMeta.exists());

            // Verify MissionIterator reflects 19 pending + 191 finished + 2 section headers
            final DownloadManager.MissionIterator iterator = manager.getIterator();
            assertTrue(iterator.hasFinishedMissions());
            assertEquals(1 + 19 + 1 + 191, iterator.getOldListSize());

            // Callback registered after completion fires immediately
            final AtomicBoolean postInitCallbackRan = new AtomicBoolean(false);
            manager.whenInitialized(() -> postInitCallbackRan.set(true));
            assertTrue(postInitCallbackRan.get());
        } finally {
            manager.shutdownAndAwaitTermination(TIMEOUT_MS);
        }
    }

    @Test
    public void mainThreadDoesNotBlockOnIoAcrossScalingFinishedRows() throws Exception {
        // Structural, not wall-clock: the background load/delete are held on
        // latches, and the caller-side calls must return while that I/O is
        // still blocked. A <16 ms timing assertion flaked on shared CI
        // runners (Dec 20, 2026) without any main-thread I/O occurring.
        final int[] rowCounts = {50, 200, 500};
        final ExecutorService caller = Executors.newSingleThreadExecutor();

        try {
            for (final int rows : rowCounts) {
                final File pendingDir = temporaryFolder.newFolder("bench_" + rows);
                for (int i = 0; i < 20; i++) {
                    final DownloadMission pending =
                            createSerializablePendingMission(5000L + i, false);
                    Utility.writeToFile(new File(pendingDir, String.valueOf(pending.timestamp)),
                            pending);
                }

                final ArrayList<FinishedMission> finishedList = new ArrayList<>(rows);
                for (int i = 0; i < rows; i++) {
                    finishedList.add(createFinishedMission(10_000L + i, true, 2048L));
                }

                final CountDownLatch loadStarted = new CountDownLatch(1);
                final CountDownLatch releaseLoad = new CountDownLatch(1);
                final CountDownLatch deleteStarted = new CountDownLatch(1);
                final CountDownLatch releaseDelete = new CountDownLatch(1);

                final FinishedMissionStore store = mock(FinishedMissionStore.class);
                when(store.loadFinishedMissions()).thenAnswer(invocation -> {
                    loadStarted.countDown();
                    assertTrue(releaseLoad.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
                    return new ArrayList<>(finishedList);
                });
                doAnswer(invocation -> {
                    deleteStarted.countDown();
                    assertTrue(releaseDelete.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
                    return null;
                }).when(store).deleteMissions(anyList());

                final AtomicReference<DownloadManager> managerRef = new AtomicReference<>();
                // Mockito.mockStatic is thread-local: the caller thread needs
                // its own Log mock or the constructor's Log.d hits the
                // unmocked Android stub and throws.
                caller.submit(() -> {
                    try (MockedStatic<Log> ignored = Mockito.mockStatic(Log.class)) {
                        final DownloadManager manager = new DownloadManager(
                                store, null, () -> null, () -> null, () -> pendingDir,
                                createTestIoExecutor());
                        managerRef.set(manager);
                        manager.startInitialization(null);
                    }
                    return null;
                }).get(TIMEOUT_MS, TimeUnit.MILLISECONDS);
                final DownloadManager manager = managerRef.get();

                try {
                    // Startup returned while the load is still blocked on I/O.
                    assertTrue(loadStarted.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
                    assertFalse(manager.isInitialized());
                    releaseLoad.countDown();
                    manager.getInitFuture().get(TIMEOUT_MS, TimeUnit.MILLISECONDS);
                    assertTrue(manager.getIterator().hasFinishedMissions());

                    // Forget likewise returns while the delete is blocked,
                    // with the in-memory list already cleared.
                    caller.submit(() -> {
                        try (MockedStatic<Log> ignored = Mockito.mockStatic(Log.class)) {
                            manager.forgetFinishedDownloads();
                        }
                        return null;
                    }).get(TIMEOUT_MS, TimeUnit.MILLISECONDS);
                    assertTrue(deleteStarted.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
                    assertFalse(manager.getIterator().hasFinishedMissions());
                    releaseDelete.countDown();
                } finally {
                    releaseLoad.countDown();
                    releaseDelete.countDown();
                    manager.shutdownAndAwaitTermination(TIMEOUT_MS);
                }
            }
        } finally {
            caller.shutdownNow();
        }
    }

    @Test
    public void fifoOrderAndShutdownDrainForStartSetFinishedAndDelete() throws Exception {
        final File pendingDir = temporaryFolder.newFolder("fifo_test");
        final FinishedMissionStore store = mock(FinishedMissionStore.class);
        when(store.loadFinishedMissions()).thenReturn(new ArrayList<>());

        final List<String> events = Collections.synchronizedList(new ArrayList<>());
        final AtomicReference<DownloadManager> managerRef = new AtomicReference<>();
        final AtomicBoolean lockHeldDuringIo = new AtomicBoolean(false);
        final Thread mainThread = Thread.currentThread();
        final AtomicBoolean ranOnMainThread = new AtomicBoolean(false);

        final DownloadManager manager = new DownloadManager(
                store, null, () -> null, () -> null, () -> pendingDir,
                createTestIoExecutor());
        managerRef.set(manager);
        manager.startInitialization(null);
        manager.getInitFuture().get(TIMEOUT_MS, TimeUnit.MILLISECONDS);

        final StoredFileHelper storage = mock(StoredFileHelper.class);
        when(storage.existsAsFile()).thenReturn(true);
        when(storage.getName()).thenReturn("fifo_video.mp4");
        when(storage.delete()).thenAnswer(invocation -> {
            if (Thread.currentThread() == mainThread) {
                ranOnMainThread.set(true);
            }
            if (Thread.holdsLock(managerRef.get())) {
                lockHeldDuringIo.set(true);
            }
            events.add("storage_delete");
            return true;
        });

        final DownloadMission mission = new DownloadMission(
                new String[]{"https://example.com/fifo.mp4"}, storage, 'v', null);
        mission.source = "https://example.com/watch?v=fifo";
        mission.length = 12345L;

        doAnswer(invocation -> {
            if (Thread.currentThread() == mainThread) {
                ranOnMainThread.set(true);
            }
            if (Thread.holdsLock(managerRef.get())) {
                lockHeldDuringIo.set(true);
            }
            assertNotNull("startMission must have created metadata before setFinished",
                    mission.metadata);
            assertTrue("Metadata file must exist before setFinished", mission.metadata.exists());
            events.add("db_add_finished");
            return null;
        }).when(store).addFinishedMission(mission);

        doAnswer(invocation -> {
            if (Thread.currentThread() == mainThread) {
                ranOnMainThread.set(true);
            }
            if (Thread.holdsLock(managerRef.get())) {
                lockHeldDuringIo.set(true);
            }
            events.add("db_delete_finished");
            return null;
        }).when(store).deleteMission(any(FinishedMission.class));

        // Queue startMission -> setFinished -> deleteMission back-to-back on main thread
        manager.startMission(mission);
        manager.setFinished(mission);

        final DownloadManager.MissionIterator iterator = manager.getIterator();
        assertTrue(iterator.hasFinishedMissions());
        // Item 0 is SPECIAL_FINISHED header, item 1 is the FinishedMission
        final Mission finished = iterator.getItem(1).mission;
        assertTrue(finished instanceof FinishedMission);
        manager.deleteMission(finished, true);

        // Immediately removed from in-memory iterator
        assertFalse(manager.getIterator().hasFinishedMissions());

        // Drain all queued tasks via bounded shutdown
        manager.shutdownAndAwaitTermination(TIMEOUT_MS);

        assertFalse("Disk/SQLite work must not run on main thread", ranOnMainThread.get());
        assertFalse("DownloadManager lock must not be held during I/O", lockHeldDuringIo.get());
        assertEquals(List.of("db_add_finished", "db_delete_finished", "storage_delete"), events);
    }

    @Test
    public void forgetMissionUpdatesMemoryImmediatelyAndDeletesOffMainThread() throws Exception {
        final File pendingDir = temporaryFolder.newFolder("forget_test");
        final FinishedMission finished = createFinishedMission(777L, true, 5000L);
        final ArrayList<FinishedMission> list = new ArrayList<>();
        list.add(finished);

        final FinishedMissionStore store = mock(FinishedMissionStore.class);
        when(store.loadFinishedMissions()).thenReturn(list);

        final Thread mainThread = Thread.currentThread();
        final AtomicReference<Thread> dbDeleteThread = new AtomicReference<>();
        final AtomicBoolean storageStillPresentDuringDbDelete = new AtomicBoolean(false);

        doAnswer(invocation -> {
            dbDeleteThread.set(Thread.currentThread());
            final Mission m = invocation.getArgument(0);
            storageStillPresentDuringDbDelete.set(m.storage != null);
            return null;
        }).when(store).deleteMission(finished);

        final DownloadManager manager = new DownloadManager(
                store, null, () -> null, () -> null, () -> pendingDir,
                createTestIoExecutor());
        manager.startInitialization(null);
        manager.getInitFuture().get(TIMEOUT_MS, TimeUnit.MILLISECONDS);

        manager.forgetMission(finished.storage);
        // Removed immediately from memory
        assertFalse(manager.getIterator().hasFinishedMissions());

        manager.shutdownAndAwaitTermination(TIMEOUT_MS);

        assertNotNull(dbDeleteThread.get());
        assertNotEquals(mainThread, dbDeleteThread.get());
        assertTrue("storage must remain non-null while SQLite delete reads its URI",
                storageStillPresentDuringDbDelete.get());
        assertNull("storage must be nulled after SQLite delete so file on disk is kept",
                finished.storage);
    }

    @Test
    public void checkForExistingMissionAsyncRunsOffMainThreadAndPrunesMissingFile()
            throws Exception {
        final File pendingDir = temporaryFolder.newFolder("check_existing_test");
        final Thread mainThread = Thread.currentThread();
        final AtomicInteger existsCallsOnMain = new AtomicInteger(0);
        final AtomicBoolean lockHeldDuringExists = new AtomicBoolean(false);
        final AtomicReference<DownloadManager> managerRef = new AtomicReference<>();

        final StoredFileHelper existingStorage = mock(StoredFileHelper.class);
        when(existingStorage.equals(existingStorage)).thenReturn(true);
        final AtomicBoolean fileExists = new AtomicBoolean(true);
        when(existingStorage.existsAsFile()).thenAnswer(invocation -> {
            if (Thread.currentThread() == mainThread) {
                existsCallsOnMain.incrementAndGet();
            }
            if (Thread.holdsLock(managerRef.get())) {
                lockHeldDuringExists.set(true);
            }
            return fileExists.get();
        });
        when(existingStorage.length()).thenReturn(4096L);
        when(existingStorage.getName()).thenReturn("existing.mp4");

        final FinishedMission finished = new FinishedMission();
        finished.timestamp = 888L;
        finished.storage = existingStorage;

        final FinishedMissionStore store = mock(FinishedMissionStore.class);
        final ArrayList<FinishedMission> initial = new ArrayList<>();
        initial.add(finished);
        when(store.loadFinishedMissions()).thenReturn(initial);

        final DownloadManager manager = new DownloadManager(
                store, null, () -> null, () -> null, () -> pendingDir,
                createTestIoExecutor());
        managerRef.set(manager);
        manager.startInitialization(null);
        manager.getInitFuture().get(TIMEOUT_MS, TimeUnit.MILLISECONDS);

        try {
            // 1. Existing finished file -> MissionState.Finished
            final MissionState state1 = manager.checkForExistingMissionAsync(existingStorage)
                    .get(TIMEOUT_MS, TimeUnit.MILLISECONDS);
            assertEquals(MissionState.Finished, state1);

            // 2. File removed on disk -> pruned and returns MissionState.None
            fileExists.set(false);
            final CountDownLatch callbackLatch = new CountDownLatch(1);
            final AtomicReference<MissionState> state2 = new AtomicReference<>();
            manager.checkForExistingMissionAsync(existingStorage, state -> {
                state2.set(state);
                callbackLatch.countDown();
            });
            assertTrue(callbackLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
            assertEquals(MissionState.None, state2.get());
            assertFalse(manager.getIterator().hasFinishedMissions());
            verify(store, times(1)).deleteMission(finished);

            assertEquals("SAF existsAsFile must never run on main thread",
                    0, existsCallsOnMain.get());
            assertFalse("DownloadManager lock must not be held during existsAsFile",
                    lockHeldDuringExists.get());
        } finally {
            manager.shutdownAndAwaitTermination(TIMEOUT_MS);
        }
    }

    @Test
    public void finishedMissionStoreDeleteMissionsRunsInSingleTransaction() {
        final SQLiteDatabase db = mock(SQLiteDatabase.class);
        final FinishedMissionStore store = new FinishedMissionStore(null) {
            @Override
            public SQLiteDatabase getWritableDatabase() {
                return db;
            }
        };

        final List<FinishedMission> missions = List.of(
                createFinishedMission(1L, true, 100L),
                createFinishedMission(2L, true, 200L),
                createFinishedMission(3L, true, 300L));

        store.deleteMissions(missions);

        final InOrder inOrder = Mockito.inOrder(db);
        inOrder.verify(db).beginTransaction();
        inOrder.verify(db, times(3)).delete(anyString(), anyString(), any(String[].class));
        inOrder.verify(db).setTransactionSuccessful();
        inOrder.verify(db).endTransaction();
    }
}
