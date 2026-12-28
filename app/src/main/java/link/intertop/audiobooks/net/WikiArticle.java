package link.intertop.audiobooks.net;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An article of Wikipedia as the card of an author shows it: the introduction, then the sections. Made from the plain text
 * its API gives, which has neither pictures nor tables; a section left with nothing by that is not shown.
 */
public final class WikiArticle {

    /** A paragraph, or a heading inside a section. */
    public static final class Line {
        public final String text;
        /** 0 a paragraph, 1 a heading, 2 a heading under it. */
        public final int level;

        Line(String text, int level) {
            this.text = text;
            this.level = level;
        }
    }

    public static final class Section {
        public final String title;
        public final List<Line> lines;

        Section(String title, List<Line> lines) {
            this.title = title;
            this.lines = lines;
        }
    }

    private static final Pattern HEADING = Pattern.compile("^(={2,6}) *(.+?) *\\1$");
    /** Lists of links and of footnotes: the links are lost in the text. */
    private static final Pattern LINKS = Pattern.compile("Примечания|Литература|Ссылки|См\\. также|Источники|Комментарии"
            + "|Сноски|Категории");
    /** "(рус. дореф. Антонъ…; 17 января 1860, Таганрог — …)" before the dash of the first sentence. */
    private static final Pattern NOTE = Pattern.compile("\\s*\\((?:[^()]++|\\([^()]*+\\))*+\\)(?=[\\s,]*[—–-])");

    /** A sentence set against the next one: the API loses a paragraph's end after a quotation or a footnote. */
    private static final Pattern JOINT = Pattern.compile("(?<=[а-яё]{4}|[»”\")\\]])([.!?…])(?=[А-ЯЁ«])");
    /** What Wikipedia's editors leave for each other in the text: "[уточнить]", "[кем?]", and the numbers of footnotes. */
    private static final Pattern MARK = Pattern.compile("(?<=\\S)\\[\\d{1,3}]|\\s?\\[(?:[а-яё -]{2,40}\\?|уточнить|прояснить|нет в источнике"
            + "|(?:источник не указан|уточнить|неавторитетный источник|проверить|стиль)[^\\[\\]]{0,40})]");
    /** Characters: less is what a table or a gallery left behind. */
    private static final int WORTH_A_SECTION = 60;
    /** Characters: more than the folded block shows on the widest screen with the smallest letters. */
    private static final int TEASER = 700;
    /** Sections that go on telling about the person; the others are lists of works and prizes. */
    private static final Pattern STORY = Pattern.compile("(?iu).*(?:биограф|жизн|детств|ранние|юност|творчеств|карьер"
            + "|деятельност|литератур|писател|творческ|об авторе).*");

    public final String title;
    public final List<String> intro = new ArrayList<>();
    public final List<Section> sections = new ArrayList<>();
    /** The author's photo, kept on the device, and whose it is ("Сергей Бережной, CC BY-SA 2.5"); null without one. */
    @Nullable
    public File photo;
    /** When the photo was kept: a newer one is another picture under the same name. */
    public long photoTime;
    @Nullable
    public String photoCredit, photoPage;

    WikiArticle(@NonNull String title, @Nullable String text) {
        this.title = title;
        List<Line> lines = null; // of the section being read; null in the introduction
        int skipped = 0;         // the level of the heading whose part is left out
        String clean = MARK.matcher(text == null ? "" : text).replaceAll("");
        for (String raw : JOINT.matcher(clean).replaceAll("$1\n").split("\n")) {
            String line = raw.replace("\u0301", "").trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher heading = HEADING.matcher(line);
            if (!heading.matches()) {
                if (skipped != 0) {
                    continue;
                }
                if (lines == null) {
                    intro.add(line);
                } else {
                    lines.add(new Line(line, 0));
                }
                continue;
            }
            int level = heading.group(1).length();
            String name = heading.group(2);
            if (skipped != 0 && level > skipped) {
                continue;
            }
            skipped = LINKS.matcher(name).matches() ? level : 0;
            if (skipped != 0) {
                if (level == 2) {
                    lines = new ArrayList<>(); // of no section
                }
            } else if (level == 2 || lines == null) {
                lines = new ArrayList<>();
                sections.add(new Section(name, lines));
            } else {
                lines.add(new Line(name, level == 3 ? 1 : 2));
            }
        }
        for (int i = sections.size() - 1; i >= 0; i--) {
            dropEmpty(sections.get(i).lines);
            int length = 0;
            for (Line line : sections.get(i).lines) {
                length += line.text.length();
            }
            if (length < WORTH_A_SECTION) {
                sections.remove(i);
            }
        }
    }

    /** Headings with nothing under them: the list of works that was a table. */
    private static void dropEmpty(List<Line> lines) {
        int next = 0; // the level of the line after, 0 a paragraph; past the end as a heading of the top
        boolean end = true;
        for (int i = lines.size() - 1; i >= 0; i--) {
            int level = lines.get(i).level;
            if (level != 0 && (end || next != 0 && next <= level)) {
                lines.remove(i);
                continue;
            }
            next = level;
            end = false;
        }
    }

    public boolean isEmpty() {
        return intro.isEmpty() && sections.isEmpty();
    }

    /**
     * The article's beginning without the names in other tongues and the dates: "Антон Павлович Чехов — русский писатель…".
     * After a short introduction it goes on with the person's story: the folded text is cut, so it shows there is more.
     */
    @NonNull
    public String teaser() {
        if (intro.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(NOTE.matcher(intro.get(0)).replaceFirst(""));
        for (int i = 1; i < intro.size() && out.length() < TEASER; i++) {
            out.append(' ').append(intro.get(i));
        }
        for (Section section : sections) {
            if (out.length() >= TEASER) {
                break;
            }
            if (!STORY.matcher(section.title).matches()) {
                continue;
            }
            for (Line line : section.lines) {
                if (line.level == 0 && line.text.endsWith(".") && out.length() < TEASER) {
                    out.append(' ').append(line.text);
                }
            }
        }
        return out.toString();
    }
}
