package link.intertop.audiobooks.dialogs;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.util.AskAi;
import link.intertop.audiobooks.util.AskAi.App;
import java.util.EnumSet;
import java.util.Set;

/**
 * The list of AI apps shown on every tap of an «AI» button: a person who never opens the settings sees them all and
 * picks one. Each row says whether the app is installed and whether it needs a VPN; the last pick stands first.
 */
public final class AiChooser {

    /** Takes the picked app. */
    public interface OnPicked {

        void picked(@NonNull App app);
    }

    private AiChooser() {
    }

    public static void show(@NonNull Activity activity, @NonNull SharedPreferences prefs, @NonNull OnPicked then) {
        Set<App> installed = installed(activity);
        int primary = color(activity, R.attr.colorPrimaryText);
        int muted = color(activity, R.attr.subTextColor);
        int pad = dp(activity, 24);

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(activity, 4), 0, dp(activity, 8));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list);
        AlertDialog dialog = new PaletteDialogBuilder(activity)
                .setTitle(R.string.ai_choose_title)
                .setView(scroll)
                .setNegativeButton(R.string.cancel, null)
                .create();

        TypedValue ripple = new TypedValue();
        activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        for (App app : AskAi.order(prefs.getString(AskAi.PREF, null), installed)) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(pad, dp(activity, 10), pad, dp(activity, 10));
            row.setBackgroundResource(ripple.resourceId);
            row.setClickable(true);
            row.setFocusable(true);
            TextView name = new TextView(activity);
            name.setText(app.label);
            name.setTextColor(primary);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            TextView note = new TextView(activity);
            note.setText(withVpn(activity, activity.getString(installed.contains(app) ? R.string.ai_choose_installed
                    : R.string.ai_choose_site), app));
            note.setTextColor(muted);
            note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            row.addView(name);
            row.addView(note);
            row.setOnClickListener(v -> {
                dialog.dismiss();
                AskAi.remember(prefs, app);
                then.picked(app);
            });
            list.addView(row);
        }
        TextView hint = new TextView(activity);
        hint.setText(R.string.ai_choose_sign_in);
        hint.setTextColor(muted);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setPadding(pad, dp(activity, 8), pad, 0);
        list.addView(hint);
        dialog.show();
    }

    /** {@code text} and whether the app opens without a VPN, where that is known. */
    @NonNull
    static String withVpn(@NonNull android.content.Context context, @NonNull String text, @NonNull App app) {
        return app.vpn == AskAi.Vpn.UNKNOWN ? text : text + " · " + context.getString(
                app.vpn == AskAi.Vpn.NOT_NEEDED ? R.string.ai_choose_without_vpn : R.string.ai_choose_vpn);
    }

    /** The AI apps on this device (the manifest names them in {@code <queries>}, or they would not be seen). */
    @NonNull
    private static Set<App> installed(@NonNull Activity activity) {
        Set<App> set = EnumSet.noneOf(App.class);
        PackageManager pm = activity.getPackageManager();
        for (App app : App.values()) {
            for (String pkg : app.packages()) {
                try {
                    pm.getPackageInfo(pkg, 0);
                    set.add(app);
                } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                    // not installed
                }
            }
        }
        return set;
    }

    private static int color(@NonNull Activity activity, int attr) {
        TypedValue value = new TypedValue();
        activity.getTheme().resolveAttribute(attr, value, true);
        return value.resourceId != 0 ? ContextCompat.getColor(activity, value.resourceId) : value.data;
    }

    private static int dp(@NonNull Activity activity, int dp) {
        return Math.round(dp * activity.getResources().getDisplayMetrics().density);
    }
}
