package link.intertop.audiobooks.fragment;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.DialogFragment;
import androidx.preference.PreferenceManager;

import link.intertop.audiobooks.R;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.net.AppProxy;
import link.intertop.audiobooks.net.ProxyConfig;
import link.intertop.audiobooks.search.Provider;
import com.google.android.material.textfield.TextInputLayout;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.UnknownHostException;
import java.util.Locale;

import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;

/**
 * "Свой прокси": the server of the proxy mode — type, address, port and an optional login — with a check through
 * exactly what is typed, before anything is saved. The app ships no server: the fields are empty until the user
 * enters one. "Сохранить" applies at once; the check box turns the mode on, or off when it was the mode.
 */
public class CustomProxyDialogFragment extends DialogFragment {

    public static final String TAG = "CustomProxyDialogFragment";
    /** Sent to the parent's fragment manager when the dialog closes. */
    public static final String RESULT_CLOSED = "custom_proxy_dialog_closed";
    private static final int OK_COLOR = 0xFF4CAF50;
    private static final int FAIL_COLOR = 0xFFE53935;

    private RadioGroup type;
    private TextInputLayout hostLayout;
    private TextInputLayout portLayout;
    private TextInputLayout userLayout;
    private EditText host;
    private EditText port;
    private EditText user;
    private EditText password;
    private CheckBox use;
    private View dot;
    private ProgressBar progress;
    private TextView status;
    private Disposable check;

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Context context = requireContext();
        AlertDialog.Builder builder = new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(context);
        View view = LayoutInflater.from(builder.getContext()).inflate(R.layout.dialog_custom_proxy, null, false);
        type = view.findViewById(R.id.customProxyType);
        hostLayout = view.findViewById(R.id.customProxyHostLayout);
        portLayout = view.findViewById(R.id.customProxyPortLayout);
        userLayout = view.findViewById(R.id.customProxyUserLayout);
        host = view.findViewById(R.id.customProxyHost);
        port = view.findViewById(R.id.customProxyPort);
        user = view.findViewById(R.id.customProxyUser);
        password = view.findViewById(R.id.customProxyPassword);
        use = view.findViewById(R.id.customProxyUse);
        dot = view.findViewById(R.id.customProxyDot);
        progress = view.findViewById(R.id.customProxyProgress);
        status = view.findViewById(R.id.customProxyStatus);

