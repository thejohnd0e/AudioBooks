package link.intertop.audiobooks.net;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.util.Locale;

/**
 * "Свой прокси": the server of the proxy mode ({@link AppProxy#MODE_BUILTIN}) — its type, address and optional
 * login. The app ships no server of its own: until the user saves one, the config is empty and the mode carries
 * nothing. Every value is stored only when the user saves the dialog.
 */
public final class ProxyConfig {

    public static final String PREF_TYPE = "pref_proxy_type";
    public static final String PREF_HOST = "pref_proxy_host";
    public static final String PREF_PORT = "pref_proxy_port";
    public static final String PREF_USER = "pref_proxy_user";
    public static final String PREF_PASSWORD = "pref_proxy_password";

    /** A SOCKS5 proxy, or an HTTP one (it tunnels https sites with CONNECT); an HTTPS proxy is not supported. */
    public static final String TYPE_SOCKS = "socks5";
    public static final String TYPE_HTTP = "http";

    /** The field the user must fix, for {@link #check}. */
    public enum Problem { NONE, HOST, PORT, USER }

    @NonNull
    public final String type;
    @NonNull
    public final String host;
    /** 0 when not set. */
    public final int port;
    @NonNull
    public final String user;
    @NonNull
    public final String password;

    public ProxyConfig(@NonNull String type, @NonNull String host, int port, @NonNull String user,
            @NonNull String password) {
        this.type = TYPE_HTTP.equals(type) ? TYPE_HTTP : TYPE_SOCKS;
        this.host = host.trim();
        this.port = port;
        this.user = user;
        this.password = password;
    }

    /** No server: the app ships none, so a fresh install has nothing to route through until the user sets one. */
    @NonNull
    public static ProxyConfig empty() {
        return new ProxyConfig(TYPE_SOCKS, "", 0, "", "");
    }

    /** The stored values; a missing or wrongly typed one is empty. */
    @NonNull
    public static ProxyConfig read(@NonNull SharedPreferences prefs) {
        ProxyConfig none = empty();
        int port;
        try {
            port = prefs.getInt(PREF_PORT, none.port);
        } catch (ClassCastException e) {
            port = none.port;
        }
        return new ProxyConfig(string(prefs, PREF_TYPE, none.type), string(prefs, PREF_HOST, none.host), port,
                string(prefs, PREF_USER, none.user), string(prefs, PREF_PASSWORD, none.password));
    }

    /** Stores every value. */
    public void save(@NonNull SharedPreferences prefs) {
        prefs.edit()
                .putString(PREF_TYPE, type)
                .putString(PREF_HOST, host)
                .putInt(PREF_PORT, port)
                .putString(PREF_USER, user)
                .putString(PREF_PASSWORD, password)
                .apply();
    }

    /** Back to no server: every stored value goes. */
    public static void reset(@NonNull SharedPreferences prefs) {
        prefs.edit().remove(PREF_TYPE).remove(PREF_HOST).remove(PREF_PORT).remove(PREF_USER).remove(PREF_PASSWORD)
                .apply();
    }

    /** A server is set: an address and a port. */
    public boolean usable() {
        return check(host, port, user, password) == Problem.NONE;
    }

    /** The route to this server; the address stays unresolved, so the proxy resolves the sites' names. */
    @NonNull
    public Proxy toProxy() {
        return new Proxy(TYPE_HTTP.equals(type) ? Proxy.Type.HTTP : Proxy.Type.SOCKS,
                InetSocketAddress.createUnresolved(host.isEmpty() ? "localhost" : host, Math.max(port, 1)));
    }

    /** True when {@code host}:{@code port} is this server (the one to give the login to). */
    public boolean isAt(@Nullable String host, int port) {
        return host != null && !this.host.isEmpty() && this.host.equalsIgnoreCase(host) && this.port == port;
    }

    /** {@code type://host:port}, for the settings. */
    @NonNull
    public String label() {
        return type + "://" + host + ":" + port;
    }

    /**
     * Pure: what is wrong with the values, the first field first. A host name or IP address, a port 1–65535, and a
     * login whenever there is a password (SOCKS5 and HTTP both send them as a pair).
     */
    @NonNull
    public static Problem check(@NonNull String host, int port, @NonNull String user, @NonNull String password) {
        String h = host.trim();
        // a name or IPv4 address, or an IPv6 one without brackets; never a scheme, a login or a port of its own
        boolean name = h.matches("[A-Za-z0-9._-]+");
        boolean ipv6 = h.matches("[0-9A-Fa-f:.]+") && h.indexOf(':') != h.lastIndexOf(':');
        if (!name && !ipv6) {
            return Problem.HOST;
        }
        if (port < 1 || port > 65535) {
            return Problem.PORT;
        }
        if (user.trim().isEmpty() && !password.isEmpty()) {
            return Problem.USER;
        }
        return Problem.NONE;
    }

    /** Pure: the port typed in a field; 0 for anything that is not a number. */
    public static int port(@Nullable String text) {
        try {
            return text == null ? 0 : Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String string(@NonNull SharedPreferences prefs, @NonNull String key, @NonNull String fallback) {
        try {
            return prefs.getString(key, fallback);
        } catch (ClassCastException e) {
            return fallback;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof ProxyConfig)) {
            return false;
        }
        ProxyConfig that = (ProxyConfig) o;
        return type.equals(that.type) && host.toLowerCase(Locale.ROOT).equals(that.host.toLowerCase(Locale.ROOT))
                && port == that.port && user.equals(that.user) && password.equals(that.password);
    }

    @Override
    public int hashCode() {
        return (type + host.toLowerCase(Locale.ROOT) + port + user).hashCode();
    }
}
