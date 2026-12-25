package link.intertop.audiobooks.reviews;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cleans audiobook titles/authors for text-book search and scores candidate matches.
 */
public final class BookQueryNormalizer {

    private static final Pattern BRACKET_NOISE = Pattern.compile(
            "\\s*[\\(\\[][^\\)\\]]*(?:аудиокниг|читает|озвуч|исп\\.|mp3|сборник|книга\\s*\\d+|том\\s*\\d+|часть\\s*\\d+)[^\\)\\]]*[\\)\\]]",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern TRAILING_VOLUME = Pattern.compile(
            "(?:[.,;:\\-—]+\\s*|\\s+)(?:книга|том|часть|выпуск)\\s*(?:\\d+|[IVXLCDM]+)\\s*$|"
                    + "\\s*#\\s*\\d+\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern AUTHOR_ET_AL = Pattern.compile(
            "(?:,\\s*|\\s+)(?:и\\s+др\\.?|et\\s+al\\.?)[\\s.]*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern MULTI_SPACE = Pattern.compile("\\s+");
    private static final Pattern NON_WORD = Pattern.compile("[^\\p{L}\\p{Nd}]+");

    private BookQueryNormalizer() {
    }

    @NonNull
    public static String cleanTitle(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        String s = BRACKET_NOISE.matcher(raw).replaceAll(" ");
        s = MULTI_SPACE.matcher(s).replaceAll(" ").trim();
        Matcher m = TRAILING_VOLUME.matcher(s);
        if (m.find() && m.start() >= 2) {
            s = s.substring(0, m.start()).trim();
        }
        return MULTI_SPACE.matcher(s).replaceAll(" ").trim();
    }

    @NonNull
    public static String cleanAuthor(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        String s = AUTHOR_ET_AL.matcher(raw).replaceAll(" ");
        return MULTI_SPACE.matcher(s).replaceAll(" ").trim();
    }

    @NonNull
    public static String buildQuery(@Nullable String title, @Nullable String author) {
        String cleanT = cleanTitle(title);
        String cleanA = cleanAuthor(author);
        if (cleanT.isEmpty()) {
            return cleanA;
        }
        if (cleanA.isEmpty()) {
            return cleanT;
        }
        return cleanT + " " + cleanA;
    }

    /**
     * Computes match quality in [0.0, 1.0]. Returns 0.0 when title overlap is below 0.35.
     */
    public static double scoreMatch(
            @Nullable String targetTitle,
            @Nullable String targetAuthor,
            @Nullable String candidateTitle,
            @Nullable String candidateAuthor) {
        String normTargetTitle = cleanTitle(targetTitle);
        if (normTargetTitle.isEmpty()) {
            normTargetTitle = targetTitle == null ? "" : targetTitle;
        }
        double titleScore = tokenOverlap(normTargetTitle, candidateTitle);
        if (titleScore < 0.35) {
            return 0.0;
        }
        String normTargetAuthor = cleanAuthor(targetAuthor);
        if (normTargetAuthor.isEmpty() || candidateAuthor == null || candidateAuthor.trim().isEmpty()) {
            return titleScore;
        }
        double authorScore = authorOverlap(normTargetAuthor, candidateAuthor);
        return Math.min(1.0, titleScore * 0.7 + authorScore * 0.3);
    }

    private static double tokenOverlap(@Nullable String a, @Nullable String b) {
        List<String> ta = tokens(a);
        List<String> tb = tokens(b);
        if (ta.isEmpty() || tb.isEmpty()) {
            return 0.0;
        }
        Set<String> setA = new HashSet<>(ta);
        Set<String> setB = new HashSet<>(tb);
        int common = 0;
        for (String tok : setA) {
            if (setB.contains(tok)) {
                common++;
            }
        }
        if (common == 0) {
            return 0.0;
        }
        double recallA = (double) common / setA.size();
        double jaccard = (double) common / (setA.size() + setB.size() - common);
        return recallA * 0.65 + jaccard * 0.35;
    }

    private static double authorOverlap(@NonNull String targetAuthor, @NonNull String candidateAuthor) {
        List<String> ta = tokens(targetAuthor);
        List<String> tb = tokens(candidateAuthor);
        if (ta.isEmpty() || tb.isEmpty()) {
            return 0.0;
        }
        Set<String> setB = new HashSet<>(tb);
        int hits = 0;
        for (String tok : ta) {
            if (tok.length() >= 2 && setB.contains(tok)) {
                hits++;
            }
        }
        if (hits == 0) {
            return 0.0;
        }
        // Matching at least the surname gives strong confidence even if co-authors/initials differ.
        return Math.min(1.0, (double) hits / Math.min(ta.size(), 2));
    }

    @NonNull
    static List<String> tokens(@Nullable String text) {
        if (text == null) {
            return Arrays.asList();
        }
        String normalized = text.toLowerCase(Locale.ROOT).replace('ё', 'е');
        normalized = NON_WORD.matcher(normalized).replaceAll(" ").trim();
        if (normalized.isEmpty()) {
            return Arrays.asList();
        }
        String[] parts = MULTI_SPACE.split(normalized);
        List<String> result = new ArrayList<>(parts.length);
        for (String p : parts) {
            if (!p.isEmpty()) {
                result.add(p);
            }
        }
        return result;
    }
}
