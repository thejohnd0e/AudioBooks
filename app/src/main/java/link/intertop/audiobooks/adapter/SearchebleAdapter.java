package link.intertop.audiobooks.adapter;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.fragment.SourceTexts;
import link.intertop.audiobooks.pojo.SearchebleArrayPOJO;
import java.util.ArrayList;

/** @noinspection ClassEscapesDefinedScope*/
public class SearchebleAdapter extends RecyclerView.Adapter<SearchebleAdapter.MyHolder> {

    private ArrayList<SearchebleArrayPOJO> mModel;
    /** Authors or readers, not series. */
    private final boolean mPeople;

    private SearchebleAdapter.OnListItemSelectedInterface mListener;

    public void setListener(
            SearchebleAdapter.OnListItemSelectedInterface listener) {
        mListener = listener;
    }

    /** Shows {@code newModel}; the same plates again (every search update brings them) leave the row as it is. */
    @SuppressLint("NotifyDataSetChanged")
    public SearchebleAdapter(boolean people) {
        mPeople = people;
    }

    public void setItem(ArrayList<SearchebleArrayPOJO> newModel) {
        ArrayList<SearchebleArrayPOJO> next = newModel == null ? new ArrayList<>() : new ArrayList<>(newModel);
        if (mModel != null && same(mModel, next)) {
            return;
        }
        mModel = next;
        notifyDataSetChanged();
    }

    /** A person found by name alone has no link ({@link SearchebleArrayPOJO#person}). */
    static boolean same(ArrayList<SearchebleArrayPOJO> a, ArrayList<SearchebleArrayPOJO> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).getName().equals(b.get(i).getName()) || !java.util.Objects.equals(a.get(i).getUrl(), b.get(i).getUrl())) {
                return false;
            }
        }
        return true;
    }


    public void clearItem() {
        if (mModel != null) {
            int oldSize = mModel.size();
            if (oldSize > 0) {
                mModel.clear();
                notifyItemRangeRemoved(0, oldSize);
            }
        }
    }


    @NonNull
    @Override
    public MyHolder onCreateViewHolder(@NonNull ViewGroup viewGroup, int i) {
        View view = LayoutInflater.from(viewGroup.getContext()).inflate(
                R.layout.simple_row, viewGroup, false);
        return new SearchebleAdapter.MyHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull MyHolder myHolder, int i) {
        myHolder.bind(mModel.get(i));
    }

    @Override
    public int getItemCount() {
        if (mModel == null) {
            return 0;
        } else {
            return mModel.size();
        }
    }

    /** The entry shown at {@code position}, or null when the position is no longer in the list. */
    public SearchebleArrayPOJO getItem(int position) {
        return mModel == null || position < 0 || position >= mModel.size() ? null : mModel.get(position);
    }

    public interface OnListItemSelectedInterface {
        void onItemSelected(View view, int position);
    }

    class MyHolder extends RecyclerView.ViewHolder {

        private final TextView mTextView;

        MyHolder(@NonNull final View itemView) {
            super(itemView);

            mTextView = itemView.findViewById(R.id.textView);
            mTextView.setBackground(SourceTexts.rounded(PaletteBinder.surface(itemView.getContext()),
                    itemView.getResources().getDimension(R.dimen.search_tile_height) / 2));
            itemView.setOnClickListener(view -> {
                int position = getBindingAdapterPosition();
                if (mListener != null && position != RecyclerView.NO_POSITION) {
                    mListener.onItemSelected(view, position);
                }
            });
        }

        void bind(SearchebleArrayPOJO searchebleArrayPOJO) {
            mTextView.setText(mPeople ? link.intertop.audiobooks.policy.PersonNames.show(searchebleArrayPOJO.getName())
                    : searchebleArrayPOJO.getName());
        }
    }
}
