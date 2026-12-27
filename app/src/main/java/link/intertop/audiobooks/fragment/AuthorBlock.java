package link.intertop.audiobooks.fragment;

import android.content.Context;
import android.util.Log;
import android.util.Pair;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import com.google.android.material.color.MaterialColors;

import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.AuthorActivity;
import link.intertop.audiobooks.net.WikiArticle;
import link.intertop.audiobooks.net.Wikipedia;
import link.intertop.audiobooks.policy.AuthorArticles;
import link.intertop.audiobooks.policy.AuthorArticles.Author;
import link.intertop.audiobooks.policy.PersonNames;
import link.intertop.audiobooks.widgets.Portrait;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;

/**
 * «Об авторе» under the description on a book's page: who wrote it, and the way to the whole article
 * ({@link AuthorActivity}). It appears once the article is here; no article, no block.
 */
public final class AuthorBlock {

    /** Whether the page has the block at all; without it nothing is asked of Wikipedia. */
    public static final String PREF = "author_block";

    private final ViewGroup mBlock;
    @Nullable
    private Disposable mLoad;
    /** What the block was last asked for: the page tells the same book more than once. */
    @Nullable
    private String mAsked;
    @Nullable
    private String mAuthors, mTitle, mUrl;

    AuthorBlock(@NonNull ViewGroup block) {
        mBlock = block;
    }

    /** {@code url}: the author's books on the site, where the name in the card leads. */
    void show(@Nullable String authors, @Nullable String title, @Nullable String url) {
        mAuthors = authors;
        mTitle = title;
        mUrl = url;
        refresh();
    }

    /** As the setting is now: the user may be back from the settings. */
    void refresh() {
        Context app = mBlock.getContext().getApplicationContext();
        String authors = mAuthors, title = mTitle, url = mUrl;
        String asked = authors == null || !PreferenceManager.getDefaultSharedPreferences(app).getBoolean(PREF, true)
                ? null : authors + "\n" + title + "\n" + Portrait.shown(app);
        if (Objects.equals(asked, mAsked)) {
            return;
        }
        close();
        mBlock.setVisibility(View.GONE);
        if (asked == null) {
            return;
        }
        mAsked = asked;
        mLoad = Single.fromCallable(() -> read(app, authors, title))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(read -> render(read, url), e -> Log.w("AuthorBlock", "no block", e));
    }

    void close() {
        if (mLoad != null) {
            mLoad.dispose();
            mLoad = null;
        }
        mAsked = null;
    }

    private static List<Pair<Author, WikiArticle>> read(Context app, String authors, String title) {
        List<Pair<Author, WikiArticle>> out = new ArrayList<>();
        boolean photos = Portrait.shown(app);
        for (Author author : AuthorArticles.of(app, authors, title)) {
            try {
                out.add(Pair.create(author, Wikipedia.load(app, author, photos)));
            } catch (IOException e) {
                Log.w("AuthorBlock", "no article " + author.page, e);
            }
        }
        return out;
    }

    private void render(List<Pair<Author, WikiArticle>> read, @Nullable String url) {
        mBlock.removeAllViews();
        mBlock.setVisibility(read.isEmpty() ? View.GONE : View.VISIBLE);
        Context context = mBlock.getContext();
        LayoutInflater inflater = LayoutInflater.from(context);
        boolean many = read.size() > 1;
        boolean photos = true; // of all of them or of none: the names stand one under another
        ArrayList<Author> authors = new ArrayList<>();
        for (Pair<Author, WikiArticle> each : read) {
            authors.add(each.first);
            photos &= each.second.photo != null;
        }
        if (many) {
            TextView heading = (TextView) inflater.inflate(R.layout.author_block_heading, mBlock, false);
            mBlock.addView(heading);
        }
        for (int i = 0; i < read.size(); i++) {
            Author author = read.get(i).first;
            WikiArticle article = read.get(i).second;
            String name = PersonNames.show(author.name);
            View row = inflater.inflate(R.layout.author_block_row, mBlock, false);
            View portrait = row.findViewById(R.id.portrait);
            if (many) {
                ViewGroup.LayoutParams size = portrait.getLayoutParams();
                size.width = size.width * 7 / 10;
                size.height = size.height * 13 / 20;
                ((TextView) row.findViewById(R.id.authorBlockName)).setText(name);
                row.findViewById(R.id.authorBlockText).setVisibility(View.GONE);
                row.findViewById(R.id.authorBlockRead).setVisibility(View.GONE);
                row.findViewById(R.id.authorBlockMore).setVisibility(View.VISIBLE);
                ((LinearLayout.LayoutParams) row.findViewById(R.id.authorBlockTexts).getLayoutParams()).gravity =
                        android.view.Gravity.CENTER_VERTICAL;
            } else {
                ((TextView) row.findViewById(R.id.authorBlockText)).setText(article.teaser());
            }
            if (photos) {
                Portrait.bind(portrait, article);
            } else {
                portrait.setVisibility(View.GONE);
            }
            String facts = facts(author, context, " · ");
            TextView factsView = row.findViewById(R.id.authorBlockFacts);
            factsView.setText(facts);
            factsView.setVisibility(facts.isEmpty() ? View.GONE : View.VISIBLE);
            int at = i;
            row.setOnClickListener(v -> AuthorActivity.start(context, authors, at, many ? null : url));
            if (i > 0) {
                View line = new View(context);
                line.setBackgroundColor(MaterialColors.getColor(mBlock, R.attr.subTextColor) & 0x00FFFFFF | 0x33000000);
                mBlock.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(1, Math.round(context.getResources().getDisplayMetrics().density))));
            }
            mBlock.addView(row);
        }
        PaletteBinder.bindView(mBlock, context);
    }

    @NonNull
    private static String facts(Author author, Context context, String between) {
        String years = author.years(), country = author.country(context);
        return years.isEmpty() || country.isEmpty() ? years + country : years + between + country;
    }
}
