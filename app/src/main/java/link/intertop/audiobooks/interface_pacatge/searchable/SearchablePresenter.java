package link.intertop.audiobooks.interface_pacatge.searchable;

import android.view.LayoutInflater;
import android.view.View;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.GenrePOJO;
import link.intertop.audiobooks.pojo.SearchebleArrayPOJO;

/** Clicks carry the item the adapter showed, not a position into a list that may have changed since. */
public interface SearchablePresenter {

    void onDestroy();

    void loadBoks();

    void loadNext();

    void retryFailed();

    void onGenreItemClick(GenrePOJO item);

    void onBookItemClick(BookPOJO book);

    void onBookItemLongClick(View view, BookPOJO book, LayoutInflater layoutInflater);

    void onAutorsListItemClick(SearchebleArrayPOJO item);

    void onSeriesListItemClick(SearchebleArrayPOJO item);

}
