package link.intertop.audiobooks.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.reviews.BookReview;
import com.google.android.material.button.MaterialButton;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Displays external text-book reviews with expandable long bodies and a "Load more" footer.
 */
public class BookReviewsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_REVIEW = 0;
    private static final int TYPE_FOOTER = 1;
    private static final int COLLAPSED_MAX_LINES = 8;

    public interface OnLoadMoreListener {
        void onLoadMore();
    }

    private final List<BookReview> items = new ArrayList<>();
    private final Set<Integer> expandedPositions = new HashSet<>();
    private boolean hasMore;
    private boolean loadingMore;
    private OnLoadMoreListener loadMoreListener;

    public void setOnLoadMoreListener(OnLoadMoreListener listener) {
        this.loadMoreListener = listener;
    }

    public void setReviews(@NonNull List<BookReview> reviews, boolean hasMore) {
        items.clear();
        items.addAll(reviews);
        expandedPositions.clear();
        this.hasMore = hasMore;
        this.loadingMore = false;
        notifyDataSetChanged();
    }

    public void setLoadingMore(boolean loadingMore) {
        if (this.loadingMore == loadingMore) {
            return;
        }
        this.loadingMore = loadingMore;
        if (hasMore) {
            notifyItemChanged(items.size());
        }
    }

    @Override
    public int getItemViewType(int position) {
        return position < items.size() ? TYPE_REVIEW : TYPE_FOOTER;
    }

    @Override
    public int getItemCount() {
        return items.size() + (hasMore ? 1 : 0);
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_FOOTER) {
            View view = inflater.inflate(R.layout.item_book_reviews_footer, parent, false);
            return new FooterHolder(view);
        }
        View view = inflater.inflate(R.layout.item_book_review, parent, false);
        return new ReviewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof FooterHolder) {
            FooterHolder fh = (FooterHolder) holder;
            fh.loadMoreButton.setVisibility(loadingMore ? View.INVISIBLE : View.VISIBLE);
            fh.loadMoreProgress.setVisibility(loadingMore ? View.VISIBLE : View.GONE);
            fh.loadMoreButton.setOnClickListener(v -> {
                if (!loadingMore && loadMoreListener != null) {
                    loadMoreListener.onLoadMore();
                }
            });
            return;
        }

        ReviewHolder rh = (ReviewHolder) holder;
        BookReview review = items.get(position);
        Context context = rh.itemView.getContext();

        rh.author.setText(review.author);
        if (review.date.isEmpty()) {
            rh.dateSeparator.setVisibility(View.GONE);
            rh.date.setVisibility(View.GONE);
        } else {
            rh.dateSeparator.setVisibility(View.VISIBLE);
            rh.date.setVisibility(View.VISIBLE);
            rh.date.setText(review.date);
        }

        if (review.rating != null && review.rating > 0) {
            rh.rating.setVisibility(View.VISIBLE);
            rh.rating.setText(context.getString(
                    R.string.reviews_review_rating,
                    formatMark(review.rating),
                    review.ratingScale));
        } else {
            rh.rating.setVisibility(View.GONE);
        }

        if (review.title != null && !review.title.isEmpty()) {
            rh.title.setVisibility(View.VISIBLE);
            rh.title.setText(review.title);
        } else {
            rh.title.setVisibility(View.GONE);
        }

        boolean expanded = expandedPositions.contains(position);
        rh.text.setMaxLines(expanded ? Integer.MAX_VALUE : COLLAPSED_MAX_LINES);
        rh.text.setText(review.text);
        rh.readMore.setVisibility(View.GONE);

        rh.text.post(() -> {
            if (rh.getBindingAdapterPosition() != position) {
                return;
            }
            boolean isExpanded = expandedPositions.contains(position);
            int lines = rh.text.getLineCount();
            boolean truncated = lines > COLLAPSED_MAX_LINES
                    || (lines == COLLAPSED_MAX_LINES && rh.text.getLayout() != null
                    && rh.text.getLayout().getEllipsisCount(COLLAPSED_MAX_LINES - 1) > 0);
            if (isExpanded || truncated) {
                rh.readMore.setVisibility(View.VISIBLE);
                rh.readMore.setText(isExpanded ? R.string.show_less : R.string.show_more);
            } else {
                rh.readMore.setVisibility(View.GONE);
            }
        });

        View.OnClickListener toggleListener = v -> {
            int adapterPos = rh.getBindingAdapterPosition();
            if (adapterPos == RecyclerView.NO_POSITION) {
                return;
            }
            if (expandedPositions.contains(adapterPos)) {
                expandedPositions.remove(adapterPos);
            } else {
                expandedPositions.add(adapterPos);
            }
            notifyItemChanged(adapterPos);
        };
        rh.readMore.setOnClickListener(toggleListener);
    }

    @NonNull
    static String formatMark(double mark) {
        if (Math.abs(mark - Math.rint(mark)) < 0.05) {
            return String.format(Locale.US, "%.0f", mark);
        }
        return String.format(Locale.US, "%.1f", mark);
    }

    static final class ReviewHolder extends RecyclerView.ViewHolder {
        final TextView author;
        final TextView dateSeparator;
        final TextView date;
        final TextView rating;
        final TextView title;
        final TextView text;
        final TextView readMore;

        ReviewHolder(@NonNull View itemView) {
            super(itemView);
            author = itemView.findViewById(R.id.reviewAuthor);
            dateSeparator = itemView.findViewById(R.id.dateSeparator);
            date = itemView.findViewById(R.id.reviewDate);
            rating = itemView.findViewById(R.id.reviewRating);
            title = itemView.findViewById(R.id.reviewTitle);
            text = itemView.findViewById(R.id.reviewText);
            readMore = itemView.findViewById(R.id.readMore);
        }
    }

    static final class FooterHolder extends RecyclerView.ViewHolder {
        final MaterialButton loadMoreButton;
        final ProgressBar loadMoreProgress;

        FooterHolder(@NonNull View itemView) {
            super(itemView);
            loadMoreButton = itemView.findViewById(R.id.loadMoreButton);
            loadMoreProgress = itemView.findViewById(R.id.loadMoreProgress);
        }
    }
}
