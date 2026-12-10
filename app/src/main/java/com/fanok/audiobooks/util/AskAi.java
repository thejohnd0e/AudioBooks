package com.fanok.audiobooks.util;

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
import com.fanok.audiobooks.R;
import com.fanok.audiobooks.dialogs.PaletteDialogBuilder;
import java.net.URLEncoder;

/**
 * «Спросить AI»: hands a question about the book to the AI app the user chose in the settings. Nothing is sent by
 * the app itself and no key is needed: the question (the title and the author only) goes through the system's share,
 * straight to that app; without the app installed, its site opens with the question in the address. The pure parts
 * (the apps, the question, the site address) are tested; {@link #ask} is the thin Android part.
 */
public final class AskAi {

    public static final String PREF = "pref_ai_app";

    /** The apps on offer; the first is the default. {@code web} takes the question after "q=". */
    public enum App {
        CHATGPT("chatgpt", "ChatGPT", "com.openai.chatgpt", "https://chatgpt.com/?q=", "https://chatgpt.com/"),
        CLAUDE("claude", "Claude", "com.anthropic.claude", "https://claude.ai/new?q=", "https://claude.ai/new"),
        GROK("grok", "Grok", "ai.x.grok", "https://grok.com/?q=", "https://grok.com/"),
        PERPLEXITY("perplexity", "Perplexity", "ai.perplexity.app.android",
                "https://www.perplexity.ai/search?q=", "https://www.perplexity.ai/");

        public final String id;
        public final String label;
        public final String pkg;
        final String web;
        public final String siteUrl;

        App(String id, String label, String pkg, String web, String siteUrl) {
            this.id = id;
            this.label = label;
            this.pkg = pkg;
            this.web = web;
            this.siteUrl = siteUrl;
        }

        /** The app of {@code id}; anything else is the default. */
        @NonNull
        public static App parse(@Nullable String id) {
            for (App app : values()) {
                if (app.id.equals(id)) {
                    return app;
                }
            }
            return CHATGPT;
        }
    }

    private AskAi() {
    }

    /** The AI app currently chosen in preferences. */
    @NonNull
    public static App selected(@NonNull SharedPreferences prefs) {
        return App.parse(prefs.getString(PREF, null));
    }

    /** The question about the book: its title and, when known, its author. Never the user's own data. */
    @NonNull
    public static String question(@NonNull String template, @Nullable String title, @Nullable String author) {
        String name = title == null ? "" : title.trim();
        String by = author == null ? "" : author.trim();
        return String.format(template, name, by.isEmpty() ? "—" : by);
    }

    /** The site address of {@code app} with the question in it. */
    @NonNull
    public static String webAddress(@NonNull App app, @NonNull String question) {
        try {
            return app.web + URLEncoder.encode(question, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return app.web;
        }
    }

    /** Opens the chosen app with the question; its site when the app is not installed. */
    public static void ask(@NonNull Activity activity, @NonNull SharedPreferences prefs, @Nullable String title,
            @Nullable String author) {
        App app = selected(prefs);
        String question = question(activity.getString(R.string.ask_ai_question), title, author);
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, question)
                .setPackage(app.pkg);
        try {
            activity.startActivity(send);
            return;
        } catch (ActivityNotFoundException | SecurityException e) {
            // not installed (or does not take shared text): the site below
        }
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(webAddress(app, question))));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, R.string.ask_ai_failed, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Sends a recommendation prompt to the chosen AI app; when the app is not installed, offers to copy the prompt
     * and open the AI website instead of putting the user's book list into the URL.
     */
    public static void askRecommendation(@NonNull Activity activity, @NonNull SharedPreferences prefs,
            @NonNull String question) {
        App app = selected(prefs);
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, question)
                .setPackage(app.pkg);
        try {
            activity.startActivity(send);
            return;
        } catch (ActivityNotFoundException | SecurityException e) {
            // not installed (or does not take shared text): offer clipboard + plain site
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
