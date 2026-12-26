package link.intertop.audiobooks.policy;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import link.intertop.audiobooks.R;

/**
 * Where an author is from, as {@link AuthorFacts} knows it: the order is the bit in assets/people/authors.bin (STATES of
 * tools/authors/build_authors.py), and the names are kept in the listener's rules.
 */
public enum Country {
    /** With the Soviet Union and the Empire, but for the authors of the other nations that came out of them. */
    RU(R.string.country_ru),
    UA(R.string.country_ua),
    BY(R.string.country_by),
    US(R.string.country_us),
    GB(R.string.country_gb),
    FR(R.string.country_fr),
    DE(R.string.country_de),
    IT(R.string.country_it),
    ES(R.string.country_es),
    PL(R.string.country_pl),
    JP(R.string.country_jp),
    CN(R.string.country_cn),
    AU(R.string.country_au),
    AT(R.string.country_at),
    AZ(R.string.country_az),
    AR(R.string.country_ar),
    AM(R.string.country_am),
    BE(R.string.country_be),
    BG(R.string.country_bg),
    BR(R.string.country_br),
    HU(R.string.country_hu),
    GR(R.string.country_gr),
    GE(R.string.country_ge),
    DK(R.string.country_dk),
    IL(R.string.country_il),
    IN(R.string.country_in),
    IR(R.string.country_ir),
    IE(R.string.country_ie),
    IS(R.string.country_is),
    KZ(R.string.country_kz),
    CA(R.string.country_ca),
    KG(R.string.country_kg),
    CO(R.string.country_co),
    KR(R.string.country_kr),
    LV(R.string.country_lv),
    LT(R.string.country_lt),
    MX(R.string.country_mx),
    MD(R.string.country_md),
    NL(R.string.country_nl),
    NZ(R.string.country_nz),
    NO(R.string.country_no),
    PE(R.string.country_pe),
    PT(R.string.country_pt),
    RO(R.string.country_ro),
    TJ(R.string.country_tj),
    TR(R.string.country_tr),
    TM(R.string.country_tm),
    UZ(R.string.country_uz),
    FI(R.string.country_fi),
    CZ(R.string.country_cz),
    CL(R.string.country_cl),
    CH(R.string.country_ch),
    SE(R.string.country_se),
    EE(R.string.country_ee),
    ZA(R.string.country_za),
    /** The former Yugoslavia. */
    YU(R.string.country_yu),
    /** Greece and Rome, with Byzantium. */
    OLD(R.string.country_old),
    /** None of these. */
    OTHER(R.string.country_other);

    @StringRes
    public final int title;

    Country(@StringRes int title) {
        this.title = title;
    }

    long bit() {
        return 1L << ordinal();
    }

    /** As a listener looks for them: Russia, the others by the alphabet, {@link #OTHER}. */
    @NonNull
    public static List<Country> listed(@NonNull Context context) {
        List<Country> all = new ArrayList<>(Arrays.asList(values()));
        all.remove(RU);
        all.remove(OTHER);
        Collator alphabet = Collator.getInstance(new Locale("ru"));
        all.sort((a, b) -> alphabet.compare(context.getString(a.title), context.getString(b.title)));
        all.add(0, RU);
        all.add(OTHER);
        return all;
    }
}
