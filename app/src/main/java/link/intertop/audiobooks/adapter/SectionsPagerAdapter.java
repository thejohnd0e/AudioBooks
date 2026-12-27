package link.intertop.audiobooks.adapter;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.preference.PreferenceManager;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.fragment.BookReviewsFragment;
import link.intertop.audiobooks.fragment.ComentsBookFragment;
import link.intertop.audiobooks.fragment.DescriptionBookFragment;
import link.intertop.audiobooks.fragment.FavoritesTabFragment;
import link.intertop.audiobooks.fragment.OtherArtistFragment;
import link.intertop.audiobooks.fragment.OtherSourceFragment;
import link.intertop.audiobooks.fragment.SeriesBookFragment;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.OtherArtistPOJO;
import link.intertop.audiobooks.reviews.ReviewSettings;
import link.intertop.audiobooks.util.Tv;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * The book screen's tabs, kept by kind (one of the six known tabs) in that fixed order. Each tab has a stable id
 * derived from its kind, so a tab inserted before an already-created one keeps the created fragment (UI-11); the
 * "other artist" tab's id also carries a version that changes with its data, so a stale fragment is replaced rather
 * than kept. The "other source" tab's list only grows, and its fragment is given the new rows. Titles are for display
 * only: the comments tab's carries the count, and the ★ tab (FAVORITES, a TV's only and always last) has none:
 * BookActivity gives it an icon. On a touch screen the stars stand beside the names on the book's page.
 */
public class SectionsPagerAdapter extends FragmentStateAdapter {

    public static final int DESCRIPTION = 0;
    public static final int COMMENTS = 1;
    public static final int BOOK_REVIEWS = 2;
    public static final int SERIES = 3;
    public static final int OTHER_ARTIST = 4;
    public static final int OTHER_SOURCE = 5;
    public static final int FAVORITES = 6;

    private static final long VERSION_STEP = 100;

    /** The kinds of the shown tabs, in order. */
    private final ArrayList<Integer> tabItems;
    private final BookPOJO mBookPOJO;
    private ArrayList<OtherArtistPOJO> mArtistPOJO;
    private ArrayList<OtherArtistPOJO> mOtherArtists;
    private final FragmentActivity mContext;
    /** The "other source" fragment made last: it may be not attached yet, and so unknown to the fragment manager. */
    private WeakReference<OtherSourceFragment> mOtherSource = new WeakReference<>(null);
    private final String[] knownTabs;
    private long otherArtistVersion = 0;
    private int comentsCount;

    /** The sites the "other source" tab lists; each call has the former ones and new ones after them. */
    public void setArtistPOJO(@NonNull ArrayList<OtherArtistPOJO> artistPOJO) {
        mArtistPOJO = new ArrayList<>(artistPOJO);
        OtherSourceFragment made = mOtherSource.get();
        if (made != null) {
            made.addNew(mArtistPOJO);
        }
        for (Fragment fragment : mContext.getSupportFragmentManager().getFragments()) {
            if (fragment instanceof OtherSourceFragment && fragment != made) { // restored with the activity
                ((OtherSourceFragment) fragment).addNew(mArtistPOJO);
            }
        }
    }

    /** The other narrators the "other artist" tab shows; set before the tab is shown. */
    public void setOtherArtists(ArrayList<OtherArtistPOJO> artists) {
        mOtherArtists = artists == null ? null : new ArrayList<>(artists);
        otherArtistVersion++;
        int position = tabItems.indexOf(OTHER_ARTIST);
        if (position >= 0) {
            notifyItemChanged(position);
        }
    }

    public SectionsPagerAdapter(@NonNull FragmentActivity activity, @NonNull BookPOJO bookPOJO) {
        super(activity);
        mContext = activity;
        mBookPOJO = bookPOJO;
        knownTabs = new String[]{
                mContext.getResources().getString(R.string.tab_text_1),
                mContext.getResources().getString(R.string.tab_text_2),
                mContext.getResources().getString(R.string.tab_text_book_reviews),
                mContext.getResources().getString(R.string.tab_text_3),
                mContext.getResources().getString(R.string.tab_text_4),
                mContext.getResources().getString(R.string.tab_text_5),
                ""};
        tabItems = new ArrayList<>();
        tabItems.add(DESCRIPTION);
        if (ReviewSettings.isAnyEnabled(PreferenceManager.getDefaultSharedPreferences(activity))) {
            tabItems.add(BOOK_REVIEWS);
        }
        if (Tv.is(activity)) {
            tabItems.add(FAVORITES); // the remote has no stars beside the names
        }
    }

    private long idOf(int kind) {
        if (kind == OTHER_ARTIST) {
            return kind + VERSION_STEP * (otherArtistVersion + 1);
        }
        return kind;
    }

    @Override
    public long getItemId(int position) {
        return idOf(tabItems.get(position));
    }

    @Override
    public boolean containsItem(long itemId) {
        for (int kind : tabItems) {
            if (idOf(kind) == itemId) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    @Override
    public Fragment createFragment(int position) {
        switch (tabItems.get(position)) {
            case FAVORITES:
                return new FavoritesTabFragment();
            case COMMENTS:
                return ComentsBookFragment.newInstance(mBookPOJO.getUrl());
            case BOOK_REVIEWS:
                return BookReviewsFragment.newInstance(
                        mBookPOJO.getName(), mBookPOJO.getAutor(), mBookPOJO.getUrl());
            case SERIES:
                return SeriesBookFragment.newInstance(mBookPOJO.getUrl());
            case OTHER_ARTIST:
                return OtherArtistFragment.newInstance(mBookPOJO,
                        mOtherArtists == null ? new ArrayList<>() : mOtherArtists);
            case OTHER_SOURCE:
                OtherSourceFragment made = OtherSourceFragment.newInstance(
                        mArtistPOJO == null ? new ArrayList<>() : mArtistPOJO);
                mOtherSource = new WeakReference<>(made);
                return made;
            default:
                return DescriptionBookFragment.newInstance(mBookPOJO);
        }
    }

    public CharSequence getPageTitle(int position) {
        int kind = tabItems.get(position);
        return kind == COMMENTS ? mContext.getString(R.string.tab_text_2_count, comentsCount) : knownTabs[kind];
    }

    @Override
    public int getItemCount() {
        return tabItems.size();
    }

    /** Shows the tab of {@code kind} at its place in the fixed order; a shown tab stays as it is. */
    public void showTab(int kind) {
        if (tabItems.contains(kind)) {
            return;
        }
        int position = 0;
        while (position < tabItems.size() && tabItems.get(position) < kind) {
            position++;
        }
        tabItems.add(position, kind);
        notifyItemInserted(position);
    }

    /** Shows the comments tab titled with their count. */
    public void showComents(int count) {
        comentsCount = count;
        showTab(COMMENTS);
    }

    /** The position of the tab a known title names, -1 when it is not shown (or the title is empty: the ★ tab). */
    public int positionOf(String title) {
        return title == null || title.isEmpty() ? -1 : positionOfKind(Arrays.asList(knownTabs).indexOf(title));
    }

    /** The position of the tab of {@code kind}, -1 when it is not shown. */
    public int positionOfKind(int kind) {
        return tabItems.indexOf(kind);
    }

    public int kindAt(int position) {
        return tabItems.get(position);
    }
}
