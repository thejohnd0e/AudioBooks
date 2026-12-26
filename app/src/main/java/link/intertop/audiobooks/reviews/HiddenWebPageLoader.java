package link.intertop.audiobooks.reviews;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.net.SiteHttp;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

/**
 * Loads challenge-protected LiveLib pages invisibly via an attached off-screen WebView so reviews
 * render as native cards without forcing a visible browser view.
 */
public final class HiddenWebPageLoader implements LivelibReviewSource.PageLoader {

    private static final long POLL_INTERVAL_MS = 600L;
    private static final long EMPTY_REVIEWS_GRACE_MS = 2_000L;
    private static final String JS_SNAPSHOT = "[location.href, document.title, document.documentElement.outerHTML]";

    private final Context appContext;
    private final ViewGroup host;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicReference<CountDownLatch> activeLatch = new AtomicReference<>();
    private final AtomicInteger loadGeneration = new AtomicInteger();

    @Nullable
    private WebView webView;
    @Nullable
    private Runnable activePoll;
    private volatile boolean destroyed;

    public HiddenWebPageLoader(@NonNull Context context, @NonNull ViewGroup host) {
        this.appContext = context.getApplicationContext();
        this.host = host;
    }

    @Nullable
    @Override
    public synchronized Document load(@NonNull String url, long timeoutMs) throws IOException {
        if (destroyed || Looper.myLooper() == Looper.getMainLooper()) {
            return null;
        }
        int generation = loadGeneration.incrementAndGet();
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Document> result = new AtomicReference<>();
        activeLatch.set(latch);
        long deadlineMs = System.currentTimeMillis() + timeoutMs;

        mainHandler.post(() -> startLoadOnMain(generation, url, deadlineMs, result, latch));

        try {
            boolean finished = latch.await(timeoutMs, TimeUnit.MILLISECONDS);
            if (!finished) {
                loadGeneration.incrementAndGet();
                mainHandler.post(this::stopActiveLoadOnMain);
                return null;
            }
            return result.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            loadGeneration.incrementAndGet();
            mainHandler.post(this::stopActiveLoadOnMain);
            throw new InterruptedIOException("interrupted loading " + url);
        } finally {
            activeLatch.compareAndSet(latch, null);
        }
    }

    public void destroy() {
        destroyed = true;
        loadGeneration.incrementAndGet();
        CountDownLatch pending = activeLatch.getAndSet(null);
        if (pending != null) {
            pending.countDown();
        }
        Runnable cleanup = () -> {
            cancelPollOnMain();
            if (webView != null) {
                webView.stopLoading();
                ViewGroup parent = (ViewGroup) webView.getParent();
                if (parent != null) {
                    parent.removeView(webView);
                }
                webView.destroy();
                webView = null;
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            cleanup.run();
        } else {
            mainHandler.post(cleanup);
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private WebView ensureWebViewOnMain() {
        if (webView != null) {
            return webView;
        }
        WebView view = new WebView(appContext);
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadsImagesAutomatically(false);
        settings.setBlockNetworkImage(true);
        CookieManager.getInstance().setAcceptCookie(true);
        host.addView(view, new ViewGroup.LayoutParams(1, 1));
        webView = view;
        return view;
    }

    private void startLoadOnMain(
            int generation,
            @NonNull String url,
            long deadlineMs,
            @NonNull AtomicReference<Document> result,
            @NonNull CountDownLatch latch) {
        if (destroyed || latch.getCount() == 0 || loadGeneration.get() != generation) {
            latch.countDown();
            return;
        }
        cancelPollOnMain();
        WebView view = ensureWebViewOnMain();
        final boolean[] navFinished = {false};
        final long[] finishedAtMs = {0L};
        view.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView wv, String finishedUrl) {
                if (loadGeneration.get() != generation || destroyed) {
                    return;
                }
                if (finishedUrl != null && matchesExpectedUrl(url, finishedUrl)) {
                    navFinished[0] = true;
                    if (finishedAtMs[0] == 0L) {
                        finishedAtMs[0] = System.currentTimeMillis();
                    }
                    schedulePollOnMain(generation, url, deadlineMs, finishedAtMs, result, latch, 200L);
                }
            }
        });
        view.loadUrl(url);
        schedulePollOnMain(generation, url, deadlineMs, finishedAtMs, result, latch, POLL_INTERVAL_MS);
    }

