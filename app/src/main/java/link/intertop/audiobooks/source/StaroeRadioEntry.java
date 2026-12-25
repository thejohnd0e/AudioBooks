package link.intertop.audiobooks.source;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One recording of {@link StaroeRadio}, read from its line of text: "Крелин Ю. - Будни доктора Мишкина - (исп.:
 * О.Табаков, Т.Пельтцер, и др.), (часть 1-я из 2-х), (Зап.: 1977г.)"; in the older rows "Аверченко А - О детях (чит.
 * Р.Плятт зап. 1965)".
 */
final class StaroeRadioEntry {

    /** What a recording is, by the note the site puts in brackets; {@code query} finds the kind, null when nothing does. */
    enum Kind {
        TALE("Сказки", "сказка", "сказк"),
        DETECTIVE("Детективы", "детектив", "детектив"),
        FANTASY("Фантастика", "фантастика", "фантаст"),
        ADVENTURE("Приключения", "приключения", "приключ"),
        HUMOR("Юмор", "юмор", "юмор|сатир|весёлые"),
        COMEDY("Комедии", "комедия", "комеди|водевил"),
        POEMS("Стихи и поэмы", "стихи", "стих|поэма|басн"),
        PLAY("Радиоспектакли", null, null),
        READING("Литературные чтения", null, null);

        final String title;
        final String query;
        private final Pattern note;

        Kind(String title, String query, String note) {
            this.title = title;
            this.query = query;
            this.note = note == null ? null : Pattern.compile(".*(?:^|[\\s-])(?:" + note + ").*");
        }
    }

    private static final Pattern NOTE = Pattern.compile("[\\s,-]*\\(([^()]*)\\)");
    private static final Pattern CAST = Pattern.compile(
            "(?iu)(?:^|.*?[\\s,.])(исп|чит(?:ает|ают|ал|ала)?)(?:\\.\\s*:?|:|\\s)\\s*(.+?)(?:[\\s,]+(?:зап(?:[.\\s].*)?|\\d{2,4}\\s*г?\\.?))?");
    private static final Pattern BY_AUTHOR = Pattern.compile("(?iu)(?:чит\\.|читает|читают)\\s*автор[ы]?.*");
    private static final Pattern RECORDED = Pattern.compile("(?iu)(?:^|.*\\s)(?:зап|переп)\\.?\\s*:?\\s*(.*)");
    private static final Pattern YEAR = Pattern.compile("(?<!\\d)(1[89]\\d\\d|20\\d\\d)(?!\\d)");
    /** "часть 1-я из 2-х", "пер. 5-я", "ч2 из 2х", "книга 1-я". */
    private static final Pattern PART = Pattern.compile(
            "(?iu)(?:^|.*?[\\s,])(часть|ч\\.?|пер\\.|передача|серия|сер\\.|книга|кн\\.)\\s*(\\d{1,3})(?:-?[а-я]{1,2})?(?:\\s+из\\s+(\\d{1,3}).*)?(?:[\\s,].*)?");
    /** Notes that say nothing the title needs. */
    private static final Pattern SERVICE = Pattern.compile("(?iu)(?:лр|бр|ир|ср|рб|рв|вед|полн|отрыв|отр\\.|фрагмент|сцен|радио|raadio|лит|инсц|"
            + "реж|№|\\d{1,3}$).*");
    private static final Pattern MUSIC = Pattern.compile("(?iu)(?:песн|стихи-песн|музык|эстрада|опер|романс|мюзикл|"
            + "концерт|джаз|звуковой журнал|стихи-музык|юмор-эстрад).*");
    private static final Pattern MUSIC_TITLE = Pattern.compile("(?iu).*(?:концерт|романсы|песни на стихи|симфони|соната|увертюра).*");
    /** "Чехов А.", "Кочетков А", "Бляхин П.С.", "Азаров Вс.", and several of them. */
    private static final String PERSON = "\\p{Lu}[\\p{L}'’-]+(?:\\s\\p{Lu}[\\p{L}'’-]+)?\\s\\p{Lu}\\p{Ll}{0,2}(?:\\.|(?=[\\s,]|$))"
            + "(?:\\s?\\p{Lu}\\p{Ll}?(?:\\.|(?=[\\s,]|$)))?";
    private static final String BRACKET = "(?:\\s\\((?:\\p{Lu}[^()]*|отец|сын)\\))?";
    private static final Pattern AUTHOR = Pattern.compile(
            "(" + PERSON + BRACKET + "(?:,\\s*" + PERSON + BRACKET + ")*)\\s*[-–—]\\s*(.+)");
    /** An author named otherwise: "Артур Конан Дойл - ...", "О. Генри - ...", "Стендаль - ..."; no series of programmes. */
    private static final Pattern FULL_NAME = Pattern.compile("(?!(?:Сказк|Миф|Легенд|Былин|Радио|Театр|Клуб|Песн|Детектив|"
            + "Библи|Стих|Урок|Юност|Поэзи|История|Встреч))(\\p{Lu}[\\p{L}'’.]*(?:\\s\\p{Lu}[\\p{L}'’.-]*){0,2})\\s+[-–—]\\s+(?=[\\p{Lu}«\"\\d])(.+)");

