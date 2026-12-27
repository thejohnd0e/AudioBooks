package link.intertop.audiobooks.adapter;

import static android.content.Context.UI_MODE_SERVICE;
import static android.view.KeyEvent.KEYCODE_DPAD_CENTER;
import static android.view.KeyEvent.KEYCODE_ENTER;
import static android.view.KeyEvent.KEYCODE_NUMPAD_ENTER;

import android.annotation.SuppressLint;
import android.app.UiModeManager;
import android.content.res.Configuration;
import android.util.Log;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadIndex;
import androidx.recyclerview.widget.RecyclerView;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.download.DownloadMonitor;
import link.intertop.audiobooks.download.DownloadStatus;
import link.intertop.audiobooks.pojo.AudioPOJO;
import link.intertop.audiobooks.util.DeletionPlanner;
import link.intertop.audiobooks.util.DownloadStorageHelper;
import link.intertop.audiobooks.util.DownloadUtil;
import com.github.lzyzsd.circleprogress.DonutProgress;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** @noinspection ClassEscapesDefinedScope*/
@OptIn(markerClass = UnstableApi.class)
public class AudioAdapter extends RecyclerView.Adapter<AudioAdapter.ViewHolder> {

    private static final String TAG = "AudioAdapter";

    private int indexSelected = -1;

    /**
     * The chapters shown while the list is searched: their indexes in {@link #mData}, in order; null while it is not.
     * Everything the adapter knows about a chapter (its download, its place, a choice) is by its index in the data;
     * only what the RecyclerView asks for is by the row, which {@link #dataIndex} translates.
     */
    @androidx.annotation.Nullable
    private int[] mVisible;
    private String mQuery = "";
    /** The names do not tell the chapters' numbers: the rows do. */
    private boolean mNumbered;

    private ArrayList<AudioPOJO> mData;
    private int mChaptersTotal;
    /** Positions of the chapters held as exported copies in the download folder (their download may be gone). */
    private final java.util.Set<Integer> exported = new HashSet<>();
    /** The files of those copies, for the size of the book. */
    private final Map<Integer, DownloadStatus.Part> exportedParts = new HashMap<>();

    private AudioAdapter.OnListItemSelectedInterface mListener;

    private AudioAdapter.OnSelectedListner mSelectedListner;
    /** Chapter URL → the download holding it (by its DownloadIds entry, else its legacy id). */
    private final Map<String, Download> allDownloads;
    private String bookUrl;

    /** Change payload: only the chapter's download state is redrawn. */
    private static final Object LIVE = new Object();

    public interface OnStatusListener {
        /** The book's download status, after every index read and every monitor tick. */
        void onDownloadStatus(@NonNull DownloadStatus status);
    }

    private OnStatusListener mStatusListener;
    private final DownloadMonitor.Listener mLive = this::onTick;

    private final int[] states = new int[] {
            Download.STATE_COMPLETED,
            Download.STATE_DOWNLOADING,
            Download.STATE_QUEUED,
            Download.STATE_FAILED,
            Download.STATE_STOPPED,
            Download.STATE_RESTARTING
    };



    static class ViewHolder extends RecyclerView.ViewHolder {


        private final ImageView mImageView;

        private final ProgressBar mProgressBar;

        private final DonutProgress mDonut;

        private final RadioButton mRadioButton;

        private final TextView mTime;

        private final TextView mTitle;

        /** Null in the TV's row. */
        @androidx.annotation.Nullable
        private final TextView mNumber;

        private final View mView;

