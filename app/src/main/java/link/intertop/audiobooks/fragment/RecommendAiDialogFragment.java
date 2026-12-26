package link.intertop.audiobooks.fragment;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.databinding.DialogRecommendAiBinding;
import link.intertop.audiobooks.dialogs.PaletteDialogBuilder;
import link.intertop.audiobooks.model.Shelves;
import link.intertop.audiobooks.util.AskAi;
import link.intertop.audiobooks.util.RecommendAi;
import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Dialog for selecting books from Favorites and Finished lists to ask an AI service what to listen to or read next, or
 * books of one shelf ({@link Shelves}) to ask what else to put on it.
 */
public class RecommendAiDialogFragment extends DialogFragment {

    public static final String TAG = "recommend_ai";
    private static final String ARG_SHELF = "shelf", ARG_SHELF_NAME = "shelf_name";

    private DialogRecommendAiBinding binding;
    private BookAdapter adapter;
    private List<RecommendAi.Item> allItems = Collections.emptyList();
    private List<RecommendAi.Item> visibleItems = Collections.emptyList();
    private final Set<String> uncheckedKeys = new HashSet<>();
    private boolean useFavorites;
    private boolean useFinished;
    private boolean loaded;
    private boolean updatingChips;
    @Nullable
    private Disposable mLoad;

    public static void show(@NonNull FragmentManager fm) {
        if (fm.isStateSaved() || fm.findFragmentByTag(TAG) != null) {
            return;
        }
        new RecommendAiDialogFragment().show(fm, TAG);
    }

    /** «AI: что ещё добавить на полку»: only the books of {@code shelf}. */
    public static void show(@NonNull FragmentManager fm, @NonNull Shelves.Shelf shelf) {
        if (fm.isStateSaved() || fm.findFragmentByTag(TAG) != null) {
            return;
        }
        Bundle args = new Bundle();
        args.putString(ARG_SHELF, shelf.id);
        args.putString(ARG_SHELF_NAME, shelf.name);
        RecommendAiDialogFragment dialog = new RecommendAiDialogFragment();
        dialog.setArguments(args);
        dialog.show(fm, TAG);
    }

