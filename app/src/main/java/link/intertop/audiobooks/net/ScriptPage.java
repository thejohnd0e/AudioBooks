package link.intertop.audiobooks.net;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Runs a site's scripts in an invisible empty page and asks them one question. The page is nobody's (its origin is
 * opaque: no cookies, no storage of any site), its policy forbids every request, and it has no bridge to the app and
 * no files: the scripts can compute, and nothing else. The page is thrown away with the answer.
 */
public final class ScriptPage {

    private static final String TAG = "ScriptPage";
    private static final String EMPTY = "<!doctype html><html><head><meta http-equiv=\"Content-Security-Policy\""
            + " content=\"default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval'\"></head><body></body></html>";

    private ScriptPage() {
    }

    /**
     * What {@code question} (an expression) is after the {@code scripts} ran one after another, as JSON; null when there
     * is no WebView on the device or no answer within {@code timeoutMs}. A script that throws does not stop the others,
     * as on a page, and what it did before that stays.
     */
    @WorkerThread
    @Nullable
    public static String ask(@NonNull Context context, @NonNull List<String> scripts, @NonNull String question,
            long timeoutMs) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw new IllegalStateException("on the main thread");
        }
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        CountDownLatch answered = new CountDownLatch(1);
        AtomicReference<String> answer = new AtomicReference<>();
        AtomicReference<WebView> page = new AtomicReference<>();
        main.post(() -> {
            if (answered.getCount() == 0) {
                return;
            }
            try {
                page.set(open(app, scripts, question, value -> {
                    answer.set(value);
                    answered.countDown();
                }));
            } catch (RuntimeException e) { // no WebView, or one being updated
                Log.w(TAG, "no page", e);
                answered.countDown();
            }
        });
        try {
            if (!answered.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                Log.w(TAG, "no answer in " + timeoutMs + " ms");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            answered.countDown();
            main.post(() -> {
                WebView view = page.get();
                if (view != null) {
                    view.stopLoading();
                    view.destroy();
                }
            });
        }
        return answer.get();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private static WebView open(Context app, List<String> scripts, String question,
            android.webkit.ValueCallback<String> answer) {
        WebView view = new WebView(app);
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setBlockNetworkLoads(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setGeolocationEnabled(false);
        AtomicBoolean asked = new AtomicBoolean();
        view.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView wv, android.webkit.WebResourceRequest request) {
                return true; // it goes nowhere
            }

            @Override
            public void onPageFinished(WebView wv, String url) {
                if (asked.compareAndSet(false, true)) {
                    for (String script : scripts) {
                        wv.evaluateJavascript(script, null);
                    }
                    wv.evaluateJavascript(question, answer);
                }
            }
        });
        view.loadDataWithBaseURL(null, EMPTY, "text/html", "utf-8", null);
        return view;
    }
}
