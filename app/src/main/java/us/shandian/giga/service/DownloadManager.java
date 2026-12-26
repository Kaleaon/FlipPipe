package us.shandian.giga.service;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

import us.shandian.giga.get.DownloadMission;
import us.shandian.giga.get.FinishedMission;
import us.shandian.giga.get.Mission;
import us.shandian.giga.get.sqlite.FinishedMissionStore;
import org.schabi.newpipe.streams.io.StoredDirectoryHelper;
import org.schabi.newpipe.streams.io.StoredFileHelper;
import us.shandian.giga.util.Utility;

import static org.schabi.newpipe.BuildConfig.DEBUG;
import static us.shandian.giga.get.DownloadMission.ERROR_NOTHING;
import static us.shandian.giga.get.DownloadMission.ERROR_PROGRESS_LOST;

public class DownloadManager {
    private static final String TAG = DownloadManager.class.getSimpleName();

    enum NetworkState {Unavailable, Operating, MeteredOperating}

    public static final int SPECIAL_NOTHING = 0;
    public static final int SPECIAL_PENDING = 1;
    public static final int SPECIAL_FINISHED = 2;

    public static final String TAG_AUDIO = "audio";
    public static final String TAG_VIDEO = "video";
    private static final String DOWNLOADS_METADATA_FOLDER = "pending_downloads";

    private final FinishedMissionStore mFinishedMissionStore;

    private final ArrayList<DownloadMission> mMissionsPending = new ArrayList<>();
    private final ArrayList<FinishedMission> mMissionsFinished = new ArrayList<>();
    // Missions set finished before their queued start ran on the IO thread;
    // startMissionInternal must not resurrect them as pending. Guarded by this.
    private final Set<DownloadMission> mFinishedBeforeStart =
            Collections.newSetFromMap(new IdentityHashMap<>());

    private final Handler mHandler;
    private volatile File mPendingMissionsDir;

    private volatile NetworkState mLastNetworkStatus = NetworkState.Unavailable;

    volatile int mPrefMaxRetry;
    volatile boolean mPrefMeteredDownloads;
    volatile boolean mPrefQueueLimit;
    private boolean mSelfMissionsControl;

    volatile StoredDirectoryHelper mMainStorageAudio;
    volatile StoredDirectoryHelper mMainStorageVideo;

    private final ExecutorService mIoExecutor;
    private volatile Thread mIoThread;
    // CompletableFuture requires API 24 and is not core-library desugared;
    // minSdk is 23, so use a FutureTask-backed settable future instead.
    private final SettableFuture<Void> mInitFuture = new SettableFuture<>();
    private final List<Runnable> mInitCallbacks = new ArrayList<>();
    @Nullable
    private final Supplier<StoredDirectoryHelper> mVideoStorageLoader;
    @Nullable
    private final Supplier<StoredDirectoryHelper> mAudioStorageLoader;
    private final Supplier<File> mPendingDirSupplier;

    /**
     * Create a new instance
     *
     * @param context Context for the data source for finished downloads
     * @param handler Thread required for Messaging
     */
    DownloadManager(@NonNull Context context,
                    Handler handler,
                    @Nullable Supplier<StoredDirectoryHelper> videoStorageLoader,
                    @Nullable Supplier<StoredDirectoryHelper> audioStorageLoader) {
        this(new FinishedMissionStore(context), handler, videoStorageLoader, audioStorageLoader,
                () -> getPendingDir(context), null);
    }

    DownloadManager(@NonNull FinishedMissionStore finishedMissionStore,
                    @Nullable Handler handler,
                    @Nullable Supplier<StoredDirectoryHelper> videoStorageLoader,
                    @Nullable Supplier<StoredDirectoryHelper> audioStorageLoader,
                    @NonNull Supplier<File> pendingDirSupplier,
                    @Nullable ExecutorService ioExecutor) {
        if (DEBUG) {
            Log.d(TAG, "new DownloadManager instance. 0x" + Integer.toHexString(this.hashCode()));
        }

        mFinishedMissionStore = finishedMissionStore;
        mHandler = handler;
        mVideoStorageLoader = videoStorageLoader;
        mAudioStorageLoader = audioStorageLoader;
        mPendingDirSupplier = pendingDirSupplier;
        mIoExecutor = ioExecutor != null ? ioExecutor : createIoExecutor();
    }