    private void schedulePollOnMain(
            int generation,
            @NonNull String expectedUrl,
            long deadlineMs,
            @NonNull long[] finishedAtMs,
            @NonNull AtomicReference<Document> result,
            @NonNull CountDownLatch latch,
            long delayMs) {
        cancelPollOnMain();
        if (destroyed || latch.getCount() == 0 || loadGeneration.get() != generation) {
            return;
        }
        Runnable poll = () -> pollOnceOnMain(generation, expectedUrl, deadlineMs, finishedAtMs, result, latch);
        activePoll = poll;
        mainHandler.postDelayed(poll, delayMs);
    }

    private void pollOnceOnMain(
            int generation,
            @NonNull String expectedUrl,
            long deadlineMs,
            @NonNull long[] finishedAtMs,
            @NonNull AtomicReference<Document> result,
            @NonNull CountDownLatch latch) {
        activePoll = null;
        if (destroyed || webView == null || latch.getCount() == 0 || loadGeneration.get() != generation) {
            latch.countDown();
            return;
        }
        if (System.currentTimeMillis() >= deadlineMs) {
            webView.stopLoading();
            latch.countDown();
            return;
        }
        webView.evaluateJavascript(JS_SNAPSHOT, json -> {
            if (destroyed || latch.getCount() == 0 || loadGeneration.get() != generation) {
                return;
            }
            Document doc = tryAcceptSnapshot(json, expectedUrl, finishedAtMs[0]);
            if (doc != null) {
                result.set(doc);
                cancelPollOnMain();
                if (webView != null) {
                    webView.stopLoading();
                }
                latch.countDown();
            } else if (System.currentTimeMillis() < deadlineMs) {
                schedulePollOnMain(generation, expectedUrl, deadlineMs, finishedAtMs, result, latch, POLL_INTERVAL_MS);
            } else {
                if (webView != null) {
                    webView.stopLoading();
                }
                latch.countDown();
            }
        });
    }

    @Nullable
    static Document tryAcceptSnapshot(
            @Nullable String json,
            @NonNull String expectedUrl,
            long finishedAtMs) {
        if (json == null || json.isEmpty() || "null".equals(json)) {
            return null;
        }
        try {
            JsonArray arr = JsonParser.parseString(json).getAsJsonArray();
            if (arr.size() < 3 || arr.get(0).isJsonNull() || arr.get(2).isJsonNull()) {
                return null;
            }
            String href = arr.get(0).getAsString();
            String title = arr.get(1).isJsonNull() ? "" : arr.get(1).getAsString();
            String html = arr.get(2).getAsString();
            if (href.isEmpty() || html.isEmpty() || !matchesExpectedUrl(expectedUrl, href)) {
                return null;
            }
            if (SiteHttp.isChallenge(null, title)) {
                return null;
            }
            Document doc = Jsoup.parse(html, href);
            if (SiteHttp.isChallenge(null, doc.title()) || doc.selectFirst("#ddg-l10n-title") != null) {
                return null;
            }
            if (expectedUrl.contains("/reviews")) {
                if (LivelibReviewSource.hasReviewCardWithText(doc)) {
                    return doc;
                }
                if (LivelibReviewSource.hasConfirmedNoReviews(doc) && finishedAtMs > 0L
                        && System.currentTimeMillis() - finishedAtMs >= EMPTY_REVIEWS_GRACE_MS) {
                    return doc;
                }
                return null;
            }
            if (doc.selectFirst(LivelibReviewSource.FOUND_SELECTOR) != null) {
                return doc;
            }
            return null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    static boolean matchesExpectedUrl(@NonNull String expectedUrl, @NonNull String actualUrl) {
        if (!LivelibReviewSource.isLivelibHost(actualUrl)) {
            return false;
        }
        if (expectedUrl.contains("/reviews")) {
            if (!actualUrl.contains("/reviews")) {
                return false;
            }
            int expectedPage = LivelibReviewSource.extractPageNumber(expectedUrl);
            if (expectedPage > 1) {
                return LivelibReviewSource.extractPageNumber(actualUrl) == expectedPage;
            }
            return true;
        }
        if (expectedUrl.contains("/find/")) {
            return actualUrl.contains("/find/") || actualUrl.contains("/book/") || actualUrl.contains("/work/");
        }
        return true;
    }

    private void stopActiveLoadOnMain() {
        cancelPollOnMain();
        if (webView != null) {
            webView.stopLoading();
        }
    }

    private void cancelPollOnMain() {
        if (activePoll != null) {
            mainHandler.removeCallbacks(activePoll);
            activePoll = null;
        }
    }
}
