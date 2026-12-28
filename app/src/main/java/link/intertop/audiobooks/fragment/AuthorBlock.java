package link.intertop.audiobooks.fragment;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.util.Log;
import android.util.Pair;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.AttrRes;
import androidx.annotation.DimenRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.preference.PreferenceManager;

import com.google.android.material.color.MaterialColors;

import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.adapter.ExpandableText;
import link.intertop.audiobooks.net.WikiArticle;
import link.intertop.audiobooks.net.Wikipedia;
import link.intertop.audiobooks.policy.AuthorArticles;
import link.intertop.audiobooks.policy.AuthorArticles.Author;
import link.intertop.audiobooks.policy.PersonNames;
import link.intertop.audiobooks.view.AroundPicture;
import link.intertop.audiobooks.view.FoldText;
import link.intertop.audiobooks.view.PageSlide;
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
 * «Об авторе» under the description on a book's page: who wrote it, and the article of Wikipedia, which unfolds in its
 * place by a tap and folds by another, as the description does. Its sections open the same way. It appears once the
 * article is here; no article, no block.
 */
public final class AuthorBlock {

    /** Whether the page has the block at all; without it nothing is asked of Wikipedia. */
    public static final String PREF = "author_block";
    /** In {@link #mOpen}: the article of the author i is i * ARTICLE, its section s is i * ARTICLE + 1 + s. */
    private static final int ARTICLE = 1000;

    private final ViewGroup mBlock;
    private final ScrollView mPage;
    private final Context mContext;
    private final float mDp;
    @Nullable
    private Disposable mLoad;
    /** What the block was last asked for: the page tells the same book more than once. */
    @Nullable
    private String mAsked;
    @Nullable
    private String mAuthors, mTitle;
    /** The articles and the sections unfolded now. */
    private final ArrayList<Integer> mOpen = new ArrayList<>();

    /** {@code page}: what scrolls the block; {@code open}: {@link #open} of the page before a turn of the screen. */
    AuthorBlock(@NonNull ViewGroup block, @NonNull ScrollView page, @Nullable List<Integer> open) {
        mBlock = block;
        mPage = page;
        mContext = block.getContext();
        mDp = mContext.getResources().getDisplayMetrics().density;
        if (open != null) {
            mOpen.addAll(open);
        }
    }

    @NonNull
    ArrayList<Integer> open() {
        return new ArrayList<>(mOpen);
    }

    void show(@Nullable String authors, @Nullable String title) {
        mAuthors = authors;
        mTitle = title;
        refresh();
    }

