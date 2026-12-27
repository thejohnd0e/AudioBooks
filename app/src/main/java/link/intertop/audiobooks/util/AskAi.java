package link.intertop.audiobooks.util;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.dialogs.PaletteDialogBuilder;
import java.net.URLEncoder;

/**
 * «Спросить AI» of a book's page ({@link link.intertop.audiobooks.model.AiQuestions}) and «Что ещё послушать»: hand a
 * question to the AI app of the question, or else to the one picked once for them all («Что ещё послушать» asks on every
 * tap, {@link link.intertop.audiobooks.dialogs.AiChooser}). Nothing is sent by the app itself and no
 * key is needed: the question goes through the system's share,
 * straight to that app; without the app installed, its site opens with the question in the address, or, on a site
 * that does not read it there (Gemini, DeepSeek) or for a long one, with the question copied for pasting; so is an app
 * that takes no shared text (Qwen). The pure parts
 * (the apps, the site address) are tested; {@link #ask} is the thin Android part.
 */
public final class AskAi {

    public static final String PREF = "pref_ai_app";
    /** A longer site address is not risked: servers refuse them from about 8 KB (a Cyrillic letter takes 6). */
    static final int MAX_ADDRESS = 6000;

    /**
     * The apps on offer; the first is the default. {@code web} takes the question at its end; {@code null} when the
     * site ignores it (checked 21.12.2026: Gemini opens an empty chat, DeepSeek asks to sign in and drops it).
     * Z.ai is not here: it has no app of its own (27.12.2026), those under its name are strangers'.
     */
    public enum App {
        CHATGPT("chatgpt", "ChatGPT", "com.openai.chatgpt", "https://chatgpt.com/?q=", "https://chatgpt.com/", Vpn.NEEDED),
        CLAUDE("claude", "Claude", "com.anthropic.claude", "https://claude.ai/new?q=", "https://claude.ai/new", Vpn.NEEDED),
        GROK("grok", "Grok", "ai.x.grok", "https://grok.com/?q=", "https://grok.com/", Vpn.NEEDED),
        PERPLEXITY("perplexity", "Perplexity", "ai.perplexity.app.android",
                "https://www.perplexity.ai/search?q=", "https://www.perplexity.ai/", Vpn.NOT_NEEDED),
        GEMINI("gemini", "Gemini", "com.google.android.apps.bard", null, "https://gemini.google.com/app", Vpn.NEEDED),
        DEEPSEEK("deepseek", "DeepSeek", "com.deepseek.chat", null, "https://chat.deepseek.com/", Vpn.NOT_NEEDED),
        /** Two apps of Alibaba's, "Qwen" and "Qwen Studio"; neither takes shared text (checked 27.12.2026). */
        QWEN("qwen", "Qwen", "com.tongyi.intl", "https://chat.qwen.ai/?text=", "https://chat.qwen.ai/", Vpn.UNKNOWN) {
            @Override
            public String[] packages() {
                return new String[] {pkg, "ai.qwenlm.chat.android"};
            }

            @Override
            boolean takesText() {
                return false;
            }
        },
        KIMI("kimi", "Kimi", "com.moonshot.kimichat",
                "https://www.kimi.com/_prefill_chat?send_immediately=false&prefill_prompt=", "https://www.kimi.com/",
                Vpn.UNKNOWN);

        public final String id;
        public final String label;
        public final String pkg;
        @Nullable
        final String web;
        public final String siteUrl;
        public final Vpn vpn;

        App(String id, String label, String pkg, @Nullable String web, String siteUrl, Vpn vpn) {
            this.id = id;
            this.label = label;
            this.pkg = pkg;
            this.web = web;
            this.siteUrl = siteUrl;
            this.vpn = vpn;
        }

        /** Its Android apps, any of which will do; the manifest names them all. */
        public String[] packages() {
            return new String[] {pkg};
        }

        /** Its Android app takes the question by the system's share. */
        boolean takesText() {
            return true;
        }

        /** The app of {@code id}; null for none, or for one this version does not know. */
        @Nullable
        public static App of(@Nullable String id) {
            for (App app : values()) {
                if (app.id.equals(id)) {
                    return app;
                }
            }
            return null;
        }

        /** The app of {@code id}; anything else is the default. */
        @NonNull
        public static App parse(@Nullable String id) {
            App app = of(id);
            return app == null ? CHATGPT : app;
        }
    }

    /** Whether it opens in Russia without a VPN, as far as known on 21.12.2026: said in the list, may change. */
    public enum Vpn {
        NEEDED, NOT_NEEDED, UNKNOWN
    }

    private AskAi() {
    }

    /** The AI app picked last time; the default before any pick. */
    @NonNull
    public static App selected(@NonNull SharedPreferences prefs) {
        return App.parse(prefs.getString(PREF, null));
    }

    /** The AI picked before, which every question without one of its own goes to; null before any pick. */
    @Nullable
    public static App remembered(@NonNull SharedPreferences prefs) {
        return App.of(prefs.getString(PREF, null));
    }

