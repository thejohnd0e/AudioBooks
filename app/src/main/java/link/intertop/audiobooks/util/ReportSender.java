package link.intertop.audiobooks.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.preference.PreferenceManager;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.net.AppProxy;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Sends an error report to the app's site, only when the user presses «Отправить» ({@code ReportDialogFragment}). */
public final class ReportSender {

    /** The report did not arrive; the user may try again. */
    public static final int FAILED = 0;
    /** Enough for today: this device's own limit or the site's. */
    public static final int LIMIT = -1;

    /** The user wants the window of an error, with its report. */
    public static final String PREF = "pref_error_reports";

    private static final String TAG = "ReportSender";
    private static final int PER_DAY = 10;
    private static final String PREFS = "error_reports";
    private static final String DAY = "day";
    private static final String COUNT = "count";
    private static final String CRASH_ASKED = "crash_asked";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");

    private ReportSender() {
    }

    public static boolean isOn(@NonNull Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF, true);
    }

    /** The crash the user was not asked about yet, once; null when there is none. */
    @Nullable
    public static ReportDraft takeCrash(@NonNull Context context) {
        try {
            File file = App.getCrashFile();
            long at = file.lastModified(); // 0: no file
            SharedPreferences prefs = prefs(context);
            if (at == 0 || at == prefs.getLong(CRASH_ASKED, 0)) {
                return null;
            }
            prefs.edit().putLong(CRASH_ASKED, at).apply();
            return isOn(context)
                    ? ReportDraft.ofCrash(read(file)) : null;
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "crash not read", e);
            return null;
        }
    }

    /** The number of the report on the site, {@link #FAILED} or {@link #LIMIT}. */
    @WorkerThread
    public static int send(@NonNull Context context, @NonNull ReportDraft draft, @NonNull String note) {
        SharedPreferences prefs = prefs(context);
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        int sent = today.equals(prefs.getString(DAY, null)) ? prefs.getInt(COUNT, 0) : 0;
        if (sent >= PER_DAY) {
            return LIMIT;
        }
        OkHttpClient base = App.getOkHttpClient();
        if (base == null) {
            return FAILED;
        }
        Request request = new Request.Builder()
                .url(context.getString(R.string.report_url))
                .post(RequestBody.create(draft.json(note), JSON)).build();
        for (OkHttpClient route : AppProxy.updateRoutes(base)) {
            OkHttpClient client = route.newBuilder().callTimeout(20, TimeUnit.SECONDS).build();
            try (Response response = client.newCall(request).execute()) {
                if (response.code() == 429) {
                    return LIMIT;
                }
                int number = response.isSuccessful() ? numberOf(response.body()) : FAILED;
                if (number > 0) {
                    prefs.edit().putString(DAY, today).putInt(COUNT, sent + 1).apply();
                    return number;
                }
                Log.w(TAG, "the site answered " + response.code());
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "report not sent: " + e);
            }
        }
        return FAILED;
    }

    private static int numberOf(@Nullable ResponseBody body) throws IOException {
        return body == null ? FAILED : JsonParser.parseString(body.string()).getAsJsonObject().get("id").getAsInt();
    }

    private static String read(File file) throws IOException {
        try (InputStream input = new FileInputStream(file)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = input.read(buffer)) > 0; ) {
                bytes.write(buffer, 0, n);
            }
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