        /** The row's own text colours, back on a row that no longer plays. */
        private final android.content.res.ColorStateList mTitleColors;
        private final android.content.res.ColorStateList mTimeColors;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            mView = itemView;
            mTitle = itemView.findViewById(R.id.title);
            mNumber = itemView.findViewById(R.id.number);
            mTime = itemView.findViewById(R.id.time);
            mTitleColors = mTitle.getTextColors();
            mTimeColors = mTime.getTextColors();
            mRadioButton = itemView.findViewById(R.id.radio);
            mImageView = itemView.findViewById(R.id.is_download);
            mProgressBar = itemView.findViewById(R.id.progressBar);
            mDonut = itemView.findViewById(R.id.download_progress);
        }
    }

    public interface OnListItemSelectedInterface {

        void onItemSelected(View view, int position);
    }

    public AudioAdapter() {
        mData = new ArrayList<>();
        mSelectedItems = new HashSet<>();
        allDownloads = new HashMap<>();
        refresh();
    }

    public void setSelectedListner(OnSelectedListner selectedListner) {
        mSelectedListner = selectedListner;
    }

    public void setStatusListener(OnStatusListener listener) {
        mStatusListener = listener;
    }

    /**
     * Live chapter rings and status while the screen is visible (its onStart/onStop): the process-wide monitor must
     * not keep a stopped screen. The screen's onResume {@link #refresh}es what changed meanwhile.
     */
    public void startLive() {
        DownloadMonitor.get().addListener(mLive);
    }

    public void stopLive() {
        DownloadMonitor.get().removeListener(mLive);
    }

    /** A monitor tick: redraws the chapters in flight with the manager's live state and republishes the status. */
    private void onTick() {
        for (int i = 0; i < mData.size(); i++) {
            String url = mData.get(i).getUrl();
            Download d = url != null ? allDownloads.get(url) : null;
            int row = displayOf(i);
            if (d != null && d.state != Download.STATE_COMPLETED && row >= 0) notifyItemChanged(row, LIVE);
        }
        publishStatus();
    }

    /**
     * The book's status from the chapter list: held chapters (completed download or local file), chosen ones (any
     * download or local file) and the transfers, one per download id, refreshed by the monitor.
     */
    private void publishStatus() {
        if (mStatusListener == null) return;
        Map<String, DownloadStatus.Part> parts = new HashMap<>();
        int done = 0;
        int selected = 0;
        for (int i = 0; i < mData.size(); i++) {
            String url = mData.get(i).getUrl();
            if (url == null) continue;
            if (!DeletionPlanner.isRemote(url) || exported.contains(i)) {
                done++;
                selected++;
                // its completed transfer, when still there, stands for the same bytes (a stream: of all its chapters)
                Download held = allDownloads.get(url);
                DownloadStatus.Part part = held != null && held.state == Download.STATE_COMPLETED
                        ? DownloadMonitor.partOf(held) : exportedParts.get(i);
                if (part != null) parts.put(part.id, part);
                continue;
            }
            Download d = allDownloads.get(url);
            if (d == null) continue;
            selected++;
            if (d.state == Download.STATE_COMPLETED) done++;
            if (!parts.containsKey(d.request.id)) parts.put(d.request.id, DownloadMonitor.partOf(d));
        }
        mStatusListener.onDownloadStatus(DownloadMonitor.get().statusOf(new ArrayList<>(parts.values()), done,
                selected, Math.max(mChaptersTotal, mData.size())));
    }

    /** The book whose chapters are listed: their downloads are looked up by their ids within it. */
    public void setBookUrl(String bookUrl) {
        this.bookUrl = bookUrl;
        refresh();
    }

    @SuppressLint("NotifyDataSetChanged")
    public void refresh() {
        final String book = bookUrl;
        final List<String> urls = new ArrayList<>();
        for (AudioPOJO audio : mData) urls.add(audio.getUrl());
        DownloadUtil.runInBackground(() -> {
            final HashMap<String, Download> byUrl = new HashMap<>();
            try {
                DownloadIndex index = DownloadUtil.getDownloadManager().getDownloadIndex();
                for (Map.Entry<String, Download> e : DownloadUtil.downloadsByChapterUrl(
                        App.getInstance(), index, book, urls).entrySet()) {
                    if (isStateMatch(states, e.getValue().state)) byUrl.put(e.getKey(), e.getValue());
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to query downloads", e);
            }
            final java.util.Set<Integer> exportedNow = new HashSet<>();
            final Map<Integer, DownloadStatus.Part> exportedPartsNow = new HashMap<>();
            try {
                for (Map.Entry<Integer, String> e : DownloadUtil.exportedCopies(
                        App.getInstance(), book, urls).entrySet()) {
                    exportedNow.add(e.getKey());
                    DownloadStatus.Part part = DownloadStorageHelper.partOfCopy(App.getInstance(), e.getValue());
                    if (part != null) exportedPartsNow.put(e.getKey(), part);
                }
                Map<String, DownloadStatus.Part> files = new HashMap<>(); // one may hold many chapters
                for (int i = 0; i < urls.size(); i++) { // listed by its file
                    String url = urls.get(i);
                    if (url == null || DeletionPlanner.isRemote(url) || exportedPartsNow.containsKey(i)) continue;
                    if (!files.containsKey(url)) {
                        files.put(url, DownloadStorageHelper.partOfCopy(App.getInstance(), url));
                    }
                    DownloadStatus.Part part = files.get(url);
                    if (part != null) exportedPartsNow.put(i, part);
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to read exported chapters", e);
            }
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                exported.clear();
                exported.addAll(exportedNow);
                exportedParts.clear();
                exportedParts.putAll(exportedPartsNow);
                allDownloads.clear();
                allDownloads.putAll(byUrl);
                notifyDataSetChanged();
                publishStatus();
            });
        });
    }

    /** A copy of the chosen chapter URLs, so clearing the selection never changes what was handed over. */
    public HashSet<String> getSelectedItems() {
        return new HashSet<>(mSelectedItems);
    }

    /** The chosen files: what download and delete act on. */
    public int getSelectedItemsSize() {
        return mSelectedItems.size();
    }

    /** True while chapters are being chosen for download/delete, even when none is chosen at the moment. */
    public boolean isSelecting() {
        return mSelecting;
    }

    /** The chapters whose file is chosen (several chapters of one file count each). */
    public int getSelectedChapters() {
        int count = 0;
        for (int row = 0; row < getItemCount(); row++) {
            String url = mData.get(dataIndex(row)).getUrl();
            if (url != null && mSelectedItems.contains(url)) count++;
        }
        return count;
    }

    public boolean isAllSelected() {
        return getItemCount() > 0 && getSelectedChapters() == getItemCount();
    }

    /** Starts choosing with every chapter chosen (the Download/Delete menu); while choosing, chooses them all. */
    public void startSelection() {
        mSelecting = true;
        setAllSelected(true);
    }

    /** Starts choosing with none chosen (the button over the list). */
    public void startEmptySelection() {
        mSelecting = true;
        setAllSelected(false);
    }

    /** Chooses every chapter, or none; the selection goes on either way. */
    public void setAllSelected(boolean all) {
        mSelectedItems.clear();
        if (all) {
            // the chapters shown: a search never makes a choice of chapters out of sight
            for (int row = 0; row < getItemCount(); row++) {
                String url = mData.get(dataIndex(row)).getUrl();
                if (url != null) mSelectedItems.add(url);
            }
        }
        selectionChanged();
    }

    /** Ends choosing: the check marks go and a tap plays a chapter again. */
    public void endSelection() {
        if (!mSelecting) return;
        mSelecting = false;
        mSelectedItems.clear();
        selectionChanged();
    }

    @SuppressLint("NotifyDataSetChanged")
    private void selectionChanged() {
        if (mSelectedListner != null) {
            mSelectedListner.onItemSelected();
        }
        notifyDataSetChanged();
    }

    /**
     * The chapters to list, of {@code chaptersTotal} the book has: more than listed when only the downloaded ones are
     * (offline), so a partly downloaded book never reads as complete.
     */
    @SuppressLint("NotifyDataSetChanged")
    public void setData(@NonNull ArrayList<AudioPOJO> data, int chaptersTotal) {
        mData = data;
        mChaptersTotal = chaptersTotal;
        List<String> names = new ArrayList<>(data.size());
        for (AudioPOJO audio : data) names.add(audio.getName());
        mNumbered = link.intertop.audiobooks.util.ChapterNumbers.needed(names);
        recomputeVisible();
        if (mSelecting) {
            // a reload keeps the choice of the files still listed
            HashSet<String> listed = new HashSet<>();
            for (int row = 0; row < getItemCount(); row++) listed.add(mData.get(dataIndex(row)).getUrl());
            mSelectedItems.retainAll(listed);
            if (mSelectedListner != null) mSelectedListner.onItemSelected();
        }
        notifyDataSetChanged();
        refresh();
    }

    /**
     * The chapter that is playing: the two rows that change (the one it leaves and the one it takes) are redrawn,
     * not the whole list, which blinked and lost the scroll at every chapter change of a long book.
     */
    public void setIndexSelected(int indexSelected) {
        int was = this.indexSelected;
        this.indexSelected = indexSelected;
        if (was == indexSelected) {
            return;
        }
        redrawChapter(was);
        redrawChapter(indexSelected);
    }

    /** Redraws the row of chapter {@code dataIndex}, if one is shown. */
    private void redrawChapter(int dataIndex) {
        int row = displayOf(dataIndex);
        if (row >= 0) {
            notifyItemChanged(row);
        }
    }

    public int getIndexSelected() {
        return indexSelected;
    }

    /** The chapters of the book held in the list, shown or not (a search hides some). */
    public int getDataCount() {
        return mData.size();
    }

    /** The row showing chapter {@code dataIndex}, or -1 when a search hides it. */
    public int displayOf(int dataIndex) {
        if (mVisible == null) {
            return dataIndex >= 0 && dataIndex < mData.size() ? dataIndex : -1;
        }
        for (int row = 0; row < mVisible.length; row++) {
            if (mVisible[row] == dataIndex) return row;
        }
        return -1;
    }

    /** The chapter shown in row {@code row}, as its index in the data. */
    private int dataIndex(int row) {
        return mVisible == null ? row : mVisible[row];
    }

    private void recomputeVisible() {
        if (mQuery.isEmpty()) {
            mVisible = null;
            return;
        }
        List<String> names = new ArrayList<>(mData.size());
        for (AudioPOJO audio : mData) names.add(audio.getName());
        mVisible = link.intertop.audiobooks.util.ChapterFilter.match(names, mQuery);
    }

    /**
     * Shows only the chapters that match {@code query} (a part of the name, or a chapter number); an empty one shows
     * all. What was chosen for download or deletion stays only as far as it is shown, so a choice is never made of
     * chapters the listener cannot see.
     */
    @SuppressLint("NotifyDataSetChanged")
    public void setFilter(@androidx.annotation.Nullable String query) {
        String next = query == null ? "" : query.trim();
        if (next.equals(mQuery)) return;
        mQuery = next;
        recomputeVisible();
        if (mSelecting) {
            HashSet<String> shown = new HashSet<>();
            for (int row = 0; row < getItemCount(); row++) shown.add(mData.get(dataIndex(row)).getUrl());
            mSelectedItems.retainAll(shown);
            if (mSelectedListner != null) mSelectedListner.onItemSelected();
        }
        notifyDataSetChanged();
    }

    public boolean isFiltered() {
        return mVisible != null;
    }

    public AudioPOJO getData(int index) {
        return mData.get(index);
    }

    public void setListener(OnListItemSelectedInterface listener) {
        mListener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup viewGroup, int i) {
        Log.d(TAG, "onCreateViewHolder: called");

        View view;

        view = LayoutInflater.from(viewGroup.getContext()).inflate(
                R.layout.audio_recycler_item,
                viewGroup, false);

        return new ViewHolder(view);
    }

    public interface OnSelectedListner {

        void onItemSelected();
    }

    /** The chosen chapters, by URL: a file is downloaded or deleted as a whole, whichever chapters it holds. */
    private final HashSet<String> mSelectedItems;
    private boolean mSelecting;
    /** The hint that chapters of one file are chosen together, shown once per screen. */
    private boolean mSharedFileHintShown;


    @Override
    public int getItemCount() {
        return mVisible == null ? mData.size() : mVisible.length;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder viewHolder, @SuppressLint("RecyclerView") int position) {
        Log.d(TAG, "onBindViewHolder: called");
        final int i = dataIndex(position); // the chapter of this row: all below is by the chapter, not by the row

        if (mData.get(i).getTime() != 0) {
            viewHolder.mTime.setText(link.intertop.audiobooks.model.Bookmarks.time(mData.get(i).getTime() * 1000L));
            viewHolder.mTime.setVisibility(View.VISIBLE);
        } else {
            viewHolder.mTime.setVisibility(View.GONE);
        }

        viewHolder.mTitle.setText(mData.get(i).getName());
        boolean numbered = viewHolder.mNumber != null && mNumbered;
        if (viewHolder.mNumber != null) {
            viewHolder.mNumber.setText(indexSelected == i ? "" : String.valueOf(i + 1));
            viewHolder.mNumber.setCompoundDrawablesRelative(null, null, null, null);
            viewHolder.mNumber.setVisibility(numbered && !mSelecting ? View.VISIBLE : View.GONE);
        }

        viewHolder.mView.setOnClickListener(view -> click(view, i));


        viewHolder.mView.setOnKeyListener((view, i1, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getKeyCode() == KEYCODE_DPAD_CENTER || event.getKeyCode() == KEYCODE_ENTER
                        || event.getKeyCode() == KEYCODE_NUMPAD_ENTER) {
                    click(viewHolder.mView, i);
                    return true;
                }
            }
            return false;
        });


        String url = mData.get(i).getUrl();
        bindDownloadState(viewHolder, i);


        viewHolder.mView.setOnLongClickListener(view -> {
            longClick(view, i);
            return true;
        });

        UiModeManager uiModeManager = (UiModeManager) viewHolder.mView.getContext().getApplicationContext().getSystemService(UI_MODE_SERVICE);
        if (uiModeManager.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION) {
            // --- Логика для ТВ ---
            // Устанавливаем OnKeyListener для эмуляции долгого нажатия
            viewHolder.mView.setOnKeyListener(new View.OnKeyListener() {
                private long keyHeldDownTime = 0;
                private final long LONG_PRESS_DURATION_MS = 500; // 0.5 секунды

                @Override
                public boolean onKey(View v, int keyCode, KeyEvent event) {
                    // Нас интересуют только центральные кнопки пульта
                    if (keyCode == KEYCODE_DPAD_CENTER || keyCode == KEYCODE_ENTER || keyCode == KEYCODE_NUMPAD_ENTER) {
                        if (event.getAction() == KeyEvent.ACTION_DOWN) {
                            // Если это первое нажатие, запоминаем время
                            if (keyHeldDownTime == 0) {
                                keyHeldDownTime = event.getEventTime();
                            }
                            return true; // Мы обработаем событие, когда кнопка будет отпущена
                        }

                        if (event.getAction() == KeyEvent.ACTION_UP) {
                            // Кнопку отпустили
                            long duration = event.getEventTime() - keyHeldDownTime;
                            keyHeldDownTime = 0; // Сбрасываем таймер

                            if (duration >= LONG_PRESS_DURATION_MS) {
                                // Если удержание было достаточно долгим, считаем это "долгим кликом"
                                longClick(v, i);
                                return true; // Событие полностью обработано
                            } else {
                                // Если удержание было коротким, считаем это обычным кликом
                                click(v, i);
                                return true; // Событие полностью обработано
                            }
                        }
                    }
                    return false; // Для всех остальных кнопок возвращаем false
                }
            });

        }


        android.content.Context context = viewHolder.mView.getContext();
        TypedValue outValue = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
        if (indexSelected != i) {
            viewHolder.mView.setBackgroundResource(outValue.resourceId);
            setBold(viewHolder.mTitle, false);
            viewHolder.mTitle.setCompoundDrawablesRelative(null, null, null, null);
            viewHolder.mTime.setTextColor(viewHolder.mTimeColors);
        } else {
            // the playing chapter, plain on any theme and font: a ▶ of the theme's accent before its name in bold, on
            // a rounded tint of the accent (the player's buttons and the TV focus ring are round too), under the
            // usual press/focus layer; the row keeps its height
            int accent = Consts.getAttributeColor(context, R.attr.colorAccentPrimary);
            float density = context.getResources().getDisplayMetrics().density;
            android.graphics.drawable.Drawable press =
                    androidx.core.content.ContextCompat.getDrawable(context, outValue.resourceId);
            android.graphics.drawable.GradientDrawable tint = new android.graphics.drawable.GradientDrawable();
            tint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(accent, 0x4D));
            tint.setCornerRadius(12 * density);
            viewHolder.mView.setBackground(press == null ? tint
                    : new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {tint, press}));
            setBold(viewHolder.mTitle, true);
            android.graphics.drawable.Drawable play =
                    androidx.core.content.ContextCompat.getDrawable(context, R.drawable.ic_play_chapter);
            if (play != null) {
                play = play.mutate();
                play.setTint(accent);
                // as tall as the capitals and a little more: big enough to see, short of the line, so the row stays
                int height = Math.round(viewHolder.mTitle.getTextSize() * 0.85f);
                play.setBounds(0, 0, Math.round(height * 11f / 14f), height);
            }
            boolean inPlaceOfNumber = numbered && !mSelecting;
            if (inPlaceOfNumber) {
                viewHolder.mNumber.setCompoundDrawablesRelative(null, null, play, null);
            }
            viewHolder.mTitle.setCompoundDrawablesRelative(inPlaceOfNumber ? null : play, null, null, null);
            viewHolder.mTitle.setCompoundDrawablePadding(Math.round(8 * density));
            viewHolder.mTime.setTextColor(viewHolder.mTitleColors);
        }

        viewHolder.mRadioButton.setVisibility(mSelecting ? View.VISIBLE : View.GONE);
        viewHolder.mRadioButton.setChecked(url != null && mSelectedItems.contains(url));
    }

    /** Whether the bold face of the rows' font is a real one; null until first asked. */
    @androidx.annotation.Nullable
    private static Boolean sRealBold;

    /**
     * The playing chapter in bold: the font's bold face where it has one, else its regular face drawn thicker. A
     * system font set by the vendor's theme (ZUI's on Lenovo tablets) answers for bold with its regular face, which
     * shows as no bold at all; a real bold face sets its letters wider, which tells the two apart.
     */
    private static void setBold(@NonNull TextView view, boolean bold) {
        if (sRealBold == null) {
            android.graphics.Paint regular = new android.graphics.Paint(view.getPaint());
            regular.setFakeBoldText(false);
            regular.setTypeface(android.graphics.Typeface.create(view.getTypeface(), android.graphics.Typeface.NORMAL));
            android.graphics.Paint heavy = new android.graphics.Paint(regular);
            heavy.setTypeface(android.graphics.Typeface.create(view.getTypeface(), android.graphics.Typeface.BOLD));
            String sample = "Глава 0123456789 Chapter";
            sRealBold = heavy.measureText(sample) > regular.measureText(sample) + 0.5f;
        }
        android.graphics.Typeface face = android.graphics.Typeface.create(view.getTypeface(),
                bold && sRealBold ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        if (face != view.getTypeface()) {
            view.setTypeface(face);
        }
        boolean thicker = bold && !sRealBold;
        if (view.getPaint().isFakeBoldText() != thicker) {
            view.getPaint().setFakeBoldText(thicker);
            view.invalidate();
        }
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder viewHolder, int i, @NonNull List<Object> payloads) {
        if (payloads.contains(LIVE)) {
            bindDownloadState(viewHolder, dataIndex(i));
        } else {
            super.onBindViewHolder(viewHolder, i, payloads);
        }
    }

    /**
     * The chapter's download as an icon: held, a ring of how much is here (the manager's live bytes), queued, failed
     * or paused. The spinner stays only while the download does not know its size yet.
     */
    private void bindDownloadState(@NonNull ViewHolder viewHolder, int position) {
        String url = mData.get(position).getUrl();
        Download download = url != null ? allDownloads.get(url) : null;
        if (download != null) download = DownloadMonitor.get().refresh(download);
        viewHolder.mImageView.setVisibility(View.INVISIBLE);
        viewHolder.mProgressBar.setVisibility(View.GONE);
        if (viewHolder.mDonut != null) viewHolder.mDonut.setVisibility(View.GONE);
        if (exported.contains(position)) {
            viewHolder.mImageView.setImageResource(R.drawable.ic_is_check);
            viewHolder.mImageView.setContentDescription(null);
            viewHolder.mImageView.setVisibility(View.VISIBLE);
            return;
        }
        if (download == null || !isStateMatch(states, download.state)) return;
        switch (download.state) {
            case Download.STATE_COMPLETED:
                boolean isActuallyPresent = true;
                if (url.startsWith("file://") || url.startsWith("/")) {
                    String p = url.replace("file://", "");
                    if (!new java.io.File(p).exists()) isActuallyPresent = false;
                }
                if (isActuallyPresent) {
                    viewHolder.mImageView.setImageResource(R.drawable.ic_is_check);
                    viewHolder.mImageView.setContentDescription(null);
                    viewHolder.mImageView.setVisibility(View.VISIBLE);
                }
                break;
            case Download.STATE_DOWNLOADING:
            case Download.STATE_RESTARTING:
                int percent = DownloadMonitor.percentOf(download);
                if (percent < 0 || viewHolder.mDonut == null) {
                    viewHolder.mProgressBar.setVisibility(View.VISIBLE);
                } else {
                    viewHolder.mDonut.setProgress(percent);
                    viewHolder.mDonut.setVisibility(View.VISIBLE);
                }
                break;
            case Download.STATE_QUEUED:
                viewHolder.mImageView.setImageResource(R.drawable.ic_progress_download);
                viewHolder.mImageView.setContentDescription(
                        viewHolder.mView.getContext().getString(R.string.download_chapter_queued));
                viewHolder.mImageView.setVisibility(View.VISIBLE);
                break;
            case Download.STATE_FAILED:
                viewHolder.mImageView.setImageResource(R.drawable.ic_error);
                viewHolder.mImageView.setContentDescription(
                        viewHolder.mView.getContext().getString(R.string.download_status_failed));
                viewHolder.mImageView.setVisibility(View.VISIBLE);
                break;
            case Download.STATE_STOPPED:
                viewHolder.mImageView.setImageResource(R.drawable.ic_pause_circle_outline);
                viewHolder.mImageView.setContentDescription(
                        viewHolder.mView.getContext().getString(R.string.download_status_paused));
                viewHolder.mImageView.setVisibility(View.VISIBLE);
                break;
            default:
                break;
        }
    }

    /** A tap plays the chapter; while choosing it chooses the chapter or takes it back. */
    @SuppressLint("NotifyDataSetChanged")
    private void click(View view, int pos) {
        if (mSelecting) {
            toggle(view, pos);
            return;
        }
        setIndexSelected(pos);
        if (mListener != null) {
            mListener.onItemSelected(view, pos);
        }
    }

    /** A long press starts choosing with this chapter alone; while choosing it is a tap. */
    private void longClick(View view, int pos) {
        if (!mSelecting) {
            mSelecting = true;
            mSelectedItems.clear();
        }
        toggle(view, pos);
    }

    /** Chooses the chapter's file or takes it back: every chapter the file holds goes with it. */
    private void toggle(View view, int pos) {
        String url = pos < mData.size() ? mData.get(pos).getUrl() : null;
        if (url != null) {
            if (!mSelectedItems.remove(url)) {
                mSelectedItems.add(url);
            }
            if (!mSharedFileHintShown && sharesFile(pos)) {
                mSharedFileHintShown = true;
                Toast.makeText(view.getContext(), R.string.selection_shared_file, Toast.LENGTH_LONG).show();
            }
        }
        selectionChanged();
    }

    /** Whether another chapter is in the same file (clips of one stream, as akniga lists them). */
    private boolean sharesFile(int pos) {
        String url = mData.get(pos).getUrl();
        for (int i = 0; i < mData.size(); i++) {
            if (i != pos && url.equals(mData.get(i).getUrl())) return true;
        }
        return false;
    }

    private boolean isStateMatch(int[] states, int dlState) {
        if (states == null) return false;
        for (int s : states) {
            if (s == dlState) return true;
        }
        return false;
    }
}
