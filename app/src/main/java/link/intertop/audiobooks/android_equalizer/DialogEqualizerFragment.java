package link.intertop.audiobooks.android_equalizer;


import static link.intertop.audiobooks.android_equalizer.EqualizerFragment.Broadcast_EqualizerWindow;

import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.media.audiofx.Equalizer;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.DialogFragment;
import com.db.chart.model.LineSet;
import com.db.chart.view.AxisController;
import com.db.chart.view.ChartView;
import com.db.chart.view.LineChartView;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.policy.BookBoost;
import link.intertop.audiobooks.service.BalanceAudioProcessor;
import link.intertop.audiobooks.service.BandEqualizer;
import link.intertop.audiobooks.service.RoomReverb;
import java.util.ArrayList;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;


/**
 * The equalizer dialog. Bands come from the device ({@link Equalizer#getNumberOfBands()}), one column each; when
 * the audio effects cannot be created the dialog says so and closes instead of crashing (UI-06).
 */
public class DialogEqualizerFragment extends DialogFragment {
    private static final String ARG_BOOK = "book";
    private static final String TAG = DialogEqualizerFragment.class.getSimpleName();
    /** The controls while the window's switch is off. */
    private static final float OFF_ALPHA = .4f;
    /** A balance this close to the centre, dragged to, is the centre. */
    private static final int BALANCE_DETENT = 4;
    private static int textColor = Color.WHITE;
    private static int themeColor = Color.parseColor("#B24242");
    private static int backgroundColor = Color.WHITE;
    private static int themeRes = 0;

    private static String titleString = "";

    private static int titleRes = 0;

    private LineSet dataset;

    private LineChartView chart;

    private float[] points;

    private int y = 0;

    private SeekBar[] seekBarFinal = new SeekBar[0];

    private Spinner presetSpinner;

    /** The switch of the whole window. */
    private SwitchCompat equalizerSwitch;

    private Context ctx;

    private TextView titleTextView;

    private AnalogController bassController;

    private AnalogController reverbController;

    private int[] levels = new int[0];

    /** The chosen preset is moving the bands: their changes are the preset's, not the user's. */
    private boolean applyingPreset;

    public DialogEqualizerFragment() {
        // Required empty public constructor
    }

    /** The equalizer of the radio. */
    public static DialogEqualizerFragment newInstance() {
        return newInstance(null);
    }

    /** @param bookUrl the book being played, whose own the volume boost is; null for the radio */
    public static DialogEqualizerFragment newInstance(@Nullable String bookUrl) {
        Bundle args = new Bundle();
        args.putString(ARG_BOOK, bookUrl);
        DialogEqualizerFragment fragment = new DialogEqualizerFragment();
        fragment.setArguments(args);
        return fragment;
    }

    public static Builder newBuilder() {
        return new Builder();
    }

    @Override
    public int getTheme() {
        if (themeRes != 0) {
            return themeRes;
        } else {
            return super.getTheme();
        }
    }

    @Override
    public void onAttach(@NotNull Context context) {
        super.onAttach(context);
        ctx = context;
    }

