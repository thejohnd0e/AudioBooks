package link.intertop.audiobooks.fragment;

import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.CoverWebActivity;
import link.intertop.audiobooks.model.CoverSearch;
import link.intertop.audiobooks.model.WebCovers;
import link.intertop.audiobooks.policy.CustomCover;
import link.intertop.audiobooks.pojo.BookPOJO;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.squareup.picasso.Callback;
import com.squareup.picasso.Picasso;
import io.reactivex.Completable;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * «Сменить обложку»: the covers of the book on the other sites as they come ({@link CoverSearch}), a tap puts one in
 * place of the book's ({@link CustomCover}); or one found in the internet ({@link CoverWebActivity}); or a picture of
 * the device; or the way back to the site's own.
 */
public class CoverSheet extends BottomSheetDialogFragment {

    public static final String TAG = "CoverSheet";
    private static final String ARG_URL = "url";
    private static final String ARG_NAME = "name";
    private static final String ARG_AUTHOR = "author";
    private static final int CELL_DP = 116;

    @NonNull
    public static CoverSheet newInstance(@NonNull BookPOJO book) {
        CoverSheet sheet = new CoverSheet();
        Bundle args = new Bundle();
        args.putString(ARG_URL, book.getUrl());
        args.putString(ARG_NAME, book.getName());
        args.putString(ARG_AUTHOR, book.getAutor());
        sheet.setArguments(args);
        return sheet;
    }

    /** The search and the saving live through a turn of the screen. */
    public static final class State extends ViewModel {

        final List<CoverSearch.Found> covers = new ArrayList<>();
        private final Set<String> seen = new HashSet<>();
        /** Bumped on every change: covers came, the search ended, a saving began or ended. */
        final MutableLiveData<Integer> changed = new MutableLiveData<>(0);
        boolean searching;
        boolean saving;
        boolean saved;
        boolean failed;
        private Disposable search;

        void search(@NonNull BookPOJO book) {
            if (search != null) {
                return;
            }
            searching = true;
            search = CoverSearch.find(book).observeOn(AndroidSchedulers.mainThread()).subscribe(found -> {
                for (CoverSearch.Found cover : found) {
                    if (seen.add(cover.url)) {
                        covers.add(cover);
                    }
                }
                tell();
            }, e -> {
                Log.w(TAG, "cover search", e);
                searching = false;
                tell();
            }, () -> {
                searching = false;
                tell();
            });
        }

        /** Saves a choice; it goes on when the sheet is closed meanwhile. */
        void save(@NonNull io.reactivex.functions.Action choice) {
            if (saving) {
                return;
            }
            saving = true;
            tell();
            Disposable ignored = Completable.fromAction(choice).subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread()).subscribe(() -> {
                        saving = false;
                        saved = true;
                        tell();
                    }, e -> {
                        Log.w(TAG, "cover not saved", e);
                        saving = false;
                        failed = true;
                        tell();
                    });
        }

        void tell() {
            changed.setValue(changed.getValue() == null ? 1 : changed.getValue() + 1);
        }

