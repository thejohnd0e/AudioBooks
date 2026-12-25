package link.intertop.audiobooks.fragment;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.arellomobile.mvp.MvpAppCompatFragment;
import com.arellomobile.mvp.presenter.InjectPresenter;
import com.arellomobile.mvp.presenter.ProvidePresenter;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.BookActivity;
import link.intertop.audiobooks.activity.BookFavorites;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.activity.ClearSavedActivity;
import link.intertop.audiobooks.activity.LoadBook;
import link.intertop.audiobooks.adapter.SeriesListAddapter;
import link.intertop.audiobooks.broadcasts.DownloadActionReceiver;
import link.intertop.audiobooks.databinding.FragmentBookSeriasBinding;
import link.intertop.audiobooks.dialogs.ShelfDialog;
import link.intertop.audiobooks.download.BookDownloader;
import link.intertop.audiobooks.download.DownloadIds;
import link.intertop.audiobooks.download.DownloadMonitor;
import link.intertop.audiobooks.download.DownloadStatus;
import link.intertop.audiobooks.download.DownloadStatusText;
import link.intertop.audiobooks.download.SeriesDownloader;
import link.intertop.audiobooks.download.SeriesProgress;
import link.intertop.audiobooks.download.SeriesShelf;
import link.intertop.audiobooks.interface_pacatge.book_content.Series;
import link.intertop.audiobooks.model.ClearSavedModel;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.DownloadItem;
import link.intertop.audiobooks.pojo.SeriesPOJO;
import link.intertop.audiobooks.presenter.BookSeriesPresenter;
import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.CompositeDisposable;
import io.reactivex.schedulers.Schedulers;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;


public class SeriesBookFragment extends MvpAppCompatFragment implements Series, BookFavorites.Listener {

    private static final String TAG = "SeriesBookFragment";

    private static final String ARG_URL = "arg_url";

    private FragmentBookSeriasBinding binding;

    @InjectPresenter
    BookSeriesPresenter mPresenter;

    @Override
    public void showBook(@NotNull @NonNull String url) {
        Intent intent = new Intent(getContext(), LoadBook.class);
        intent.putExtra("url", url);
        requireContext().startActivity(intent);
    }


    /** From this width on the two buttons of the series' head stand side by side. */
    private static final int SIDE_BY_SIDE_DP = 600;

    private String mUrl;

    private SeriesListAddapter mSeriesListAddapter;

    private ArrayList<SeriesPOJO> mSeries = new ArrayList<>();

    /** Between two reads of the downloads: a finished chapter asks for one, and they may finish in a row. */
    private static final long READ_PAUSE_MS = 1_000;

    /** What was held and queued of each book at the last read, by its {@link DownloadIds#bookKey}. */
    private Map<String, DownloadItem> mItems = new HashMap<>();

    private final CompositeDisposable mReads = new CompositeDisposable();
    private boolean mReading;
    private boolean mReadAgain;
    /** As last shown: while the series downloads, waits or is paused the button pauses and resumes it. */
    @Nullable
    private SeriesProgress mProgress;

    private final Runnable mDownloadChanged = this::showDownload;

    /** Every second while something downloads. */
    private final DownloadMonitor.Listener mLive = this::showDownload;

