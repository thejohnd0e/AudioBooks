package link.intertop.audiobooks.adapter;

import static android.view.KeyEvent.KEYCODE_DPAD_CENTER;
import static android.view.KeyEvent.KEYCODE_ENTER;
import static android.view.KeyEvent.KEYCODE_NUMPAD_ENTER;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.LoadBook;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.util.BookHeader;
import link.intertop.audiobooks.policy.CustomCover;
import link.intertop.audiobooks.policy.DefaultCover;
import link.intertop.audiobooks.policy.ParentalControl;
import com.squareup.picasso.Picasso;
import java.util.ArrayList;

/** @noinspection ClassEscapesDefinedScope*/
public class BooksOtherAdapter extends RecyclerView.Adapter<BooksOtherAdapter.ViewHolder> {

    private ArrayList<BookPOJO> mData;

    public BooksOtherAdapter() {
        mData = new ArrayList<>();
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setData(@NonNull ArrayList<BookPOJO> newData) {
        mData = new ArrayList<>(newData);
        notifyDataSetChanged();
    }


    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup viewGroup, int i) {
        View view = LayoutInflater.from(viewGroup.getContext()).inflate(R.layout.slider_item,
                viewGroup, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder viewHolder, int i) {
        BookPOJO book = mData.get(i);
        String photo = CustomCover.of(book);
        Picasso.get().cancelRequest(viewHolder.mImageView);
        Drawable mask = ParentalControl.coverMask(viewHolder.mImageView.getContext(), book);
        if (mask != null) {
            viewHolder.mImageView.setImageDrawable(mask);
        } else if (DefaultCover.replaces(photo)) {
            viewHolder.mImageView.setImageDrawable(
                    DefaultCover.drawable(viewHolder.mImageView.getContext(), book.getUrl()));
        } else if (photo != null && !photo.isEmpty()) {
            Picasso.get().load(photo)
                    .placeholder(android.R.drawable.ic_menu_gallery)
                    .error(android.R.drawable.ic_menu_gallery)
                    .into(viewHolder.mImageView);
        } else {
            viewHolder.mImageView.setImageResource(android.R.drawable.ic_menu_gallery);
        }
        String author = book.getAutor() == null ? "" : book.getAutor().trim();
        if (viewHolder.mAuthor == null) {
            viewHolder.mTitle.setText(book.getName());
            return;
        }
        viewHolder.mTitle.setText(BookHeader.title(author, book.getName()));
        viewHolder.mAuthor.setText(FavoriteText.of(viewHolder.mAuthor.getContext(), FavoritePeople.AUTHOR, author));
        viewHolder.mAuthor.setVisibility(author.isEmpty() ? View.GONE : View.VISIBLE);
    }

    @Override
    public int getItemCount() {
        return mData.size();
    }

    private void open(@NonNull Context context, int position) {
        if (position == RecyclerView.NO_POSITION) {
            return;
        }
        String url = mData.get(position).getUrl();
        if (url == null || url.isEmpty()) {
            return;
        }
        Intent intent = new Intent(context, LoadBook.class);
        intent.putExtra("url", url);
        context.startActivity(intent);
    }

    class ViewHolder extends RecyclerView.ViewHolder {

        private final ImageView mImageView;

        private final TextView mTitle;

        /** Null in a TV's row. */
        @Nullable
        private final TextView mAuthor;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            mImageView = itemView.findViewById(R.id.imageView);
            mTitle = itemView.findViewById(R.id.text);
            mAuthor = itemView.findViewById(R.id.relatedAuthor);
            if (mAuthor != null) {
                mImageView.setClipToOutline(true);
            }
            View.OnClickListener click = view -> open(view.getContext(), getBindingAdapterPosition());
            View.OnKeyListener key = (view, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KEYCODE_DPAD_CENTER
                        || keyCode == KEYCODE_ENTER || keyCode == KEYCODE_NUMPAD_ENTER)) {
                    open(view.getContext(), getBindingAdapterPosition());
                    return true;
                }
                return false;
            };
            mImageView.setOnClickListener(click);
            mTitle.setOnClickListener(click);
            mImageView.setOnKeyListener(key);
            mTitle.setOnKeyListener(key);
            if (link.intertop.audiobooks.util.Tv.is(itemView.getContext())) {
                // on a TV the whole card is one stop of the remote (its layout makes it so): the ring is around the card
                itemView.setOnClickListener(click);
                itemView.setOnKeyListener(key);
            }
        }
    }
}