    /** Remembers the pick: it stands first in the list next time. */
    public static void remember(@NonNull SharedPreferences prefs, @NonNull App app) {
        prefs.edit().putString(PREF, app.id).apply();
    }

    /**
     * The order of the list: the last pick first (none before the first pick), then the installed apps, then the
     * rest, each part in the order of {@link App}.
     */
    @NonNull
    public static java.util.List<App> order(@Nullable String lastId, @NonNull java.util.Set<App> installed) {
        java.util.List<App> list = new java.util.ArrayList<>();
        for (App app : App.values()) {
            if (app.id.equals(lastId)) {
                list.add(app);
            }
        }
        for (App app : App.values()) {
            if (!list.contains(app) && installed.contains(app)) {
                list.add(app);
            }
        }
        for (App app : App.values()) {
            if (!list.contains(app)) {
                list.add(app);
            }
        }
        return list;
    }

    /** The site address of {@code app} with the question in it; its plain address when the site cannot take it so. */
    @NonNull
    public static String webAddress(@NonNull App app, @NonNull String question) {
        if (app.web == null) {
            return app.siteUrl;
        }
        try {
            String address = app.web + URLEncoder.encode(question, "UTF-8");
            return address.length() > MAX_ADDRESS ? app.siteUrl : address;
        } catch (java.io.UnsupportedEncodingException e) {
            return app.siteUrl;
        }
    }

    /**
     * Opens {@code app} with the question, or its site when it is not installed; without an app the user picks one
     * first.
     */
    public static void ask(@NonNull Activity activity, @NonNull SharedPreferences prefs, @Nullable App app,
            @NonNull String question) {
        if (app != null) {
            askWith(activity, app, question);
            return;
        }
        link.intertop.audiobooks.dialogs.AiChooser.show(activity, prefs, picked -> askWith(activity, picked, question));
    }

    private static void askWith(@NonNull Activity activity, @NonNull App app, @NonNull String question) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, question)
                .setPackage(app.pkg);
        try {
            activity.startActivity(send);
            return;
        } catch (ActivityNotFoundException | SecurityException e) {
            // not installed (or does not take shared text): the site below
        }
        if (openToPaste(activity, app, question)) {
            return;
        }
        String address = webAddress(app, question);
        if (address.equals(app.siteUrl)) {
            // the site would open an empty chat: the question goes with the clipboard
            copyToClipboard(activity, question);
            Toast.makeText(activity, activity.getString(R.string.ask_ai_pasted, app.label), Toast.LENGTH_LONG).show();
        }
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, R.string.ask_ai_failed, Toast.LENGTH_LONG).show();
        }
    }

    /** An installed app that takes no shared text: opens it with the question in the clipboard. */
    private static boolean openToPaste(@NonNull Activity activity, @NonNull App app, @NonNull String question) {
        if (app.takesText()) {
            return false;
        }
        for (String pkg : app.packages()) {
            Intent open = activity.getPackageManager().getLaunchIntentForPackage(pkg);
            if (open == null) {
                continue;
            }
            try {
                activity.startActivity(open);
            } catch (ActivityNotFoundException | SecurityException e) {
                continue;
            }
            copyToClipboard(activity, question);
            Toast.makeText(activity, activity.getString(R.string.ask_ai_pasted, app.label), Toast.LENGTH_LONG).show();
            return true;
        }
        return false;
    }

    /**
     * Sends a recommendation prompt to the chosen AI app; when the app is not installed, offers to copy the prompt
     * and open the AI website instead of putting the user's book list into the URL.
     */
    public static void askRecommendation(@NonNull Activity activity, @NonNull SharedPreferences prefs,
            @NonNull String question) {
        link.intertop.audiobooks.dialogs.AiChooser.show(activity, prefs, app -> recommendWith(activity, app, question));
    }

    private static void recommendWith(@NonNull Activity activity, @NonNull App app, @NonNull String question) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, question)
                .setPackage(app.pkg);
        try {
            activity.startActivity(send);
            return;
        } catch (ActivityNotFoundException | SecurityException e) {
            // not installed (or does not take shared text): offer clipboard + plain site
        }
        if (openToPaste(activity, app, question)) {
            return;
        }
        new PaletteDialogBuilder(activity)
                .setTitle(activity.getString(R.string.recommend_ai_not_installed_title, app.label))
                .setMessage(activity.getString(R.string.recommend_ai_not_installed_message, app.label))
                .setPositiveButton(R.string.recommend_ai_copy_and_open, (d, which) -> {
                    copyToClipboard(activity, question);
                    Toast.makeText(activity, R.string.recommend_ai_copied, Toast.LENGTH_SHORT).show();
                    try {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(app.siteUrl)));
                    } catch (ActivityNotFoundException ex) {
                        Toast.makeText(activity, R.string.browser_not_found, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNeutralButton(R.string.recommend_ai_copy_only, (d, which) -> {
                    copyToClipboard(activity, question);
                    Toast.makeText(activity, R.string.recommend_ai_copied, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static void copyToClipboard(@NonNull Context context, @NonNull String text) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("ai_question", text));
        }
    }
}