    private final BroadcastReceiver mDownloadsChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            readDownloads();
        }
    };


    public static SeriesBookFragment newInstance(@NonNull String url) {
        Bundle args = new Bundle();
        args.putString(ARG_URL, url);
        SeriesBookFragment fragment = new SeriesBookFragment();
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        Log.d(TAG, "onCreate: called");
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            mUrl = getArguments().getString(ARG_URL);
            if (mUrl == null || mUrl.isEmpty()) throw new NullPointerException();
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentBookSeriasBinding.inflate(inflater, container, false);

        mSeriesListAddapter = new SeriesListAddapter(mUrl);

        mSeriesListAddapter.setListener((view12, position) -> {
            SeriesPOJO seriesPOJO = mSeriesListAddapter.getItem(position);
            if (!seriesPOJO.getUrl().isEmpty()) {
                showBook(seriesPOJO.getUrl());
            } else {
                BookActivity activity = (BookActivity) getActivity();
                if (activity != null) {
                    activity.setTabPostion(getResources().getString(R.string.tab_text_1));
                }
            }
        });

        binding.list.setLayoutManager(new LinearLayoutManager(getContext()));
        binding.list.setAdapter(mSeriesListAddapter);
        binding.list.addItemDecoration(
                new DividerItemDecoration(binding.list.getContext(), DividerItemDecoration.VERTICAL));

        binding.downloadSeries.setOnClickListener(v -> {
            SeriesDownloader.Run run = SeriesDownloader.runningFor(mUrl);
            if (run != null) {
                SeriesDownloader.stop(run);
                showDownload();
            } else if (mProgress != null && mProgress.isRunning()) {
                pauseOrResume(mProgress.state != DownloadStatus.PAUSED);
            } else {
                SeriesDownloader.ask(requireActivity(), mUrl, mSeries);
            }
        });

        binding.openDownloads.setOnClickListener(v -> ClearSavedActivity.startActivity(requireActivity()));
        binding.followSeries.setOnClickListener(v -> toggleFollow());
        binding.shelveSeries.setOnClickListener(v -> shelve());
        arrange();

        return binding.getRoot();
    }

    /** Following and shelving side by side on a screen wide enough for both, so that the list keeps its height. */
    private void arrange() {
        if (getResources().getConfiguration().screenWidthDp < SIDE_BY_SIDE_DP) {
            return;
        }
        binding.seriesActions.setOrientation(LinearLayout.HORIZONTAL);
        int gap = Math.round(8 * getResources().getDisplayMetrics().density);
        for (View button : new View[]{binding.followSeries, binding.shelveSeries}) {
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) button.getLayoutParams();
            params.width = 0;
            params.weight = 1;
            params.setMarginStart(button == binding.shelveSeries ? gap : 0);
            button.setLayoutParams(params);
        }
    }

    /** Every book of the series on the shelves the user picks. */
    private void shelve() {
        BookFavorites favorites = favorites();
        if (favorites == null) {
            return;
        }
        Context app = requireContext().getApplicationContext();
        List<BookPOJO> cards = SeriesShelf.cards(favorites.book(), mSeries);
        // the newest favourite stands first: put there from the last book to the first, the series reads in its order
        List<BookPOJO> lastFirst = new ArrayList<>(cards);
        Collections.reverse(lastFirst);
        ShelfDialog.pick(requireContext(), lastFirst, SeriesShelf.nameOf(seriesName()), () -> {
            favorites.refresh();
            SeriesShelf.fillIn(app, cards);
        });
    }

    /** The book screen's favourites, or null outside it. */
    @Nullable
    private BookFavorites favorites() {
        return getActivity() instanceof BookActivity ? ((BookActivity) getActivity()).favorites() : null;
    }

    /** The series' name as the book names it, or null while it is not known. */
    @Nullable
    private String seriesName() {
        BookFavorites favorites = favorites();
        List<String> names = favorites == null ? null : favorites.people(FavoritePeople.SERIES);
        return names == null || names.isEmpty() ? null : names.get(0);
    }

    @Override
    public void onFavoritesChanged() {
        showFollow();
    }

    /** «Следить за новыми книгами серии» or «Вы следите за новыми книгами серии», once the series' name is known. */
    private void showFollow() {
        if (binding == null) {
            return;
        }
        String name = seriesName();
        BookFavorites favorites = favorites();
        if (name == null || favorites == null) {
            binding.followSeries.setVisibility(View.GONE);
            return;
        }
        boolean on = favorites.has(FavoritePeople.SERIES, name);
        binding.followSeries.setText(on ? R.string.series_followed : R.string.series_follow);
        binding.followSeries.setIconResource(on ? R.drawable.ic_favorite_label : R.drawable.ic_favorite_add);
        binding.followSeries.setVisibility(View.VISIBLE);
    }

    private void toggleFollow() {
        String name = seriesName();
        BookFavorites favorites = favorites();
        if (name == null || favorites == null) {
            return;
        }
        boolean on = favorites.toggle(FavoritePeople.SERIES, name);
        showFollow();
        ((BookActivity) requireActivity()).showUndoable(
                getString(on ? R.string.series_follow_on : R.string.series_follow_off, name),
                () -> favorites.undo(FavoritePeople.SERIES, name));
    }

    /** Every book of the series at once; the waiting ones first, so that none starts as the one before it pauses. */
    private void pauseOrResume(boolean pause) {
        List<String> ids = new ArrayList<>();
        for (String url : SeriesDownloader.books(mUrl, mSeries)) {
            DownloadItem item = mItems.get(DownloadIds.bookKey(url));
            if (item != null && !item.isComplete()) {
                ids.addAll(item.getDownloadIds());
            }
        }
        if (pause) {
            Collections.reverse(ids);
        }
        Context context = requireContext();
        context.sendBroadcast(new Intent(context, DownloadActionReceiver.class)
                .setAction(pause ? "PAUSE" : "RESUME")
                .setPackage(context.getPackageName())
                .putExtra(DownloadActionReceiver.EXTRA_IDS, ids.toArray(new String[0])));
    }

    @Override
    public void onStart() {
        super.onStart();
        SeriesDownloader.setListener(mDownloadChanged);
        DownloadMonitor.get().addListener(mLive);
        ContextCompat.registerReceiver(requireContext(), mDownloadsChanged,
                new IntentFilter(BookActivity.Broadcast_UPDATE_ADAPTER), ContextCompat.RECEIVER_NOT_EXPORTED);
        readDownloads();
        showDownload();
        BookFavorites favorites = favorites();
        if (favorites != null) {
            favorites.addListener(this);
        }
        showFollow();
    }

    @Override
    public void onStop() {
        BookFavorites favorites = favorites();
        if (favorites != null) {
            favorites.removeListener(this);
        }
        requireContext().unregisterReceiver(mDownloadsChanged);
        DownloadMonitor.get().removeListener(mLive);
        SeriesDownloader.clearListener(mDownloadChanged);
        mReads.clear();
        mReading = false;
        super.onStop();
    }

    /** Reads what is held and queued of every book, off the main thread; one read at a time, the last one counts. */
    private void readDownloads() {
        if (mReading) {
            mReadAgain = true;
            return;
        }
        mReading = true;
        mReadAgain = false;
        Context app = requireContext().getApplicationContext();
        mReads.add(Single.fromCallable(() -> {
                    ClearSavedModel model = new ClearSavedModel(app);
                    try {
                        Map<String, DownloadItem> items = new HashMap<>();
                        for (DownloadItem item : model.loadSnapshot()) {
                            items.put(item.getId(), item);
                        }
                        return items;
                    } finally {
                        model.closeDB();
                    }
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doFinally(() -> mReading = false)
                .subscribe(items -> {
                    mItems = items;
                    showDownload();
                    if (mReadAgain) {
                        binding.getRoot().postDelayed(() -> {
                            if (binding != null && isResumed()) {
                                readDownloads();
                            }
                        }, READ_PAUSE_MS);
                    }
                }, e -> Log.w(TAG, "downloads not read", e)));
    }

    /** The download of a book of the series now; NONE when nothing of it is held or queued. */
    @NonNull
    private DownloadStatus statusOf(@NonNull String url) {
        String key = DownloadIds.bookKey(url);
        DownloadItem item = mItems.get(key);
        return item == null ? DownloadMonitor.get().statusOfBook(key) : DownloadMonitor.get()
                .statusOf(item.getParts(), item.getCompleted(), item.getSelected(), item.getTotal());
    }

    /**
     * The head of the list: the button downloads the series, stops its queueing, or pauses and resumes it while it
     * downloads, with «Загрузки» beside it; under them how far the whole series is. Each book's row tells its own.
     */
    private void showDownload() {
        if (binding == null || getContext() == null) {
            return;
        }
        Context context = requireContext();
        List<String> books = SeriesDownloader.books(mUrl, mSeries);
        List<DownloadStatus> statuses = new ArrayList<>(books.size());
        for (String url : books) {
            statuses.add(statusOf(url));
        }
        binding.shelveSeries.setVisibility(favorites() != null && books.size() > 1 ? View.VISIBLE : View.GONE);
        SeriesProgress progress = SeriesProgress.of(statuses);
        SeriesDownloader.Run run = SeriesDownloader.runningFor(mUrl);
        mProgress = progress;

        boolean offered = BookDownloader.available(context) && books.size() > 1;
        boolean complete = progress.state == DownloadStatus.COMPLETE;
        binding.downloadSeries.setVisibility(offered && (!complete || run != null) ? View.VISIBLE : View.GONE);
        binding.downloadSeries.setEnabled(run == null || !run.isStopped()); // until the book being read is done with
        binding.downloadSeries.setText(run != null
                ? getString(R.string.download_series_progress, Math.min(run.done + 1, run.total), run.total)
                : getString(!progress.isRunning() ? R.string.download_series
                        : progress.state == DownloadStatus.PAUSED ? R.string.download_series_resume
                        : R.string.download_series_pause));
        binding.downloadSeries.setIconResource(run != null || !progress.isRunning() ? R.drawable.ic_download
                : progress.state == DownloadStatus.PAUSED ? R.drawable.ic_play : R.drawable.ic_pause);

        boolean told = offered && progress.state != DownloadStatus.NONE || offered && progress.booksDone > 0;
        binding.downloadStatus.setVisibility(told ? View.VISIBLE : View.GONE);
        binding.openDownloads.setVisibility(told && !complete ? View.VISIBLE : View.GONE);
        binding.downloadProgress.setVisibility(told && !complete ? View.VISIBLE : View.GONE);
        if (told) {
            binding.downloadStatus.setText(complete ? getString(R.string.download_series_complete)
                    : DownloadStatusText.series(context, progress));
            binding.downloadProgress.setProgressCompat(progress.percent, true);
        }
        mSeriesListAddapter.setStatuses(entry -> {
            String url = entry.getUrl().isEmpty() ? mUrl : entry.getUrl();
            return DownloadStatusText.seriesBook(context, statusOf(url));
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mSeriesListAddapter = null;
        binding = null;
    }

    @Override
    public void showProgress(boolean b) {
        if (b) {
            binding.progressBar.setVisibility(View.VISIBLE);
        } else {
            binding.progressBar.setVisibility(View.GONE);
        }

    }

    @ProvidePresenter
    BookSeriesPresenter provide() {
        mUrl = requireArguments().getString(ARG_URL);
        if (mUrl == null || mUrl.isEmpty()) {
            throw new NullPointerException();
        }
        return new BookSeriesPresenter(mUrl);
    }

    @Override
    public void showToast(int message) {
        Toast.makeText(getContext(), getText(message), Toast.LENGTH_SHORT).show();
    }

    @Override
    public void showToast(String message) {
        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void showSeries(ArrayList<SeriesPOJO> data) {
        if (data.isEmpty()) {
            binding.placeholder.setVisibility(View.VISIBLE);
        } else {
            binding.placeholder.setVisibility(View.GONE);
        }
        mSeriesListAddapter.setItem(data);
        mSeries = new ArrayList<>(data);
        showDownload();
    }

}
