package link.intertop.audiobooks.source;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.net.ScriptPage;
import link.intertop.audiobooks.net.SiteHttp;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * The passphrases of akniga's {@code hres}. The site changes them now and then (on 2026-11-26 last), and until the app
 * knew the new one no book of it played. The site's own player has it, computed by a scrambled script, so when no known
 * passphrase fits, the player is asked: the scripts of the book's page run in an empty one that can reach nothing
 * ({@link ScriptPage}), with a decryptor that only notes what it is given. The one that fits is kept for the next books.
 */
final class AknigaKeys {

    private static final String TAG = "AknigaKeys";
    /**
     * The passphrases the player's {@code getHres} tries in turn (its {@code assets3}, {@code assets} and the legacy
     * {@code assets2}), newest first.
     */
    static final List<String> KNOWN = Collections.unmodifiableList(Arrays.asList(
            "5Z7EGM9MaLvAlAWi69U4fzW4", "ymXEKzvUkuo5G03.1C159BD535E9793", "EKxtcg46V"));
    private static final String FILE = "akniga_keys";
    private static final String KEY_LEARNED = "learned";
    private static final int MAX_LEARNED = 5;
    private static final int MAX_LENGTH = 200;
    private static final long ANSWER_MS = 20_000;
    /** A player that did not help is not asked again for a while: every book would. */
    private static final long AGAIN_MS = 10 * 60_000;
    private static final Pattern PLAYER = Pattern.compile("([A-Za-z_$][\\w$]*)\\s*\\.\\s*getHres\\s*\\(");
    private static final Pattern NAME = Pattern.compile("[A-Za-z_$][\\w$]*");

    @Nullable
    private static volatile List<String> learned;
    @Nullable
    private static String askedPlayer;
    private static long askedAt;

    /** Runs scripts one after another and answers a question about them, as JSON. */
    interface Runner {
        @Nullable
        String ask(List<String> scripts, String question);
    }

    private AknigaKeys() {
    }

    /** Every passphrase known, the learned ones first. */
    @NonNull
    static List<String> all() {
        List<String> own = learned;
        if (own == null) {
            SharedPreferences prefs = prefs();
            own = prefs == null ? Collections.emptyList() : strings(prefs.getString(KEY_LEARNED, null));
            learned = own;
        }
        if (own.isEmpty()) {
            return KNOWN;
        }
        Set<String> all = new LinkedHashSet<>(own);
        all.addAll(KNOWN);
        return new ArrayList<>(all);
    }

    /**
     * Learns the passphrase of {@code hres}, which none of {@link #all} fits, from the player of the book's page. Best
     * effort: whatever goes wrong, the book fails as it did.
     */
    static synchronized void learn(@NonNull Document page, @NonNull String hres) {
        if (!Akniga.decryptHres(hres).isEmpty()) {
            return; // another book learned it while this one waited
        }
        App app = App.getInstance();
        String player = own(page).toString();
        if (app == null || own(page).isEmpty()
                || player.equals(askedPlayer) && SystemClock.elapsedRealtime() - askedAt < AGAIN_MS) {
            return;
        }
        askedPlayer = player;
        askedAt = SystemClock.elapsedRealtime();
        try {
            String key = find(scripts(page, url -> SiteHttp.body(SiteHttp.connect(url))), hres,
                    (scripts, question) -> ScriptPage.ask(app, scripts, question, ANSWER_MS));
            if (key != null) {
                keep(key);
                Log.i(TAG, "a new passphrase learned from the player");
            } else {
                Log.w(TAG, "the player did not tell the passphrase");
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "the player was not read", e);
        }
    }

    /** Reads a script by its address. */
    interface Reader {
        String read(String url) throws IOException;
    }

    /** The addresses of the site's own scripts on the page. */
    @NonNull
    private static Set<String> own(@NonNull Document page) {
        Set<String> urls = new LinkedHashSet<>();
        for (Element script : page.select("script[src]")) {
            if (Url.isHost(script.absUrl("src"), Url.SERVER_AKNIGA)) {
                urls.add(script.absUrl("src"));
            }
        }
        return urls;
    }

