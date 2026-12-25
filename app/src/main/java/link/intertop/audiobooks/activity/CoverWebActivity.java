package link.intertop.audiobooks.activity;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MenuItem;
import android.view.View;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.AppThemes;
import link.intertop.audiobooks.FontScale;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.model.WebCovers;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.squareup.picasso.Callback;
import com.squareup.picasso.Picasso;
import java.util.List;

/**
 * The search of a cover in the internet: the pictures page of Yandex or Google as it is. The user opens a picture and
 * takes it with the button, or holds a finger on any; it is shown once more before it is taken. Returns its address.
 */
public class CoverWebActivity extends AppCompatActivity {

    private static final String EXTRA_QUERY = "query";
    private static final String PREF_ENGINE = "coverSearchEngine";
    /**
     * The address of the page and the largest picture on the screen, if it is an opened one: at least 60% of the
     * screen's width or height. A cover of the results' grid is smaller.
     */
    private static final String OPENED_PICTURE = "(function(){var b=null,s=0,W=innerWidth,H=innerHeight;"
            + "document.querySelectorAll('img').forEach(function(i){var r=i.getBoundingClientRect();"
            + "var w=Math.min(r.right,W)-Math.max(r.left,0),h=Math.min(r.bottom,H)-Math.max(r.top,0);"
            + "if(w<=0||h<=0||(r.width<W*0.6&&r.height<H*0.6)||getComputedStyle(i).visibility=='hidden')return;"
            + "if(w*h>s){s=w*h;b=i;}});return [location.href,b?(b.currentSrc||b.src):null];})()";

    /** Opens the search for a query; the chosen picture's address, or null. */
    public static final class Pick extends ActivityResultContract<String, String> {
        @NonNull
        @Override
        public Intent createIntent(@NonNull Context context, String query) {
            return new Intent(context, CoverWebActivity.class).putExtra(EXTRA_QUERY, query);
        }

        @Override
        public String parseResult(int resultCode, @Nullable Intent intent) {
            return resultCode == Activity.RESULT_OK && intent != null ? intent.getDataString() : null;
        }
    }

    private WebView mWeb;
    private AlertDialog mPreview;

