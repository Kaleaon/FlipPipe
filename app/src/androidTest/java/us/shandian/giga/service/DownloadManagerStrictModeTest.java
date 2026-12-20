package us.shandian.giga.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.StrictMode;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.schabi.newpipe.streams.io.StoredFileHelper;

import java.io.File;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import us.shandian.giga.get.DownloadMission;
import us.shandian.giga.get.FinishedMission;
import us.shandian.giga.get.sqlite.FinishedMissionStore;
import us.shandian.giga.util.Utility;

@RunWith(AndroidJUnit4.class)
public class DownloadManagerStrictModeTest {

    private static final long TIMEOUT_MS = 10_000L;

    private Context context;
    private File testDir;
    private File pendingDir;
    private FinishedMissionStore store;

    @Before
    public void setUp() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        testDir = new File(context.getCacheDir(), "dm_strictmode_test_" + System.nanoTime());
        assertTrue(testDir.mkdirs());
        pendingDir = new File(testDir, "pending");
        assertTrue(pendingDir.mkdirs());

        store = new FinishedMissionStore(context);
        // Clean any pre-existing finished rows
        final List<FinishedMission> existing = store.loadFinishedMissions();
        if (!existing.isEmpty()) {
            store.deleteMissions(existing);
        }

        // Seed 200 finished downloads backed by real files
        for (int i = 0; i < 200; i++) {
            final File file = new File(testDir, "finished_" + i + ".mp4");
            assertTrue(file.createNewFile());
            final StoredFileHelper storage = new StoredFileHelper(
                    context, null, Uri.fromFile(file), DownloadManager.TAG_VIDEO);
            final DownloadMission mission = new DownloadMission(
                    new String[]{"https://example.com/video/" + i}, storage, 'v', null);
            mission.timestamp = 100_000L + i;
            mission.source = "https://example.com/watch?v=" + i;
            mission.length = 1024L;
            store.addFinishedMission(mission);
        }

        // Seed 20 pending serialized metadata files
        for (int i = 0; i < 20; i++) {
            final File file = new File(testDir, "pending_" + i + ".mp4");
            assertTrue(file.createNewFile());
            final StoredFileHelper storage = new StoredFileHelper(
                    context, null, Uri.fromFile(file), DownloadManager.TAG_AUDIO);
            final DownloadMission mission = new DownloadMission(
                    new String[]{"https://example.com/audio/" + i}, storage, 'a', null);
            mission.timestamp = 200_000L + i;
            mission.source = "https://example.com/watch?v=p" + i;
            mission.length = 512L;
            Utility.writeToFile(new File(pendingDir, String.valueOf(mission.timestamp)), mission);
        }
    }

    @After
    public void tearDown() {
        if (store != null) {
            final List<FinishedMission> remaining = store.loadFinishedMissions();
            if (!remaining.isEmpty()) {
                store.deleteMissions(remaining);
            }
            store.close();
        }
        deleteRecursively(testDir);
    }

    private static void deleteRecursively(final File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            final File[] children = file.listFiles();
            if (children != null) {
                for (final File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    @Test
    public void startupAndMutationsPerformZeroDiskOrSqliteIoOnMainThread() throws Exception {
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final AtomicReference<DownloadManager> managerRef = new AtomicReference<>();
        final CountDownLatch mainStepLatch = new CountDownLatch(1);

        mainHandler.post(() -> {
            final StrictMode.ThreadPolicy previousPolicy = StrictMode.getThreadPolicy();
            StrictMode.setThreadPolicy(new StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .penaltyDeath()
                    .build());
            try {
                final DownloadManager manager = new DownloadManager(
                        store,
                        mainHandler,
                        () -> null,
                        () -> null,
                        () -> pendingDir,
                        null);
                managerRef.set(manager);
                manager.startInitialization(context);
            } catch (final Throwable t) {
                failure.set(t);
            } finally {
                StrictMode.setThreadPolicy(previousPolicy);
                mainStepLatch.countDown();
            }
        });

        assertTrue(mainStepLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
        if (failure.get() != null) {
            throw new AssertionError("StrictMode violation during startup", failure.get());
        }

        final DownloadManager manager = managerRef.get();
        manager.getInitFuture().get(TIMEOUT_MS, TimeUnit.MILLISECONDS);

        final DownloadManager.MissionIterator iterator = manager.getIterator();
        assertTrue(iterator.hasFinishedMissions());
        // 1 pending header + 20 pending + 1 finished header + 200 finished
        assertEquals(222, iterator.getOldListSize());

        // Verify forgetFinishedDownloads triggers zero disk/SQLite I/O on main thread
        final CountDownLatch forgetLatch = new CountDownLatch(1);
        mainHandler.post(() -> {
            final StrictMode.ThreadPolicy previousPolicy = StrictMode.getThreadPolicy();
            StrictMode.setThreadPolicy(new StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .penaltyDeath()
                    .build());
            try {
                manager.forgetFinishedDownloads();
            } catch (final Throwable t) {
                failure.set(t);
            } finally {
                StrictMode.setThreadPolicy(previousPolicy);
                forgetLatch.countDown();
            }
        });

        assertTrue(forgetLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
        if (failure.get() != null) {
            throw new AssertionError("StrictMode violation during forgetFinishedDownloads",
                    failure.get());
        }

        manager.shutdownAndAwaitTermination(TIMEOUT_MS);
        assertFalse(manager.getIterator().hasFinishedMissions());
        assertTrue(store.loadFinishedMissions().isEmpty());
    }
}