    /**
     * The scripts of the page in its order, those of other sites (ads, counters) left out: the player's file needs what
     * the page's own lines set before it, such as the session's key.
     */
    @NonNull
    static List<String> scripts(@NonNull Document page, @NonNull Reader reader) throws IOException {
        Set<String> own = own(page);
        List<String> scripts = new ArrayList<>();
        for (Element script : page.select("script")) {
            String type = script.attr("type");
            if (script.hasAttr("src")) {
                if (own.remove(script.absUrl("src"))) {
                    scripts.add(reader.read(script.absUrl("src")));
                }
            } else if ((type.isEmpty() || type.contains("javascript")) && !script.data().trim().isEmpty()) {
                scripts.add(script.data());
            }
        }
        return scripts;
    }

    /** The passphrase of {@code hres} among those the player in {@code scripts} tries; null when there is none. */
    @Nullable
    static String find(@NonNull List<String> scripts, @NonNull String hres, @NonNull Runner runner) {
        for (String key : strings(runner.ask(scripts, question(playerNames(scripts))))) {
            if (!key.isEmpty() && key.length() <= MAX_LENGTH
                    && !Akniga.decryptHres(hres, Collections.singletonList(key)).isEmpty()) {
                return key;
            }
        }
        return null;
    }

    /** What the scripts call the object with {@code getHres}. */
    @NonNull
    static Set<String> playerNames(@NonNull List<String> scripts) {
        Set<String> names = new LinkedHashSet<>();
        for (String script : scripts) {
            Matcher m = PLAYER.matcher(script);
            while (m.find()) {
                names.add(m.group(1));
            }
        }
        names.remove("this");
        return names;
    }

    /**
     * Has the player decrypt nothing, with a decryptor that notes the passphrase it is given and fails, so that the
     * player goes on to its next one; the answer is the list of them. The player is looked for by its names (a
     * {@code let} or {@code const} is no property of the window), then among the window's objects.
     */
    @NonNull
    static String question(@NonNull Set<String> names) {
        StringBuilder found = new StringBuilder();
        for (String name : names) {
            if (NAME.matcher(name).matches()) {
                found.append("try{p.push(").append(name).append(")}catch(e){}");
            }
        }
        return "(function(){var keys=[],p=[];"
                + "function note(text,key){if(typeof key==='string'&&keys.indexOf(key)<0)keys.push(key);"
                + "throw new Error('noted')}"
                + "var none={parse:function(){return{}},stringify:function(){return''}};"
                + "try{if(typeof CryptoJS==='undefined')window.CryptoJS={enc:{Utf8:none,Hex:none,Base64:none},"
                + "lib:{CipherParams:{create:function(o){return o}}}}}catch(e){}"
                + "try{CryptoJS.AES={decrypt:note,encrypt:note}}catch(e){}"
                + "try{CryptoJS.AES.decrypt=note}catch(e){}"
                + found
                + "try{Object.getOwnPropertyNames(window).forEach(function(n){try{var o=window[n];"
                + "if(o&&typeof o==='object'&&typeof o.getHres==='function')p.push(o)}catch(e){}})}catch(e){}"
                + "p.forEach(function(o){try{o.getHres('{\"ct\":\"AAAAAAAAAAAAAAAAAAAAAA==\","
                + "\"iv\":\"00000000000000000000000000000000\",\"s\":\"0000000000000000\"}')}catch(e){}});"
                + "return keys})()";
    }

    private static void keep(String key) {
        List<String> own = new ArrayList<>();
        own.add(key);
        for (String old : strings(prefs().getString(KEY_LEARNED, null))) {
            if (own.size() < MAX_LEARNED && !own.contains(old)) {
                own.add(old);
            }
        }
        learned = own;
        prefs().edit().putString(KEY_LEARNED, new Gson().toJson(own)).apply();
    }

    /** The strings of a JSON list; empty for anything else. */
    @NonNull
    private static List<String> strings(@Nullable String json) {
        List<String> result = new ArrayList<>();
        try {
            JsonElement list = json == null ? null : JsonParser.parseString(json);
            if (list != null && list.isJsonArray()) {
                for (JsonElement item : (JsonArray) list) {
                    if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
                        result.add(item.getAsString());
                    }
                }
            }
        } catch (JsonParseException e) {
            // no list
        }
        return result;
    }

    /** Null without the app (JVM tests). */
    @Nullable
    private static SharedPreferences prefs() {
        App app = App.getInstance();
        return app == null ? null : app.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
