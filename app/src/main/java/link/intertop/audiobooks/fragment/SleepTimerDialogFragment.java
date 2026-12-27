package link.intertop.audiobooks.fragment;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;
import com.arellomobile.mvp.MvpAppCompatDialogFragment;
import com.arellomobile.mvp.presenter.InjectPresenter;
import com.arellomobile.mvp.presenter.ProvidePresenter;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import link.intertop.audiobooks.Hourglass;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.SleepTimerActivity;
import link.intertop.audiobooks.dialogs.OverButtonDialog;
import link.intertop.audiobooks.interface_pacatge.sleep_timer.SleepTimerView;
import link.intertop.audiobooks.presenter.SleepTimerPresenter;
import link.intertop.audiobooks.service.MediaPlayerService;
import link.intertop.audiobooks.service.SleepSound;
import link.intertop.audiobooks.service.SleepSoundPlayer;

/**
 * "Таймер сна": from the player a window over its «Таймер» button, «Запустить» at the lower end, under the thumb; from
 * the menu, the notification ({@link SleepTimerActivity}) and on a TV in the middle of the screen. Started, it closes:
 * the button shows the time left. What is set once, the warning and the shake, is folded away under one row.
 */
public class SleepTimerDialogFragment extends MvpAppCompatDialogFragment implements SleepTimerView {

    public static final String TAG = "SleepTimerDialogFragment";
    private static final String ARG_FROM_PLAYER = "fromPlayer";
    private static final String STATE_SIGNAL_OPEN = "signalOpen";
    private static final String CLOCK_PICKER = "sleepTimerClock";

    /** {@code fromPlayer}: over the player's «Таймер» button, not in the middle of the screen. */
    @NonNull
    public static SleepTimerDialogFragment newInstance(boolean fromPlayer) {
        SleepTimerDialogFragment window = new SleepTimerDialogFragment();
        Bundle args = new Bundle();
        args.putBoolean(ARG_FROM_PLAYER, fromPlayer);
        window.setArguments(args);
        return window;
    }

    @InjectPresenter
    SleepTimerPresenter mPresenter;

