package link.intertop.audiobooks.service;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import link.intertop.audiobooks.R;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The three live streams of staroeradio.ru, as its front page lists them ("Слушать в других проигрывателях"). */
public enum RadioStation {
    STAROE("ices128", R.string.radio_staroe, R.string.radio_staroe_about),
    DETSKOE("detskoe128", R.string.radio_detskoe, R.string.radio_detskoe_about),
    MUSIC("music128", R.string.radio_music, R.string.radio_music_about);

    /** The streams' server: a bare address without HTTPS, the one exception in {@code network_security_config}. */
    public static final String HOST = "195.91.237.50";

    private static final Pattern URL_LINE = Pattern.compile("(?m)^\\s*(https?://\\S+)\\s*$");

    private final String mount;
    @StringRes
    public final int title;
    @StringRes
    public final int about;

    RadioStation(String mount, @StringRes int title, @StringRes int about) {
        this.mount = mount;
        this.title = title;
        this.about = about;
    }

    /** The stream's address as it is known now. */
    @NonNull
    String streamUrl() {
        return "http://" + HOST + ":8000/" + mount;
    }

    /** The site's playlist with the stream's address: read when the known address does not answer. */
    @NonNull
    String playlistUrl() {
        return "https://staroeradio.ru/" + mount + ".m3u";
    }

    /** The first address of an M3U playlist, or null. */
    @Nullable
    static String addressIn(@Nullable String playlist) {
        Matcher m = URL_LINE.matcher(playlist == null ? "" : playlist);
        return m.find() ? m.group(1) : null;
    }

    @Nullable
    static RadioStation of(@Nullable String name) {
        for (RadioStation station : values()) {
            if (station.name().equals(name)) {
                return station;
            }
        }
        return null;
    }
}
