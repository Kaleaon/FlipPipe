package us.shandian.giga.ui.fragment;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.IBinder;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.nononsenseapps.filepicker.Utils;

import org.schabi.newpipe.R;
import org.schabi.newpipe.settings.NewPipeSettings;
import org.schabi.newpipe.streams.io.NoFileManagerSafeGuard;
import org.schabi.newpipe.streams.io.StoredFileHelper;
import org.schabi.newpipe.util.FilePickerActivityHelper;
import org.schabi.newpipe.util.InlineFilterBarController;
import org.schabi.newpipe.util.KeyHelper;

import java.io.File;
import java.io.IOException;

import us.shandian.giga.get.DownloadMission;
import us.shandian.giga.service.DownloadManager;
import us.shandian.giga.service.DownloadManagerService;
import us.shandian.giga.service.DownloadManagerService.DownloadManagerBinder;
import us.shandian.giga.ui.adapter.MissionAdapter;

public class MissionsFragment extends Fragment {

    private static final String TAG = "MissionsFragment";
    private static final int SPAN_SIZE = 2;

    private SharedPreferences mPrefs;
    private boolean mLinear;
    private MenuItem mSwitch;
    private MenuItem mClear = null;
    private MenuItem mStart = null;
    private MenuItem mPause = null;
    private MenuItem mPlayAll = null;
    private MenuItem mShuffleAll = null;
    private MenuItem mEnqueueAll = null;
    private MenuItem mEnqueueNextAll = null;

    private RecyclerView mList;
    private View mEmpty;
    private MissionAdapter mAdapter;
    private InlineFilterBarController mFilterBarController;
    private GridLayoutManager mGridManager;
    private LinearLayoutManager mLinearManager;
    private Context mContext;

    private DownloadManagerBinder mBinder;
    private boolean mForceUpdate;

