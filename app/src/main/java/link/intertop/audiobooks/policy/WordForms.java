package link.intertop.audiobooks.policy;

import androidx.annotation.NonNull;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The cases and numbers of a Russian noun or adjective, from the word as one writes it in a list: "герой" or "герои",
 * "тёмный", "магия". The words are declined, not cut: "героев" is a form of "герой" and "Гера" is not, "магов" is one of
 * "маг" and "магии" is not. Only the first form, singular or plural, is declined; any other ("магии" in "академия магии")
 * stands for itself. A guess at the gender or at a vowel that comes and goes adds forms that do not exist ("дракна"):
 * nobody writes them. Words are in the search form of TextNorm: lower case, "ё" as "е".
 */
public final class WordForms {

    private static final String VOWELS = "аеиоуыэюя";
    private static final String VELAR = "гкх";
    private static final String HUSH = "жшчщ";

    /** What no rule gives. */
    private static final Map<String, List<String>> IRREGULAR = new HashMap<>();
    /** Written with the ending of a noun, never declined. */
    private static final Set<String> FIXED = new HashSet<>(Arrays.asList(("метро кино радио видео аудио пальто казино депо "
            + "авто ретро порно кафе купе кофе шоссе аниме ранобе досье ателье фентези фэнтези зомби такси жюри цунами "
            + "алиби хобби пони").split(" ")));

    static {
        for (String forms : ("мать матери матерью матерей матерям матерями матерях"
                + "|дочь дочери дочерью дочерей дочерям дочерьми дочерями дочерях"
                + "|человек человека человеку человеком человеке люди людей людям людьми людях"
                + "|ребенок ребенка ребенку ребенком ребенке дети детей детям детьми детях"
                + "|друг друга другу другом друге друзья друзей друзьям друзьями друзьях"
                + "|брат брата брату братом брате братья братьев братьям братьями братьях"
                + "|сын сына сыну сыном сыне сыновья сыновей сыновьям сыновьями сыновьях сыны сынов"
                + "|муж мужа мужу мужем муже мужья мужей мужьям мужьями мужьях"
                + "|путь пути путем путей путям путями путях"
                + "|день дня дню днем дне дни дней дням днями днях"
                + "|пень пня пню пнем пне пни пней пням пнями пнях"
                + "|сон сна сну сном сне сны снов снам снами снах"
                + "|лев льва льву львом льве львы львов львам львами львах"
                + "|лед льда льду льдом льде льды льдов льдам льдами льдах"
                + "|пес пса псу псом псе псы псов псам псами псах"
                + "|рот рта рту ртом рте рты ртов ртам ртами ртах"
                + "|лоб лба лбу лбом лбе лбы лбов лбам лбами лбах"
                + "|любовь любви любовью|ложь лжи ложью"
                + "|чудо чуда чуду чудом чуде чудеса чудес чудесам чудесами чудесах"
                + "|небо неба небу небом небе небеса небес небесам небесами небесах"
                + "|крыло крыла крылу крылом крыле крылья крыльев крыльям крыльями крыльях"
                + "|перо пера перу пером пере перья перьев перьям перьями перьях"
                + "|дерево дерева дереву деревом дереве деревья деревьев деревьям деревьями деревьях"
                + "|хозяин хозяина хозяину хозяином хозяине хозяева хозяев хозяевам хозяевами хозяевах"
                + "|господин господина господину господином господине господа господ господам господами господах"
                + "|черт черта черту чертом черте черти чертей чертям чертями чертях"
                + "|сосед соседа соседу соседом соседе соседи соседей соседям соседями соседях").split("\\|")) {
            irregular(Arrays.asList(forms.split(" ")));
        }
        for (String word : "время имя племя пламя знамя семя стремя бремя".split(" ")) {
            String stem = word.substring(0, word.length() - 1);
            irregular(Arrays.asList(word, stem + "ени", stem + "енем", stem + "ена", stem + "ен", stem + "енам",
                    stem + "енами", stem + "енах", stem + "ян"));
        }
    }

    private final Set<String> mForms = new LinkedHashSet<>();

    private WordForms() {
    }

    private static void irregular(@NonNull List<String> forms) {
        IRREGULAR.put(forms.get(0), forms);
        for (String form : forms) {
            // the plural that is written first: "люди", "друзья", "времена", "львы"
            if (form.length() > 2 && !IRREGULAR.containsKey(form) && "аяыи".indexOf(last(form)) >= 0
                    && !form.endsWith("ами") && !form.endsWith("ями") && !form.endsWith("ьми")) {
                IRREGULAR.put(form, forms);
            }
        }
    }

    /** {@code word} and its other forms. */
    @NonNull
    public static Set<String> of(@NonNull String word) {
        WordForms forms = new WordForms();
        forms.mForms.add(word);
        List<String> irregular = IRREGULAR.get(word);
        if (irregular != null) {
            forms.mForms.addAll(irregular);
        } else if (word.length() > 1 && !FIXED.contains(word) && isRussian(word)) {
            forms.adjective(word);
            forms.noun(word);
        }
        return forms.mForms;
    }