    /** As the setting is now: the user may be back from the settings. */
    void refresh() {
        Context app = mContext.getApplicationContext();
        String authors = mAuthors, title = mTitle;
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
                .subscribe(this::render, e -> Log.w("AuthorBlock", "no block", e));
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

    private void render(List<Pair<Author, WikiArticle>> read) {
        mBlock.removeAllViews();
        mBlock.setVisibility(read.isEmpty() ? View.GONE : View.VISIBLE);
        LayoutInflater inflater = LayoutInflater.from(mContext);
        boolean many = read.size() > 1;
        for (int i = 0; i < read.size(); i++) {
            Author author = read.get(i).first;
            WikiArticle article = read.get(i).second;
            View row = inflater.inflate(R.layout.author_block_row, mBlock, false);
            if (many) { // of one author it is clear without a word whom the text is about
                TextView name = row.findViewById(R.id.authorBlockName);
                name.setText(PersonNames.show(author.name));
                name.setVisibility(View.VISIBLE);
            }
            FoldText teaser = row.findViewById(R.id.authorBlockText);
            teaser.setText(article.teaser());
            teaser.setMore(true); // the article is longer than its beginning, however short that is
            int at = i;
            View.OnClickListener toggle = v -> {
                boolean open = flip(at * ARTICLE);
                if (!open) {
                    mOpen.removeIf(each -> each / ARTICLE == at);
                }
                slide(open, row, () -> bind(row, article, author.page, at, many));
            };
            row.setOnClickListener(toggle);
            row.findViewById(R.id.authorBlockToggle).setOnClickListener(toggle);
            bind(row, article, author.page, at, many);
            if (i > 0) {
                mBlock.addView(line());
            }
            mBlock.addView(row);
        }
        PaletteBinder.bindView(mBlock, mContext);
    }

    /** Opens what is folded and folds what is open; true: open now. */
    private boolean flip(Integer what) {
        if (mOpen.remove(what)) {
            return false;
        }
        mOpen.add(what);
        return true;
    }

    /** {@code change} opens or folds {@code part}: its end slides there. */
    private void slide(boolean open, View part, Runnable change) {
        if (open) {
            PageSlide.out(mPage, part, change);
        } else {
            PageSlide.back(mPage, part, () -> {
                change.run();
                ExpandableText.backTo(mPage, part);
            });
        }
    }

    /** The author's row as {@link #mOpen} tells. */
    private void bind(View row, WikiArticle article, int page, int at, boolean many) {
        boolean open = mOpen.contains(at * ARTICLE);
        // folded it is one thing to a screen reader; unfolded it is read by paragraphs
        row.setImportantForAccessibility(open ? View.IMPORTANT_FOR_ACCESSIBILITY_NO : View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        row.setBackgroundResource(open ? 0 : ripple());
        int end = Math.round((open ? 0 : 12) * mDp);
        row.setPaddingRelative(row.getPaddingStart(), row.getPaddingTop(), row.getPaddingEnd(), end);
        row.findViewById(R.id.authorBlockText).setVisibility(open || many ? View.GONE : View.VISIBLE);
        row.findViewById(R.id.authorBlockMore).setVisibility(many && !open ? View.VISIBLE : View.GONE);
        TextView toggle = row.findViewById(R.id.authorBlockToggle);
        toggle.setVisibility(open ? View.VISIBLE : View.GONE);
        ExpandableText.foldSign(toggle);
        ExpandableText.onClickLabel(row, open);
        LinearLayout text = row.findViewById(R.id.authorArticle);
        text.removeAllViews();
        text.setVisibility(open ? View.VISIBLE : View.GONE);
        text.setPadding(0, Math.round((many ? 12 : 0) * mDp), 0, 0); // under the name, when there is one
        if (open) {
            fill(text, article, page, at);
        }
    }

    private void fill(LinearLayout into, WikiArticle article, int page, int at) {
        // the photo comes with the article only, the page of the book stays light; the dates are in the first sentence
        AroundPicture intro = new AroundPicture(mContext);
        View portrait = LayoutInflater.from(mContext).inflate(R.layout.author_portrait, intro, false);
        Portrait.bind(portrait, article);
        intro.addView(portrait);
        for (String paragraph : article.intro) {
            intro.addView(text(paragraph, R.dimen.book_page_text, R.attr.colorPrimaryText, false), place(0, 12));
        }
        into.addView(intro, place(0, 0));
        for (int i = 0; i < article.sections.size(); i++) {
            into.addView(line());
            LinearLayout section = new LinearLayout(mContext);
            section.setOrientation(LinearLayout.VERTICAL);
            fillSection(section, article.sections.get(i), at * ARTICLE + 1 + i);
            into.addView(section, place(0, 0));
        }
        if (!article.sections.isEmpty()) {
            into.addView(line());
        }
        TextView source = text(source(article, page), 0, R.attr.subTextColor, false);
        source.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        source.setMovementMethod(LinkMovementMethod.getInstance());
        source.setLinkTextColor(source.getCurrentTextColor());
        into.addView(source, place(article.sections.isEmpty() ? 0 : 14, 0));
    }

    private void fillSection(LinearLayout into, WikiArticle.Section section, int key) {
        boolean open = mOpen.contains(key);
        into.removeAllViews();
        TextView title = text(section.title, R.dimen.book_page_text, R.attr.colorPrimaryText, true);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setMinHeight(Math.round(52 * mDp));
        title.setBackgroundResource(ripple());
        ExpandableText.arrow(title, open);
        ViewCompat.setStateDescription(title, mContext.getString(
                open ? R.string.author_section_opened : R.string.author_section_closed));
        View.OnClickListener toggle = v -> {
            boolean opened = flip(key);
            slide(opened, into, () -> fillSection(into, section, key));
        };
        title.setOnClickListener(toggle);
        into.addView(title, place(0, 0));
        if (!open) {
            return;
        }
        LinearLayout lines = new LinearLayout(mContext);
        lines.setOrientation(LinearLayout.VERTICAL);
        lines.setOnClickListener(toggle); // a tap on the text folds this section only
        lines.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        for (WikiArticle.Line line : section.lines) {
            TextView view = line.level == 0 ? text(line.text, R.dimen.book_page_text, R.attr.colorPrimaryText, false)
                    : text(line.text, line.level == 1 ? R.dimen.book_page_heading : R.dimen.book_page_text,
                    R.attr.colorPrimaryText, true);
            if (line.level == 2) {
                view.setTextColor(PaletteBinder.accent(mContext));
            }
            lines.addView(view, place(line.level == 0 ? 0 : 8, line.level == 0 ? 12 : 6));
        }
        into.addView(lines, place(0, 0));
    }

    private TextView text(CharSequence text, @DimenRes int size, @AttrRes int color, boolean heading) {
        TextView view = new TextView(mContext);
        view.setText(text);
        view.setTextColor(MaterialColors.getColor(mBlock, color));
        if (size != 0) {
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, mContext.getResources().getDimension(size));
        }
        view.setLineSpacing(0, 1.2f);
        if (heading) {
            view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            ViewCompat.setAccessibilityHeading(view, true);
        }
        return view;
    }

    private LinearLayout.LayoutParams place(int above, int under) {
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        place.topMargin = Math.round(above * mDp);
        place.bottomMargin = Math.round(under * mDp);
        return place;
    }

    private View line() {
        View line = new View(mContext);
        line.setBackgroundColor(MaterialColors.getColor(mBlock, R.attr.subTextColor) & 0x00FFFFFF | 0x33000000);
        line.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, Math.round(mDp))));
        return line;
    }

    private int ripple() {
        TypedValue value = new TypedValue();
        mContext.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return value.resourceId;
    }

    // the licence asks to name the source and to link to it
    private CharSequence source(WikiArticle article, int page) {
        SpannableStringBuilder out = new SpannableStringBuilder(mContext.getString(R.string.author_source));
        link(out, mContext.getString(R.string.author_source_link), Wikipedia.url(page));
        if (article.photoCredit != null) {
            out.append(' ').append(mContext.getString(R.string.author_source_photo, article.photoCredit));
            if (article.photoPage != null) {
                link(out, mContext.getString(R.string.author_source_photo_link), article.photoPage);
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
                    try {
                        mContext.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                    } catch (ActivityNotFoundException e) {
                        Toast.makeText(mContext, R.string.browser_not_found, Toast.LENGTH_SHORT).show();
                    }
                }
            }, from, from + words.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }
}
