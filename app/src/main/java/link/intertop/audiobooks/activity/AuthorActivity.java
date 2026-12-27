package link.intertop.audiobooks.activity;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.r0adkll.slidr.Slidr;

import link.intertop.audiobooks.AppThemes;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.FontScale;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.net.WikiArticle;
import link.intertop.audiobooks.net.Wikipedia;
import link.intertop.audiobooks.policy.AuthorArticles.Author;
import link.intertop.audiobooks.policy.PersonNames;
import link.intertop.audiobooks.widgets.PlayerStrip;
import link.intertop.audiobooks.widgets.Portrait;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;

/**
 * An author's card: the article of Wikipedia read inside the app ({@link Wikipedia}), the introduction whole and the
 * sections opening by a tap. The authors of one book change places by the chips above.
 */
public class AuthorActivity extends AppCompatActivity {

    private static final String EXTRA_AUTHORS = "authors", EXTRA_AT = "at", EXTRA_URL = "url";
    private static final String STATE_OPEN = "open";
    /** A line longer than that is hard to read. */
    private static final int WIDEST_DP = 760;

    private List<Author> mAuthors;
    private int mAt;
    /** The sections open now, by their place in the article. */
    private ArrayList<Integer> mOpen = new ArrayList<>();
    private Disposable mLoad;
    private RecyclerView mList;
    private TextView mSectionBar;