    private static boolean isRussian(@NonNull String word) {
        for (int i = 0; i < word.length(); i++) {
            if (word.charAt(i) < 'а' || word.charAt(i) > 'я') {
                return false;
            }
        }
        return true;
    }

    private void add(@NonNull String stem, @NonNull String endings) {
        for (String ending : endings.split(" ")) {
            mForms.add(stem + ending);
        }
    }

    private void adjective(@NonNull String word) {
        int n = word.length() - 2;
        if (n < 2) {
            return;
        }
        String stem = word.substring(0, n);
        String ending = word.substring(n);
        char end = last(stem);
        boolean first = "ый ий ая яя ое ее ые ие".contains(ending)
                || ending.equals("ой") && (n > 2 && "нвкшжгтд".indexOf(end) >= 0 || word.equals("злой"));
        if (!first || VOWELS.indexOf(end) >= 0 || end == 'ь') {
            return;
        }
        if (VELAR.indexOf(end) >= 0) {
            add(stem, "ий ая ое ие ого ому им ом их ими ую ой ою");
        } else if (HUSH.indexOf(end) >= 0) {
            add(stem, "ий ая ее ое ие его ого ему ому им ем ом их ими ую ей ой ею ою");
            add(stem + 'ь', "я е и его ему им ем их ими ю ей ею"); // волчий
        } else if (ending.equals("ий") || ending.equals("яя") || ending.equals("ее") || ending.equals("ие")) {
            if (end == 'н') {
                add(stem, "ий яя ее ие его ему им ем их ими юю ей ею");
            }
        } else {
            add(stem, "ый ая ое ые ого ому ым ом ых ыми ую ой ою");
        }
    }

    private void noun(@NonNull String word) {
        String stem = word.substring(0, word.length() - 1);
        char end = last(word);
        char before = last(stem);
        switch (end) {
            case 'ь':
                soft(stem, isFeminine(word));
                break;
            case 'й':
                add(stem, "я ю ем е и ев ям ями ях");
                if (before == 'е' && stem.length() > 3) {
                    add(stem.substring(0, stem.length() - 1) + 'ь', "я ю ем е и ев ям ями ях"); // соловей
                }
                break;
            case 'а':
                hard(stem, "а у е ой ою ам ами ах");
                mForms.add(stem);
                bare(stem, "");
                if (stem.length() > 2) { // the plural: дела, слова, города, чудовища
                    add(stem, isSoftened(before) ? "е ем" : "о ом ов");
                }
                break;
            case 'я':
                add(stem, "и е ю ей ею ям ями ях ем");
                if (VOWELS.indexOf(before) >= 0) {
                    mForms.add(stem + 'й');
                } else if (before == 'ь') {
                    add(stem.substring(0, stem.length() - 1), "ей ий");
                    mForms.add(stem + "ев");
                } else {
                    mForms.add(stem + 'ь');
                    bare(stem, "ь");
                    bare(stem, "");
                }
                break;
            case 'о':
                add(stem, "а у ом е ам ами ах");
                mForms.add(stem);
                bare(stem, "");
                break;
            case 'е':
                neuter(stem, before);
                break;
            case 'ы':
                if (stem.length() > 1) {
                    hard(stem, "а у ом ой ою е ов ам ами ах");
                    mForms.add(stem);
                    bare(stem, "");
                }
                break;
            case 'и':
                plural(stem, before);
                break;
            default:
                if (VOWELS.indexOf(end) < 0) {
                    masculine(word, end);
                }
        }
    }

    private void masculine(@NonNull String word, char end) {
        hard(word, "а у ом е ов ам ами ах");
        int n = word.length();
        if (n > 3 && (last(word.substring(0, n - 1)) == 'о' || last(word.substring(0, n - 1)) == 'е')
                && "цклрн".indexOf(end) >= 0) { // a vowel that comes and goes: отец — отца, замок — замка
            String root = word.substring(0, n - 2);
            char before = last(root);
            if (VOWELS.indexOf(before) >= 0) {
                hard(root + 'й' + end, "а у ом е ов ам ами ах"); // боец — бойца
            } else {
                hard(root + end, "а у ом е ов ам ами ах");
                if (end == 'ц' && before == 'л' || end == 'к') {
                    hard(root + 'ь' + end, "а у ом е ов ам ами ах"); // владелец — владельца, зверек — зверька
                }
            }
        }
        if (n > 5 && (word.endsWith("анин") || word.endsWith("янин"))) {
            people(word.substring(0, n - 2));
        }
        if (n > 5 && (word.endsWith("енок") || word.endsWith("онок"))) { // котенок — котята, волчонок — волчата
            String cub = word.substring(0, n - 4);
            add(cub, HUSH.indexOf(last(cub)) >= 0 ? "ата ат атам атами атах" : "ята ят ятам ятами ятах");
        }
        if (n > 4 && (word.endsWith("ов") || word.endsWith("ев") || word.endsWith("ин"))) {
            add(word, "ым ой ых ыми"); // a surname
        }
    }

