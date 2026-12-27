package link.intertop.audiobooks.adapter;

import static android.content.Context.MODE_PRIVATE;
import static android.content.Context.UI_MODE_SERVICE;
import static link.intertop.audiobooks.activity.ParentalControlActivity.PARENTAL_CONTROL_PREFERENCES;

import android.annotation.SuppressLint;
import android.app.UiModeManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.offline.DownloadIndex;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestManager;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.FontScale;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.download.BookDownloads;
import link.intertop.audiobooks.model.AudioDBModel;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.model.BookNotes;
import link.intertop.audiobooks.model.ListenedMarks;
import link.intertop.audiobooks.model.ListeningProgress;
import link.intertop.audiobooks.model.SeriesNumbers;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.policy.CustomCover;
import link.intertop.audiobooks.policy.DefaultCover;
import link.intertop.audiobooks.policy.EmbeddedCover;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.util.BookHeader;
import link.intertop.audiobooks.util.DownloadUtil;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import link.intertop.audiobooks.model.FavoritePeople;

/** @noinspection ClassEscapesDefinedScope*/
public class BooksListAddapter extends RecyclerView.Adapter<BooksListAddapter.MyHolder> implements ListFocus.Keyed {

    private ArrayList<BookPOJO> mModel;

    /** The URLs of the books chosen while several are being chosen (fragment.BookSelection); null: they are not. */
    @Nullable
    private java.util.Set<String> mSelected;

    private OnListItemSelectedInterface mListener;
    private OnListItemLongSelectedInterface mLongListener;
    private AudioListDBModel mAudioListDBModel;
    private AudioDBModel mAudioDBModel;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final android.os.Handler mainHandler = new android.os.Handler(Looper.getMainLooper());
    private final java.util.Map<String, Integer> progressCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<String, Integer> downloadCache = new java.util.concurrent.ConcurrentHashMap<>();
    /** Source captions that replace the site's name, by book URL ("5 сайтов" for a group in the search). */
    private java.util.Map<String, String> mSourceLabels = java.util.Collections.emptyMap();

    /** Leading and trailing white space, Unicode spaces included (String.trim() keeps U+00A0, U+2003). */
    private static final java.util.regex.Pattern EDGE_SPACES = java.util.regex.Pattern.compile("^[\\s\\p{Z}]+|[\\s\\p{Z}]+$");
    /** Lines shown in place of the genre, by book URL ("3 озвучки · совпал чтец"); the genre itself stays the book's. */
    private java.util.Map<String, String> mNotes = java.util.Collections.emptyMap();
    /** Why a book the listener hid is hidden, by URL: such a row is dimmed and says so instead of its genre. */
    private java.util.Map<String, String> mHiddenReasons = java.util.Collections.emptyMap();
    /** The reasons {@link #mModel} is shown with now; {@link #mHiddenReasons} are those of the next {@link #setItem}. */
    private java.util.Map<String, String> mShownReasons = java.util.Collections.emptyMap();
    /** A row that stands for several books (a group in the search): their URLs, whose best marks it shows. */
    private java.util.Map<String, java.util.List<String>> mAliases = java.util.Collections.emptyMap();
    /** The list is one site's, which its screen names once: the cards do not. */
    private boolean mOneSite;
    /** From this font scale on, a card's last line has no room for all it tells. */
    private static final float LARGE_TEXT = 1.2f;
    private static final Object STATUS_CHANGED = new Object();
    /** A row's cover was read from its audio: only the picture is set again. */
    private static final Object COVER = new Object();
    /** The listener's note on the book changed: only its line is set again. */
    private static final Object NOTE = new Object();
    /** A favourite author, reader or series was added or taken away: only the names are set again. */
    private static final Object PEOPLE = new Object();
    /** The list while in a window, and its screen's lifecycle (null: not found). */
    @Nullable
    private RecyclerView mList;
    @Nullable
    private Lifecycle mHost;
    /** The rows ask only while the screen is started: one on top (the book's) leaves the list in its window. */
    private final LifecycleEventObserver mHostState = (owner, event) -> {
        if (event == Lifecycle.Event.ON_STOP && mList != null) {
            rows(mList, false);
        } else if (event == Lifecycle.Event.ON_START) {
            notifyItemRangeChanged(0, getItemCount(), COVER); // what was read meanwhile; they ask again
        }
    };

