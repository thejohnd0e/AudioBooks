package link.intertop.audiobooks.fragment;

import static android.content.Context.UI_MODE_SERVICE;

import android.app.UiModeManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;
import link.intertop.audiobooks.BuildConfig;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.MainActivity;
import link.intertop.audiobooks.adapter.ListFocus;
import link.intertop.audiobooks.region.AppRegion;
import link.intertop.audiobooks.region.Region;
import link.intertop.audiobooks.region.RegionCheck;
import link.intertop.audiobooks.update.Updater;
import com.google.android.material.navigation.NavigationView;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;

public class AboutFragment extends PreferenceFragmentCompat {

    /** TV: the remote's row, kept across this screen's views (a «Поддержать» group opened over it) and re-creations. */
    private final ListFocus mListFocus = new ListFocus();

    @Override
    public void onNavigateToScreen(PreferenceScreen preferenceScreen) {
        AboutFragment settingsFragment = new AboutFragment();
        Bundle args = new Bundle();
        args.putString("rootKey", preferenceScreen.getKey());
        settingsFragment.setArguments(args);
        if (getActivity() != null) {
            getActivity().getSupportFragmentManager()
                    .beginTransaction()
                    .replace(getId(), settingsFragment)
                    .addToBackStack(null)
                    .commit();
        }
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {

        if (getArguments() != null) {
            String key = getArguments().getString("rootKey");
            setPreferencesFromResource(R.xml.about_preferences, key);
        } else {
            setPreferencesFromResource(R.xml.about_preferences, rootKey);
        }

        requireActivity().setTitle(R.string.menu_about);
        PreferenceManager.setDefaultValues(
                requireActivity().getApplicationContext(),
                R.xml.about_preferences,
                false);

        preferenceClickListner("version", preference -> {
            Context app = requireContext().getApplicationContext();
            Toast.makeText(app, R.string.update_checking, Toast.LENGTH_SHORT).show();
            // a newer version is offered by MainActivity's dialog; here only the other outcomes are told
            Updater.check(app, result -> {
                if (result == Updater.Result.LATEST || result == Updater.Result.FAILED) {
                    Toast.makeText(app, result == Updater.Result.LATEST ? R.string.update_latest
                            : R.string.update_failed, Toast.LENGTH_LONG).show();
                }
            });
            return true;
        });

        // switched on: a check at once (after the new value is saved), not at the next period
        for (String key : new String[] {Updater.PREF, Updater.PREF_BETA}) {
            Preference toggle = findPreference(key);
            if (toggle != null) {
                toggle.setOnPreferenceChangeListener((preference, value) -> {
                    if (Boolean.TRUE.equals(value)) {
                        Context app = requireContext().getApplicationContext();
                        new android.os.Handler(android.os.Looper.getMainLooper())
                                .post(() -> Updater.check(app, null));
                    }
                    return true;
                });
            }
        }

        Preference battery = findPreference("disable_battary_optimize");
        if (battery != null && link.intertop.audiobooks.util.Tv.is(requireContext())) {
            battery.setVisible(false); // a TV has no battery
        }
        Preference screenHint = findPreference("tv_screen_hint");
        if (screenHint != null && !link.intertop.audiobooks.util.Tv.is(requireContext())) {
            screenHint.setVisible(false);
        }

        preferenceClickListner("privacy", preference -> {
            AlertDialog.Builder builder = new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(
                    requireContext());
            builder.setTitle(getString(R.string.privacy))
                    .setMessage(getString(R.string.privacy_message))
                    .setIcon(R.drawable.ic_privacy)
                    .setCancelable(false)
                    .setNegativeButton(getString(R.string.yes),
                            (dialog, id) -> dialog.cancel());
            AlertDialog alert = builder.create();
            alert.show();
            return true;
        });

        preferenceClickListner("disable_battary_optimize", preference -> {
            boolean enabled;
            PowerManager pm = (PowerManager) requireContext().getSystemService(Context.POWER_SERVICE);
            UiModeManager uiModeManager = (UiModeManager) requireContext().getApplicationContext().getSystemService(
                    UI_MODE_SERVICE);
            if (uiModeManager != null && uiModeManager.getCurrentModeType()
                    == Configuration.UI_MODE_TYPE_TELEVISION) {
                enabled = false;

            } else if (pm != null) {
                enabled = !pm.isIgnoringBatteryOptimizations(requireContext().getPackageName());
            } else {
                enabled = false;
            }

            if (enabled) {
                Toast.makeText(getContext(), R.string.enabled, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(getContext(), R.string.disenabled, Toast.LENGTH_SHORT).show();
            }

            return true;
        });


        preferenceClickListner("open_site", preference -> {
            if (link.intertop.audiobooks.util.Tv.is(requireContext())) { // hardly a browser there: for the phone's camera
                link.intertop.audiobooks.dialogs.QrDialog.show(requireActivity(), getString(R.string.app_site),
                        R.string.app_qr_text, link.intertop.audiobooks.util.ShareLink.APP_QR);
            } else {
                openInBrowser(link.intertop.audiobooks.util.ShareLink.APP);
            }
            return true;
        });

        preferenceClickListner("open_github", preference -> {
            openInBrowser("https://github.com/thejohnd0e/AudioBooks");
            return true;
        });

        // the credit of the IP table (CC BY 4.0) asks for a link
        preferenceClickListner("about_region", preference -> {
            openInBrowser("https://db-ip.com");
            return true;
        });



    }

    @Override
    public void onResume() {
        super.onResume();
        Preference version = findPreference("version");
        if (version != null) {
            // the hint in blue: it is the only thing on this screen that does something on a click
            SpannableString hint = new SpannableString(getString(R.string.update_check_hint));
            hint.setSpan(new ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.sources_link)), 0,
                    hint.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            version.setSummary(TextUtils.concat(
                    getString(R.string.version) + " " + BuildConfig.VERSION_NAME + "\n", hint));
            version.setTitle(getString(R.string.app_name));
        }

        Preference region = findPreference("about_region");
        if (region != null) {
            // "Регион: Россия"; for the west and the rest the country too: "Регион: Запад · Германия"
            RegionCheck.Result last = AppRegion.last(requireContext());
            boolean known = last != null && last.source != RegionCheck.Source.NONE;
            String name = SourceTexts.regionName(requireContext(), known ? last.region : null);
            if (known && last.region != Region.RUSSIA && last.region != Region.UKRAINE
                    && last.country != null && last.country.length() == 2) {
                name += " · " + new Locale("", last.country).getDisplayCountry(new Locale("ru"));
            }
            region.setTitle(known ? getString(R.string.about_region, name) : name);
        }

        MainActivity activity = (MainActivity) getActivity();
        if (activity != null) {
            // also when back from another section, which left its title and subtitle (a genre, an author) there
            activity.setTitle(R.string.menu_about);
            ActionBar bar = activity.getSupportActionBar();
            if (bar != null) {
                bar.setSubtitle(null);
            }
            NavigationView navigationView = activity.getNavigationView();
            if (navigationView != null) {
                navigationView.setCheckedItem(R.id.nav_about);
            } else {
                activity.highlightNav(R.id.layout_nav_about);
            }
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mListFocus.restore(this, savedInstanceState);
    }

    @Override
    public void onPause() {
        super.onPause();
        mListFocus.onPause(this);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        mListFocus.onSaveInstanceState(outState);
    }

    @Override
    public void onDestroyView() {
        mListFocus.onDestroyView();
        super.onDestroyView();
    }

    /** Opens {@code url} in a browser; devices without one get a message instead of a crash. */
    private void openInBrowser(@NotNull String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(getContext(), R.string.browser_not_found, Toast.LENGTH_SHORT).show();
        }
    }

    private void preferenceClickListner(@NotNull String key,
            @NotNull Preference.OnPreferenceClickListener click) {
        Preference preference = findPreference(key);
        if (preference != null) {
            preference.setOnPreferenceClickListener(click);
        }
    }
}
