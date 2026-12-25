package link.intertop.audiobooks.fragment;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.ActivityCookies;
import link.intertop.audiobooks.adapter.BookReviewsAdapter;
import link.intertop.audiobooks.databinding.FragmentBookReviewsBinding;
import link.intertop.audiobooks.reviews.BookReviewPage;
import link.intertop.audiobooks.reviews.BookReviewsRepository;
import link.intertop.audiobooks.reviews.HiddenWebPageLoader;
import link.intertop.audiobooks.reviews.LivelibReviewSource;
import link.intertop.audiobooks.reviews.ReviewSettings;
import link.intertop.audiobooks.reviews.ReviewSource;
import com.google.android.material.chip.Chip;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.CompositeDisposable;
import io.reactivex.schedulers.Schedulers;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Displays external text-book reviews from LitRes, FantLab, and LiveLib with source chips and fallback.
 */
public class BookReviewsFragment extends Fragment {

    private static final String ARG_TITLE = "arg_title";
    private static final String ARG_AUTHOR = "arg_author";
    private static final String ARG_BOOK_KEY = "arg_book_key";

    private final CompositeDisposable disposables = new CompositeDisposable();
    private final Map<ReviewSource, Chip> sourceChips = new EnumMap<>(ReviewSource.class);

    private FragmentBookReviewsBinding binding;
    private BookReviewsAdapter adapter;
    private String bookTitle = "";
    private String bookAuthor = "";
    private String bookKey = "";
    private List<ReviewSource> enabledSources;
    @Nullable
    private ReviewSource currentSource;
    @Nullable
    private BookReviewPage currentPage;
    @Nullable
    private HiddenWebPageLoader hiddenLoader;
    private boolean suppressChipSelection;