    /** The screen at the chosen font scale (FontScale). */
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(FontScale.wrap(newBase));
    }

    /** {@code url}: the books of the only author on the book's site; null: they are searched on every site. */
    public static void start(@NonNull Context context, @NonNull ArrayList<Author> authors, int at, @Nullable String url) {
        context.startActivity(new Intent(context, AuthorActivity.class).putExtra(EXTRA_AUTHORS, authors)
                .putExtra(EXTRA_AT, at).putExtra(EXTRA_URL, url));
    }

    @Override
    @SuppressWarnings({"unchecked", "deprecation"})
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        AppThemes.apply(this, R.style.AppTheme_SwipeOnClose, R.style.LightAppTheme_SwipeOnClose,
                R.style.AppThemeBlack_SwipeOnClose);
        super.onCreate(savedInstanceState);
        mAuthors = (List<Author>) getIntent().getSerializableExtra(EXTRA_AUTHORS);
        if (mAuthors == null || mAuthors.isEmpty()) {
            finish();
            return;
        }
        mAt = (savedInstanceState != null ? savedInstanceState : getIntent().getExtras()).getInt(EXTRA_AT);
        if (savedInstanceState != null && savedInstanceState.getIntegerArrayList(STATE_OPEN) != null) {
            mOpen = savedInstanceState.getIntegerArrayList(STATE_OPEN);
        }
        setContentView(R.layout.activity_author);
        PlayerStrip.under(this);
        setSupportActionBar(findViewById(R.id.toolbar));
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(true);
            actionBar.setTitle(mAuthors.size() > 1 ? R.string.author_about_many : R.string.author_about);
            actionBar.setSubtitle(R.string.author_wikipedia);
        }
        mList = findViewById(R.id.article);
        mList.setLayoutManager(new LinearLayoutManager(this));
        mList.setItemAnimator(null);
        int side = Math.max(dp(16), dp(getResources().getConfiguration().screenWidthDp - WIDEST_DP) / 2);
        mList.setPadding(side, mList.getPaddingTop(), side, mList.getPaddingBottom());
        mSectionBar = findViewById(R.id.sectionBar);
        mSectionBar.setPadding(side + dp(14), 0, side + dp(14), 0);
        mSectionBar.setBackgroundColor(PaletteBinder.surface(this));
        arrow(mSectionBar, true);
        ViewCompat.setStateDescription(mSectionBar, getString(R.string.author_section_opened));
        mList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView list, int dx, int dy) { // told of every new layout too
                bindSectionBar();
            }
        });
        findViewById(R.id.authorRetry).setOnClickListener(v -> load());
        if (mAuthors.size() > 1) {
            addChips();
        }
        PaletteBinder.bind(this);
        Slidr.attach(this);
        load();
    }

    private void addChips() {
        findViewById(R.id.authorsScroll).setVisibility(View.VISIBLE);
        ChipGroup group = findViewById(R.id.authors);
        for (int i = 0; i < mAuthors.size(); i++) {
            Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_review_source_chip, group, false);
            chip.setId(View.generateViewId());
            chip.setText(PersonNames.show(mAuthors.get(i).name));
            chip.setCheckedIconVisible(false);
            group.addView(chip);
            if (i == mAt) {
                group.check(chip.getId());
            }
            int at = i;
            chip.setOnClickListener(v -> {
                if (at != mAt) {
                    mAt = at;
                    mOpen.clear();
                    load();
                }
            });
        }
    }

    private void load() {
        if (mLoad != null) {
            mLoad.dispose();
        }
        Author author = mAuthors.get(mAt);
        Context app = getApplicationContext();
        mList.setAdapter(null);
        mSectionBar.setVisibility(View.GONE);
        findViewById(R.id.authorError).setVisibility(View.GONE);
        findViewById(R.id.authorProgress).setVisibility(View.VISIBLE);
        mLoad = Single.fromCallable(() -> Wikipedia.load(app, author, Portrait.shown(app)))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(article -> {
                    findViewById(R.id.authorProgress).setVisibility(View.GONE);
                    mList.setAdapter(new Rows(author, article));
                }, e -> {
                    findViewById(R.id.authorProgress).setVisibility(View.GONE);
                    findViewById(R.id.authorError).setVisibility(View.VISIBLE);
                });
    }

    private void bindSectionBar() {
        Rows rows = (Rows) mList.getAdapter();
        LinearLayoutManager places = (LinearLayoutManager) mList.getLayoutManager();
        int first = rows == null || places == null ? RecyclerView.NO_POSITION : places.findFirstVisibleItemPosition();
        int section = first == RecyclerView.NO_POSITION ? -1 : rows.openSectionAt(first);
        if (section < 0) {
            mSectionBar.setVisibility(View.GONE);
            return;
        }
        mSectionBar.setText(rows.article.sections.get(section).title);
        mSectionBar.setVisibility(View.VISIBLE);
        mSectionBar.setOnClickListener(v -> rows.fold(section));
    }

    private void arrow(TextView title, boolean open) {
        title.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, AppCompatResources.getDrawable(this,
                open ? R.drawable.ic_chevron_up : R.drawable.ic_chevron_down), null);
        androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(title,
                ColorStateList.valueOf(MaterialColors.getColor(title, R.attr.subTextColor)));
    }

    /** The author's books, as a tap on the name opens them on a book's page. */
    private void openBooks(Author author) {
        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url != null && !url.isEmpty()) {
            MainActivity.startMainActivity(this, Consts.FRAGMENT_AUDIOBOOK, url);
        } else {
            startActivity(SearchableActivity.personIntent(this, FavoritePeople.AUTHOR, author.name));
        }
    }

    private void browse(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.browser_not_found, Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(EXTRA_AT, mAt);
        outState.putIntegerArrayList(STATE_OPEN, mOpen);
    }

    @Override
    protected void onDestroy() {
        if (mLoad != null) {
            mLoad.dispose();
        }
        super.onDestroy();
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    // ---------------------------------------------------------------- the article

    private static final int HEAD = 0, INTRO = 1, SECTION = 2, LINE = 3, SOURCE = 4;

    private static final class Row {
        final int type;
        final String text;
        /** The section's place, of a {@link #SECTION} and its lines. */
        final int section;
        final int level;
        final boolean last;

        Row(int type, String text, int section, int level, boolean last) {
            this.type = type;
            this.text = text;
            this.section = section;
            this.level = level;
            this.last = last;
        }
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        Holder(View view) {
            super(view);
        }
    }

    /** A row a paragraph: an article may be of a hundred thousand letters. */
    private final class Rows extends RecyclerView.Adapter<Holder> {
        private final Author author;
        private final WikiArticle article;
        private final List<Row> rows = new ArrayList<>();
        private final int primary = MaterialColors.getColor(mList, R.attr.colorPrimaryText);
        private final int muted = MaterialColors.getColor(mList, R.attr.subTextColor);
        private final int accent = PaletteBinder.accent(AuthorActivity.this);

        Rows(Author author, WikiArticle article) {
            this.author = author;
            this.article = article;
            rows.add(new Row(HEAD, "", 0, 0, false));
            for (String paragraph : article.intro) {
                rows.add(new Row(INTRO, paragraph, 0, 0, false));
            }
            for (int i = 0; i < article.sections.size(); i++) {
                rows.add(new Row(SECTION, article.sections.get(i).title, i, 0, false));
                if (mOpen.contains(i)) {
                    rows.addAll(lines(i));
                }
            }
            rows.add(new Row(SOURCE, "", 0, 0, false));
        }

        private List<Row> lines(int section) {
            List<Row> out = new ArrayList<>();
            List<WikiArticle.Line> lines = article.sections.get(section).lines;
            for (int i = 0; i < lines.size(); i++) {
                out.add(new Row(LINE, lines.get(i).text, section, lines.get(i).level, i == lines.size() - 1));
            }
            return out;
        }

        /** The open section the line at {@code position} is of; -1: none. */
        int openSectionAt(int position) {
            return position < rows.size() && rows.get(position).type == LINE ? rows.get(position).section : -1;
        }

        /** Folds the section, its title then at the top of the screen. */
        void fold(int section) {
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).type == SECTION && rows.get(i).section == section) {
                    toggle(i);
                    ((LinearLayoutManager) mList.getLayoutManager()).scrollToPositionWithOffset(i, 0);
                    return;
                }
            }
        }

        private void toggle(int at) {
            if (at == RecyclerView.NO_POSITION) {
                return;
            }
            int section = rows.get(at).section;
            int count = article.sections.get(section).lines.size();
            if (mOpen.remove((Integer) section)) {
                rows.subList(at + 1, at + 1 + count).clear();
                notifyItemRangeRemoved(at + 1, count);
            } else {
                mOpen.add(section);
                rows.addAll(at + 1, lines(section));
                notifyItemRangeInserted(at + 1, count);
            }
            notifyItemChanged(at);
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }

        @Override
        public int getItemViewType(int position) {
            return rows.get(position).type;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            if (type == HEAD) {
                return new Holder(getLayoutInflater().inflate(R.layout.author_card_head, parent, false));
            }
            TextView text = new TextView(AuthorActivity.this);
            text.setTextColor(type == SOURCE ? muted : primary);
            text.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.book_page_text));
            text.setLineSpacing(0, 1.2f);
            RecyclerView.LayoutParams place = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            Holder holder = new Holder(text);
            if (type == INTRO) {
                place.bottomMargin = dp(12);
            } else if (type == SECTION) {
                place.topMargin = dp(8);
                text.setMinHeight(dp(52));
                text.setGravity(Gravity.CENTER_VERTICAL);
                text.setPaddingRelative(dp(14), dp(8), dp(14), dp(8));
                text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                text.setCompoundDrawablePadding(dp(10));
                ViewCompat.setAccessibilityHeading(text, true);
                text.setOnClickListener(v -> toggle(holder.getBindingAdapterPosition()));
            } else if (type == SOURCE) {
                place.topMargin = dp(16);
                text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                text.setMovementMethod(LinkMovementMethod.getInstance());
                text.setLinkTextColor(muted);
            }
            text.setLayoutParams(place);
            return holder;
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Row row = rows.get(position);
            if (row.type == HEAD) {
                bindHead(holder.itemView);
                return;
            }
            TextView text = (TextView) holder.itemView;
            if (row.type == SOURCE) {
                text.setText(source());
                return;
            }
            text.setText(row.text);
            if (row.type == SECTION) {
                boolean open = mOpen.contains(row.section);
                text.setBackground(card(true, !open));
                text.setForeground(AppCompatResources.getDrawable(text.getContext(), ripple()));
                arrow(text, open);
                ViewCompat.setStateDescription(text, getString(
                        open ? R.string.author_section_opened : R.string.author_section_closed));
            } else if (row.type == LINE) {
                boolean heading = row.level != 0;
                text.setBackground(card(false, row.last));
                text.setPaddingRelative(dp(14), heading ? dp(8) : 0, dp(14), row.last ? dp(14) : heading ? dp(6) : dp(12));
                text.setTypeface(heading ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
                text.setTextColor(row.level == 2 ? accent : primary);
                text.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(
                        row.level == 1 ? R.dimen.book_page_heading : R.dimen.book_page_text));
                ViewCompat.setAccessibilityHeading(text, heading);
            }
        }

        private void bindHead(View head) {
            String shown = PersonNames.show(author.name);
            TextView name = head.findViewById(R.id.authorName);
            name.setText(shown);
            name.setTextColor(accent);
            name.setOnClickListener(v -> openBooks(author));
            ViewCompat.replaceAccessibilityAction(name,
                    androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                    getString(R.string.author_books), null);
            String years = author.years(), country = author.country(AuthorActivity.this);
            TextView facts = head.findViewById(R.id.authorFacts);
            facts.setText(years.isEmpty() || country.isEmpty() ? years + country : years + "\n" + country);
            facts.setVisibility(facts.length() == 0 ? View.GONE : View.VISIBLE);
            Portrait.bind(head.findViewById(R.id.portrait), article);
        }

        private GradientDrawable card(boolean top, boolean bottom) {
            GradientDrawable card = new GradientDrawable();
            card.setColor(PaletteBinder.surface(AuthorActivity.this));
            float t = top ? dp(14) : 0, b = bottom ? dp(14) : 0;
            card.setCornerRadii(new float[] {t, t, t, t, b, b, b, b});
            return card;
        }

        private int ripple() {
            TypedValue value = new TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
            return value.resourceId;
        }

        private CharSequence source() {
            SpannableStringBuilder out = new SpannableStringBuilder(getString(R.string.author_source));
            link(out, getString(R.string.author_source_link), Wikipedia.url(author.page));
            if (article.photoCredit != null) {
                out.append(' ').append(getString(R.string.author_source_photo, article.photoCredit));
                if (article.photoPage != null) {
                    link(out, getString(R.string.author_source_photo_link), article.photoPage);
                }
            }
            return out;
        }

        private void link(SpannableStringBuilder text, String words, String url) {
            int from = text.toString().lastIndexOf(words);
            if (from >= 0) {
                text.setSpan(new ClickableSpan() {
                    @Override
                    public void onClick(@NonNull View widget) {
                        browse(url);
                    }
                }, from, from + words.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
    }
}
