package link.intertop.audiobooks.search;

import androidx.annotation.NonNull;
import link.intertop.audiobooks.search.SearchUi.Empty;
import link.intertop.audiobooks.search.SearchUi.Pass;
import link.intertop.audiobooks.search.SearchUi.State;

/** The one button beside the search's summary: what helps now, or the details nobody needs until they ask. */
public enum SearchAction {

    NONE,
    STOP,
    /** Ask the selected site again: it did not answer. */
    RETRY_SITE,
    /** Show what only the listener's own «Не показывать» keeps from an empty list. */
    SHOW_HIDDEN,
    /** Drop the scope and the genres that hide everything found. */
    EVERYWHERE,
    /** Ask the sites that did not answer again: there is nothing else to show. */
    RETRY,
    MORE,
    /** The date of saved results, the sites that did not answer and the like ({@link #hasDetails}). */
    DETAILS;

    @NonNull
    public static SearchAction of(@NonNull State s) {
        if (s.pass == Pass.RUNNING) {
            return STOP;
        }
        if (s.empty == Empty.TAB_FAILED && s.tab != null) {
            return RETRY_SITE;
        }
        if (onlyRulesHide(s)) {
            return SHOW_HIDDEN;
        }
        if (s.empty == Empty.SCOPE_HID_ALL) {
            return EVERYWHERE;
        }
        if (s.rows.isEmpty() && !s.failed.isEmpty()) {
            return RETRY;
        }
        if (hasDetails(s)) {
            return DETAILS;
        }
        return hasMore(s) ? MORE : NONE;
    }

    /** Nothing is listed, and only because the listener does not want to see what was found. */
    public static boolean onlyRulesHide(@NonNull State s) {
        return s.empty == Empty.SCOPE_HID_ALL && s.hiddenByRules > 0 && s.hiddenByScope == 0;
    }

    public static boolean hasDetails(@NonNull State s) {
        return s.input.restoredAt > 0 || !s.failed.isEmpty() || !s.waiting.isEmpty() || s.hiddenByScope > 0
                || s.unknown > 0;
    }

    /** The sites have further pages for the whole list. */
    public static boolean hasMore(@NonNull State s) {
        return s.hasMore && s.tab == null && s.pass == Pass.DONE;
    }
}
