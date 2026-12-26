package link.intertop.audiobooks.dialogs;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.slider.RangeSlider;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import java.util.List;

import link.intertop.audiobooks.R;
import link.intertop.audiobooks.databinding.DialogEraBinding;
import link.intertop.audiobooks.policy.Country;
import link.intertop.audiobooks.policy.Era;

/** The picker of years and a country ({@link Era}), for the lists' filter and for a rule of «Не показывать». */
public final class EraDialog {

    public interface Listener {
        void onPicked(@NonNull Era era);
    }

    private EraDialog() {
    }

    /** {@code rule}: what is picked is hidden, not shown; then there is nothing to reset. */
    public static void show(@NonNull Context host, @NonNull Era current, boolean rule, @NonNull Listener listener) {
        PaletteDialogBuilder builder = new PaletteDialogBuilder(host);
        Context context = builder.getContext();
        DialogEraBinding dialog = DialogEraBinding.inflate(LayoutInflater.from(context));
        List<Era> presets = Era.PRESETS;
        String[] labels = new String[presets.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = years(context, presets.get(i));
        }
        dialog.eraPreset.setSimpleItems(labels);
        List<Country> countries = Country.listed(context);
        String[] names = new String[countries.size() + 1];
        names[0] = context.getString(R.string.era_country_any);
        for (int i = 0; i < countries.size(); i++) {
            names[i + 1] = context.getString(countries.get(i).title);
        }
        dialog.eraCountry.setSimpleItems(names);
        int[] country = {countries.indexOf(current.country) + 1};
        dialog.eraCountry.setText(names[country[0]], false);
        dialog.eraCountry.setOnItemClickListener((parent, view, position, id) -> country[0] = position);

        RangeSlider slider = dialog.eraSlider;
        slider.setValueTo(Era.STOPS.length - 1);
        slider.setMinSeparationValue(1);
        slider.setLabelFormatter(value -> {
            int year = Era.STOPS[Math.round(value)];
            return year == Era.MIN || year == Era.MAX ? "…" : String.valueOf(year);
        });
        slider.setValues((float) current.fromStop(), (float) current.toStop());
        Runnable sync = () -> {
            Era years = picked(slider, null);
            dialog.eraRange.setText(range(context, years));
            int preset = presets.indexOf(years);
            dialog.eraPreset.setText(preset >= 0 ? labels[preset] : context.getString(R.string.duration_custom), false);
        };
        sync.run();
        slider.addOnChangeListener((s, value, fromUser) -> sync.run());
        dialog.eraPreset.setOnItemClickListener((parent, view, position, id) -> {
            Era preset = presets.get(position);
            slider.setValues((float) preset.fromStop(), (float) preset.toStop());
        });
        openByRemote(dialog.eraPreset);
        openByRemote(dialog.eraCountry);
        if (rule) {
            dialog.eraNote.setVisibility(View.GONE);
        }
        builder.setTitle(rule ? R.string.era_rule_title : R.string.era_title)
                .setView(dialog.getRoot())
                .setPositiveButton(rule ? R.string.hide_add : R.string.apply, (d, which) ->
                        listener.onPicked(picked(slider, country[0] == 0 ? null : countries.get(country[0] - 1))));
        if (rule) {
            builder.setNegativeButton(R.string.cancel, null);
        } else {
            builder.setNeutralButton(R.string.reset, (d, which) -> listener.onPicked(Era.ANY));
        }
        builder.show();
    }

    @NonNull
    private static Era picked(@NonNull RangeSlider slider, @Nullable Country country) {
        List<Float> values = slider.getValues();
        return Era.ofStops(Math.round(values.get(0)), Math.round(values.get(values.size() - 1)), country);
    }

    /**
     * The remote's centre opens the list of a dropdown; an open list takes the D-pad itself. The arrow is then no stop
     * of its own; the background the dialogs' theme gives every view covered the field's outline there.
     */
    @SuppressLint("ClickableViewAccessibility")
    public static void openByRemote(@NonNull MaterialAutoCompleteTextView field) {
        field.setOnKeyListener((v, keyCode, event) -> {
            boolean confirm = keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER;
            if (!confirm || field.isPopupShowing()) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                field.showDropDown();
            }
            return true;
        });
        View layout = field.getParent() == null ? null : (View) field.getParent().getParent();
        View arrow = layout == null ? null : layout.findViewById(com.google.android.material.R.id.text_input_end_icon);
        if (arrow != null) {
            arrow.setFocusable(false);
            for (View v = arrow; v != layout; v = (View) v.getParent()) {
                v.setBackground(null);
            }
        }
    }

    // ---------------------------------------------------------------- how an era reads

    /** "Россия и СССР, с 1991 года", "XIX век", "США". */
    @NonNull
    public static String label(@NonNull Context context, @NonNull Era era) {
        String years = years(context, era);
        if (era.country == null) {
            return years;
        }
        String country = context.getString(era.country.title);
        return era.years().isAny() ? country : country + ", " + lower(years);
    }

    @NonNull
    private static String years(@NonNull Context context, @NonNull Era era) {
        if (era.years().isAny()) {
            return context.getString(R.string.era_any);
        }
        if (era.to == 1800 && era.from == Era.MIN) {
            return context.getString(R.string.era_before_xix);
        }
        if (era.from == 1801 && era.to == 1900) {
            return context.getString(R.string.era_xix);
        }
        return range(context, era);
    }

    @NonNull
    private static String range(@NonNull Context context, @NonNull Era era) {
        if (era.from == Era.MIN) {
            return era.to == Era.MAX ? context.getString(R.string.duration_bounds_any)
                    : context.getString(R.string.era_to, era.to);
        }
        return era.to == Era.MAX ? context.getString(R.string.era_from, era.from)
                : context.getString(R.string.era_between, era.from, era.to);
    }

    /** "С 1991 года" within a sentence; "XIX век" stays. */
    @NonNull
    private static String lower(@NonNull String text) {
        return text.length() > 1 && Character.isUpperCase(text.charAt(1)) ? text
                : text.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + text.substring(1);
    }
}