    private final ActivityResultLauncher<Intent> livelibCheckLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK
                        && currentSource == ReviewSource.LIVELIB
                        && binding != null) {
                    loadSpecificSource(ReviewSource.LIVELIB, true);
                }
            });

    public static BookReviewsFragment newInstance(
            @Nullable String title,
            @Nullable String author,
            @Nullable String bookUrl) {
        BookReviewsFragment fragment = new BookReviewsFragment();
        Bundle args = new Bundle();
        args.putString(ARG_TITLE, title == null ? "" : title);
        args.putString(ARG_AUTHOR, author == null ? "" : author);
        String key = bookUrl != null && !bookUrl.isEmpty()
                ? bookUrl
                : (title == null ? "" : title) + "|" + (author == null ? "" : author);
        args.putString(ARG_BOOK_KEY, key);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle args = getArguments();
        if (args != null) {
            bookTitle = args.getString(ARG_TITLE, "");
            bookAuthor = args.getString(ARG_AUTHOR, "");
            bookKey = args.getString(ARG_BOOK_KEY, "");
        }
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentBookReviewsBinding.inflate(inflater, container, false);

        adapter = new BookReviewsAdapter();
        adapter.setOnLoadMoreListener(this::loadNextPage);

        binding.reviewsList.setLayoutManager(new LinearLayoutManager(getContext()));
        binding.reviewsList.setAdapter(adapter);
        binding.reviewsList.addItemDecoration(
                new DividerItemDecoration(binding.reviewsList.getContext(), DividerItemDecoration.VERTICAL));
        ViewCompat.setNestedScrollingEnabled(binding.reviewsList, false);

        LivelibReviewSource.loadClearance(requireContext());
        hiddenLoader = new HiddenWebPageLoader(requireContext(), binding.hiddenWebHost);
        LivelibReviewSource.setPageLoader(hiddenLoader);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        enabledSources = ReviewSettings.orderedEnabled(prefs);
        setupChips();

        binding.retryButton.setOnClickListener(v -> {
            if (currentPage != null && currentPage.blocked && currentPage.source == ReviewSource.LIVELIB) {
                livelibCheckLauncher.launch(ActivityCookies.forLivelib(requireContext(), currentPage.bookUrl));
            } else if (currentSource != null) {
                loadSpecificSource(currentSource, true);
            } else {
                loadInitialWithFallback();
            }
        });

        View.OnClickListener openSiteClick = v -> {
            if (currentPage != null && currentPage.bookUrl != null && !currentPage.bookUrl.isEmpty()) {
                openUrl(currentPage.bookUrl);
            }
        };
        binding.openSiteButton.setOnClickListener(openSiteClick);
        binding.stateOpenSiteButton.setOnClickListener(openSiteClick);

        if (enabledSources.isEmpty()) {
            showEmptyState(getString(R.string.reviews_load_error, ""), false, null);
        } else {
            loadInitialWithFallback();
        }
        return binding.getRoot();
    }

    private void setupChips() {
        binding.sourceChips.removeAllViews();
        sourceChips.clear();
        LayoutInflater inflater = LayoutInflater.from(requireContext());

        for (ReviewSource source : enabledSources) {
            Chip chip = (Chip) inflater.inflate(
                    R.layout.item_review_source_chip, binding.sourceChips, false);
            chip.setId(View.generateViewId());
            chip.setText(labelForSource(source));
            chip.setTag(source);
            binding.sourceChips.addView(chip);
            sourceChips.put(source, chip);
        }

        binding.sourceChips.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (suppressChipSelection || checkedIds.isEmpty()) {
                return;
            }
            int checkedId = checkedIds.get(0);
            for (Map.Entry<ReviewSource, Chip> entry : sourceChips.entrySet()) {
                if (entry.getValue().getId() == checkedId) {
                    if (entry.getKey() != currentSource) {
                        loadSpecificSource(entry.getKey(), false);
                    }
                    break;
                }
            }
        });
    }

    @NonNull
    private String labelForSource(@NonNull ReviewSource source) {
        switch (source) {
            case LITRES:
                return getString(R.string.review_source_litres);
            case FANTLAB:
                return getString(R.string.review_source_fantlab);
            case LIVELIB:
                return getString(R.string.review_source_livelib);
            default:
                return source.displayName;
        }
    }

    private void selectChip(@NonNull ReviewSource source) {
        Chip chip = sourceChips.get(source);
        if (chip == null) {
            return;
        }
        suppressChipSelection = true;
        chip.setChecked(true);
        suppressChipSelection = false;
    }

    private void loadInitialWithFallback() {
        if (enabledSources.isEmpty()) {
            return;
        }
        currentSource = enabledSources.get(0);
        selectChip(currentSource);
        showLoading();
        disposables.clear();
        disposables.add(BookReviewsRepository.shared()
                .loadWithFallback(bookKey, bookTitle, bookAuthor, enabledSources)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(this::renderPage, throwable -> {
                    if (binding == null) {
                        return;
                    }
                    String srcName = currentSource != null ? labelForSource(currentSource) : "";
                    showEmptyState(getString(R.string.reviews_load_error, srcName), true, null);
                }));
    }

    private void loadSpecificSource(@NonNull ReviewSource source, boolean forceRefresh) {
        currentSource = source;
        selectChip(source);
        showLoading();
        disposables.clear();
        disposables.add(BookReviewsRepository.shared()
                .loadSource(bookKey, bookTitle, bookAuthor, source, forceRefresh)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(this::renderPage, throwable -> {
                    if (binding == null) {
                        return;
                    }
                    showEmptyState(getString(R.string.reviews_load_error, labelForSource(source)), true, null);
                }));
    }

    private void loadNextPage() {
        if (currentPage == null || currentPage.nextPageToken == null) {
            return;
        }
        adapter.setLoadingMore(true);
        disposables.add(BookReviewsRepository.shared()
                .loadNextPage(bookKey, currentPage)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(nextPage -> {
                    if (binding == null) {
                        return;
                    }
                    if (!nextPage.isSuccess()) {
                        adapter.setLoadingMore(false);
                        return;
                    }
                    currentPage = nextPage;
                    adapter.setReviews(nextPage.reviews, nextPage.nextPageToken != null);
                }, throwable -> {
                    if (binding != null) {
                        adapter.setLoadingMore(false);
                    }
                }));
    }

    private void showLoading() {
        binding.progressBar.setVisibility(View.VISIBLE);
        binding.reviewsList.setVisibility(View.GONE);
        binding.stateContainer.setVisibility(View.GONE);
        binding.matchHeader.setVisibility(View.GONE);
        binding.headerDivider.setVisibility(View.GONE);
    }

    private void renderPage(@NonNull BookReviewPage page) {
        if (binding == null) {
            return;
        }
        currentPage = page;
        currentSource = page.source;
        selectChip(page.source);
        binding.progressBar.setVisibility(View.GONE);

        String sourceName = labelForSource(page.source);
        if (page.blocked) {
            int buttonText = page.source == ReviewSource.LIVELIB
                    ? R.string.reviews_pass_check : R.string.try_again;
            showEmptyState(getString(R.string.reviews_blocked, sourceName), true, buttonText, page.bookUrl);
            return;
        }
        if (page.notFound) {
            showEmptyState(getString(R.string.reviews_not_found, sourceName), true, page.bookUrl);
            return;
        }
        if (!page.isSuccess()) {
            showEmptyState(getString(R.string.reviews_load_error, sourceName), true, page.bookUrl);
            return;
        }

        bindMatchHeader(page);
        if (page.reviews.isEmpty()) {
            binding.reviewsList.setVisibility(View.GONE);
            binding.stateContainer.setVisibility(View.VISIBLE);
            binding.stateText.setText(getString(R.string.reviews_empty, sourceName));
            binding.retryButton.setVisibility(View.GONE);
            binding.stateOpenSiteButton.setVisibility(
                    page.bookUrl != null && !page.bookUrl.isEmpty() ? View.VISIBLE : View.GONE);
            return;
        }

        binding.stateContainer.setVisibility(View.GONE);
        binding.reviewsList.setVisibility(View.VISIBLE);
        adapter.setReviews(page.reviews, page.nextPageToken != null);
    }

    private void bindMatchHeader(@NonNull BookReviewPage page) {
        boolean hasMatchedTitle = page.matchedTitle != null && !page.matchedTitle.isEmpty();
        boolean hasUrl = page.bookUrl != null && !page.bookUrl.isEmpty();
        if (!hasMatchedTitle && !hasUrl && page.bookRating == null) {
            binding.matchHeader.setVisibility(View.GONE);
            binding.headerDivider.setVisibility(View.GONE);
            return;
        }
        binding.matchHeader.setVisibility(View.VISIBLE);
        binding.headerDivider.setVisibility(View.VISIBLE);

        if (hasMatchedTitle) {
            if (page.matchedAuthor != null && !page.matchedAuthor.isEmpty()) {
                binding.matchedBookText.setText(getString(
                        R.string.reviews_matched_book, page.matchedTitle, page.matchedAuthor));
            } else {
                binding.matchedBookText.setText(getString(
                        R.string.reviews_matched_title_only, page.matchedTitle));
            }
            binding.matchedBookText.setVisibility(View.VISIBLE);
        } else {
            binding.matchedBookText.setVisibility(View.GONE);
        }

        if (page.bookRating != null && page.bookRating > 0) {
            binding.matchedRatingText.setVisibility(View.VISIBLE);
            if (page.ratingsCount > 0) {
                binding.matchedRatingText.setText(getString(
                        R.string.reviews_rating_with_count,
                        page.bookRating,
                        page.ratingScale,
                        page.ratingsCount));
            } else {
                binding.matchedRatingText.setText(getString(
                        R.string.reviews_rating_simple,
                        page.bookRating,
                        page.ratingScale));
            }
        } else {
            binding.matchedRatingText.setVisibility(View.GONE);
        }

        binding.openSiteButton.setVisibility(hasUrl ? View.VISIBLE : View.GONE);
    }

    private void showEmptyState(@NonNull String message, boolean showRetry, @Nullable String fallbackUrl) {
        showEmptyState(message, showRetry, R.string.try_again, fallbackUrl);
    }

    private void showEmptyState(
            @NonNull String message,
            boolean showRetry,
            int retryButtonTextRes,
            @Nullable String fallbackUrl) {
        binding.progressBar.setVisibility(View.GONE);
        binding.reviewsList.setVisibility(View.GONE);
        binding.matchHeader.setVisibility(View.GONE);
        binding.headerDivider.setVisibility(View.GONE);
        binding.stateContainer.setVisibility(View.VISIBLE);
        binding.stateText.setText(message);
        binding.retryButton.setText(retryButtonTextRes);
        binding.retryButton.setVisibility(showRetry ? View.VISIBLE : View.GONE);
        binding.stateOpenSiteButton.setVisibility(
                fallbackUrl != null && !fallbackUrl.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void openUrl(@NonNull String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException ignored) {
            // No browser installed.
        }
    }

    @Override
    public void onDestroyView() {
        disposables.clear();
        if (hiddenLoader != null) {
            if (LivelibReviewSource.pageLoader() == hiddenLoader) {
                LivelibReviewSource.setPageLoader(null);
            }
            hiddenLoader.destroy();
            hiddenLoader = null;
        }
        sourceChips.clear();
        adapter = null;
        binding = null;
        super.onDestroyView();
    }
}