        @Override
        protected void onCleared() {
            if (search != null) {
                search.dispose();
            }
        }
    }

    private State mState;
    private String mBookUrl = "";
    private RecyclerView mList;
    private Adapter mAdapter;
    private TextView mStatus;
    private View mProgress;
    private View mWeb;
    private View mGallery;
    private View mReset;

    private final ActivityResultLauncher<PickVisualMediaRequest> mPick = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(), this::picked);
    private final ActivityResultLauncher<String> mFind = registerForActivityResult(new CoverWebActivity.Pick(),
            this::found);

    @Override
    public int getTheme() {
        return R.style.ThemeOverlay_App_SourceSheet;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mState = new ViewModelProvider(this).get(State.class);
        Bundle args = requireArguments();
        mBookUrl = args.getString(ARG_URL, "");
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.sheet_cover, container, false);
        mStatus = view.findViewById(R.id.coverStatus);
        mProgress = view.findViewById(R.id.coverProgress);
        mWeb = view.findViewById(R.id.coverWebSearch);
        mWeb.setOnClickListener(v -> mFind.launch(WebCovers.query(requireArguments().getString(ARG_AUTHOR),
                requireArguments().getString(ARG_NAME))));
        mGallery = view.findViewById(R.id.coverGallery);
        mGallery.setOnClickListener(v -> {
            try {
                mPick.launch(new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
            } catch (android.content.ActivityNotFoundException e) {
                toast(R.string.cover_failed);
            }
        });
        mReset = view.findViewById(R.id.coverReset);
        mReset.setVisibility(CustomCover.isSet(mBookUrl) ? View.VISIBLE : View.GONE);
        mReset.setOnClickListener(v -> {
            CustomCover.reset(mBookUrl);
            toast(R.string.cover_restored);
            dismiss();
        });
        RecyclerView list = view.findViewById(R.id.coverList);
        mList = list;
        GridLayoutManager grid = new GridLayoutManager(requireContext(), 3);
        list.setLayoutManager(grid);
        float cell = CELL_DP * getResources().getDisplayMetrics().density;
        // the sheet is narrower than a tablet's screen: as many columns as its own width holds
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int columns = Math.max(2, (int) ((r - l) / cell));
            if (r > l && columns != grid.getSpanCount()) {
                v.post(() -> grid.setSpanCount(columns));
            }
        });
        mAdapter = new Adapter();
        list.setAdapter(mAdapter);

        BookPOJO book = new BookPOJO();
        book.setUrl(mBookUrl);
        String name = requireArguments().getString(ARG_NAME);
        String author = requireArguments().getString(ARG_AUTHOR);
        book.setName(name == null ? "" : name);
        if (author != null) {
            book.setAutor(author);
        }
        if (name != null && !name.trim().isEmpty()) {
            mState.search(book);
        }
        mState.changed.observe(getViewLifecycleOwner(), n -> show());
        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() instanceof BottomSheetDialog) {
            ((BottomSheetDialog) getDialog()).getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        }
    }

    @Override
    public void onDestroyView() {
        mList.setAdapter(null); // recycles the cells: their loads would hold the closed sheet
        mList = null;
        mAdapter = null;
        mStatus = null;
        mProgress = null;
        mWeb = null;
        mGallery = null;
        mReset = null;
        super.onDestroyView();
    }

    private void show() {
        if (mState.saved) {
            toast(R.string.cover_changed);
            dismissAllowingStateLoss();
            return;
        }
        if (mState.failed) {
            mState.failed = false;
            toast(R.string.cover_failed);
        }
        mAdapter.take(mState.covers);
        mProgress.setVisibility(mState.saving || mState.searching ? View.VISIBLE : View.INVISIBLE);
        mStatus.setText(mState.saving ? R.string.cover_saving : !mState.covers.isEmpty() ? R.string.cover_choose
                : mState.searching ? R.string.cover_searching : R.string.cover_none);
        mWeb.setEnabled(!mState.saving);
        mGallery.setEnabled(!mState.saving);
        mReset.setEnabled(!mState.saving);
    }

    private void picked(@Nullable Uri picture) {
        if (picture != null) {
            String url = mBookUrl;
            mState.save(() -> CustomCover.choose(App.getInstance(), url, picture));
        }
    }

    private void found(@Nullable String picture) {
        if (picture != null) {
            String url = mBookUrl;
            mState.save(() -> CustomCover.choose(App.getInstance(), url, picture));
        }
    }

    private void toast(@StringRes int text) {
        Toast.makeText(requireContext().getApplicationContext(), text, Toast.LENGTH_SHORT).show();
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {

        private final List<CoverSearch.Found> mShown = new ArrayList<>();

        /** The search only adds covers at the end, and {@link #drop} takes dead ones out of both lists. */
        void take(List<CoverSearch.Found> covers) {
            int had = mShown.size();
            if (covers.size() > had) {
                mShown.addAll(covers.subList(had, covers.size()));
                notifyItemRangeInserted(had, covers.size() - had);
            }
        }

        /** The picture does not load: no use offering it. */
        void drop(CoverSearch.Found cover) {
            int at = mShown.indexOf(cover);
            if (at >= 0) {
                mShown.remove(at);
                mState.covers.remove(cover);
                notifyItemRemoved(at);
                show();
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_cover, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            CoverSearch.Found cover = mShown.get(position);
            holder.site.setText(cover.site.title);
            holder.itemView.setContentDescription(getString(R.string.cover_from, cover.site.title));
            String url = mBookUrl;
            holder.itemView.setOnClickListener(
                    v -> mState.save(() -> CustomCover.choose(App.getInstance(), url, cover.url)));
            Picasso.get().load(cover.url).fit().centerInside().into(holder.cover, new Callback.EmptyCallback() {
                @Override
                public void onError(Exception e) {
                    holder.itemView.post(() -> {
                        if (getView() != null) {
                            drop(cover);
                        }
                    });
                }
            });
        }

        @Override
        public void onViewRecycled(@NonNull Holder holder) {
            Picasso.get().cancelRequest(holder.cover);
            holder.cover.setImageDrawable(null);
        }

        @Override
        public int getItemCount() {
            return mShown.size();
        }
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final ImageView cover;
        final TextView site;

        Holder(@NonNull View view) {
            super(view);
            cover = view.findViewById(R.id.cover);
            site = view.findViewById(R.id.site);
        }
    }
}