    /** Марсианин: марсиане. */
    private void people(@NonNull String stem) {
        add(stem, "е ам ами ах");
        mForms.add(stem);
        add(stem + "ин", "а у ом е");
        mForms.add(stem + "ин");
    }

    private void neuter(@NonNull String stem, char before) {
        if (stem.length() > 4 && (stem.endsWith("ан") || stem.endsWith("ян"))) {
            people(stem);
        }
        if (before == 'и') {
            add(stem, "я ю ем и й ям ями ях");
        } else if (before == 'ь') {
            add(stem, "я ю ем и ев ям ями ях");
            mForms.add(stem.substring(0, stem.length() - 1) + "ий"); // ущелье — ущелий
        } else if (isSoftened(before)) {
            add(stem, "а у ем ам ами ах");
            mForms.add(stem);
            bare(stem, "");
        } else if (VOWELS.indexOf(before) < 0) {
            add(stem, "я ю ем и ей ям ями ях");
        }
    }

    /** Of a plural in "и": маги, сказки, мечи, герои, звери, песни. */
    private void plural(@NonNull String stem, char before) {
        if (stem.length() < 2) {
            return;
        }
        if (VELAR.indexOf(before) >= 0) {
            hard(stem, "а у ом ой ою е ов ам ами ах");
            mForms.add(stem);
            bare(stem, "");
        } else if (HUSH.indexOf(before) >= 0) {
            hard(stem, "а у ом ой ою е ам ами ах");
            mForms.add(stem);
            add(stem, "ь ью");
        } else if (VOWELS.indexOf(before) >= 0) {
            add(stem, "й я ю ем ей ею е ев ям ями ях");
        } else if (before == 'ь') { // семьи, соловьи
            add(stem, "я ю ем ей ею е ев ям ями ях");
            add(stem.substring(0, stem.length() - 1), "ей ий");
        } else {
            soft(stem, isFeminine(stem + 'ь'));
            if (!isFeminine(stem + 'ь')) {
                bare(stem, "ь");
                bare(stem, "");
            }
        }
    }

    /** The endings after a hard consonant, as the spelling has them after this one. */
    private void hard(@NonNull String stem, @NonNull String endings) {
        char end = last(stem);
        add(stem, endings);
        boolean hush = HUSH.indexOf(end) >= 0;
        mForms.add(stem + (hush || VELAR.indexOf(end) >= 0 ? 'и' : 'ы'));
        if (hush) {
            add(stem, "ем ей ею");
        } else if (end == 'ц') {
            add(stem, "ем ев ей ею");
        }
    }

    private void soft(@NonNull String stem, boolean feminine) {
        char end = last(stem);
        add(stem, HUSH.indexOf(end) >= 0 ? "ь и ью ей ам ами ах" : feminine ? "ь и ью ей ям ями ях"
                : "ь я ю ем е и ью ей ям ями ях");
        int n = stem.length();
        if (n > 3 && !feminine && (stem.charAt(n - 2) == 'о' || stem.charAt(n - 2) == 'е')) {
            add(stem.substring(0, n - 2) + end, "я ю ем е и ей ям ями ях"); // огонь — огня
        } else if (n > 4 && stem.endsWith("ков")) {
            add(stem.substring(0, n - 2) + end, "и ей ам ами ах ям ями ях"); // церковь — церкви
        }
    }

    /** Кость, жизнь, кровь: never "костя". */
    private static boolean isFeminine(@NonNull String word) {
        return word.endsWith("сть") && !word.equals("гость") && !word.equals("тесть") || word.endsWith("знь")
                || word.endsWith("вь") && !word.equals("червь");
    }

    /** The form without an ending, with the vowel that comes between its last two consonants: сказка — сказок. */
    private void bare(@NonNull String stem, @NonNull String sign) {
        int n = stem.length();
        char end = last(stem);
        if (n < 3 || VOWELS.indexOf(end) >= 0 || end == 'ь' || end == 'й') {
            return;
        }
        char before = stem.charAt(n - 2);
        String root = stem.substring(0, n - 2);
        if (before == 'ь' || before == 'й') {
            mForms.add(root + 'е' + end + sign); // судеб, троек
            if (before == 'ь' && end == 'ц') {
                mForms.add(root + "ец"); // владелец
            }
        } else if (VOWELS.indexOf(before) < 0 && "клнрц".indexOf(end) >= 0) {
            mForms.add(root + before + 'о' + end + sign);
            mForms.add(root + before + 'е' + end + sign);
        }
    }

    private static boolean isSoftened(char c) {
        return HUSH.indexOf(c) >= 0 || c == 'ц';
    }

    private static char last(@NonNull String word) {
        return word.charAt(word.length() - 1);
    }
}