    final int id;
    final String author;
    final String title;
    /** As the site writes them; "" when it names none. */
    final String cast;
    final String year;
    final Kind kind;
    /** The number that orders the parts of a book; 0 for a whole one. */
    final int part;
    private final boolean music;
    private final String partNote;

    StaroeRadioEntry(int id, String line) {
        this.id = id;
        String cast = "";
        String year = "";
        String partNote = "";
        int part = 0;
        boolean music = false;
        boolean byAuthor = false;
        Kind kind = null;
        StringBuffer rest = new StringBuffer();
        Matcher notes = NOTE.matcher(line);
        while (notes.find()) {
            String note = notes.group(1).trim();
            String lower = note.toLowerCase(Locale.ROOT);
            boolean known = false;
            if (BY_AUTHOR.matcher(note).matches()) {
                byAuthor = known = true;
            } else {
                Matcher m = CAST.matcher(note);
                if (m.matches()) {
                    cast = cast.isEmpty() ? m.group(2).trim() : cast + ", " + m.group(2).trim();
                    known = true;
                }
            }
            Matcher recorded = RECORDED.matcher(note);
            if (recorded.matches()) {
                known = true;
                Matcher y = YEAR.matcher(recorded.group(1));
                year = y.find() ? y.group() : year;
            }
            Matcher p = PART.matcher(note);
            if (p.matches() && !known || p.matches() && part == 0 && RECORDED.matcher(note).matches()) {
                known = true;
                part = part * 1000 + Integer.parseInt(p.group(2));
                partNote = partNote.isEmpty() ? partName(p) : partNote + ", " + partName(p);
            }
            if (!known) {
                music |= MUSIC.matcher(lower).matches();
                for (Kind each : Kind.values()) {
                    if (kind == null && each.note != null && each.note.matcher(lower.replaceFirst("^муз\\.\\s*", ""))
                            .matches()) {
                        kind = each;
                    }
                }
                known = kind != null && kind.note.matcher(lower.replaceFirst("^муз\\.\\s*", "")).matches()
                        || music || SERVICE.matcher(note).matches();
            }
            // a bracket of the title's own ("(Джо Хилл)") stays in it
            notes.appendReplacement(rest, known ? " " : Matcher.quoteReplacement(notes.group()));
        }
        notes.appendTail(rest);
        String name = rest.toString().replaceAll("\\s+", " ").replaceAll("^[\\s,-]+|[\\s,–—-]+$", "");
        Matcher m = AUTHOR.matcher(name);
        if (!m.matches()) {
            m = FULL_NAME.matcher(name);
        }
        boolean hasAuthor = m.matches();
        this.author = hasAuthor ? m.group(1).trim() : "";
        this.title = hasAuthor ? m.group(2).trim() : name;
        this.cast = byAuthor && cast.isEmpty() ? (hasAuthor ? this.author : "автор") : cast;
        this.year = year;
        this.part = part;
        this.partNote = partNote;
        this.music = music || MUSIC_TITLE.matcher(this.title).matches();
        this.kind = kind != null ? kind : this.cast.indexOf(',') > 0 ? Kind.PLAY : Kind.READING;
    }

    private static String partName(Matcher part) {
        String unit = part.group(1).toLowerCase(Locale.ROOT);
        String name = unit.startsWith("п") ? "Передача" : unit.startsWith("с") ? "Серия"
                : unit.startsWith("к") ? "Книга" : "Часть";
        return name + " " + Integer.parseInt(part.group(2));
    }

    /** Somebody performs it and it is no music: a play, a tale, a reading. */
    boolean isBook() {
        return !cast.isEmpty() && !music && !title.isEmpty();
    }

    boolean isPart() {
        return part > 0;
    }

    /** "Часть 2". */
    String partName() {
        return partNote;
    }

    /** The same for all parts of a book, its own for a whole one. */
    String key() {
        if (part == 0) {
            return "#" + id;
        }
        String first = cast.split("[,;]", 2)[0];
        return (author + "|" + title + "|" + first + "|" + year).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}|]", "");
    }

    /** An earlier part, or an earlier upload of the same one. */
    boolean isBefore(StaroeRadioEntry other) {
        return part != other.part ? part < other.part : id < other.id;
    }

    /** The surname of the first author. */
    String surname() {
        int space = author.indexOf(' ');
        return space < 0 ? author : author.substring(0, space);
    }

    /** The first three of a cast. */
    String readers() {
        if (cast.startsWith("??")) { // the site does not know
            return "";
        }
        String[] all = cast.replaceAll("[,\\s]*и др\\.?$", "").split("\\s*,\\s*");
        if (all.length <= 3) {
            return cast;
        }
        return all[0] + ", " + all[1] + ", " + all[2] + " и др.";
    }
}