        if (savedInstanceState == null) {
            fill(AppProxy.custom());
            use.setChecked(AppProxy.MODE_BUILTIN.equals(AppProxy.mode()));
        }
        TextWatcher edited = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                showResult(null, 0); // a result belongs to the values it checked
            }
        };
        for (EditText field : new EditText[]{host, port, user, password}) {
            field.addTextChangedListener(edited);
        }
        type.setOnCheckedChangeListener((group, checkedId) -> showResult(null, 0));
        view.findViewById(R.id.customProxyCheck).setOnClickListener(v -> runCheck());
        view.findViewById(R.id.customProxyReset).setOnClickListener(v -> {
            fill(ProxyConfig.empty());
            showResult(null, 0);
        });

        return builder.setTitle(R.string.proxy_custom_title)
                .setView(view)
                .setPositiveButton(R.string.proxy_custom_save, null)
                .setNegativeButton(R.string.proxy_custom_cancel, null)
                .create();
    }

    @Override
    public void onStart() {
        super.onStart();
        AlertDialog dialog = (AlertDialog) getDialog();
        if (dialog == null) {
            return;
        }
        if (dialog.getWindow() != null) {
            // the keyboard pushes the fields up instead of covering the lower ones
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        // the dialog stays open until the values are valid
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> save());
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        if (check != null) {
            check.dispose();
        }
        super.onDismiss(dialog);
        if (isAdded()) {
            getParentFragmentManager().setFragmentResult(RESULT_CLOSED, new Bundle());
        }
    }

    private void fill(@NonNull ProxyConfig config) {
        type.check(ProxyConfig.TYPE_HTTP.equals(config.type) ? R.id.customProxyHttp : R.id.customProxySocks);
        host.setText(config.host);
        port.setText(config.port > 0 ? String.valueOf(config.port) : "");
        user.setText(config.user);
        password.setText(config.password);
        hostLayout.setError(null);
        portLayout.setError(null);
        userLayout.setError(null);
    }

    /** The typed values, or null after marking the field to fix; an empty form means "no server" when allowed. */
    @Nullable
    private ProxyConfig typed(boolean allowEmpty) {
        String typeValue = type.getCheckedRadioButtonId() == R.id.customProxyHttp
                ? ProxyConfig.TYPE_HTTP : ProxyConfig.TYPE_SOCKS;
        if (allowEmpty && host.getText().toString().trim().isEmpty()
                && port.getText().toString().trim().isEmpty()
                && user.getText().toString().trim().isEmpty()
                && password.getText().toString().isEmpty()) {
            return ProxyConfig.empty();
        }
        ProxyConfig config = new ProxyConfig(typeValue, host.getText().toString(),
                ProxyConfig.port(port.getText().toString()), user.getText().toString().trim(),
                password.getText().toString());
        ProxyConfig.Problem problem = ProxyConfig.check(config.host, config.port, config.user, config.password);
        hostLayout.setError(problem == ProxyConfig.Problem.HOST ? getString(R.string.proxy_custom_error_host) : null);
        portLayout.setError(problem == ProxyConfig.Problem.PORT ? getString(R.string.proxy_custom_error_port) : null);
        userLayout.setError(problem == ProxyConfig.Problem.USER ? getString(R.string.proxy_custom_error_user) : null);
        switch (problem) {
            case HOST:
                host.requestFocus();
                return null;
            case PORT:
                port.requestFocus();
                return null;
            case USER:
                user.requestFocus();
                return null;
            default:
                return config;
        }
    }

    /** The typed proxy, checked against the selected source's site: the site, not just the proxy, has to answer. */
    private void runCheck() {
        ProxyConfig config = typed(false);
        if (config == null) {
            return;
        }
        if (check != null) {
            check.dispose();
        }
        Provider selected = Provider.current();
        String server = (selected != null ? selected : Provider.AKNIGA).server;
        String site = Url.hostOf(server);
        dot.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        status.setText(R.string.proxy_custom_checking);
        check = AppProxy.check(config, server + "/")
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> showResult(text(result, site), worked(result) ? OK_COLOR : FAIL_COLOR),
                        e -> showResult(getString(R.string.proxy_custom_failed, e.toString()), FAIL_COLOR));
    }

    /** The check's line with its dot; null clears both. */
    private void showResult(@Nullable CharSequence text, int color) {
        if (status == null) {
            return;
        }
        if (text == null && check != null) {
            check.dispose(); // its values changed: its answer would be about other ones
        }
        progress.setVisibility(View.GONE);
        dot.setVisibility(text == null ? View.GONE : View.VISIBLE);
        if (text != null) {
            ViewCompat.setBackgroundTintList(dot, ColorStateList.valueOf(color));
        }
        status.setText(text);
    }

    /** Any answer of the site counts: a 403 came through the proxy as well. Only the proxy's own 407 does not. */
    static boolean worked(@NonNull AppProxy.Check result) {
        return result.failure == null && result.code != 407;
    }

    @NonNull
    private String text(@NonNull AppProxy.Check result, @NonNull String site) {
        if (worked(result)) {
            float seconds = result.millis / 1000f;
            return result.code >= 200 && result.code < 400
                    ? getString(R.string.proxy_custom_ok, site, seconds)
                    : getString(R.string.proxy_custom_ok_code, site, seconds, result.code);
        }
        IOException e = result.failure;
        if (result.code == 407 || loginRefused(e)) {
            return getString(R.string.proxy_custom_login_refused);
        }
        String message = messages(e);
        if (caused(e, UnknownHostException.class)) {
            return getString(R.string.proxy_custom_unknown_host);
        }
        // a SOCKS connection that timed out comes wrapped, its timeout only in the text
        if (message.contains("failed to connect") && (message.contains("after") || message.contains("timed out"))) {
            return getString(R.string.proxy_custom_silent);
        }
        if (caused(e, ConnectException.class) || caused(e, NoRouteToHostException.class)
                || message.contains("refused")) {
            return getString(R.string.proxy_custom_refused);
        }
        if (caused(e, InterruptedIOException.class) || message.contains("timeout") || message.contains("timed out")) {
            return getString(R.string.proxy_custom_no_answer); // a timeout of the whole call: proxy or site
        }
        String reason = e == null ? "" : e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        return getString(R.string.proxy_custom_failed, reason);
    }

    /** A SOCKS login refused ("SOCKS : authentication failed") or an HTTP proxy's ("Failed to authenticate…"). */
    static boolean loginRefused(@Nullable IOException e) {
        return messages(e).contains("authenticat");
    }

    /** {@code e} or one of its causes is a {@code type}. */
    static boolean caused(@Nullable Throwable e, @NonNull Class<? extends Throwable> type) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
        }
        return false;
    }

    /** The messages of {@code e} and its causes, lower case. */
    @NonNull
    static String messages(@Nullable Throwable e) {
        StringBuilder all = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t.getMessage() != null) {
                all.append(t.getMessage().toLowerCase(Locale.ROOT)).append('\n');
            }
        }
        return all.toString();
    }

    private void save() {
        ProxyConfig config = typed(true);
        Context context = getContext();
        if (config == null || context == null) {
            return;
        }
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        boolean set = config.usable();
        AppProxy.setCustom(prefs, set ? config : null);
        if (set && use.isChecked()) {
            if (!AppProxy.MODE_BUILTIN.equals(AppProxy.mode())) {
                AppProxy.setMode(context, AppProxy.MODE_BUILTIN);
            }
        } else if (AppProxy.MODE_BUILTIN.equals(AppProxy.mode())) {
            AppProxy.setMode(context, AppProxy.MODE_OFF);
        }
        dismiss();
    }
}