    /** The shelf asked about: its id or its name; null when it is the whole library. */
    @Nullable
    private String shelf(@NonNull String arg) {
        return getArguments() == null ? null : getArguments().getString(arg);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Context context = requireContext();

        binding = DialogRecommendAiBinding.inflate(LayoutInflater.from(context));
        adapter = new BookAdapter();
        binding.recommendList.setLayoutManager(new LinearLayoutManager(context));
        binding.recommendList.setAdapter(adapter);

        binding.chipFavorites.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingChips) {
                return;
            }
            useFavorites = isChecked;
            refreshVisible();
        });
        binding.chipFinished.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingChips) {
                return;
            }
            useFinished = isChecked;
            refreshVisible();
        });
        binding.recommendToggleAll.setOnClickListener(v -> toggleAllVisible());

        String shelfName = shelf(ARG_SHELF_NAME);
        if (shelfName != null) {
            binding.recommendSources.setVisibility(View.GONE); // one source
            binding.recommendNote.setText(R.string.recommend_ai_shelf_note);
            binding.recommendEmpty.setText(R.string.recommend_ai_shelf_empty);
        }
        if (!RecommendAi.avoid(context).isEmpty()) {
            binding.recommendNote.append(" " + getString(R.string.recommend_ai_hidden_note));
        }

        AlertDialog dialog = new PaletteDialogBuilder(context)
                .setTitle(shelfName == null ? getString(R.string.recommend_ai_title)
                        : getString(R.string.recommend_ai_shelf_title, shelfName))
                .setView(binding.getRoot())
                .setPositiveButton(R.string.recommend_ai_ask_service, (d, which) -> sendPrompt())
                .setNegativeButton(R.string.cancel, null)
                .create();

        startLoad(context.getApplicationContext());
        return dialog;
    }

    @Override
    public void onStart() {
        super.onStart();
        updateAskButton();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
        adapter = null;
    }

    @Override
    public void onDestroy() {
        if (mLoad != null) {
            mLoad.dispose();
            mLoad = null;
        }
        super.onDestroy();
    }

    private void startLoad(@NonNull Context appContext) {
        if (mLoad != null) {
            mLoad.dispose();
        }
        String shelf = shelf(ARG_SHELF);
        mLoad = Single.fromCallable(() -> shelf == null ? RecommendAi.loadFromLibrary(appContext)
                        : RecommendAi.loadFromShelf(appContext, shelf))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(this::onLoaded, e -> onLoadError());
    }

    private void onLoaded(@NonNull List<RecommendAi.Item> items) {
        if (binding == null || !isAdded()) {
            return;
        }
        loaded = true;
        allItems = items;
        binding.recommendProgress.setVisibility(View.GONE);
        if (allItems.isEmpty()) {
            binding.recommendEmpty.setVisibility(View.VISIBLE);
            binding.recommendContent.setVisibility(View.GONE);
            updateAskButton();
            return;
        }

        int favCount = 0;
        int finCount = 0;
        for (RecommendAi.Item item : allItems) {
            if (item.inFavorite) {
                favCount++;
            }
            if (item.inFinished) {
                finCount++;
            }
        }

        boolean[] defaults = RecommendAi.defaultSources(allItems);
        useFavorites = defaults[0];
        useFinished = defaults[1];

        binding.chipFavorites.setText(getString(R.string.recommend_ai_source_favorites, favCount));
        binding.chipFinished.setText(getString(R.string.recommend_ai_source_finished, finCount));
        binding.chipFavorites.setEnabled(favCount > 0);
        binding.chipFinished.setEnabled(finCount > 0);

        updatingChips = true;
        binding.chipFavorites.setChecked(useFavorites);
        binding.chipFinished.setChecked(useFinished);
        updatingChips = false;

        binding.recommendEmpty.setVisibility(View.GONE);
        binding.recommendContent.setVisibility(View.VISIBLE);
        PaletteBinder.bindView(binding.recommendContent, requireContext());
        refreshVisible();
    }

    private void onLoadError() {
        if (binding == null || !isAdded()) {
            return;
        }
        loaded = true;
        allItems = Collections.emptyList();
        binding.recommendProgress.setVisibility(View.GONE);
        binding.recommendEmpty.setVisibility(View.VISIBLE);
        binding.recommendContent.setVisibility(View.GONE);
        updateAskButton();
    }

    private void refreshVisible() {
        if (binding == null || adapter == null) {
            return;
        }
        visibleItems = RecommendAi.visible(allItems, useFavorites, useFinished);
        adapter.setItems(visibleItems);
        updateSelectionUi();
    }

    private void toggleAllVisible() {
        if (visibleItems.isEmpty() || adapter == null) {
            return;
        }
        boolean anyChecked = selectedCount() > 0;
        if (anyChecked) {
            for (RecommendAi.Item item : visibleItems) {
                uncheckedKeys.add(item.key);
            }
        } else {
            for (RecommendAi.Item item : visibleItems) {
                uncheckedKeys.remove(item.key);
            }
        }
        adapter.refreshChecks();
        updateSelectionUi();
    }

    private int selectedCount() {
        int count = 0;
        for (RecommendAi.Item item : visibleItems) {
            if (!uncheckedKeys.contains(item.key)) {
                count++;
            }
        }
        return count;
    }

    private void updateSelectionUi() {
        if (binding == null || !isAdded()) {
            return;
        }
        int selected = selectedCount();
        int total = visibleItems.size();
        binding.recommendCount.setText(getString(R.string.recommend_ai_selected_count, selected, total));
        binding.recommendToggleAll.setVisibility(total > 0 ? View.VISIBLE : View.GONE);
        binding.recommendToggleAll.setText(selected > 0
                ? R.string.recommend_ai_clear_all : R.string.recommend_ai_select_all);
        updateAskButton();
    }

    private void updateAskButton() {
        Dialog dialog = getDialog();
        if (dialog instanceof AlertDialog) {
            Button positive = ((AlertDialog) dialog).getButton(AlertDialog.BUTTON_POSITIVE);
            if (positive != null) {
                positive.setEnabled(loaded && selectedCount() > 0);
            }
        }
    }

    private void sendPrompt() {
        Activity activity = getActivity();
        if (activity == null) {
            return;
        }
        List<RecommendAi.Item> selected = new ArrayList<>();
        for (RecommendAi.Item item : visibleItems) {
            if (!uncheckedKeys.contains(item.key)) {
                selected.add(item);
            }
        }
        String shelfName = shelf(ARG_SHELF_NAME);
        String prompt = shelfName != null ? RecommendAi.buildShelfPrompt(shelfName, selected)
                : RecommendAi.buildPrompt(selected, useFavorites, useFinished);
        if (prompt.isEmpty()) {
            return;
        }
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        AskAi.askRecommendation(activity, prefs, prompt + RecommendAi.avoid(activity));
    }

    private final class BookAdapter extends RecyclerView.Adapter<BookAdapter.Holder> {

        private List<RecommendAi.Item> items = Collections.emptyList();

        @SuppressLint("NotifyDataSetChanged")
        void setItems(@NonNull List<RecommendAi.Item> newItems) {
            items = newItems;
            notifyDataSetChanged();
        }

        @SuppressLint("NotifyDataSetChanged")
        void refreshChecks() {
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View row = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_recommend_ai_book, parent, false);
            return new Holder(row);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            RecommendAi.Item item = items.get(position);
            holder.bind(item);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            private final CheckBox check;
            private final TextView title;
            private final TextView meta;

            Holder(@NonNull View itemView) {
                super(itemView);
                check = itemView.findViewById(R.id.bookCheck);
                title = itemView.findViewById(R.id.bookTitle);
                meta = itemView.findViewById(R.id.bookMeta);
                itemView.setOnClickListener(v -> {
                    int pos = getBindingAdapterPosition();
                    if (pos == RecyclerView.NO_POSITION) {
                        return;
                    }
                    RecommendAi.Item item = items.get(pos);
                    if (!uncheckedKeys.add(item.key)) {
                        uncheckedKeys.remove(item.key);
                    }
                    check.setChecked(!uncheckedKeys.contains(item.key));
                    updateSelectionUi();
                });
            }

            void bind(@NonNull RecommendAi.Item item) {
                check.setChecked(!uncheckedKeys.contains(item.key));
                title.setText(item.title);
                if (shelf(ARG_SHELF) != null) { // all of one list: nothing to tell apart
                    meta.setText(item.author);
                    meta.setVisibility(item.author.isEmpty() ? View.GONE : View.VISIBLE);
                    return;
                }
                boolean showFav = useFavorites && item.inFavorite;
                boolean showFin = useFinished && item.inFinished;
                Context ctx = itemView.getContext();
                String tag;
                if (showFav && showFin) {
                    tag = ctx.getString(R.string.recommend_ai_tag_favorite) + " · "
                            + ctx.getString(R.string.recommend_ai_tag_finished);
                } else if (showFav) {
                    tag = ctx.getString(R.string.recommend_ai_tag_favorite);
                } else {
                    tag = ctx.getString(R.string.recommend_ai_tag_finished);
                }
                meta.setText(item.author.isEmpty() ? tag : item.author + " · " + tag);
            }
        }
    }
}