    private ExecutorService createIoExecutor() {
        return Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "DownloadManager-IO");
            mIoThread = thread;
            return thread;
        });
    }

    private boolean isOnIoThread() {
        return mIoThread != null && Thread.currentThread() == mIoThread;
    }

    void executeIo(@NonNull Runnable task) {
        if (isOnIoThread()) {
            task.run();
            return;
        }
        try {
            mIoExecutor.execute(() -> {
                if (mIoThread == null) {
                    mIoThread = Thread.currentThread();
                }
                task.run();
            });
        } catch (RejectedExecutionException e) {
            Log.w(TAG, "IO executor rejected task during shutdown", e);
        }
    }

    private void postToMainThread(@NonNull Runnable task) {
        if (mHandler == null) {
            task.run();
            return;
        }
        if (mHandler.getLooper() == Looper.myLooper()) {
            task.run();
        } else {
            mHandler.post(task);
        }
    }

    public Future<Void> getInitFuture() {
        return mInitFuture;
    }

    public boolean isInitialized() {
        return mInitFuture.isDone();
    }

    public void whenInitialized(@NonNull Runnable callback) {
        synchronized (mInitCallbacks) {
            if (!mInitFuture.isDone()) {
                mInitCallbacks.add(callback);
                return;
            }
        }
        postToMainThread(callback);
    }

    private void completeInitialization() {
        final List<Runnable> callbacks;
        synchronized (mInitCallbacks) {
            mInitFuture.complete(null);
            callbacks = new ArrayList<>(mInitCallbacks);
            mInitCallbacks.clear();
        }
        for (Runnable callback : callbacks) {
            postToMainThread(callback);
        }
    }

    void startInitialization(@Nullable Context context) {
        final Context appContext = context != null && context.getApplicationContext() != null
                ? context.getApplicationContext()
                : context;
        executeIo(() -> {
            try {
                if (mVideoStorageLoader != null) {
                    mMainStorageVideo = mVideoStorageLoader.get();
                }
                if (mAudioStorageLoader != null) {
                    mMainStorageAudio = mAudioStorageLoader.get();
                }

                ArrayList<FinishedMission> finishedMissions = loadFinishedMissions();
                synchronized (this) {
                    if (!finishedMissions.isEmpty()) {
                        mMissionsFinished.addAll(finishedMissions);
                    }
                }

                mPendingMissionsDir = mPendingDirSupplier.get();
                loadPendingMissions(appContext);
            } catch (Exception e) {
                Log.e(TAG, "Failed to initialize DownloadManager asynchronously", e);
            } finally {
                completeInitialization();
            }
        });
    }

    void shutdownAndAwaitTermination(long timeoutMs) {
        mIoExecutor.shutdown();
        try {
            if (!mIoExecutor.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS)) {
                Log.w(TAG, "Timed out waiting for DownloadManager IO executor to drain");
                mIoExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.w(TAG, "Interrupted while waiting for DownloadManager IO executor to drain", e);
            mIoExecutor.shutdownNow();
        }
    }

    private static File getPendingDir(@NonNull Context context) {
        File dir = context.getExternalFilesDir(DOWNLOADS_METADATA_FOLDER);
        if (testDir(dir)) return dir;

        dir = new File(context.getFilesDir(), DOWNLOADS_METADATA_FOLDER);
        if (testDir(dir)) return dir;

        throw new RuntimeException("path to pending downloads are not accessible");
    }

    private static boolean testDir(@Nullable File dir) {
        if (dir == null) return false;

        try {
            if (!Utility.mkdir(dir, false)) {
                Log.e(TAG, "testDir() cannot create the directory in path: " + dir.getAbsolutePath());
                return false;
            }

            File tmp = new File(dir, ".tmp");
            if (!tmp.createNewFile()) return false;
            return tmp.delete();// if the file was created, SHOULD BE deleted too
        } catch (Exception e) {
            Log.e(TAG, "testDir() failed: " + dir.getAbsolutePath(), e);
            return false;
        }
    }

    /**
     * Loads finished missions from the data source and forgets finished missions whose file does
     * not exist anymore.
     */
    private ArrayList<FinishedMission> loadFinishedMissions() {
        ArrayList<FinishedMission> finishedMissions = mFinishedMissionStore.loadFinishedMissions();

        // check if the files exists, otherwise, forget the download
        for (int i = finishedMissions.size() - 1; i >= 0; i--) {
            FinishedMission mission = finishedMissions.get(i);

            if (!mission.storage.existsAsFile()) {
                if (DEBUG) Log.d(TAG, "downloaded file removed: " + mission.storage.getName());

                mFinishedMissionStore.deleteMission(mission);
                finishedMissions.remove(i);
            }
        }

        return finishedMissions;
    }

    private void loadPendingMissions(@Nullable Context ctx) {
        if (mPendingMissionsDir == null) {
            return;
        }
        File[] subs = mPendingMissionsDir.listFiles();

        if (subs == null) {
            Log.e(TAG, "listFiles() returned null");
            return;
        }
        if (subs.length < 1) {
            return;
        }
        if (DEBUG) {
            Log.d(TAG, "Loading pending downloads from directory: " + mPendingMissionsDir.getAbsolutePath());
        }

        File tempDir = ctx != null ? pickAvailableTemporalDir(ctx) : mPendingMissionsDir;
        Log.i(TAG, "using '" + tempDir + "' as temporal directory");

        ArrayList<DownloadMission> loadedPending = new ArrayList<>();

        for (File sub : subs) {
            if (!sub.isFile()) continue;
            if (sub.getName().equals(".tmp")) continue;

            DownloadMission mis = Utility.readFromFile(sub);
            if (mis == null) {
                //noinspection ResultOfMethodCallIgnored
                sub.delete();
                continue;
            }

            // DON'T delete missions that are truly finished - let them be moved to finished list
            if (mis.isFinished()) {
                // Move to finished missions instead of deleting
                setFinished(mis);
                //noinspection ResultOfMethodCallIgnored
                sub.delete();
                continue;
            }

            // DON'T delete missions with storage issues - try to recover them
            if (mis.hasInvalidStorage() && mis.errCode != ERROR_PROGRESS_LOST) {
                // Only delete if it's truly unrecoverable (not just progress lost)
                if (mis.storage == null) {
                    //noinspection ResultOfMethodCallIgnored
                    sub.delete();
                    continue;
                }
            }

            mis.threads = new Thread[0];

            boolean exists;
            try {
                if (ctx != null) {
                    mis.storage = StoredFileHelper.deserialize(mis.storage, ctx);
                }
                exists = mis.storage != null && !mis.storage.isInvalid() && mis.storage.existsAsFile();
            } catch (Exception ex) {
                Log.e(TAG, "Failed to load the file source of " + mis.storage.toString(), ex);
                // Don't invalidate storage immediately - try to recover first
                exists = false;
            }

            if (mis.isPsRunning()) {
                if (mis.psAlgorithm.worksOnSameFile) {
                    // Incomplete post-processing results in a corrupted download file
                    if (exists && mis.storage.isDirect() && !mis.storage.delete())
                        Log.w(TAG, "Unable to delete incomplete download file: " + sub.getPath());
                }

                mis.psState = 0;
                mis.errCode = DownloadMission.ERROR_POSTPROCESSING_STOPPED;
            } else if (!exists) {
                tryRecover(mis);
                // Keep the mission even if recovery fails - don't reset to ERROR_PROGRESS_LOST
                // This allows user to see the failed download and potentially retry
                if (mis.isInitialized() && mis.errCode == ERROR_NOTHING) {
                    mis.resetState(true, true, ERROR_PROGRESS_LOST);
                }
            }

            if (mis.psAlgorithm != null) {
                mis.psAlgorithm.cleanupTemporalDir();
                mis.psAlgorithm.setTemporalDir(tempDir);
            }

            mis.metadata = sub;
            mis.maxRetry = mPrefMaxRetry;
            mis.mHandler = mHandler;

            loadedPending.add(mis);
        }

        if (loadedPending.isEmpty()) {
            return;
        }

        synchronized (this) {
            for (DownloadMission mis : loadedPending) {
                mis.maxRetry = mPrefMaxRetry;
                mMissionsPending.add(mis);
            }
            if (mMissionsPending.size() > 1) {
                Collections.sort(mMissionsPending, Comparator.comparingLong(Mission::getTimestamp));
            }
        }
    }

    /**
     * Start a new download mission
     *
     * @param mission the new download mission to add and run (if possible)
     */
    void startMission(DownloadMission mission) {
        if (!isOnIoThread()) {
            executeIo(() -> startMissionInternal(mission));
            return;
        }
        startMissionInternal(mission);
    }

    private void startMissionInternal(DownloadMission mission) {
        File pendingDir = mPendingMissionsDir;
        if (pendingDir == null) {
            pendingDir = mPendingDirSupplier.get();
            mPendingMissionsDir = pendingDir;
        }

        mission.timestamp = System.currentTimeMillis();
        mission.mHandler = mHandler;
        mission.maxRetry = mPrefMaxRetry;

        // create metadata file outside synchronized (this)
        while (true) {
            mission.metadata = new File(pendingDir, String.valueOf(mission.timestamp));
            if (!mission.metadata.isFile() && !mission.metadata.exists()) {
                try {
                    if (!mission.metadata.createNewFile())
                        throw new RuntimeException("Cant create download metadata file");
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
                break;
            }
            mission.timestamp = System.currentTimeMillis();
        }

        // Before continue, save the metadata in case the internet connection is not available
        Utility.writeToFile(mission.metadata, mission);

        if (mission.storage == null) {
            // nothing to do here
            mission.errCode = DownloadMission.ERROR_FILE_CREATION;
            if (mission.errObject != null)
                mission.errObject = new IOException("DownloadMission.storage == NULL");
            synchronized (this) {
                mSelfMissionsControl = true;
                if (!mission.deleted && !mFinishedBeforeStart.remove(mission)) {
                    mMissionsPending.add(mission);
                }
            }
            return;
        }

        final boolean shouldStart;
        synchronized (this) {
            if (mission.deleted) {
                return;
            }
            mSelfMissionsControl = true;
            if (mFinishedBeforeStart.remove(mission)) {
                // Already finished (and possibly deleted) before this queued
                // start ran; metadata above is all addFinishedMission needs.
                return;
            }
            mMissionsPending.add(mission);

            boolean start = !mPrefQueueLimit || getRunningMissionsCount() < 1;
            shouldStart = canDownloadInCurrentNetwork() && start;
        }

        if (shouldStart) {
            mission.start();
        }
    }


    public void resumeMission(DownloadMission mission) {
        if (!mission.running) {
            mission.start();
        }
    }

    public void pauseMission(DownloadMission mission) {
        if (mission.running) {
            mission.setEnqueued(false);
            mission.pause();
        }
    }

    public void deleteMission(Mission mission, boolean alsoDeleteFile) {
        final boolean isFinished;
        synchronized (this) {
            mission.deleted = true;
            if (mission instanceof DownloadMission) {
                mMissionsPending.remove(mission);
                isFinished = false;
            } else if (mission instanceof FinishedMission) {
                mMissionsFinished.remove(mission);
                isFinished = true;
            } else {
                isFinished = false;
            }
        }

        executeIo(() -> {
            if (isFinished) {
                mFinishedMissionStore.deleteMission(mission);
            }
            if (alsoDeleteFile) {
                mission.delete();
            }
        });
    }

    public void forgetMission(StoredFileHelper storage) {
        final Mission mission;
        final boolean isFinished;
        synchronized (this) {
            DownloadMission pending = getPendingMission(storage);
            if (pending != null) {
                pending.deleted = true;
                mMissionsPending.remove(pending);
                mission = pending;
                isFinished = false;
            } else {
                FinishedMission finished = findFinishedMissionByStorage(storage);
                if (finished != null) {
                    finished.deleted = true;
                    mMissionsFinished.remove(finished);
                    mission = finished;
                    isFinished = true;
                } else {
                    return;
                }
            }
        }

        executeIo(() -> {
            if (isFinished) {
                mFinishedMissionStore.deleteMission(mission);
            }
            mission.storage = null;
            mission.delete();
        });
    }

    public void tryRecover(DownloadMission mission) {
        StoredDirectoryHelper mainStorage = getMainStorage(mission.storage.getTag());

        if (!mission.storage.isInvalid() && mission.storage.create()) return;

        // using javaIO cannot recreate the file
        // using SAF in older devices (no tree available)
        //
        // force the user to pick again the save path
        mission.storage.invalidate();

        if (mainStorage == null) return;

        // if the user has changed the save path before this download, the original save path will be lost
        StoredFileHelper newStorage = mainStorage.createFile(mission.storage.getName(), mission.storage.getType());

        if (newStorage != null) mission.storage = newStorage;
    }


    /**
     * Get a pending mission by its path
     *
     * @param storage where the file possible is stored
     * @return the mission or null if no such mission exists
     */
    @Nullable
    private DownloadMission getPendingMission(StoredFileHelper storage) {
        for (DownloadMission mission : mMissionsPending) {
            if (mission.storage.equals(storage)) {
                return mission;
            }
        }
        return null;
    }

    @Nullable
    private FinishedMission findFinishedMissionByStorage(StoredFileHelper storage) {
        for (int i = 0; i < mMissionsFinished.size(); i++) {
            FinishedMission mission = mMissionsFinished.get(i);
            if (mission.storage != null && mission.storage.equals(storage)) {
                return mission;
            }
        }
        return null;
    }

    int getRunningMissionsCount() {
        int count = 0;
        synchronized (this) {
            for (DownloadMission mission : mMissionsPending) {
                if (mission.running && !mission.isPsFailed() && !mission.isFinished())
                    count++;
            }
        }

        return count;
    }

    public void pauseAllMissions(boolean force) {
        synchronized (this) {
            for (DownloadMission mission : mMissionsPending) {
                if (!mission.running || mission.isPsRunning() || mission.isFinished()) continue;

                if (force) {
                    // avoid waiting for threads
                    mission.init = null;
                    mission.threads = new Thread[0];
                }

                mission.pause();
            }
        }
    }

    public void startAllMissions() {
        synchronized (this) {
            for (DownloadMission mission : mMissionsPending) {
                if (mission.running || mission.isCorrupt()) continue;

                mission.start();
            }
        }
    }

    /**
     * Set a pending download as finished
     *
     * @param mission the desired mission
     */
    void setFinished(DownloadMission mission) {
        synchronized (this) {
            if (!mMissionsPending.remove(mission)) {
                // Start is still queued on the IO thread; keep it from
                // re-adding this mission as pending when it runs.
                mFinishedBeforeStart.add(mission);
            }
            mMissionsFinished.add(0, new FinishedMission(mission));
        }
        executeIo(() -> mFinishedMissionStore.addFinishedMission(mission));
    }

    /**
     * runs one or multiple missions in from queue if possible
     *
     * @return true if one or multiple missions are running, otherwise, false
     */
    boolean runMissions() {
        synchronized (this) {
            if (mMissionsPending.size() < 1) return false;
            if (!canDownloadInCurrentNetwork()) return false;

            if (mPrefQueueLimit) {
                for (DownloadMission mission : mMissionsPending)
                    if (!mission.isFinished() && mission.running) return true;
            }

            boolean flag = false;
            for (DownloadMission mission : mMissionsPending) {
                if (mission.running || !mission.enqueued || mission.isFinished())
                    continue;

                resumeMission(mission);
                if (mission.errCode != ERROR_NOTHING) continue;

                if (mPrefQueueLimit) return true;
                flag = true;
            }

            return flag;
        }
    }

    public MissionIterator getIterator() {
        mSelfMissionsControl = true;
        return new MissionIterator();
    }

    /**
     * Forget all finished downloads, but, doesn't delete any file
     */
    public void forgetFinishedDownloads() {
        final List<FinishedMission> toDelete;
        synchronized (this) {
            if (mMissionsFinished.isEmpty()) {
                return;
            }
            toDelete = new ArrayList<>(mMissionsFinished);
            mMissionsFinished.clear();
        }
        executeIo(() -> mFinishedMissionStore.deleteMissions(toDelete));
    }

    private boolean canDownloadInCurrentNetwork() {
        if (mLastNetworkStatus == NetworkState.Unavailable) return false;
        return !(mPrefMeteredDownloads && mLastNetworkStatus == NetworkState.MeteredOperating);
    }

    void handleConnectivityState(NetworkState currentStatus, boolean updateOnly) {
        if (currentStatus == mLastNetworkStatus) return;

        mLastNetworkStatus = currentStatus;
        if (currentStatus == NetworkState.Unavailable) return;

        if (!mSelfMissionsControl || updateOnly) {
            return;// don't touch anything without the user interaction
        }

        boolean isMetered = mPrefMeteredDownloads && mLastNetworkStatus == NetworkState.MeteredOperating;

        synchronized (this) {
            for (DownloadMission mission : mMissionsPending) {
                if (mission.isCorrupt() || mission.isPsRunning()) continue;

                if (mission.running && isMetered) {
                    mission.pause();
                } else if (!mission.running && !isMetered && mission.enqueued) {
                    mission.start();
                    if (mPrefQueueLimit) break;
                }
            }
        }
    }

    void updateMaximumAttempts() {
        synchronized (this) {
            for (DownloadMission mission : mMissionsPending) mission.maxRetry = mPrefMaxRetry;
        }
    }

    public boolean canRecoverMission(DownloadMission mission) {
        if (mission == null) return false;

        // Can recover missions with progress lost or storage issues
        return mission.errCode == ERROR_PROGRESS_LOST ||
                mission.storage == null ||
                !mission.storage.existsAsFile();
    }

    public MissionState checkForExistingMission(StoredFileHelper storage) {
        final FinishedMission matchedFinished;
        synchronized (this) {
            DownloadMission pending = getPendingMission(storage);

            if (pending != null) {
                if (pending.isFinished()) {
                    return MissionState.Finished; // this never should happen (race-condition)
                } else {
                    return pending.running ? MissionState.PendingRunning : MissionState.Pending;
                }
            }
            matchedFinished = findFinishedMissionByStorage(storage);
        }

        if (matchedFinished == null) {
            return MissionState.None;
        }

        // If the file does not exist the mission is not valid anymore. Also checking if
        // length == 0 since the file picker may create an empty file before yielding it,
        // but that does not mean the file really belonged to a previous mission.
        if (!storage.existsAsFile() || storage.length() == 0) {
            if (DEBUG) {
                Log.d(TAG, "matched downloaded file removed: " + storage.getName());
            }

            synchronized (this) {
                mMissionsFinished.remove(matchedFinished);
            }
            executeIo(() -> mFinishedMissionStore.deleteMission(matchedFinished));
            return MissionState.None; // finished mission whose associated file was removed
        }

        return MissionState.Finished;
    }

    public Future<MissionState> checkForExistingMissionAsync(StoredFileHelper storage) {
        SettableFuture<MissionState> future = new SettableFuture<>();
        executeIo(() -> {
            try {
                future.complete(checkForExistingMission(storage));
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        return future;
    }

    public void checkForExistingMissionAsync(StoredFileHelper storage,
                                             @NonNull Consumer<MissionState> callback) {
        executeIo(() -> {
            MissionState state = checkForExistingMission(storage);
            postToMainThread(() -> callback.accept(state));
        });
    }

    private static boolean isDirectoryAvailable(File directory) {
        return directory != null && directory.canWrite() && directory.exists();
    }

    static File pickAvailableTemporalDir(@NonNull Context ctx) {
        File dir = ctx.getExternalFilesDir(null);
        if (isDirectoryAvailable(dir)) return dir;

        dir = ctx.getFilesDir();
        if (isDirectoryAvailable(dir)) return dir;

        // this never should happen
        dir = ctx.getDir("muxing_tmp", Context.MODE_PRIVATE);
        if (isDirectoryAvailable(dir)) return dir;

        // fallback to cache dir
        dir = ctx.getCacheDir();
        if (isDirectoryAvailable(dir)) return dir;

        throw new RuntimeException("Not temporal directories are available");
    }

    @Nullable
    private StoredDirectoryHelper getMainStorage(@NonNull String tag) {
        if (tag.equals(TAG_AUDIO)) return mMainStorageAudio;
        if (tag.equals(TAG_VIDEO)) return mMainStorageVideo;

        Log.w(TAG, "Unknown download category, not [audio video]: " + tag);

        return null;// this never should happen
    }

    public class MissionIterator extends DiffUtil.Callback {
        final Object FINISHED = new Object();
        final Object PENDING = new Object();

        ArrayList<Object> snapshot;
        ArrayList<Object> current;
        ArrayList<Mission> hidden;

        boolean hasFinished = false;

        private MissionIterator() {
            hidden = new ArrayList<>(2);
            current = null;
            snapshot = getSpecialItems();
        }

        private ArrayList<Object> getSpecialItems() {
            synchronized (DownloadManager.this) {
                ArrayList<Mission> pending = new ArrayList<>(mMissionsPending);
                ArrayList<Mission> finished = new ArrayList<>(mMissionsFinished);
                List<Mission> remove = new ArrayList<>(hidden);

                // Don't hide recoverable missions
                remove.removeIf(mission -> {
                    if (mission instanceof DownloadMission dm && canRecoverMission(dm)) {
                        return false; // Don't remove recoverable missions
                    }
                    return pending.remove(mission) || finished.remove(mission);
                });

                int fakeTotal = pending.size();
                if (fakeTotal > 0) fakeTotal++;

                fakeTotal += finished.size();
                if (finished.size() > 0) fakeTotal++;

                ArrayList<Object> list = new ArrayList<>(fakeTotal);
                if (pending.size() > 0) {
                    list.add(PENDING);
                    list.addAll(pending);
                }
                if (finished.size() > 0) {
                    list.add(FINISHED);
                    list.addAll(finished);
                }

                hasFinished = finished.size() > 0;

                return list;
            }
        }

        public MissionItem getItem(int position) {
            Object object = snapshot.get(position);

            if (object == PENDING) return new MissionItem(SPECIAL_PENDING);
            if (object == FINISHED) return new MissionItem(SPECIAL_FINISHED);

            return new MissionItem(SPECIAL_NOTHING, (Mission) object);
        }

        public int getSpecialAtItem(int position) {
            Object object = snapshot.get(position);

            if (object == PENDING) return SPECIAL_PENDING;
            if (object == FINISHED) return SPECIAL_FINISHED;

            return SPECIAL_NOTHING;
        }


        public void start() {
            current = getSpecialItems();
        }

        public void end() {
            snapshot = current;
            current = null;
        }

        public void hide(Mission mission) {
            hidden.add(mission);
        }

        public void unHide(Mission mission) {
            hidden.remove(mission);
        }

        public boolean hasFinishedMissions() {
            return hasFinished;
        }

        /**
         * Check if exists missions running and paused. Corrupted and hidden missions are not counted
         *
         * @return two-dimensional array contains the current missions state.
         * 1° entry: true if has at least one mission running
         * 2° entry: true if has at least one mission paused
         */
        public boolean[] hasValidPendingMissions() {
            boolean running = false;
            boolean paused = false;

            synchronized (DownloadManager.this) {
                for (DownloadMission mission : mMissionsPending) {
                    if (hidden.contains(mission) || mission.isCorrupt())
                        continue;

                    if (mission.running)
                        running = true;
                    else
                        paused = true;
                }
            }

            return new boolean[]{running, paused};
        }


        @Override
        public int getOldListSize() {
            return snapshot.size();
        }

        @Override
        public int getNewListSize() {
            return current.size();
        }

        @Override
        public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
            return snapshot.get(oldItemPosition) == current.get(newItemPosition);
        }

        @Override
        public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
            Object x = snapshot.get(oldItemPosition);
            Object y = current.get(newItemPosition);

            if (x instanceof Mission && y instanceof Mission) {
                return ((Mission) x).storage.equals(((Mission) y).storage);
            }

            return false;
        }
    }

    public static class MissionItem {
        public int special;
        public Mission mission;

        MissionItem(int s, Mission m) {
            special = s;
            mission = m;
        }

        MissionItem(int s) {
            this(s, null);
        }
    }

    /**
     * Minimal settable {@link Future} for API 23: {@code CompletableFuture}
     * requires API 24 and core library desugaring does not provide it.
     */
    static final class SettableFuture<T> extends FutureTask<T> {
        SettableFuture() {
            super(() -> null);
        }

        void complete(@Nullable T value) {
            set(value);
        }

        void completeExceptionally(@NonNull Throwable error) {
            setException(error);
        }
    }

}