    private View mSetup;
    private View mRunning;
    private View mCountdown;
    private View mClock;
    private MaterialButtonToggleGroup mMode;
    private NumberPicker mHours;
    private NumberPicker mMinutes;
    private ChipGroup mPresets;
    private TextView mClockTime;
    private TextView mClockCaption;
    private SwitchMaterial mWarn;
    private SwitchMaterial mShake;
    /** The name of the sound chosen for the warning, under its row. */
    private TextView mWarnSoundName;
    /** Plays the sounds on offer as the listener goes through them. */
    private SleepSoundPlayer mPreview;
    private final androidx.activity.result.ActivityResultLauncher<Intent> mSoundPicker = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), result -> {
                Intent data = result.getData();
                Uri picked = data == null ? null
                        : androidx.core.content.IntentCompat.getParcelableExtra(data,
                                RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri.class);
                if (result.getResultCode() == Activity.RESULT_OK && picked != null) {
                    PreferenceManager.getDefaultSharedPreferences(requireContext()).edit()
                            .putString(SleepSound.PREF, SleepSound.Kind.CUSTOM.id)
                            .putString(SleepSound.PREF_URI, picked.toString()).apply();
                    previewSound(SleepSound.Kind.CUSTOM, picked);
                    bindWarnSound();
                }
            });
    private final androidx.activity.result.ActivityResultLauncher<String> mNoticePermission = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(), granted -> {
                bindAllowNotice();
                if (!granted && !shouldShowRequestPermissionRationale(
                        android.Manifest.permission.POST_NOTIFICATIONS)) {
                    openNotificationSettings(); // refused for good: Android no longer asks
                }
            });
    private View mStart;
    private TextView mRemaining;
    private TextView mEndCaption;
    private View mPausedCaption;
    private View mExtend;
    private View mCancel;

    /** The window's content. */
    private View mCard;
    private NestedScrollView mScroll;
    private View mSignalBox;
    private TextView mSignalState;
    private boolean mFromPlayer;
    /** The rows of the warning are unfolded: the window no longer keeps its lower end in sight by itself. */
    private boolean mSignalOpen;
    /** «Запустить» or the end of the chapter was just pressed here. */
    private boolean mStarting;

    /** True while the presenter's state is written into the views: their listeners must not echo it back. */
    private boolean binding;
    private int clockHour;
    private int clockMinute;

    private final Handler handler = new Handler(Looper.getMainLooper());

    /** Keeps "fires in" current while the screen is visible. */
    private final Runnable minuteTick = new Runnable() {
        @Override
        public void run() {
            updateClockCaption();
            handler.postDelayed(this, 60_000 - System.currentTimeMillis() % 60_000);
        }
    };

    private BroadcastReceiver updateTimerBroadcast;

    private BroadcastReceiver finihTimer;

    @ProvidePresenter
    SleepTimerPresenter provideSleepTimerPresenter() {
        return new SleepTimerPresenter(requireContext().getApplicationContext());
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mFromPlayer = getArguments() != null && getArguments().getBoolean(ARG_FROM_PLAYER);
        mSignalOpen = savedInstanceState != null && savedInstanceState.getBoolean(STATE_SIGNAL_OPEN);
        registerBroadcasts();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        // in the screen's theme: the dialog's own is a bare one
        View card = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_sleep_timer, null);
        mCard = card;
        mSetup = card.findViewById(R.id.setup);
        mRunning = card.findViewById(R.id.running);
        mCountdown = card.findViewById(R.id.countdown);
        mClock = card.findViewById(R.id.clock);
        mMode = card.findViewById(R.id.mode);
        mHours = card.findViewById(R.id.hours);
        mMinutes = card.findViewById(R.id.minutes);
        mPresets = card.findViewById(R.id.presets);
        mClockTime = card.findViewById(R.id.clockTime);
        mClockCaption = card.findViewById(R.id.clockCaption);
        mWarn = card.findViewById(R.id.warn);
        mShake = card.findViewById(R.id.shake);
        mWarnSoundName = card.findViewById(R.id.warnSoundName);
        mStart = card.findViewById(R.id.start);
        mRemaining = card.findViewById(R.id.remaining);
        mEndCaption = card.findViewById(R.id.endCaption);
        mPausedCaption = card.findViewById(R.id.pausedCaption);
        mExtend = card.findViewById(R.id.extend);
        mCancel = card.findViewById(R.id.cancel);
        mSignalBox = card.findViewById(R.id.signalBox);
        mSignalState = card.findViewById(R.id.signalState);
        mScroll = card.findViewById(R.id.timerScroll);

        OverButtonDialog dialog = new OverButtonDialog(requireContext(), card, () -> {
            Activity screen = mFromPlayer ? getActivity() : null;
            return screen == null ? null : screen.findViewById(R.id.player_action_timer);
        });
        if (lowScreen()) {
            sideBySide();
        }
        // on a low screen the rows scroll: the start, the last of them, is the one in sight
        mScroll.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (!mSignalOpen && bottom - top != oldBottom - oldTop) {
                v.scrollTo(0, mScroll.getChildAt(0).getHeight());
            }
        });
        stylePaletteControls();
        initButtons();
        showSignalBox();
        SensorManager sensors = (SensorManager) requireContext().getSystemService(Context.SENSOR_SERVICE);
        if (sensors == null || sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) == null) {
            card.findViewById(R.id.shakeRow).setVisibility(View.GONE);
        }
        Fragment picker = getChildFragmentManager().findFragmentByTag(CLOCK_PICKER);
        if (picker instanceof MaterialTimePicker) {
            //recreated with the window: its listener was not
            listenToClockPicker((MaterialTimePicker) picker);
        }
        return dialog;
    }

    /** A phone on its side. */
    private boolean lowScreen() {
        Configuration screen = getResources().getConfiguration();
        return screen.screenHeightDp < 480 && screen.screenWidthDp > screen.screenHeightDp;
    }

    /** The time on the left, the presets and the buttons on the right: one under another they would not fit. */
    private void sideBySide() {
        LinearLayout columns = mCard.findViewById(R.id.columns);
        columns.setOrientation(LinearLayout.HORIZONTAL);
        float density = getResources().getDisplayMetrics().density;
        for (int i = 0; i < columns.getChildCount(); i++) { // the right one is as wide as the five presets in a row
            LinearLayout.LayoutParams part =
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, i == 0 ? 1 : 1.35f);
            part.setMarginStart(i == 0 ? 0 : Math.round(24 * density));
            columns.getChildAt(i).setLayoutParams(part);
        }
        for (NumberPicker picker : new NumberPicker[] {mHours, mMinutes}) {
            picker.getLayoutParams().height = Math.round(112 * density);
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        View first = mRunning.getVisibility() == View.VISIBLE ? mCancel : mStart;
        if (!first.isInTouchMode()) {
            first.requestFocus(); // a remote starts here, not at the cross
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        bindAllowNotice(); // allowed in the system's settings meanwhile
        handler.post(minuteTick);
    }

    @Override
    public void onPause() {
        super.onPause();
        handler.removeCallbacks(minuteTick);
    }

    @Override
    public void onStop() {
        if (mPreview != null) {
            mPreview.stop();
        }
        super.onStop();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_SIGNAL_OPEN, mSignalOpen);
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        super.onDismiss(dialog);
        // closed by the listener, not taken down with a screen that will be back
        if (getActivity() instanceof SleepTimerActivity && !isStateSaved()) {
            getActivity().finish();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        requireContext().unregisterReceiver(updateTimerBroadcast);
        requireContext().unregisterReceiver(finihTimer);
    }

    private void initButtons() {
        mCard.findViewById(R.id.timerClose).setOnClickListener(view -> dismiss());
        mCard.findViewById(R.id.signalRow).setOnClickListener(view -> {
            mSignalOpen = !mSignalOpen;
            showSignalBox();
            mScroll.post(() -> mScroll.scrollTo(0, mSignalOpen ? 0 : mScroll.getChildAt(0).getHeight()));
        });
        mMode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked && !binding) {
                mPresenter.setMode(checkedId == R.id.modeClock ? SleepTimerPresenter.MODE_CLOCK
                        : SleepTimerPresenter.MODE_COUNTDOWN);
            }
        });
        initPicker(mHours, 23);
        initPicker(mMinutes, 59);
        for (int i = 0; i < mPresets.getChildCount(); i++) {
            mPresets.getChildAt(i).setOnClickListener(view -> {
                int total = Integer.parseInt(String.valueOf(view.getTag()));
                mPresenter.setCountdown(total / 60, total % 60);
            });
        }
        mClockTime.setOnClickListener(view -> showClockPicker());
        mCard.findViewById(R.id.endOfChapter).setOnClickListener(view -> {
            mStarting = true;
            mPresenter.endOfChapter();
            mStarting = false;
        });
        mWarn.setOnCheckedChangeListener((view, checked) -> {
            if (!binding) {
                mPresenter.setWarn(checked);
            }
        });
        mShake.setOnCheckedChangeListener((view, checked) -> {
            if (!binding) {
                mPresenter.setShake(checked);
            }
        });
        mCard.findViewById(R.id.warnSoundRow).setOnClickListener(view -> showSoundChooser());
        bindWarnSound();
        mStart.setOnClickListener(view -> {
            mStarting = true;
            mPresenter.start();
            mStarting = false;
        });
        mExtend.setOnClickListener(view -> mPresenter.extend());
        mCancel.setOnClickListener(view -> mPresenter.cancel());
        mCard.findViewById(R.id.allowNotice).setOnClickListener(view -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                mNoticePermission.launch(android.Manifest.permission.POST_NOTIFICATIONS);
            } else {
                openNotificationSettings();
            }
        });
    }

    /** The rows of the warning and the shake, or one line of what they are set to. */
    private void showSignalBox() {
        mSignalBox.setVisibility(mSignalOpen ? View.VISIBLE : View.GONE);
        mCard.findViewById(R.id.signalArrow).setRotation(mSignalOpen ? 180 : 0);
        ViewCompat.setStateDescription(mCard.findViewById(R.id.signalRow),
                getString(mSignalOpen ? R.string.sleep_timer_signal_opened : R.string.sleep_timer_signal_folded));
        showSignalState();
    }

    private void showSignalState() {
        boolean shake = mShake.isChecked() && mCard.findViewById(R.id.shakeRow).getVisibility() == View.VISIBLE;
        mSignalState.setText(mWarn.isChecked()
                ? shake ? R.string.sleep_timer_signal_both : R.string.sleep_timer_signal_warn
                : shake ? R.string.sleep_timer_signal_shake : R.string.sleep_timer_signal_off);
    }

    /** The chosen sound's name under the row: the kind's, or the picked sound's own title. */
    private void bindWarnSound() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        SleepSound.Kind kind = SleepSound.effective(prefs);
        String name = getString(kind.title);
        Uri custom = SleepSound.customUri(prefs);
        if (kind == SleepSound.Kind.CUSTOM && custom != null) {
            try {
                Ringtone ringtone = RingtoneManager.getRingtone(requireContext(), custom);
                if (ringtone != null) {
                    name = getString(R.string.sleep_sound_custom_named, ringtone.getTitle(requireContext()));
                }
            } catch (RuntimeException e) {
                // the sound's title is a nicety: the row reads "Своя мелодия…" without it
            }
        }
        mWarnSoundName.setText(name);
    }

    private void previewSound(SleepSound.Kind kind, @Nullable Uri custom) {
        if (mPreview == null) {
            mPreview = new SleepSoundPlayer(requireContext(), new Handler(Looper.getMainLooper()));
        }
        mPreview.preview(kind, custom);
    }

    /** The sounds on offer, each heard as it is chosen; "Своя мелодия…" opens the system's list of sounds. */
    private void showSoundChooser() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        SleepSound.Kind[] kinds = SleepSound.Kind.values();
        CharSequence[] names = new CharSequence[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            names[i] = getString(kinds[i].title);
        }
        int checked = SleepSound.effective(prefs).ordinal();
        new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(requireContext())
                .setTitle(R.string.sleep_sound_title)
                .setSingleChoiceItems(names, checked, (dialog, which) -> {
                    SleepSound.Kind kind = kinds[which];
                    if (kind == SleepSound.Kind.CUSTOM) {
                        Uri existing = SleepSound.customUri(prefs);
                        Intent picker = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE,
                                        getString(R.string.sleep_sound_picker_title))
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing);
                        dialog.dismiss();
                        try {
                            mSoundPicker.launch(picker);
                        } catch (RuntimeException e) {
                            Log.w(TAG, "no sound picker", e);
                        }
                        return;
                    }
                    prefs.edit().putString(SleepSound.PREF, kind.id).apply();
                    previewSound(kind, null);
                    bindWarnSound();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.close, null)
                .show();
    }

    /** The way to the timer's notification, while the app may not show any; a TV has no shade. */
    private void bindAllowNotice() {
        int shown = link.intertop.audiobooks.util.Tv.is(requireContext())
                || androidx.core.app.NotificationManagerCompat.from(requireContext()).areNotificationsEnabled()
                ? View.GONE : View.VISIBLE;
        mCard.findViewById(R.id.allowNotice).setVisibility(shown);
        mCard.findViewById(R.id.allowNoticeHint).setVisibility(shown);
    }

    private void openNotificationSettings() {
        Intent settings = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, requireContext().getPackageName())
                : new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", requireContext().getPackageName(), null));
        try {
            startActivity(settings);
        } catch (android.content.ActivityNotFoundException e) {
            Log.w(TAG, "no notification settings", e);
        }
    }

    private void stylePaletteControls() {
        int accent = link.intertop.audiobooks.PaletteBinder.accent(requireContext());
        int bg = link.intertop.audiobooks.PaletteBinder.background(requireContext());
        int text = com.google.android.material.color.MaterialColors.getColor(
                requireContext(), R.attr.colorPrimaryText, android.graphics.Color.WHITE);
        android.content.res.ColorStateList accentList = android.content.res.ColorStateList.valueOf(accent);
        int[][] states = new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}};
        for (int id : new int[] {R.id.modeCountdown, R.id.modeClock}) {
            View v = mCard.findViewById(id);
            if (v instanceof com.google.android.material.button.MaterialButton) {
                com.google.android.material.button.MaterialButton b =
                        (com.google.android.material.button.MaterialButton) v;
                b.setBackgroundTintList(new android.content.res.ColorStateList(
                        states, new int[] {(accent & 0x00FFFFFF) | 0x33000000, Color.TRANSPARENT}));
                b.setStrokeColor(new android.content.res.ColorStateList(
                        states, new int[] {accent, 0x55FFFFFF}));
                b.setTextColor(new android.content.res.ColorStateList(
                        states, new int[] {accent, text}));
            }
        }
        if (mStart instanceof com.google.android.material.button.MaterialButton) {
            com.google.android.material.button.MaterialButton startBtn =
                    (com.google.android.material.button.MaterialButton) mStart;
            startBtn.setBackgroundTintList(accentList);
            startBtn.setTextColor(bg);
        }
        for (int id : new int[] {R.id.endOfChapter, R.id.extend, R.id.cancel}) {
            // as the book page's outlined buttons: the style's text and outline, the accent on the icon only
            ((com.google.android.material.button.MaterialButton) mCard.findViewById(id)).setIconTint(accentList);
        }
        if (mClockTime != null) {
            mClockTime.setTextColor(accent);
        }
        if (mRemaining != null) {
            mRemaining.setTextColor(accent);
        }
    }

    private void initPicker(@NonNull NumberPicker picker, int max) {
        picker.setMinValue(0);
        picker.setMaxValue(max);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            picker.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 28,
                    getResources().getDisplayMetrics()));
            picker.setTextColor(com.google.android.material.color.MaterialColors.getColor(
                    requireContext(), R.attr.colorPrimaryText, android.graphics.Color.WHITE));
        }
        picker.setOnValueChangedListener((view, oldValue, newValue) -> {
            if (!binding) {
                mPresenter.setCountdown(mHours.getValue(), mMinutes.getValue());
            }
        });
    }

    private void showClockPicker() {
        if (getChildFragmentManager().findFragmentByTag(CLOCK_PICKER) != null) {
            return;
        }
        //the dial is for touch: a remote types the time
        boolean tv = link.intertop.audiobooks.util.Tv.is(requireContext());
        MaterialTimePicker picker = new MaterialTimePicker.Builder()
                .setTimeFormat(DateFormat.is24HourFormat(requireContext()) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                .setHour(clockHour)
                .setMinute(clockMinute)
                .setInputMode(tv ? MaterialTimePicker.INPUT_MODE_KEYBOARD : MaterialTimePicker.INPUT_MODE_CLOCK)
                .setTheme(R.style.ThemeOverlay_App_SleepTimer_TimePicker)
                .build();
        listenToClockPicker(picker);
        picker.show(getChildFragmentManager(), CLOCK_PICKER);
    }

    private void listenToClockPicker(@NonNull MaterialTimePicker picker) {
        picker.addOnPositiveButtonClickListener(view -> mPresenter.setClock(picker.getHour(), picker.getMinute()));
    }

    @Override
    public void showSetup(int mode, int hours, int minutes, int clockHour, int clockMinute, boolean warn,
            boolean shake) {
        binding = true;
        boolean clock = mode == SleepTimerPresenter.MODE_CLOCK;
        mMode.check(clock ? R.id.modeClock : R.id.modeCountdown);
        mCountdown.setVisibility(clock ? View.GONE : View.VISIBLE);
        mPresets.setVisibility(clock ? View.GONE : View.VISIBLE);
        mClock.setVisibility(clock ? View.VISIBLE : View.GONE);
        mHours.setValue(hours);
        mMinutes.setValue(minutes);
        //a preset chip shows only while the pickers hold its value
        View preset = mPresets.findViewWithTag(String.valueOf(hours * 60 + minutes));
        if (preset != null) {
            mPresets.check(preset.getId());
        } else {
            mPresets.clearCheck();
        }
        this.clockHour = clockHour;
        this.clockMinute = clockMinute;
        Calendar time = Calendar.getInstance();
        time.set(Calendar.HOUR_OF_DAY, clockHour);
        time.set(Calendar.MINUTE, clockMinute);
        mClockTime.setText(DateFormat.getTimeFormat(requireContext()).format(time.getTime()));
        updateClockCaption();
        mWarn.setChecked(warn);
        mShake.setChecked(shake);
        showSignalState();
        binding = false;
        switchTo(mSetup, mRunning, mStart);
    }

    @Override
    public void showRunning(long remainingMs, long endAt, boolean paused, int mode) {
        long[] hms = Hourglass.split(remainingMs);
        mRemaining.setText(remainingMs < 0 ? "--:--:--"
                : String.format(Locale.ROOT, "%02d:%02d:%02d", hms[0], hms[1], hms[2]));
        String caption = null;
        if (remainingMs >= 0 && mode == SleepTimerPresenter.MODE_END_OF_CHAPTER) {
            String left = hms[0] > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", hms[0], hms[1], hms[2])
                    : String.format(Locale.ROOT, "%02d:%02d", hms[1], hms[2]);
            caption = getString(R.string.sleep_timer_chapter_left, left);
        } else if (remainingMs >= 0 && mode >= 0 && !paused) {
            //while paused the end moves with the pause: the paused caption says so instead
            caption = getString(R.string.sleep_timer_stops_at, DateFormat.getTimeFormat(requireContext()).format(new Date(endAt)));
        }
        mEndCaption.setText(caption);
        mEndCaption.setVisibility(caption != null ? View.VISIBLE : View.GONE);
        mPausedCaption.setVisibility(paused ? View.VISIBLE : View.GONE);
        mExtend.setVisibility(mode == SleepTimerPresenter.MODE_COUNTDOWN || mode == SleepTimerPresenter.MODE_CLOCK
                ? View.VISIBLE : View.GONE);
        switchTo(mRunning, mSetup, mCancel);
        if (mStarting) {
            closeStarted(endAt, mode);
        }
    }

    /** Started here: the player's button shows the time left, elsewhere a message says when it stops. */
    private void closeStarted(long endAt, int mode) {
        if (mCard.findViewById(R.id.allowNotice).getVisibility() == View.VISIBLE) {
            return; // the window offers the countdown in the shade
        }
        if (!mFromPlayer && MediaPlayerService.isPlay()) { // on a pause the presenter tells more
            showToast(mode == SleepTimerPresenter.MODE_END_OF_CHAPTER ? getString(R.string.sleep_timer_notice_chapter)
                    : getString(R.string.sleep_timer_stops_at,
                            DateFormat.getTimeFormat(requireContext()).format(new Date(endAt))));
        }
        dismiss();
    }

    /** Shows one state; with a D-pad the focus moves to {@code focus} when its control went away. */
    private void switchTo(@NonNull View show, @NonNull View hide, @NonNull View focus) {
        boolean changed = show.getVisibility() != View.VISIBLE;
        hide.setVisibility(View.GONE);
        show.setVisibility(View.VISIBLE);
        if (changed && !focus.isInTouchMode()) {
            focus.requestFocus();
        }
    }

    private void updateClockCaption() {
        Calendar now = Calendar.getInstance();
        long delay = SleepTimerPresenter.nextClockTime(now, clockHour, clockMinute) - now.getTimeInMillis();
        long total = (delay + 59_999) / 60_000;
        long hours = total / 60;
        long minutes = total % 60;
        String text;
        if (hours == 0) {
            text = getString(R.string.sleep_timer_duration_m, minutes);
        } else if (minutes == 0) {
            text = getString(R.string.sleep_timer_duration_h, hours);
        } else {
            text = getString(R.string.sleep_timer_duration_hm, hours, minutes);
        }
        mClockCaption.setText(getString(R.string.sleep_timer_fires_in, text));
    }

    @Override
    public void setStartEnabled(boolean enabled) {
        mStart.setEnabled(enabled);
    }

    @Override
    public void brodcastSend(final Intent intent) {
        intent.setPackage(requireContext().getPackageName());
        requireContext().sendBroadcast(intent);
    }

    @Override
    public void showToast(@NonNull String text) {
        Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show();
    }

    /** Only the player service, in this app, sends these: never exported. */
    private void registerBroadcasts() {
        updateTimerBroadcast = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                mPresenter.onTimerUpdate(intent.getLongExtra("time", 0), intent.getLongExtra("endAt", 0),
                        intent.getBooleanExtra("paused", false),
                        intent.getIntExtra("mode", SleepTimerPresenter.MODE_COUNTDOWN));
            }
        };
        ContextCompat.registerReceiver(requireContext(), updateTimerBroadcast,
                new IntentFilter(SleepTimerActivity.bradcast_UpdateTimer), ContextCompat.RECEIVER_NOT_EXPORTED);

        finihTimer = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                mPresenter.finish();
            }
        };
        ContextCompat.registerReceiver(requireContext(), finihTimer,
                new IntentFilter(SleepTimerActivity.bradcast_FinishTimer), ContextCompat.RECEIVER_NOT_EXPORTED);
    }
}
