package link.intertop.audiobooks.search;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import link.intertop.audiobooks.R;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a listener may not want to see at all (Настройки → «Не показывать»): the app's {@link Genre}s, with
 * {@link Genre#SF_FANTASY} told apart as far as a site's genre name tells it. "Фантастика, фэнтези" says neither, so it
 * is a topic of its own ({@link #SF_FANTASY}) and never counts as {@link #SF} or {@link #FANTASY}: many sites file Lem
 * and battle mages under that one name. The topics people avoid most are also found by their words in a title or a
 * description ({@link #word}), since sites seldom have a genre for them.
 * <p>
 * {@link #name()} is persisted: never rename a constant. The order is the list's.
 */
public enum Topic {
    FANTASY(R.string.topic_fantasy),
    SF(R.string.topic_sf),
    SF_FANTASY(R.string.topic_sf_fantasy),
    POPADANCY(Genre.POPADANCY),
    LITRPG(Genre.LITRPG),
    BOYAR(R.string.topic_boyar),
    WUXIA(R.string.topic_wuxia),
    FANFIC(R.string.topic_fanfic),
    ROMANTIC_FANTASY(Genre.ROMANTIC_FANTASY),
    RANOBE(Genre.RANOBE),
    POSTAPOCALYPSE(Genre.POSTAPOCALYPSE),
    ALT_HISTORY(Genre.ALT_HISTORY),
    ACTION(Genre.ACTION),
    DETECTIVE(Genre.DETECTIVE),
    TRUE_CRIME(Genre.TRUE_CRIME),
    HORROR(Genre.HORROR),
    ADVENTURE(Genre.ADVENTURE),
    ROMANCE(Genre.ROMANCE),
    EROTICA(Genre.EROTICA),
    PROSE(Genre.PROSE),
    CLASSIC(Genre.CLASSIC),
    HUMOR(Genre.HUMOR),
    KIDS(Genre.KIDS),
    TEENS(Genre.TEENS),
    POETRY(Genre.POETRY),
    PERFORMANCE(Genre.PERFORMANCE),
    HISTORY(Genre.HISTORY),
    WAR(Genre.WAR),
    BIOGRAPHY(Genre.BIOGRAPHY),
    SCIENCE(Genre.SCIENCE),
    PSYCHOLOGY(Genre.PSYCHOLOGY),
    BUSINESS(Genre.BUSINESS),
    HEALTH(Genre.HEALTH),
    EDUCATION(Genre.EDUCATION),
    FOREIGN(Genre.FOREIGN),
    RELIGION(Genre.RELIGION),
    ESOTERIC(Genre.ESOTERIC),
    PODCASTS(Genre.PODCASTS),
    OTHER(Genre.OTHER);

    /** On a name folded by {@link GenreMatcher#fold}: э is е, ъ is ь. */
    /** The two side by side as one genre, "Фантастика, фэнтези"; "Фэнтези, Боевая фантастика" are two of them. */
    private static final Pattern MIXED_NAME = Pattern.compile(
            "фантастик\\p{L}*[\\s,]+(?:и[\\s,]+)?фентез\\p{L}*|фентез\\p{L}*[\\s,]+(?:и[\\s,]+)?фантастик\\p{L}*");
    private static final Pattern FANTASY_NAME = Pattern.compile("фентез|\\bfantasy");
    private static final Pattern SF_NAME = Pattern.compile(
            "фантаст|фантаз|космоопер|хроноопер|утопи|панк|(?<!\\p{L})нф(?!\\p{L})|sci fi|science fiction|dystopi|utopi");
    private static final Pattern BOYAR_NAME = Pattern.compile("(?<!\\p{L})бояр");
    private static final Pattern WUXIA_NAME = Pattern.compile("(?<!\\p{L})уся(?!\\p{L})|сянься|культивац|wuxia|xianxia");
    private static final Pattern FANFIC_NAME = Pattern.compile("фанфик|fanfic");

    @StringRes
    public final int title;
    @Nullable
    private final Genre genre;

    Topic(@StringRes int title) {
        this.title = title;
        this.genre = null;
    }

    Topic(@NonNull Genre genre) {
        this.title = genre.title;
        this.genre = genre;
    }

    /** Every topic a site's genre name names; empty when it names none. */
    @NonNull
    public static Set<Topic> ofGenre(@Nullable String name) {
        Set<Topic> topics = EnumSet.noneOf(Topic.class);
        if (name == null || name.isEmpty()) {
            return topics;
        }
        Set<Genre> genres = Genre.allOf(name);
        for (Topic topic : values()) {
            if (topic.genre != null && genres.contains(topic.genre)) {
                topics.add(topic);
            }
        }
        String folded = GenreMatcher.fold(name);
        boolean boyar = BOYAR_NAME.matcher(folded).find();
        String single = MIXED_NAME.matcher(folded).replaceAll(" ");
        boolean mixed = !single.equals(folded);
        boolean fantasy = FANTASY_NAME.matcher(single).find();
        boolean sf = SF_NAME.matcher(single).find();
        if (boyar) {
            topics.add(BOYAR);
        }
        if (WUXIA_NAME.matcher(folded).find()) {
            topics.add(WUXIA);
        }
        if (FANFIC_NAME.matcher(folded).find()) {
            topics.add(FANFIC);
        }
        if (fantasy) {
            topics.add(FANTASY);
        }
        if (sf) {
            topics.add(SF);
        }
        if (mixed || !fantasy && !sf && !boyar && genres.contains(Genre.SF_FANTASY)) {
            topics.add(SF_FANTASY); // or "Мифология": one of the two, the name does not say which
        } else {
            topics.remove(SF_FANTASY);
        }
        return topics;
    }

    /**
     * The word that names this topic among the {@link TextNorm#tokens} of a title or a description, or null. Whole words
     * and their forms only: "попадание" is no "попаданец", an "РПГ" alone is a weapon, "культиватор" a farm tool.
     */
    @Nullable
    public String word(@NonNull List<String> tokens) {
        for (int i = 0; i < tokens.size(); i++) {
            String word = tokens.get(i);
            String next = i + 1 < tokens.size() ? tokens.get(i + 1) : "";
            if (names(word)) {
                return word;
            }
            if (this == LITRPG && (next.equals("рпг") || next.equals("rpg")) && (word.equals("лит")
                    || word.equals("реал") || word.equals("lit") || word.equals("real"))
                    || this == BOYAR && (word.equals("бояр") || word.equals("бояръ") || word.equals("боярь"))
                    && next.startsWith("аним")) {
                return word + "-" + next;
            }
        }
        return null;
    }

    private boolean names(@NonNull String word) {
        switch (this) {
            case POPADANCY:
                return starts(word, "попаданец", "попаданц", "попаданк", "попаданч", "попаданств", "исекай", "исэкай",
                        "isekai");
            case LITRPG:
                return starts(word, "литрпг", "реалрпг", "литrpg", "реалrpg", "litrpg", "realrpg");
            case BOYAR:
                return starts(word, "бояраним", "бояръаним") || word.equals("боярка") || word.equals("боярки")
                        || word.equals("боярку") || word.equals("боярке") || word.equals("бояркой");
            case WUXIA:
                return starts(word, "культивац", "сянься", "wuxia", "xianxia");
            case FANFIC:
                return starts(word, "фанфик", "fanfic");
            default:
                return false;
        }
    }

    private static boolean starts(@NonNull String word, @NonNull String... stems) {
        for (String stem : stems) {
            if (word.startsWith(stem)) {
                return true;
            }
        }
        return false;
    }
}