    /** The screen at the chosen font scale (FontScale). */
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(FontScale.wrap(newBase));
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        AppThemes.apply(this, R.style.AppTheme_NoAnimTheme, R.style.LightAppTheme_NoAnimTheme,
                R.style.AppThemeBlack_NoAnimTheme);
        super.onCreate(savedInstanceState);
        try {
            setContentView(R.layout.activity_cover_web);
        } catch (RuntimeException e) { // a device without a working WebView
            Toast.makeText(this, R.string.cover_web_unavailable, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        setSupportActionBar(findViewById(R.id.toolbar));
        PaletteBinder.bind(this);
        setTitle(R.string.cover_web_title);
        ActionBar bar = getSupportActionBar();
        if (bar != null) {
            bar.setDisplayHomeAsUpEnabled(true);
        }

        ProgressBar progress = findViewById(R.id.coverWebProgress);
        mWeb = findViewById(R.id.coverWeb);
        mWeb.getSettings().setJavaScriptEnabled(true);
        mWeb.getSettings().setDomStorageEnabled(true);
        mWeb.getSettings().setAllowFileAccess(false);
        mWeb.getSettings().setAllowContentAccess(false);
        mWeb.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String scheme = request.getUrl().getScheme(); // the engines offer their apps: intent:, market:
                return !"https".equals(scheme) && !"http".equals(scheme);
            }
        });
        mWeb.setWebChromeClient(new android.webkit.WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int percent) {
                progress.setProgress(percent);
                progress.setVisibility(percent < 100 ? View.VISIBLE : View.INVISIBLE);
            }
        });
        mWeb.setOnLongClickListener(v -> {
            int type = mWeb.getHitTestResult().getType();
            if (type != WebView.HitTestResult.IMAGE_TYPE && type != WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
                return false;
            }
            String shown = mWeb.getHitTestResult().getExtra();
            mWeb.requestFocusNodeHref(new Handler(Looper.getMainLooper(), message -> {
                String src = message.getData().getString("src");
                preview(message.getData().getString("url"), src != null ? src : shown);
                return true;
            }).obtainMessage());
            return true;
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (mWeb.canGoBack()) {
                    mWeb.goBack();
                } else {
                    finish();
                }
            }
        });

        WebCovers.Engine engine = engine();
        MaterialButtonToggleGroup engines = findViewById(R.id.coverEngines);
        engines.check(engine == WebCovers.Engine.GOOGLE ? R.id.coverGoogle : R.id.coverYandex);
        engines.addOnButtonCheckedListener((group, id, checked) -> {
            if (checked) {
                open(id == R.id.coverGoogle ? WebCovers.Engine.GOOGLE : WebCovers.Engine.YANDEX);
            }
        });
        findViewById(R.id.coverTake).setOnClickListener(v -> takeOpened());
        open(engine);
    }

    private WebCovers.Engine engine() {
        String name = PreferenceManager.getDefaultSharedPreferences(this).getString(PREF_ENGINE, "");
        return WebCovers.Engine.GOOGLE.name().equals(name) ? WebCovers.Engine.GOOGLE : WebCovers.Engine.YANDEX;
    }

    private void open(WebCovers.Engine engine) {
        PreferenceManager.getDefaultSharedPreferences(this).edit().putString(PREF_ENGINE, engine.name()).apply();
        String query = getIntent().getStringExtra(EXTRA_QUERY);
        mWeb.loadUrl(engine.url(query == null ? "" : query));
    }

    private void takeOpened() {
        mWeb.evaluateJavascript(OPENED_PICTURE, json -> {
            String page = null;
            String shown = null;
            try {
                JsonArray got = JsonParser.parseString(json).getAsJsonArray();
                page = text(got.get(0));
                shown = text(got.get(1));
            } catch (RuntimeException e) { // no page yet
                android.util.Log.i("CoverWeb", "no picture: " + e);
            }
            if (shown == null) {
                if (!isFinishing() && !isDestroyed()) {
                    Toast.makeText(this, R.string.cover_web_open_first, Toast.LENGTH_LONG).show();
                }
            } else {
                preview(page, shown);
            }
        });
    }

    @Nullable
    private static String text(JsonElement value) {
        return value.isJsonNull() ? null : value.getAsString();
    }

    /** Shows the picture as the app itself gets it, so that what is taken can be downloaded, and asks. */
    private void preview(@Nullable String link, @Nullable String shown) {
        if (isFinishing() || isDestroyed() || mPreview != null && mPreview.isShowing()) {
            return;
        }
        List<String> urls = WebCovers.candidates(link, shown);
        if (urls.isEmpty()) {
            Toast.makeText(this, R.string.cover_web_open_first, Toast.LENGTH_LONG).show();
            return;
        }
        View view = getLayoutInflater().inflate(R.layout.dialog_cover_preview, null);
        mPreview = new AlertDialog.Builder(this).setTitle(R.string.cover_web_confirm).setView(view)
                .setPositiveButton(R.string.cover_web_yes, null)
                .setNegativeButton(R.string.cancel, null).show();
        mPreview.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        load(mPreview, view, urls, 0);
    }

    private void load(AlertDialog dialog, View view, List<String> urls, int at) {
        ImageView picture = view.findViewById(R.id.coverPreview);
        String url = urls.get(at);
        Picasso.get().load(url).resize(1024, 1024).centerInside().onlyScaleDown().into(picture, new Callback() {
            @Override
            public void onSuccess() {
                view.findViewById(R.id.coverPreviewProgress).setVisibility(View.GONE);
                Button yes = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                yes.setEnabled(true);
                yes.setOnClickListener(v -> {
                    dialog.dismiss();
                    setResult(RESULT_OK, new Intent().setData(Uri.parse(url)));
                    finish();
                });
            }

            @Override
            public void onError(Exception e) {
                if (!dialog.isShowing()) {
                    return;
                }
                if (at + 1 < urls.size()) { // the original's site refuses it: the engine's own copy
                    picture.post(() -> load(dialog, view, urls, at + 1));
                } else {
                    dialog.dismiss();
                    Toast.makeText(CoverWebActivity.this, R.string.cover_failed, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        if (mPreview != null) {
            ImageView picture = mPreview.findViewById(R.id.coverPreview);
            if (picture != null) {
                Picasso.get().cancelRequest(picture);
            }
            mPreview.dismiss();
        }
        if (mWeb != null) {
            mWeb.stopLoading();
            ((android.view.ViewGroup) mWeb.getParent()).removeView(mWeb);
            mWeb.destroy();
        }
        super.onDestroy();
    }
}
