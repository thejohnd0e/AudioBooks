package link.intertop.audiobooks.adapter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.color.MaterialColors;
import link.intertop.audiobooks.FontScale;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.NarratorActivity;
import link.intertop.audiobooks.presenter.FavoritePeoplePresenter.Row;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.util.RussianResources;
import java.util.ArrayList;
import java.util.List;

/** The rows of Избранное → Авторы / Чтецы: the name and what the library knows of the person; no star (all are). */
public class FavoritePeopleAdapter extends RecyclerView.Adapter<FavoritePeopleAdapter.Holder> {

    public interface Listener {
        void onRow(@NonNull Row row, boolean longClick);
    }

    private final List<Row> mRows = new ArrayList<>();
    @Nullable
    private Listener mListener;

    public void setListener(@Nullable Listener listener) {
        mListener = listener;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setItems(@NonNull List<Row> rows) {
        mRows.clear();
        mRows.addAll(rows);
        notifyDataSetChanged();
    }

    @Nullable
    public Row getItem(int position) {
        return position >= 0 && position < mRows.size() ? mRows.get(position) : null;
    }

    /** "Акнига, Книга в ухе · 3 книги в избранном": the sites known for the person and their favourite books. */
    @NonNull
    public static String describe(@NonNull Context context, @NonNull Row row) {
        StringBuilder out = new StringBuilder();
        for (Provider p : row.sites) {
            out.append(out.length() > 0 ? ", " : "").append(p.title);
        }
        String books = row.books > 0
                ? RussianResources.of(context).getQuantityString(R.plurals.favorite_people_books, row.books, row.books)
                : context.getString(R.string.favorite_people_no_books);
        String described = out.length() > 0 ? out.append(" · ").append(books).toString() : books;
        String fresh = fresh(context, row);
        return fresh == null ? described : described + " · " + fresh;
    }

    /** «2 новые»: the person's new books not opened yet, or null for none. */
    @Nullable
    static String fresh(@NonNull Context context, @NonNull Row row) {
        return row.fresh > 0
                ? RussianResources.of(context).getQuantityString(R.plurals.favorite_people_new, row.fresh, row.fresh)
                : null;
    }

    /** The description with the news marked: an accent dot and colour; read without the dot. */
    @NonNull
    static CharSequence shown(@NonNull Context context, @NonNull Row row) {
        String described = describe(context, row);
        String fresh = fresh(context, row);
        if (fresh == null) {
            return described;
        }
        int at = described.length() - fresh.length();
        SpannableStringBuilder out = new SpannableStringBuilder(described.substring(0, at)).append("● ");
        int from = out.length() - 2;
        out.append(fresh);
        out.setSpan(new ForegroundColorSpan(MaterialColors.getColor(context, R.attr.colorAccentPrimary, 0)), from,
                out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return out;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View row = LayoutInflater.from(parent.getContext()).inflate(R.layout.genre_recycler_item, parent, false);
        FontScale.grow(row);
        return new Holder(row);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Row row = mRows.get(position);
        holder.name.setText(row.person.name);
        Context context = holder.itemView.getContext();
        holder.desc.setText(shown(context, row));
        holder.desc.setContentDescription(describe(context, row));
        holder.card.setVisibility(row.card == null ? View.GONE : View.VISIBLE);
    }

    @Override
    public int getItemCount() {
        return mRows.size();
    }

    class Holder extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView desc;
        /** A reader's narrator card on fantlab.ru, as in the readers list (GenreListAddapter). */
        final View card;

        Holder(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.name);
            desc = itemView.findViewById(R.id.desc);
            card = itemView.findViewById(R.id.card);
            itemView.findViewById(R.id.reting).setVisibility(View.GONE);
            itemView.setOnClickListener(v -> click(false));
            itemView.setOnLongClickListener(v -> click(true));
            card.setOnClickListener(v -> {
                Row row = getItem(getBindingAdapterPosition());
                if (row != null && row.card != null) {
                    NarratorActivity.start(v.getContext(), row.person.name, row.card);
                }
            });
            // TV: the row keeps focus, so D-pad right moves it to the card and left back
            itemView.setOnKeyListener((v, keyCode, event) -> keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                    && event.getAction() == KeyEvent.ACTION_DOWN && card.getVisibility() == View.VISIBLE
                    && card.requestFocus());
            card.setOnKeyListener((v, keyCode, event) -> keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                    && event.getAction() == KeyEvent.ACTION_DOWN && itemView.requestFocus());
        }

        private boolean click(boolean longClick) {
            Row row = getItem(getBindingAdapterPosition());
            if (row != null && mListener != null) {
                mListener.onRow(row, longClick);
            }
            return true;
        }
    }
}
