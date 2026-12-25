package link.intertop.audiobooks.pojo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Map;

/**
 * The backup of the AudioBooks app this one grew out of (7.0 and 7.1). Its release build was shrunk with the fields of
 * its backup renamed, so the file says {@code a}, {@code b}… where this app's says {@code mBooksFavorite}, {@code
 * name}…: letters in the order the fields were declared. Read off a release build of its last public source; the
 * chapter's book ({@code bookName} of a place) is not in the file.
 */
final class OldBackup {

    private static final String[] COLLECTIONS = {"mBooksFavorite", "mBooksHistory", "mAudio", "mAudioList"};
    private static final String[] BOOK = {"photo", "autor", "artist", "urlArtist", "urlAutor", "time", "series",
            "urlSeries", "genre", "urlGenre", "reting", "coments", "name", "url", "desc"};
    /** Where a book was stopped: its page, the chapter and the second. */
    private static final String[] PLACE = {"name", "url", "time", "timeStart", "timeFinish"};
    private static final String[] CHAPTER = {"bookUrl", "bookName", "audioName", "audioUrl", "time", "timeStart",
            "timeEnd"};

    private OldBackup() {
    }

    /**
     * {@code root} with this app's names, or null when it is no such backup: nothing but the four lists, and at least
     * one book in them. A row that is no book, place or chapter is left out, as one broken row of an app the user is
     * leaving is no reason to lose the rest; a list of nothing but such rows is no backup.
     */
    @Nullable
    static JsonObject read(@NonNull JsonObject root) {
        JsonObject result = new JsonObject();
        int kept = 0;
        for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
            int list = indexOf(entry.getKey(), COLLECTIONS.length);
            if (entry.getValue().isJsonNull()) {
                continue;
            }
            if (list < 0 || !entry.getValue().isJsonArray()) {
                return null;
            }
            JsonArray rows = entry.getValue().getAsJsonArray();
            JsonArray named = new JsonArray();
            for (JsonElement row : rows) {
                JsonObject item = row.isJsonObject()
                        ? named(row.getAsJsonObject(), list < 2 ? BOOK : list == 2 ? PLACE : CHAPTER) : null;
                if (item != null && (list < 2 ? isLink(item, "url") && isText(item, "name")
                        : list == 2 ? isLink(item, "url") && item.has("name")
                        : isLink(item, "bookUrl") && item.has("bookName"))) {
                    named.add(item);
                }
            }
            if (rows.size() > 0 && named.size() == 0) {
                return null;
            }
            if (list < 2) {
                kept += named.size();
            }
            result.add(COLLECTIONS[list], named);
        }
        return kept > 0 ? result : null;
    }

    /** {@code row} with the names its letters stand for; null when it has anything else in it. */
    @Nullable
    private static JsonObject named(JsonObject row, String[] names) {
        JsonObject item = new JsonObject();
        for (Map.Entry<String, JsonElement> field : row.entrySet()) {
            int index = indexOf(field.getKey(), names.length);
            if (index < 0 || !field.getValue().isJsonPrimitive()) {
                return null;
            }
            item.add(names[index], field.getValue());
        }
        return item;
    }

    private static int indexOf(String letter, int count) {
        int index = letter.length() == 1 ? letter.charAt(0) - 'a' : -1;
        return index >= 0 && index < count ? index : -1;
    }

    private static boolean isLink(JsonObject item, String name) {
        String value = item.has(name) ? item.get(name).getAsString() : "";
        return value.startsWith("http://") || value.startsWith("https://");
    }

    private static boolean isText(JsonObject item, String name) {
        return item.has(name) && !item.get(name).getAsString().trim().isEmpty();
    }
}