    private void tellWindow() {
        requireContext().sendBroadcast(new Intent(Broadcast_EqualizerWindow)
                .setPackage(requireContext().getPackageName()));
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        new StorageUtil(requireContext()).loadEqualizerSettings();
        Settings.isEditing = true;
        tellWindow();

        if (Settings.equalizerModel == null) {
            Settings.equalizerModel = new EqualizerModel();
            Settings.equalizerModel.setReverbPreset((short) 0);
            Settings.equalizerModel.setBassStrength((short) 0);
        }

        levels = Settings.bandLevels();
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
            Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dialog_fragment_equalizer, container, false);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() != null) {
            if (getDialog().getWindow() != null) {
                getDialog().getWindow().setWindowAnimations(
                        link.intertop.audiobooks.Motion.on(requireContext()) ? R.style.Animation_AudioBooks_Window : 0);
            }
            link.intertop.audiobooks.PaletteBinder.applyPaletteToDialog(getDialog());
        }
        if (getDialog() != null && link.intertop.audiobooks.util.Tv.is(requireContext())) {
            // the bands trap Up and Down (they change the level): past the last band Right goes on to the knobs,
            // before the first one Left goes back to the balance
            getDialog().setOnKeyListener((d, keyCode, event) -> {
                View focused = getDialog().getCurrentFocus();
                ViewGroup bands = getView() == null ? null : getView().findViewById(R.id.equalizerContainer);
                if (event.getAction() != android.view.KeyEvent.ACTION_DOWN || focused == null || bands == null) {
                    return false;
                }
                View column = focused;
                while (column != null && column.getParent() != bands) {
                    column = column.getParent() instanceof View ? (View) column.getParent() : null;
                }
                if (column == null) {
                    return false;
                }
                int index = bands.indexOfChild(column);
                if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT && index == bands.getChildCount() - 1) {
                    return bassController != null && bassController.requestFocus();
                }
                if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT && index == 0) {
                    View balance = getView().findViewById(R.id.equalizer_balance);
                    return balance != null && balance.requestFocus();
                }
                return false;
            });
        }
        // a dialog keeps its portrait width on its side: in landscape its two columns take most of the screen
        Window window = getDialog() == null ? null : getDialog().getWindow();
        if (window != null && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            window.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.85),
                    ViewGroup.LayoutParams.MATCH_PARENT);
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        backgroundColor = link.intertop.audiobooks.PaletteBinder.surface(requireContext());
        themeColor = link.intertop.audiobooks.PaletteBinder.accent(requireContext());
        textColor = com.google.android.material.color.MaterialColors.getColor(
                requireContext(), R.attr.colorPrimaryText, Color.WHITE);

        ImageView backBtn = view.findViewById(R.id.equalizer_back_btn);
        backBtn.setOnClickListener(v -> dismiss());
        backBtn.setColorFilter(textColor);
        float density = getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable cardBg = new android.graphics.drawable.GradientDrawable();
        cardBg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        cardBg.setCornerRadius(16f * density);
        cardBg.setColor(backgroundColor);
        cardBg.setStroke(Math.max(1, Math.round(density)), 0x33FFFFFF);
        view.findViewById(R.id.equalizerLayout).setBackground(cardBg);

        titleTextView = view.findViewById(R.id.equalizer_fragment_title);
        titleTextView.setTextColor(textColor);
        if (titleRes != 0) {
            try {
                titleTextView.setText(getString(titleRes));
            } catch (Exception e) {
                Log.e(TAG, "onViewCreated: unable to set title because " + e.getLocalizedMessage());
            }
        } else if (!TextUtils.isEmpty(titleString)) {
            titleTextView.setText(titleString);
        }
        View controls = view.findViewById(R.id.equalizer_controls);
        equalizerSwitch = view.findViewById(R.id.equalizer_switch);
        equalizerSwitch.setChecked(Settings.isEqualizerEnabled);
        controls.setAlpha(Settings.isEqualizerEnabled ? 1f : OFF_ALPHA);
        equalizerSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Settings.isEqualizerEnabled = isChecked;
            Settings.applySink();
            tellWindow();
            controls.setAlpha(isChecked ? 1f : OFF_ALPHA);
        });

        presetSpinner = view.findViewById(R.id.equalizer_preset_spinner);
        presetSpinner.getBackground().setColorFilter(textColor, PorterDuff.Mode.SRC_ATOP);
        bindBalance(view);
        bindBoost(view, textColor);
        if (link.intertop.audiobooks.util.Tv.is(requireContext())) {
            // the remote starts on the preset list's neighbour: the first thing it can change
            View eqSwitch = view.findViewById(R.id.equalizer_switch);
            View back = view.findViewById(R.id.equalizer_back_btn);
            View balance = view.findViewById(R.id.equalizer_balance);
            // the top row is out of the other controls' beam: a remote walks it by these links
            if (back != null) {
                back.setFocusable(true);
                back.setNextFocusRightId(R.id.equalizer_switch);
                back.setNextFocusDownId(R.id.equalizer_balance);
            }
            if (eqSwitch != null) {
                eqSwitch.setNextFocusLeftId(R.id.equalizer_back_btn);
            }
            if (balance != null) {
                balance.setNextFocusUpId(R.id.equalizer_back_btn);
            }
            view.post(() -> {
                View first = view.findViewById(R.id.equalizer_balance);
                if (first != null) {
                    first.requestFocus();
                }
            });
        }
        SwitchCompat nightSwitch = view.findViewById(R.id.equalizer_night);
        nightSwitch.setTextColor(textColor);
        nightSwitch.setChecked(Settings.nightSound);
        nightSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Settings.nightSound = isChecked;
            if (isChecked) {
                switchOn();
            }
            Settings.applySink();
        });

        chart = view.findViewById(R.id.lineChart);
        Paint paint = new Paint();
        dataset = new LineSet();

        bassController = view.findViewById(R.id.controllerBass);
        reverbController = view.findViewById(R.id.controller3D);

        bassController.setMax(Settings.BASS_STEPS);
        reverbController.setMax(RoomReverb.ROOMS); // one step per room, 0 being none
        bassController.setLabel(getString(R.string.equalizer_bass));
        reverbController.setLabel(getString(R.string.equalizer_3d));
        reverbController.setEnabled(true);


        bassController.circlePaint.setColor(link.intertop.audiobooks.PaletteBinder.background(requireContext()));
        bassController.textPaint.setColor(textColor);
        bassController.circlePaint2.setColor(themeColor);
        bassController.linePaint.setColor(themeColor);
        bassController.invalidate();
        reverbController.circlePaint.setColor(link.intertop.audiobooks.PaletteBinder.background(requireContext()));
        reverbController.textPaint.setColor(textColor);
        reverbController.circlePaint2.setColor(themeColor);
        reverbController.linePaint.setColor(themeColor);
        reverbController.invalidate();
        link.intertop.audiobooks.PaletteBinder.tintControls(view, themeColor);

        int x = Settings.bassStep(Settings.bassStrength);
        y = Settings.reverbPreset;
        bassController.setProgress(x);
        reverbController.setProgress(y);

        bassController.setOnProgressChangedListener(
                progress -> {
                    switchOn();
                    Settings.bassStrength = Settings.bassStrength(progress);
                    try {
                        Settings.applyBass(Settings.bassStrength);
                        Settings.equalizerModel.setBassStrength(Settings.bassStrength);
                    } catch (Exception e) {
                        Log.e(TAG, "onViewCreated: " + e.getLocalizedMessage());
                    }
                });

        reverbController.setOnProgressChangedListener(
                progress -> {
                    switchOn();
                    Settings.reverbPreset = (short) progress;
                    Settings.equalizerModel.setReverbPreset(Settings.reverbPreset);
                    Settings.applySink();
                    y = progress;
                });

        final int numberOfFrequencyBands = BandEqualizer.BANDS;
        points = new float[numberOfFrequencyBands];
        seekBarFinal = new SeekBar[numberOfFrequencyBands];

        final int lowerEqualizerBandLevel = -BandEqualizer.MAX_LEVEL;
        final int upperEqualizerBandLevel = BandEqualizer.MAX_LEVEL;
        final int[] shown = Settings.levels(Settings.presetPos);

        LinearLayout bandsContainer = view.findViewById(R.id.equalizerContainer);
        bandsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(ctx);

        for (int i = 0; i < numberOfFrequencyBands; i++) {
            final int bandPosition = i;
            View column = inflater.inflate(R.layout.equalizer_band, bandsContainer, false);
            bandsContainer.addView(column);
            SeekBar seekBar = column.findViewById(R.id.bandSeekBar);
            TextView textView = column.findViewById(R.id.bandLabel);
            String label = frequencyLabel(BandEqualizer.hz(i));

            seekBarFinal[i] = seekBar;
            seekBar.getProgressDrawable().setColorFilter(
                    new PorterDuffColorFilter(Color.DKGRAY, PorterDuff.Mode.SRC_IN));
            seekBar.getThumb().setColorFilter(
                    new PorterDuffColorFilter(themeColor, PorterDuff.Mode.SRC_IN));
            seekBar.setMax(upperEqualizerBandLevel - lowerEqualizerBandLevel);
            //all bands share one id: a restored view state would give every band the last one's level; the levels
            //are set from Settings below
            seekBar.setSaveEnabled(false);
            seekBar.setContentDescription(getString(R.string.equalizer_band_description, label));

            textView.setText(label);
            textView.setTextColor(textColor);
            textView.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);

            points[i] = shown[i] - lowerEqualizerBandLevel;
            seekBar.setProgress(shown[i] - lowerEqualizerBandLevel);
            dataset.addPoint(label, points[i]);
            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (!applyingPreset) {
                        switchOn();
                    }
                    if (!applyingPreset && Settings.presetPos != 0) {
                        //moved by a key (D-pad, keyboard) or an accessibility action, which report fromUser=false
                        //and never start tracking: the preset becomes custom as with a touch
                        presetSpinner.setSelection(0);
                        Settings.presetPos = 0;
                        Settings.equalizerModel.setPresetPos(0);
                    }
                    points[bandPosition] = progress;
                    levels[bandPosition] = progress + lowerEqualizerBandLevel;
                    Settings.applySink();
                    dataset.updateValues(points);
                    chart.notifyDataUpdate();
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                    presetSpinner.setSelection(0);
                    Settings.presetPos = 0;
                    Settings.equalizerModel.setPresetPos(0);
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {

                }
            });

        }
        equalizeSound();

        paint.setColor(textColor);
        paint.setStrokeWidth((float) (1.10 * Settings.ratio));

        dataset.setColor(themeColor);
        dataset.setSmooth(true);
        dataset.setThickness(5);

        chart.setXAxis(false);
        chart.setYAxis(false);

        chart.setYLabels(AxisController.LabelPosition.NONE);
        chart.setXLabels(AxisController.LabelPosition.NONE);
        chart.setGrid(ChartView.GridType.NONE, 7, 10, paint);

        chart.setAxisBorderValues(Math.min(-300, lowerEqualizerBandLevel - 300),
                Math.max(3300, upperEqualizerBandLevel - lowerEqualizerBandLevel + 300));

        chart.addData(dataset);
        chart.show();
    }

    /** A control moved while the window's switch is off turns it on: no control moves without being heard. */
    private void switchOn() {
        if (!equalizerSwitch.isChecked()) {
            equalizerSwitch.setChecked(true);
        }
    }

    /**
     * The left/right balance bar: heard at once, saved with the other settings when the dialog closes.
     */
    private void bindBalance(@NonNull View view) {
        ((TextView) view.findViewById(R.id.equalizer_balance_left)).setTextColor(textColor);
        ((TextView) view.findViewById(R.id.equalizer_balance_right)).setTextColor(textColor);
        view.findViewById(R.id.equalizer_balance_centre).setBackgroundColor(textColor);
        SeekBar balanceBar = view.findViewById(R.id.equalizer_balance);
        balanceBar.getProgressDrawable().setColorFilter(
                new PorterDuffColorFilter(Color.DKGRAY, PorterDuff.Mode.SRC_IN));
        if (balanceBar.getProgressDrawable() instanceof LayerDrawable) {
            // a balance is no amount: one even track, without a fill from the left edge
            LayerDrawable track = (LayerDrawable) balanceBar.getProgressDrawable();
            Drawable fill = track.findDrawableByLayerId(android.R.id.progress);
            Drawable rail = track.findDrawableByLayerId(android.R.id.background);
            if (fill != null) fill.setAlpha(0);
            if (rail != null) rail.setAlpha(255);
        }
        balanceBar.getThumb().setColorFilter(new PorterDuffColorFilter(themeColor, PorterDuff.Mode.SRC_IN));
        balanceBar.setMax(2 * BalanceAudioProcessor.MAX);
        balanceBar.setProgress(Settings.balance + BalanceAudioProcessor.MAX);
        balanceBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int balance = progress - BalanceAudioProcessor.MAX;
                if (fromUser && balance != 0 && Math.abs(balance) <= BALANCE_DETENT) {
                    seekBar.setProgress(BalanceAudioProcessor.MAX); //the centre holds the thumb
                    return;
                }
                Settings.balance = balance;
                switchOn();
                Settings.applySink();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });
    }

    /**
     * The volume boost, by how loud it is heard: 100 % to 350 %, at once. The book's own ({@link BookBoost}); the radio's is kept with the
     * other sound settings.
     */
    private void bindBoost(View view, int textColor) {
        String book = getArguments() == null ? null : getArguments().getString(ARG_BOOK);
        if (book != null) {
            view.findViewById(R.id.equalizer_boost).setContentDescription(getString(R.string.equalizer_boost_book));
        }
        int heard = BalanceAudioProcessor.heard(book == null ? Settings.boost : BookBoost.percent(book));
        SeekBar bar = view.findViewById(R.id.equalizer_boost);
        TextView value = view.findViewById(R.id.equalizer_boost_value);
        value.setTextColor(textColor);
        bar.getThumb().setColorFilter(new PorterDuffColorFilter(themeColor, PorterDuff.Mode.SRC_IN));
        bar.setMax(BalanceAudioProcessor.HEARD_MAX);
        bar.setKeyProgressIncrement(10);
        bar.setProgress(heard);
        value.setText(getString(R.string.equalizer_boost_value, 100 + heard));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    switchOn();
                }
                if (book == null) {
                    Settings.boost = BalanceAudioProcessor.boostHeardAs(progress);
                } else if (fromUser) {
                    BookBoost.set(book, BalanceAudioProcessor.boostHeardAs(progress));
                }
                value.setText(getString(R.string.equalizer_boost_value, 100 + progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
    }

    /** "60 Hz", "3.6 kHz". */
    static String frequencyLabel(int hz) {
        if (hz < 1000) {
            return hz + " Hz";
        }
        if (hz % 1000 == 0) {
            return (hz / 1000) + " kHz";
        }
        return String.format(Locale.ROOT, "%.1f kHz", hz / 1000f);
    }


    public TextView getTitleTextView() {
        return titleTextView;
    }

    public AnalogController getBassController() {
        return bassController;
    }

    public AnalogController getReverbController() {
        return reverbController;
    }


    public void equalizeSound() {
        ArrayList<String> equalizerPresetNames = new ArrayList<>();
        ArrayAdapter<String> equalizerPresetSpinnerAdapter = new ArrayAdapter<>(ctx,
                R.layout.spinner_item,
                equalizerPresetNames);
        equalizerPresetSpinnerAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
        equalizerPresetNames.add(getString(R.string.equalizer_custom)); //the order of Settings.placeOf
        equalizerPresetNames.add(getString(R.string.equalizer_voice));

        java.util.Collections.addAll(equalizerPresetNames, Settings.MUSIC);

        presetSpinner.setAdapter(equalizerPresetSpinnerAdapter);
        int place = Settings.placeOf(Settings.presetPos);
        if (place < equalizerPresetNames.size()) {
            presetSpinner.setSelection(place);
        }

        presetSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                int preset = Settings.presetAt(position);
                if (preset != 0) {
                    if (preset != Settings.presetPos) { //else the saved one, shown as the window opens
                        switchOn();
                    }
                    Settings.presetPos = preset;
                    int[] chosen = Settings.levels(preset);
                    applyingPreset = true;
                    try {
                        for (int i = 0; i < seekBarFinal.length; i++) {
                            seekBarFinal[i].setProgress(chosen[i] + BandEqualizer.MAX_LEVEL);
                            points[i] = chosen[i] + BandEqualizer.MAX_LEVEL;
                            levels[i] = chosen[i]; //"custom" goes on from here
                        }
                    } finally {
                        applyingPreset = false;
                    }
                    Settings.applySink();
                    dataset.updateValues(points);
                    chart.notifyDataUpdate();
                }
                Settings.equalizerModel.setPresetPos(preset);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {

            }
        });
    }

    @Override
    public void onDestroy() {

        new StorageUtil(requireContext()).saveEqualizerSettings();
        Settings.isEditing = false;
        tellWindow();

        super.onDestroy();

    }

    public static class Builder {
        @Nullable
        private String book;

        /** The book being played: the volume boost is its own. */
        public Builder setBook(@Nullable String bookUrl) {
            book = bookUrl;
            return this;
        }

        public Builder setThemeRes(int res) {
            themeRes = res;
            return this;
        }

        public Builder setAccentColor(int color) {
            themeColor = color;
            return this;
        }

        public Builder themeColor(int color) {
            backgroundColor = color;
            return this;
        }

        public Builder textColor(int color) {
            textColor = color;
            return this;
        }

        public Builder title(@StringRes int title) {
            titleRes = title;
            return this;
        }

        public Builder title(@NonNull String title) {
            titleString = title;
            return this;
        }

        public DialogEqualizerFragment build() {
            return DialogEqualizerFragment.newInstance(book);
        }
    }


}