    {
        // a row moved (DiffUtil) waits at its new place; told after the list (observers are told last first)
        registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onItemRangeMoved(int fromPosition, int toPosition, int itemCount) {
                if (mList != null) {
                    rows(mList, true);
                }
            }
        });
    }

    /** A cover read anywhere (the book screen, the player, a row) shows at once in this list's rows of the book. */
    private final EmbeddedCover.Listener mCovers = (key, cover) -> {
        for (int i = 0; mModel != null && i < mModel.size(); i++) {
            if (EmbeddedCover.isOf(key, mModel.get(i).getUrl())) {
                notifyItemChanged(i, COVER);
            }
        }
    };

    /** A cover the user chose for a book, here or on another device, shows at once in its rows. */
    private final CustomCover.Listener mCustomCovers = key -> {
        for (int i = 0; mModel != null && i < mModel.size(); i++) {
            if (CustomCover.isOf(key, mModel.get(i).getUrl())) {
                notifyItemChanged(i, COVER);
            }
        }
    };

    /** The listener's note on a book, written here or on another device, shows at once in its rows. */
    private final BookNotes.Listener mBookNotes = key -> {
        for (int i = 0; mModel != null && i < mModel.size(); i++) {
            if (BookNotes.isOf(key, mModel.get(i).getUrl())) {
                notifyItemChanged(i, NOTE);
            }
        }
    };

    /** Someone became a favourite or no longer is, here or on another device: the names change colour at once. */
    private final FavoritePeople.Listener mFavorites =
            kind -> notifyItemRangeChanged(0, getItemCount(), PEOPLE);

    /** The places of books in their series came from the sites: they stand in the names' lines. */
    private final SeriesNumbers.Listener mNumbers = all -> notifyItemRangeChanged(0, getItemCount(), PEOPLE);

    /** A book marked listened or unmarked (its page, «Продолжить», another device): its card follows. */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener mMarks =
            (prefs, url) -> refreshProgress(url);

    /** Reads again the progress of the book {@code url} if this list shows it. */
    private void refreshProgress(@Nullable String url) {
        if (!procent || url == null || !progressCache.containsKey(url) || executor.isShutdown()) {
            return;
        }
        executor.execute(() -> {
            Context ctx = App.getInstance();
            AudioListDBModel chapters = new AudioListDBModel(ctx);
            AudioDBModel position = new AudioDBModel(ctx);
            try {
                progressCache.put(url, ListeningProgress.of(chapters, position, url,
                        ListenedMarks.isMarked(ctx, url) ? java.util.Collections.singleton(url)
                                : java.util.Collections.<String>emptySet()));
            } finally {
                chapters.closeDB();
                position.closeDB();
            }
            mainHandler.post(() -> {
                if (mModel != null) {
                    notifyItemRangeChanged(0, mModel.size(), STATUS_CHANGED);
                }
            });
        });
    }

    /** Listens while the list is in a window, so the static listener set never holds a list that is gone. */
    private final View.OnAttachStateChangeListener mWindow = new View.OnAttachStateChangeListener() {
        @Override
        public void onViewAttachedToWindow(@NonNull View view) {
            EmbeddedCover.listen(mCovers);
            CustomCover.listen(mCustomCovers);
            BookNotes.listen(mBookNotes);
            SeriesNumbers.listen(mNumbers);
            ListenedMarks.addListener(view.getContext(), mMarks);
            FavoritePeople.get(view.getContext()).addListener(mFavorites);
            watch((RecyclerView) view);
            notifyItemRangeChanged(0, getItemCount(), COVER); // what was read while it was away; asks again
            notifyItemRangeChanged(0, getItemCount(), NOTE);
            notifyItemRangeChanged(0, getItemCount(), PEOPLE);
        }

        @Override
        public void onViewDetachedFromWindow(@NonNull View view) {
            EmbeddedCover.unlisten(mCovers);
            CustomCover.unlisten(mCustomCovers);
            BookNotes.unlisten(mBookNotes);
            SeriesNumbers.unlisten(mNumbers);
            ListenedMarks.removeListener(view.getContext(), mMarks);
            FavoritePeople.get(view.getContext()).removeListener(mFavorites);
            watch(null);
            rows((RecyclerView) view, false);
        }
    };

    @UnstableApi
    class MyHolder extends RecyclerView.ViewHolder {

        private final TextView mArtist;

        private final TextView mAutor;

        /** The percent in the card's corner; its size and its room below as the layout has them, and the text's. */
        private final TextView mListenedPercent;
        private final float mPercentSize;
        private final int mPercentRoom;
        private final int mTextRoom;
        private final ProgressFill mFill;

        private final TextView mGenre;

        private final ImageView mImageView;

        private final ImageView mIsDownload;

        private final SharedPreferences mPreferences;

        /** Null where the series stands before the genre, in its line. */
        @Nullable
        private final TextView mSiresle;

        private final TextView mSource;

        private final TextView mTime;

        private final TextView mTitle;

        /** The book whose cover this row waits for, showing the default one meanwhile; null when it shows its own. */
        private String mCoverOf;
        /** The book this row asked for while in the list, until it has its cover, shows another or leaves. */
        private String mAsked;


        @UnstableApi
        MyHolder(@NonNull final View itemView) {
            super(itemView);

            mIsDownload = itemView.findViewById(R.id.is_download);
            mImageView = itemView.findViewById(R.id.imageView);
            mTitle = itemView.findViewById(R.id.title);
            mGenre = itemView.findViewById(R.id.genre);
            mSiresle = itemView.findViewById(R.id.series);
            mTime = itemView.findViewById(R.id.time);
            mAutor = itemView.findViewById(R.id.autor);
            mArtist = itemView.findViewById(R.id.artist);
            LinearLayout linearLayout = itemView.findViewById(R.id.contentConteiner);
            mSource = itemView.findViewById(R.id.source);
            if (mSiresle == null) {
                fitIcon(mTime);
            }
            mListenedPercent = itemView.findViewById(R.id.listenedPercent);
            mFill = new ProgressFill(itemView.getContext());
            // large as it is, it grows with the text only so far
            mPercentSize = mListenedPercent.getTextSize() * Math.min(1f,
                    LARGE_TEXT / itemView.getResources().getConfiguration().fontScale);
            mPercentRoom = ((ViewGroup.MarginLayoutParams) mListenedPercent.getLayoutParams()).bottomMargin;
            mTextRoom = itemView.findViewById(R.id.textColumn).getPaddingBottom();
            mPreferences = mArtist.getContext().getSharedPreferences(PARENTAL_CONTROL_PREFERENCES,
                    MODE_PRIVATE);
            // a tap while the list is being rebound has no position: ignore it rather than index with -1
            linearLayout.setOnClickListener(view -> {
                int position = getBindingAdapterPosition();
                if (mListener != null && position != RecyclerView.NO_POSITION) {
                    mListener.onItemSelected(view, position);
                }
            });


            linearLayout.setOnLongClickListener(view -> {
                int position = getBindingAdapterPosition();
                if (mLongListener != null && position != RecyclerView.NO_POSITION) {
                    mLongListener.onItemLongSelected(view, position);
                }
                return true;
            });

            mAudioDBModel = new AudioDBModel(itemView.getContext().getApplicationContext());
            mAudioListDBModel = new AudioListDBModel(itemView.getContext().getApplicationContext());

        }

        /** A chosen book is shaded and ticked, and says so to a screen reader. */
        private void bindSelection(BookPOJO book) {
            Context context = itemView.getContext();
            boolean chosen = mSelected != null && mSelected.contains(book.getUrl());
            Drawable mark = null;
            Drawable tick = chosen ? ContextCompat.getDrawable(context, R.drawable.ic_check_circle_outline) : null;
            if (tick != null) {
                int accent = com.google.android.material.color.MaterialColors.getColor(itemView,
                        R.attr.colorAccentPrimary);
                tick = tick.mutate();
                tick.setTint(accent);
                float density = context.getResources().getDisplayMetrics().density;
                int size = Math.round(28 * density);
                android.graphics.drawable.GradientDrawable shade = new android.graphics.drawable.GradientDrawable();
                shade.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(accent, 0x50));
                shade.setCornerRadius(10 * density); // bg_book_card's
                android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                        new Drawable[]{shade, tick});
                layers.setLayerSize(1, size, size);
                layers.setLayerGravity(1, android.view.Gravity.CENTER);
                mark = layers;
            }
            itemView.setForeground(mark);
            androidx.core.view.ViewCompat.setStateDescription(itemView.findViewById(R.id.contentConteiner),
                    mSelected == null ? null
                            : context.getString(chosen ? R.string.book_selected : R.string.book_not_selected));
        }

        void bind(BookPOJO book) {
            if (book.getName() == null || book.getUrl() == null) {
                throw new NullPointerException();
            }

            bindSelection(book);
            bindCover(book);

            String label = mSourceLabels.get(book.getUrl());
            Provider provider = Provider.ofUrl(book.getUrl());
            String site = label != null ? label : provider == null || mOneSite ? null : provider.title;
            mSource.setText(site);
            mSource.setVisibility(site == null ? View.GONE : View.VISIBLE);


            // the author has a line of its own
            mTitle.setText(BookHeader.title(book.getAutor(), book.getName().replace("\n", " ")));

            bindPeople(book);
            if (mSiresle != null) {
                bindGenre(book);
            }
            if (book.getTime() != null && !book.getTime().isEmpty()) {
                mTime.setText(Consts.formatTimeDisplay(book.getTime()));
                mTime.setVisibility(View.VISIBLE);
            } else {
                mTime.setVisibility(View.GONE);
            }
            Integer pct = procent ? best(progressCache, book.getUrl()) : null;
            showProgress(pct == null ? 0 : Math.max(0, pct)); // opened, not listened to: nothing to tell

            boolean isImported = book != null
                    && link.intertop.audiobooks.util.DeletionPlanner.isImportedBook(book.getUrl());
            Integer dlStatus = best(downloadCache, book.getUrl());
            if (isImported || dlStatus == null || dlStatus == 0) {
                mIsDownload.setVisibility(View.GONE);
            } else if (dlStatus == 1) {
                mIsDownload.setImageDrawable(
                        ContextCompat.getDrawable(mIsDownload.getContext(), R.drawable.ic_check_1));
                mIsDownload.setContentDescription(mIsDownload.getContext().getString(R.string.download_state_partial));
                mIsDownload.setVisibility(View.VISIBLE);
            } else {
                mIsDownload.setImageDrawable(
                        ContextCompat.getDrawable(mIsDownload.getContext(), R.drawable.ic_check_all));
                mIsDownload.setContentDescription(mIsDownload.getContext().getString(R.string.download_state_full));
                mIsDownload.setVisibility(View.VISIBLE);
            }


        }

        /** The icon before a line of small text is no taller than it. */
        private void fitIcon(TextView text) {
            Drawable icon = text.getCompoundDrawablesRelative()[0];
            if (icon != null) {
                int size = Math.round(text.getTextSize() * 1.1f);
                icon.setBounds(0, 0, size, size);
                text.setCompoundDrawablesRelative(icon, null, null, null);
            }
        }

        /** The author, the reader and the series, the favourite ones in their colour. */
        void bindPeople(BookPOJO book) {
            Context context = itemView.getContext();
            CharSequence authors = FavoriteText.of(context, FavoritePeople.AUTHOR, book.getAutor());
            mAutor.setText(authors);
            mAutor.setVisibility(authors == null || authors.length() == 0 ? View.GONE : View.VISIBLE);
            // readers come with trailing spaces (an em space too), which would keep the reader off the row's end
            String readers = book.getArtist() == null ? "" : EDGE_SPACES.matcher(book.getArtist()).replaceAll("");
            mArtist.setText(mSiresle == null ? FavoriteText.read(context, readers)
                    : FavoriteText.of(context, FavoritePeople.READER, readers));
            if (mSiresle == null) {
                mArtist.setVisibility(readers.isEmpty() ? View.GONE : View.VISIBLE);
                bindGenre(book);
                return;
            }
            if (book.getSeries() != null && !book.getSeries().isEmpty()) {
                // its book icon is the layout's drawableStart, as for the author
                mSiresle.setText(FavoriteText.series(context, book));
                mSiresle.setVisibility(View.VISIBLE);
            } else {
                mSiresle.setVisibility(View.GONE);
            }
        }

        /**
         * The line of the genre: why a hidden book is hidden, what the search says of the row, the listener's own note
         * with its icon, else the genre. Where the series has no line of its own it stands first, but for the reason and
         * the note, which need the room.
         */
        void bindGenre(BookPOJO book) {
            String hidden = mHiddenReasons.get(book.getUrl());
            itemView.findViewById(R.id.contentConteiner).setAlpha(hidden == null ? 1f : 0.55f);
            String said = hidden != null ? hidden : mNotes.get(book.getUrl());
            String own = said == null ? BookNotes.of(book.getUrl()) : null;
            CharSequence line = said != null ? said : own != null ? BookNotes.line(own) : book.getGenre();
            String series = mSiresle != null || hidden != null || own != null ? null : book.getSeries();
            if (series != null && !series.trim().isEmpty()) {
                CharSequence name = FavoriteText.series(itemView.getContext(), book);
                line = line == null || line.length() == 0 ? name
                        : new android.text.SpannableStringBuilder(name).append(" · ").append(line);
            }
            Drawable icon = own == null ? null : ContextCompat.getDrawable(mGenre.getContext(), R.drawable.ic_note);
            if (icon != null) {
                icon = icon.mutate();
                icon.setTint(mGenre.getCurrentTextColor());
                int size = Math.round(mGenre.getTextSize() * 1.3f);
                icon.setBounds(0, 0, size, size);
                mGenre.setCompoundDrawablePadding(size / 4);
            }
            mGenre.setCompoundDrawablesRelative(icon, null, null, null);
            mGenre.setText(line);
            mGenre.setVisibility(line == null || line.length() == 0 ? View.GONE : View.VISIBLE);
        }

        /**
         * The row's cover. A book of a site whose covers are never requested (audioboo) shows the one read from its
         * audio: from memory, else its file, which Glide decodes off the main thread; while there is none, the default
         * cover shows and the row, while in the list, asks for it ({@link #ask}).
         */
        void bindCover(BookPOJO book) {
            String wanted = null;
            String photo = CustomCover.of(book);
            Drawable mask = link.intertop.audiobooks.policy.ParentalControl.coverMask(mImageView.getContext(), book);
            Drawable gradient = DefaultCover.gradient(mImageView.getContext(), book.getUrl());
            if (mask != null) {
                Glide.with(mImageView).load(mask).into(mImageView);
            } else if (DefaultCover.replaces(photo)
                    || (photo == null || photo.isEmpty()) && DefaultCover.replaces(book.getUrl())) {
                Bitmap read = EmbeddedCover.memory(book.getUrl());
                File saved = read == null ? EmbeddedCover.saved(mImageView.getContext(), book.getUrl()) : null;
                RequestManager glide = Glide.with(mImageView);
                (read != null ? glide.load(read) : saved != null ? glide.load(saved) : glide.load(gradient))
                        .placeholder(gradient).into(mImageView);
                if (read == null && saved == null) {
                    wanted = book.getUrl();
                }
            } else if (photo == null || photo.isEmpty()) {
                Glide.with(mImageView).load(gradient).into(mImageView); // a load of the row's former book ends too
            } else if (photo.startsWith("content://")) {
                Glide.with(mImageView).load(android.net.Uri.parse(photo)).error(gradient).into(mImageView);
            } else if (photo.startsWith("/") || photo.contains(":\\")) {
                Glide.with(mImageView).load(new java.io.File(photo)).error(gradient).into(mImageView);
            } else {
                Glide.with(mImageView).load(link.intertop.audiobooks.net.Covers.glide(photo)).error(gradient)
                        .into(mImageView);
            }
            mCoverOf = wanted;
            ask(); // rebound in the list (a payload, a status): asks again, or no more
        }

        /**
         * In the list (attached) while its screen is started, the row asks for its book's cover while it waits for it,
         * at its position: the topmost goes first ({@link EmbeddedCover#request}); prefetched or cached off screen, it
         * does not.
         */
        void ask() {
            if (mAsked != null && !mAsked.equals(mCoverOf)) {
                leaveCover();
            }
            if (mCoverOf != null && itemView.isAttachedToWindow()
                    && (mHost == null || mHost.getCurrentState().isAtLeast(Lifecycle.State.STARTED))) {
                int at = getBindingAdapterPosition(); // with the changes not laid out yet
                at = at == RecyclerView.NO_POSITION ? getLayoutPosition() : at;
                if (mAsked == null) {
                    EmbeddedCover.request(mAsked = mCoverOf, at);
                } else {
                    EmbeddedCover.move(mAsked, at);
                }
            }
        }

        /** The row asks no more: it has its cover, shows another book, left the list or its screen stopped. */
        void leaveCover() {
            if (mAsked != null) {
                EmbeddedCover.forget(mAsked);
                mAsked = null;
            }
        }

        /** How far the book is listened to; 0: nothing is shown. */
        private void showProgress(int percent) {
            Context context = itemView.getContext();
            boolean shown = percent > 0;
            boolean over = percent >= 100;
            View text = itemView.findViewById(R.id.textColumn);
            LinearLayout footer = itemView.findViewById(R.id.footer);
            // a TV's last lines: «Прослушано» is as low as one of them, the percent takes the corner of both
            View last = footer.getOrientation() == LinearLayout.VERTICAL ? footer.getChildAt(footer.getChildCount() - 1)
                    : null;
            mFill.setPercent(percent);
            ((View) text.getParent()).setBackground(shown && !over ? mFill : null);
            text.setPadding(text.getPaddingLeft(), text.getPaddingTop(), text.getPaddingRight(),
                    shown && !over ? lineRoom(itemView, mTextRoom) : mTextRoom);
            mListenedPercent.setVisibility(shown ? View.VISIBLE : View.GONE);
            footer.setPaddingRelative(0, footer.getPaddingTop(), 0, 0);
            if (last != null) {
                last.setPaddingRelative(last.getPaddingStart(), 0, 0, 0);
            }
            if (!shown) {
                return;
            }
            int accent = link.intertop.audiobooks.PaletteBinder.accent(context);
            mListenedPercent.setText(over ? context.getString(R.string.listened_label) : percent + "%");
            mListenedPercent.setContentDescription(over ? null
                    : context.getString(R.string.search_place_percent, percent));
            mListenedPercent.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    over ? mPercentSize * 0.64f : mPercentSize);
            mListenedPercent.setTextColor(over ? accent : com.google.android.material.color.MaterialColors.getColor(
                    itemView, R.attr.colorPrimaryText));
            Drawable tick = over ? ContextCompat.getDrawable(context, R.drawable.ic_check) : null;
            if (tick != null) {
                tick = tick.mutate();
                tick.setTint(accent);
                int size = Math.round(mListenedPercent.getTextSize() * 1.3f);
                tick.setBounds(0, 0, size, size);
            }
            mListenedPercent.setCompoundDrawablesRelative(tick, null, null, null);
            ((ViewGroup.MarginLayoutParams) mListenedPercent.getLayoutParams()).bottomMargin =
                    over ? Math.max(mTextRoom, mPercentRoom / 2) : mPercentRoom;
            mListenedPercent.requestLayout();
            // «Прослушано» is wide: it takes the site's place too, and in large text the length's
            boolean large = context.getResources().getConfiguration().fontScale > LARGE_TEXT;
            if (mSource.getParent() == footer && (over || large)) {
                mSource.setVisibility(View.GONE);
                if (over && large) {
                    mTime.setVisibility(View.GONE);
                }
            }
            mListenedPercent.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            View beside = over && last != null ? last : footer;
            beside.setPaddingRelative(beside.getPaddingStart(), beside.getPaddingTop(),
                    mListenedPercent.getMeasuredWidth() + 2 * mListenedPercent.getCompoundDrawablePadding(), 0);
        }
    }

    /** What the text of a started book's card leaves below it for the progress line; {@code usual}: of another's. */
    private static int lineRoom(View row, int usual) {
        float density = row.getResources().getDisplayMetrics().density;
        return Math.round(Math.max(usual + 3 * density, 7 * density));
    }

    public interface OnListItemLongSelectedInterface {

        void onItemLongSelected(View view, int position);
    }

    public interface OnListItemSelectedInterface {

        void onItemSelected(View view, int position);
    }

    private final boolean procent;

    public BooksListAddapter() {
        procent = false;
    }

    public BooksListAddapter(boolean showProcent) {
        this.procent = showProcent;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void clearItem() {
        if (mModel != null) {
            mModel = new ArrayList<>();
            notifyDataSetChanged();
        }
    }

    public void close() {
        if (mAudioListDBModel != null) {
            mAudioListDBModel.closeDB();
        }
        if (mAudioDBModel != null) {
            mAudioDBModel.closeDB();
        }
    }

    @Override
    public int getItemCount() {
        if (mModel == null) {
            return 0;
        } else {
            return mModel.size();
        }
    }

    /** The book shown at {@code position}, or null when the position is no longer in the list. */
    public BookPOJO getItem(int position) {
        return mModel == null || position < 0 || position >= mModel.size() ? null : mModel.get(position);
    }

    @Nullable
    @Override
    public String keyAt(int position) {
        BookPOJO book = getItem(position);
        return book == null ? null : book.getUrl();
    }

    @Override
    public int positionOf(@NonNull String key) {
        for (int i = 0; mModel != null && i < mModel.size(); i++) {
            if (key.equals(mModel.get(i).getUrl())) {
                return i;
            }
        }
        return -1;
    }

    @UnstableApi
    @Override
    public void onBindViewHolder(@NonNull MyHolder myHolder, int i) {
        myHolder.bind(mModel.get(i));
    }

    @UnstableApi
    @Override
    public void onBindViewHolder(@NonNull MyHolder myHolder, int i, @NonNull List<Object> payloads) {
        int covers = Collections.frequency(payloads, COVER), notes = Collections.frequency(payloads, NOTE);
        int people = Collections.frequency(payloads, PEOPLE);
        if (!payloads.isEmpty() && covers + notes + people == payloads.size()) {
            // the rest of the row, and the remote's focus on it, stay
            if (covers > 0) {
                myHolder.bindCover(mModel.get(i));
            }
            if (notes > 0) {
                myHolder.bindGenre(mModel.get(i));
            }
            if (people > 0) {
                myHolder.bindPeople(mModel.get(i));
            }
        } else {
            super.onBindViewHolder(myHolder, i, payloads);
        }
    }

    /** A row came into the list (shown): it asks for its cover, if it waits for one. */
    @OptIn(markerClass = UnstableApi.class)
    @Override
    public void onViewAttachedToWindow(@NonNull MyHolder holder) {
        super.onViewAttachedToWindow(holder);
        holder.ask();
    }

    /** A row left the list (scrolled off, cached or recycled): it asks no more. */
    @OptIn(markerClass = UnstableApi.class)
    @Override
    public void onViewDetachedFromWindow(@NonNull MyHolder holder) {
        super.onViewDetachedFromWindow(holder);
        holder.leaveCover();
    }

    /** The list's rows ask again ({@code ask}), or none does (it left its window, this adapter or its screen stopped). */
    @OptIn(markerClass = UnstableApi.class)
    private void rows(RecyclerView list, boolean ask) {
        for (int i = 0; i < list.getChildCount(); i++) {
            RecyclerView.ViewHolder holder = list.getChildViewHolder(list.getChildAt(i));
            if (holder instanceof MyHolder) {
                if (ask) {
                    ((MyHolder) holder).ask();
                } else {
                    ((MyHolder) holder).leaveCover();
                }
            }
        }
    }

    /** Follows the screen of {@code list} (its context, unwrapped to the activity), or none (null). */
    private void watch(@Nullable RecyclerView list) {
        if (mHost != null) {
            mHost.removeObserver(mHostState);
        }
        Context context = list == null ? null : list.getContext();
        while (context instanceof ContextWrapper && !(context instanceof LifecycleOwner)) {
            context = ((ContextWrapper) context).getBaseContext();
        }
        mList = list;
        mHost = context instanceof LifecycleOwner ? ((LifecycleOwner) context).getLifecycle() : null;
        if (mHost != null) {
            mHost.addObserver(mHostState); // started, it is told ON_START at once
        }
    }

    @UnstableApi
    @NonNull
    @Override
    public MyHolder onCreateViewHolder(@NonNull ViewGroup viewGroup, int i) {
        Context context = viewGroup.getContext();
        String listType = PreferenceManager.getDefaultSharedPreferences(context).getString(
                "books_adapter_layout_pref", context.getString(R.string.books_adapter_layout_list_value));
        boolean medium = listType.equals(context.getString(R.string.books_adapter_layout_medium_list_value));
        boolean big = medium || listType.equals(context.getString(R.string.books_adapter_layout_big_list_value));
        View view = LayoutInflater.from(context).inflate(
                big ? R.layout.books_recycler_item_big : R.layout.books_recycler_item, viewGroup, false);
        if (medium && ListFocus.isTv()) {
            mediumTv(view);
        } else if (medium) {
            medium(view);
        } else {
            // the row's fixed height holds larger text: the row, its cover and the cover's column grow with the font scale
            View cover = view.findViewById(R.id.imageView);
            FontScale.grow(view, (View) cover.getParent(), cover);
            fitText(view);
        }
        if (!ListFocus.isTv()) {
            view.setClipToOutline(true); // the cover has the card's corners
        }
        return new MyHolder(view);
    }

    /**
     * The card is no lower than its text with a two-line title: the lines of a device's own font may be taller than
     * Roboto's, and the last one (the length, the site) had no room left. Measured with letters: a font may take its
     * Cyrillic, the wide space and the dot between names from others, whose lines are taller than the empty line's.
     */
    private static void fitText(View row) {
        View text = row.findViewById(R.id.textColumn);
        List<Integer> lines = new ArrayList<>(java.util.Arrays.asList(
                R.id.title, R.id.autor, R.id.artist, R.id.genre, R.id.time, R.id.source));
        if (row.findViewById(R.id.series) != null) {
            lines.add(R.id.series);
        }
        for (int id : lines) {
            ((TextView) row.findViewById(id)).setText(id == R.id.title ? "Ёрgу\nЁрgу"
                    : id == R.id.artist || id == R.id.genre ? "Ёрgу" + FavoriteText.APART + "·" : "Ёрgу");
        }
        text.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        for (int id : lines) {
            ((TextView) row.findViewById(id)).setText(null);
        }
        ViewGroup.LayoutParams params = row.getLayoutParams();
        params.height = Math.max(params.height, text.getMeasuredHeight()
                - text.getPaddingBottom() + lineRoom(row, text.getPaddingBottom()));
    }

    /**
     * The medium list: the big list's row, as tall as its text needs. The cover fills the row's height and is as wide as
     * the big one's proportions make it beside a one-line title.
     */
    private static void medium(View row) {
        View content = row.findViewById(R.id.contentConteiner);
        View text = row.findViewById(R.id.textColumn);
        for (View box : new View[]{row, content, (View) text.getParent(), text}) {
            box.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
        }
        int height = text.getPaddingTop() + lineRoom(row, text.getPaddingBottom()) + lineHeight(row.findViewById(R.id.title))
                + lineHeight(row.findViewById(R.id.autor)) + 2 * lineHeight(row.findViewById(R.id.genre))
                + lineHeight(row.findViewById(R.id.time)) + Math.round(22 * row.getResources().getDisplayMetrics().density);
        text.setMinimumHeight(height);
        int width = height * row.getResources().getDimensionPixelSize(R.dimen.book_card_cover)
                / row.getResources().getDimensionPixelSize(R.dimen.book_card_height);
        View cover = row.findViewById(R.id.imageView);
        ((View) cover.getParent()).getLayoutParams().width = width;
        cover.getLayoutParams().width = width;
    }

    /**
     * The medium list on a TV: the big list's row as tall as its text or its cover, whichever is taller. The cover, in the big
     * one's proportions, is as tall as six lines of the text (a one-line title, the genre, series, author and reader
     * in the genre's size, and the duration) and in the row's middle. The free space is above the last lines
     * (author and reader), which so keep to the bottom as on the other cards, not above the series.
     */
    private static void mediumTv(View row) {
        row.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
        int height = 5 * lineHeight(row.findViewById(R.id.genre)) + lineHeight(row.findViewById(R.id.time));
        int width = height * row.getResources().getDimensionPixelSize(R.dimen.recycler_item_image_width_big)
                / row.getResources().getDimensionPixelSize(R.dimen.recycler_item_height_big);
        View cover = row.findViewById(R.id.imageView);
        cover.getLayoutParams().width = width;
        cover.getLayoutParams().height = height;
        ((RelativeLayout.LayoutParams) cover.getLayoutParams()).addRule(RelativeLayout.CENTER_VERTICAL);
        // a wrap_content LinearLayout counts its match_parent children only when all are: so is the cover's column
        // as the text's, and the row takes the text's height when that is the taller
        ViewGroup.LayoutParams coverColumn = ((View) cover.getParent()).getLayoutParams();
        coverColumn.height = ViewGroup.LayoutParams.MATCH_PARENT;
        if (coverColumn.width > 0) { // room for a cover that larger text made wider
            coverColumn.width = Math.max(coverColumn.width, width);
        }
        row.findViewById(R.id.textColumn).setMinimumHeight(height + lineRoom(row, 0));
        View gap = row.findViewById(R.id.gap);
        ViewGroup column = (ViewGroup) gap.getParent();
        column.removeView(gap);
        column.addView(gap, column.getChildCount() - 1);
    }

    /** A one-line text's height, with its font padding and icon. */
    private static int lineHeight(View text) {
        text.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        return text.getMeasuredHeight();
    }

    /** The list is one site's and its screen says whose: told before the first books. */
    public void setOneSite() {
        mOneSite = true;
    }

    /** For the books {@link #setItem} or {@link #submit} is about to show. */
    public void setHiddenReasons(@NonNull java.util.Map<String, String> reasons) {
        mHiddenReasons = new java.util.HashMap<>(reasons);
    }

    /**
     * A new list. On a TV a list already shown changes by URL (a page more is an insertion, a book moved in the
     * history a move), so the rows that stay are not rebuilt and the remote's focus stays on its row; a full rebuild
     * would remove the focused row and the focus would go to the side menu. Touch devices rebuild, as before.
     */
    @SuppressLint("NotifyDataSetChanged")
    public void setItem(ArrayList<BookPOJO> newModel) {
        final ArrayList<BookPOJO> before = mModel;
        // a copy: the presenter keeps appending to its own list, the adapter must not see that
        mModel = newModel == null ? new ArrayList<>() : new ArrayList<>(newModel);
        if (mSelected != null) {
            java.util.Set<String> left = new java.util.HashSet<>();
            for (BookPOJO book : mModel) {
                left.add(book.getUrl());
            }
            mSelected.retainAll(left);
        }
        preloadStatuses(mModel);
        if (before == null || before.isEmpty() || !ListFocus.isTv()) {
            notifyDataSetChanged();
        } else {
            diffByUrl(before, mModel, mSourceLabels, mSourceLabels, mShownReasons, mHiddenReasons).dispatchUpdatesTo(this);
        }
        mShownReasons = mHiddenReasons;
    }

    public void startSelection(@NonNull BookPOJO first) {
        mSelected = new java.util.HashSet<>(Collections.singleton(first.getUrl()));
        showSelection();
    }

    public void stopSelection() {
        mSelected = null;
        showSelection();
    }

    public void toggleSelection(int position) {
        String url = mSelected == null || position >= getItemCount() ? null : mModel.get(position).getUrl();
        if (url != null) {
            if (!mSelected.remove(url)) {
                mSelected.add(url);
            }
            notifyItemChanged(position, STATUS_CHANGED);
        }
    }

    /** Every book of the list as it is shown, filtered and searched. */
    public void selectAll() {
        if (mSelected != null) {
            for (BookPOJO book : mModel) {
                mSelected.add(book.getUrl());
            }
            showSelection();
        }
    }

    /** The books chosen, in the list's order. */
    @NonNull
    public List<BookPOJO> getSelection() {
        List<BookPOJO> chosen = new ArrayList<>();
        for (int i = 0; mSelected != null && i < getItemCount(); i++) {
            if (mSelected.contains(mModel.get(i).getUrl())) {
                chosen.add(mModel.get(i));
            }
        }
        return chosen;
    }

    private void showSelection() {
        if (mModel != null) {
            notifyItemRangeChanged(0, mModel.size(), STATUS_CHANGED); // in place: no lost focus
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    public void refreshItem() {
        notifyDataSetChanged();
    }

    /**
     * For a list that changes while results arrive (the search): rows are matched by URL, so only what changed moves
     * and the rest keeps its place and focus; {@code labels} replace the site's name by URL; progress and download
     * marks load for books not seen before only.
     */
    public void submit(ArrayList<BookPOJO> items, java.util.Map<String, String> labels,
            java.util.Map<String, String> notes, java.util.Map<String, java.util.List<String>> aliases) {
        final ArrayList<BookPOJO> before = mModel == null ? new ArrayList<>() : mModel;
        final ArrayList<BookPOJO> after = new ArrayList<>(items);
        final java.util.Map<String, String> labelsBefore = mSourceLabels;
        final java.util.Map<String, String> labelsAfter = labels == null
                ? java.util.Collections.<String, String>emptyMap() : new java.util.HashMap<>(labels);
        final java.util.Map<String, String> notesBefore = mNotes;
        final java.util.Map<String, String> notesAfter = notes == null
                ? new java.util.HashMap<String, String>() : new java.util.HashMap<>(notes);
        notesAfter.putAll(mHiddenReasons); // the reason stands in the note's line
        androidx.recyclerview.widget.DiffUtil.DiffResult diff = diffByUrl(before, after, labelsBefore, labelsAfter,
                notesBefore, notesAfter);
        mModel = after;
        mSourceLabels = labelsAfter;
        mNotes = notesAfter;
        mAliases = aliases == null ? java.util.Collections.<String, java.util.List<String>>emptyMap()
                : new java.util.HashMap<>(aliases);
        diff.dispatchUpdatesTo(this);
        ArrayList<BookPOJO> unseen = new ArrayList<>();
        for (String url : statusUrls(after)) {
            if (!downloadCache.containsKey(url)) {
                unseen.add(byUrl(url));
            }
        }
        if (!unseen.isEmpty()) {
            preloadStatuses(unseen);
        }
    }

    /** Loads the progress and download marks of every row again (the listener may have listened or downloaded). */
    public void reloadStatuses() {
        if (mModel == null || mModel.isEmpty()) {
            return;
        }
        ArrayList<BookPOJO> all = new ArrayList<>();
        for (String url : statusUrls(mModel)) {
            all.add(byUrl(url));
        }
        preloadStatuses(all);
    }

    /** The URLs whose marks the rows show: a row's own, or those of the books it stands for. */
    private java.util.Set<String> statusUrls(java.util.List<BookPOJO> rows) {
        java.util.Set<String> urls = new java.util.LinkedHashSet<>();
        for (BookPOJO b : rows) {
            if (b.getUrl() == null) {
                continue;
            }
            java.util.List<String> alias = mAliases.get(b.getUrl());
            urls.addAll(alias != null ? alias : java.util.Collections.singletonList(b.getUrl()));
        }
        return urls;
    }

    private static BookPOJO byUrl(String url) {
        BookPOJO b = new BookPOJO();
        b.setUrl(url);
        return b;
    }

    /** The best mark among the books a row stands for: the most listened, the most downloaded. */
    private Integer best(java.util.Map<String, Integer> cache, String url) {
        java.util.List<String> alias = mAliases.get(url);
        if (alias == null) {
            return cache.get(url);
        }
        Integer best = null;
        for (String u : alias) {
            Integer v = cache.get(u);
            if (v != null && (best == null || v > best)) {
                best = v;
            }
        }
        return best;
    }

    /** Rows matched by URL; a row changes when its card, its source caption or its note does. */
    private static androidx.recyclerview.widget.DiffUtil.DiffResult diffByUrl(final ArrayList<BookPOJO> before,
            final ArrayList<BookPOJO> after, final java.util.Map<String, String> labelsBefore,
            final java.util.Map<String, String> labelsAfter, final java.util.Map<String, String> notesBefore,
            final java.util.Map<String, String> notesAfter) {
        return androidx.recyclerview.widget.DiffUtil.calculateDiff(new androidx.recyclerview.widget.DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return before.size();
            }

            @Override
            public int getNewListSize() {
                return after.size();
            }

            @Override
            public boolean areItemsTheSame(int o, int n) {
                return java.util.Objects.equals(before.get(o).getUrl(), after.get(n).getUrl());
            }

            @Override
            public boolean areContentsTheSame(int o, int n) {
                BookPOJO a = before.get(o);
                BookPOJO b = after.get(n);
                return sameCard(a, b) && java.util.Objects.equals(labelsBefore.get(a.getUrl()), labelsAfter.get(b.getUrl()))
                        && java.util.Objects.equals(notesBefore.get(a.getUrl()), notesAfter.get(b.getUrl()));
            }
        });
    }

    private static boolean sameCard(BookPOJO a, BookPOJO b) {
        return java.util.Objects.equals(a.getName(), b.getName()) && java.util.Objects.equals(a.getAutor(), b.getAutor())
                && java.util.Objects.equals(a.getArtist(), b.getArtist())
                && java.util.Objects.equals(a.getTime(), b.getTime())
                && java.util.Objects.equals(a.getGenre(), b.getGenre())
                && java.util.Objects.equals(a.getPhoto(), b.getPhoto())
                && java.util.Objects.equals(a.getSeries(), b.getSeries());
    }

    @OptIn(markerClass = UnstableApi.class)
    private void preloadStatuses(ArrayList<BookPOJO> newModel) {
        if (newModel == null || newModel.isEmpty()) {
            progressCache.clear();
            downloadCache.clear();
            return;
        }
        executor.execute(() -> {
            BooksDBModel dbModel = null;
            AudioListDBModel audioListModel = null;
            AudioDBModel audioModel = null;
            DownloadIndex downloadIndex = null;
            try {
                Context ctx = App.getInstance();
                dbModel = new BooksDBModel(ctx);
                audioListModel = new AudioListDBModel(ctx);
                audioModel = new AudioDBModel(ctx);
                downloadIndex = DownloadUtil.getDownloadManager().getDownloadIndex();
                java.util.Set<String> marked = ListenedMarks.marked(ctx);

                for (BookPOJO b : newModel) {
                    String url = b.getUrl();
                    if (url == null) continue;

                    boolean saved = dbModel.inSaved(url);

                    // the history's status filter uses the same percent
                    int progress = procent ? ListeningProgress.of(audioListModel, audioModel, url, marked) : -1;
                    progressCache.put(url, progress);

                    downloadCache.put(url, saved ? BookDownloads.of(ctx, audioListModel, downloadIndex, url)
                            : BookDownloads.NONE);
                }
            } catch (Exception e) {
                android.util.Log.e("ADAPT", "prefetch error", e);
            } finally {
                if (dbModel != null) dbModel.closeDB();
                if (audioListModel != null) audioListModel.closeDB();
                if (audioModel != null) audioModel.closeDB();
            }
            // a payload rebinds the rows in place: no cross-fade, no lost focus
            mainHandler.post(() -> {
                if (mModel != null) {
                    notifyItemRangeChanged(0, mModel.size(), STATUS_CHANGED);
                }
            });
        });
    }

    public void setListener(
            OnListItemSelectedInterface listener) {
        mListener = listener;
    }

    public void setLongListener(
            OnListItemLongSelectedInterface longListener) {
        mLongListener = longListener;
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        recyclerView.addOnAttachStateChangeListener(mWindow);
        if (recyclerView.isAttachedToWindow()) {
            EmbeddedCover.listen(mCovers);
            CustomCover.listen(mCustomCovers);
            BookNotes.listen(mBookNotes);
            SeriesNumbers.listen(mNumbers);
            ListenedMarks.addListener(recyclerView.getContext(), mMarks);
            FavoritePeople.get(recyclerView.getContext()).addListener(mFavorites);
            watch(recyclerView);
        }
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onDetachedFromRecyclerView(recyclerView);
        recyclerView.removeOnAttachStateChangeListener(mWindow);
        EmbeddedCover.unlisten(mCovers);
        CustomCover.unlisten(mCustomCovers);
        BookNotes.unlisten(mBookNotes);
        SeriesNumbers.unlisten(mNumbers);
        ListenedMarks.removeListener(recyclerView.getContext(), mMarks);
        FavoritePeople.get(recyclerView.getContext()).removeListener(mFavorites);
        watch(null);
        rows(recyclerView, false);
        if (executor != null && !executor.isShutdown()) {
            executor.shutdown();
        }
    }
}