    private DownloadMission unsafeMissionTarget = null;
    private final ActivityResultLauncher<Intent> requestDownloadSaveAsLauncher =
            registerForActivityResult(new StartActivityForResult(), this::requestDownloadSaveAsResult);
    private final ServiceConnection mConnection = new ServiceConnection() {

        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            mBinder = (DownloadManagerBinder) binder;
            mBinder.clearDownloadNotifications();

            mAdapter = new MissionAdapter(mContext, mBinder.getDownloadManager(), mEmpty, getView());

            // FlipPipe: a filter typed before the service bound still applies.
            if (mFilterBarController != null) {
                mAdapter.setFilterQuery(mFilterBarController.getCurrentQuery());
                updateEmptyFilterState();
            }

            mAdapter.setRecover(MissionsFragment.this::recoverMission);

            setAdapterButtons();

            mBinder.addMissionEventListener(mAdapter);
            mBinder.enableNotifications(false);

            updateList();

            mBinder.getDownloadManager().whenInitialized(() -> {
                if (mAdapter == null || !isAdded()) {
                    return;
                }
                mAdapter.applyChanges();
                mAdapter.checkMasterButtonsVisibility();
                updateEmptyFilterState();
                KeyHelper.focusFirstItemIfUnfocused(getActivity(), mList);
            });
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            // What to do?
        }


    };

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.missions, container, false);

        mPrefs = PreferenceManager.getDefaultSharedPreferences(requireActivity());
        // FlipPipe: default to the list layout; the two-column grid
        // squeezes titles at 480px wide and makes D-pad walks zigzag.
        // A stored choice from the toolbar toggle still wins.
        mLinear = mPrefs.getBoolean("linear", true);

        // Bind the service
        mContext.bindService(new Intent(mContext, DownloadManagerService.class), mConnection, Context.BIND_AUTO_CREATE);

        // Views
        mEmpty = v.findViewById(R.id.list_empty_view);
        mList = v.findViewById(R.id.mission_recycler);

        // Init layouts managers
        mGridManager = new GridLayoutManager(getActivity(), SPAN_SIZE);
        mGridManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                switch (mAdapter.getItemViewType(position)) {
                    case DownloadManager.SPECIAL_PENDING:
                    case DownloadManager.SPECIAL_FINISHED:
                        return SPAN_SIZE;
                    default:
                        return 1;
                }
            }
        });
        mLinearManager = new LinearLayoutManager(getActivity());

        return v;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        // FlipPipe: Downloads was the last local list without the inline
        // filter bar the library screens and play queue already have.
        mFilterBarController = new InlineFilterBarController(
                view,
                mList,
                this::onFilterQueryChanged,
                () -> mAdapter != null ? mAdapter.getFirstMissionAdapterPosition() : 0
        );
        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
                // DownloadActivity inflates R.menu.download_menu in onCreateOptionsMenu;
                // FlipPipe adds the shared Filter item here.
                menuInflater.inflate(R.menu.menu_list_filter, menu);
            }

            @Override
            public void onPrepareMenu(@NonNull Menu menu) {
                mSwitch = menu.findItem(R.id.switch_mode);
                mClear = menu.findItem(R.id.clear_list);
                mStart = menu.findItem(R.id.start_downloads);
                mPause = menu.findItem(R.id.pause_downloads);
                mPlayAll = menu.findItem(R.id.play_all_downloads);
                mShuffleAll = menu.findItem(R.id.shuffle_all_downloads);
                mEnqueueAll = menu.findItem(R.id.enqueue_all_downloads);
                mEnqueueNextAll = menu.findItem(R.id.enqueue_next_all_downloads);

                if (mAdapter != null) setAdapterButtons();
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem item) {
                int itemId = item.getItemId();
                if (itemId == R.id.action_filter) {
                    if (mFilterBarController != null) {
                        mFilterBarController.open();
                    }
                    return true;
                } else if (itemId == R.id.switch_mode) {
                    mLinear = !mLinear;
                    updateList();
                    return true;
                } else if (itemId == R.id.clear_list) {
                    showClearDownloadHistoryPrompt();
                    return true;
                } else if (itemId == R.id.start_downloads) {
                    mBinder.getDownloadManager().startAllMissions();
                    return true;
                } else if (itemId == R.id.pause_downloads) {
                    mBinder.getDownloadManager().pauseAllMissions(false);
                    mAdapter.refreshMissionItems(); // update items view
                    return true;
                } else if (itemId == R.id.play_all_downloads) {
                    if (mAdapter != null) {
                        mAdapter.playAllFinishedAudio(false);
                    }
                    return true;
                } else if (itemId == R.id.shuffle_all_downloads) {
                    if (mAdapter != null) {
                        mAdapter.playAllFinishedAudio(true);
                    }
                    return true;
                } else if (itemId == R.id.enqueue_all_downloads) {
                    if (mAdapter != null) {
                        mAdapter.enqueueAllFinishedAudio(false);
                    }
                    return true;
                } else if (itemId == R.id.enqueue_next_all_downloads) {
                    if (mAdapter != null) {
                        mAdapter.enqueueAllFinishedAudio(true);
                    }
                    return true;
                }
                return false;
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
    }

    /**
     * Added in API level 23.
     */
    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);

        // Bug: in api< 23 this is never called
        // so mActivity=null
        // so app crashes with null-pointer exception
        mContext = context;
    }

    /**
     * deprecated in API level 23,
     * but must remain to allow compatibility with api<23
     */
    @SuppressWarnings("deprecation")
    @Override
    public void onAttach(@NonNull Activity activity) {
        super.onAttach(activity);

        mContext = activity;
    }


    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mBinder == null || mAdapter == null) return;

        mBinder.removeMissionEventListener(mAdapter);
        mBinder.enableNotifications(true);
        mContext.unbindService(mConnection);
        mAdapter.onDestroy();

        mBinder = null;
        mAdapter = null;
    }

    public void showClearDownloadHistoryPrompt() {
        // ask the user whether he wants to just clear history or instead delete files on disk
        // FlipPipe: focus Cancel (the neutral button here), so Center
        // cannot clear or delete by accident.
        KeyHelper.focusDialogButton(new AlertDialog.Builder(mContext)
                .setTitle(R.string.clear_download_history)
                .setMessage(R.string.confirm_prompt)
                // Intentionally misusing buttons' purpose in order to achieve good order
                .setNegativeButton(R.string.clear_download_history, (dialog, which) ->
                        mAdapter.clearFinishedDownloads(false))
                .setNeutralButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete_downloaded_files, (dialog, which) ->
                        showDeleteDownloadedFilesConfirmationPrompt())
                .show(), DialogInterface.BUTTON_NEUTRAL);
    }

    public void showDeleteDownloadedFilesConfirmationPrompt() {
        // make sure the user confirms once more before deleting files on disk
        KeyHelper.focusDialogButton(new AlertDialog.Builder(mContext)
                .setTitle(R.string.delete_downloaded_files_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ok, (dialog, which) ->
                        mAdapter.clearFinishedDownloads(true))
                .show(), DialogInterface.BUTTON_NEGATIVE);
    }

    private void onFilterQueryChanged(@NonNull final String query) {
        if (mAdapter != null) {
            mAdapter.setFilterQuery(query);
        }
        updateEmptyFilterState();
    }

    private void updateEmptyFilterState() {
        if (mFilterBarController == null) {
            return;
        }
        final boolean showEmptyFilter = mAdapter != null
                && mAdapter.isFilterActive()
                && mAdapter.hasMissions()
                && mAdapter.getDisplayedMissionCount() == 0;
        mFilterBarController.updateEmptyState(showEmptyFilter);
    }

    /**
     * FlipPipe: Back clears and closes the filter bar before leaving
     * Downloads, matching the library screens and play queue.
     *
     * @return true if Back was consumed by the filter bar
     */
    public boolean handleFilterBackPressed() {
        return mFilterBarController != null && mFilterBarController.handleBackPressed();
    }

    @Override
    public void onDestroyView() {
        mFilterBarController = null;
        super.onDestroyView();
    }

    private void updateList() {
        if (mLinear) {
            mList.setLayoutManager(mLinearManager);
        } else {
            mList.setLayoutManager(mGridManager);
        }

        // destroy all created views in the recycler
        mList.setAdapter(null);
        mAdapter.notifyDataSetChanged();

        // re-attach the adapter in grid/lineal mode
        mAdapter.setLinear(mLinear);
        mList.setAdapter(mAdapter);

        if (mSwitch != null) {
            mSwitch.setIcon(mLinear
                            ? R.drawable.ic_apps
                            : R.drawable.ic_list);
            mSwitch.setTitle(mLinear ? R.string.grid : R.string.list);
            mPrefs.edit().putBoolean("linear", mLinear).apply();
        }

        // FlipPipe: downloads opened (and switched list/grid) with
        // D-pad focus nowhere; start on the first mission when
        // nothing meaningful holds focus.
        KeyHelper.focusFirstItemIfUnfocused(getActivity(), mList);
    }

    private void setAdapterButtons() {
        if (mClear == null || mStart == null || mPause == null) return;

        mAdapter.setClearButton(mClear);
        mAdapter.setMasterButtons(mStart, mPause);
        mAdapter.setAudioPlaybackButtons(mPlayAll, mShuffleAll, mEnqueueAll, mEnqueueNextAll);
    }

    private void recoverMission(@NonNull DownloadMission mission) {
        unsafeMissionTarget = mission;

        final Uri initialPath;
        if (NewPipeSettings.useStorageAccessFramework(mContext)) {
            initialPath = null;
        } else {
            final File initialSavePath;
            if (DownloadManager.TAG_AUDIO.equals(mission.storage.getType())) {
                initialSavePath = NewPipeSettings.getDir(Environment.DIRECTORY_MUSIC);
            } else {
                initialSavePath = NewPipeSettings.getDir(Environment.DIRECTORY_MOVIES);
            }
            initialPath = Uri.parse(initialSavePath.getAbsolutePath());
        }

        NoFileManagerSafeGuard.launchSafe(
                requestDownloadSaveAsLauncher,
                StoredFileHelper.getNewPicker(mContext, mission.storage.getName(),
                        mission.storage.getType(), initialPath),
                TAG,
                mContext
        );
    }

    @Override
    public void onResume() {
        super.onResume();

        if (mAdapter != null) {
            mAdapter.onResume();

            if (mForceUpdate) {
                mForceUpdate = false;
                mAdapter.forceUpdate();
            }

            mBinder.addMissionEventListener(mAdapter);
            mAdapter.checkMasterButtonsVisibility();
        }
        if (mBinder != null) mBinder.enableNotifications(false);
    }

    @Override
    public void onPause() {
        super.onPause();

        if (mAdapter != null) {
            mForceUpdate = true;
            mBinder.removeMissionEventListener(mAdapter);
            mAdapter.onPaused();
        }

        if (mBinder != null) mBinder.enableNotifications(true);
    }

    private void requestDownloadSaveAsResult(final ActivityResult result) {
        if (result.getResultCode() != Activity.RESULT_OK) {
            return;
        }

        if (unsafeMissionTarget == null || result.getData() == null) {
            return;
        }

        try {
            Uri fileUri = result.getData().getData();
            if (fileUri.getAuthority() != null && FilePickerActivityHelper.isOwnFileUri(mContext, fileUri)) {
                fileUri = Uri.fromFile(Utils.getFileForUri(fileUri));
            }

            String tag = unsafeMissionTarget.storage.getTag();
            unsafeMissionTarget.storage = new StoredFileHelper(mContext, null, fileUri, tag);
            mAdapter.recoverMission(unsafeMissionTarget);
        } catch (IOException e) {
            Toast.makeText(mContext, R.string.general_error, Toast.LENGTH_LONG).show();
        }
    }
}
