package link.intertop.audiobooks.fragment;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.MainActivity;
import link.intertop.audiobooks.android_equalizer.DialogEqualizerFragment;
import link.intertop.audiobooks.dialogs.PaletteDialogBuilder;
import link.intertop.audiobooks.service.RadioService;
import link.intertop.audiobooks.service.RadioState;
import link.intertop.audiobooks.service.RadioStation;
import link.intertop.audiobooks.view.LogoEyesView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.navigation.NavigationView;
import java.util.Date;

/**
 * «Радио»: the live streams of «Старое радио», one big button each: press and it plays, press again and it stops
 * ({@link RadioService}).
 */
public class RadioFragment extends Fragment {

    public static final String TAG = "radio";

    private static final String SITE = "https://staroeradio.ru/";
    private static final String EQUALIZER = "eq";
    private static final long DOUBLE_PRESS_MS = 1_500;
    private static final int[] SLEEP_MINUTES = {15, 30, 45, 60, 90, 0};
    private static final int[] BUTTONS = {R.id.radioStaroe, R.id.radioDetskoe, R.id.radioMusic};

    /** When a station was last started here, {@link SystemClock#elapsedRealtime}. */
    private long startedAt;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_radio, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        for (RadioStation station : RadioStation.values()) {
            MaterialButton button = view.findViewById(BUTTONS[station.ordinal()]);
            button.setOnClickListener(v -> {
                RadioState now = RadioService.state().getValue();
                long time = SystemClock.elapsedRealtime();
                if (now == null || !now.isOn() || now.station != station) {
                    startedAt = time;
                    RadioService.play(requireContext(), station);
                } else if (stopsOnPress(now.status, time - startedAt)) {
                    RadioService.stop(requireContext());
                }
            });
        }
        view.findViewById(R.id.radioStop).setOnClickListener(v -> {
            View stop = view.findViewById(R.id.radioStop);
            RadioState now = RadioService.state().getValue();
            if (stop.isFocused() && now != null && now.station != null) {
                view.findViewById(BUTTONS[now.station.ordinal()]).requestFocus(); // a remote's focus stays here
            }
            RadioService.stop(requireContext());
        });
        view.findViewById(R.id.radioSleep).setOnClickListener(v -> chooseSleep());
        view.findViewById(R.id.radioEqualizer).setOnClickListener(v -> openEqualizer());
        view.findViewById(R.id.radioSite).setOnClickListener(v -> openSite());
        RadioService.state().observe(getViewLifecycleOwner(), state -> show(view, state));
        // a TV: the menu's entry leads to the first station
        if (getActivity() instanceof MainActivity && ((MainActivity) getActivity()).takeSectionFocus(this)) {
            View first = view.findViewById(R.id.radioStaroe);
            first.post(first::requestFocus); // laid out: the focus ring takes its size
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        requireActivity().setTitle(R.string.menu_radio);
        if (getActivity() instanceof MainActivity) {
            MainActivity activity = (MainActivity) getActivity();
            NavigationView navigationView = activity.getNavigationView();
            if (navigationView != null) {
                navigationView.setCheckedItem(R.id.nav_radio);
            } else {
                activity.highlightNav(R.id.layout_nav_radio);
            }
        }
    }

    /**
     * Whether a press on the station that is on ends it. Not while it connects, nor right after it was started: a
     * habitual double press would silence it at once. «Остановить» ends it at any time.
     */
    static boolean stopsOnPress(@NonNull RadioState.Status status, long sinceStartMs) {
        return status == RadioState.Status.PLAYING && sinceStartMs > DOUBLE_PRESS_MS;
    }

    private void show(@NonNull View view, @NonNull RadioState state) {
        int accent = PaletteBinder.accent(view.getContext());
        int surface = PaletteBinder.surface(view.getContext());
        int background = PaletteBinder.background(view.getContext());
        for (RadioStation station : RadioStation.values()) {
            MaterialButton button = view.findViewById(BUTTONS[station.ordinal()]);
            boolean chosen = state.isOn() && state.station == station;
            button.setBackgroundTintList(ColorStateList.valueOf(chosen ? accent : surface));
            button.setTextColor(chosen ? background : accent);
            button.setIconTint(ColorStateList.valueOf(chosen ? background : accent));
            button.setIconResource(chosen ? R.drawable.ic_radio_waves : R.drawable.ic_notification_play);
            button.setSelected(chosen);
        }

        TextView title = view.findViewById(R.id.radioTitle);
        TextView details = view.findViewById(R.id.radioDetails);
        TextView status = view.findViewById(R.id.radioStatus);
        String name = state.station == null ? null : getString(state.station.title);
        switch (state.status) {
            case PLAYING:
                status.setText(getString(R.string.radio_on_air, name));
                break;
            case CONNECTING:
                status.setText(state.message != 0 ? state.message : R.string.radio_connecting);
                break;
            case PAUSED:
                status.setText(getString(R.string.radio_paused, name));
                break;
            case FAILED:
                status.setText(state.message);
                break;
            default:
                status.setText(R.string.radio_choose);
        }
        boolean on = state.isOn();
        title.setText(state.programme != null ? state.programme.name
                : state.station != null ? getString(state.station.about) : null);
        title.setVisibility(on ? View.VISIBLE : View.GONE);
        details.setText(state.programme == null ? null : state.programme.details);
        details.setVisibility(on && state.programme != null && !state.programme.details.isEmpty()
                ? View.VISIBLE : View.GONE);

        view.findViewById(R.id.radioMotto).setVisibility(
                state.status == RadioState.Status.OFF ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.radioEqualizer).setVisibility(on ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.radioStop).setVisibility(on ? View.VISIBLE : View.GONE);
        MaterialButton sleep = view.findViewById(R.id.radioSleep);
        sleep.setVisibility(on ? View.VISIBLE : View.GONE);
        sleep.setText(state.sleepAt == 0 ? getString(R.string.sleep_timer) : getString(R.string.sleep_timer_stops_at,
                DateFormat.getTimeFormat(view.getContext()).format(new Date(state.sleepAt))));

        LogoEyesView logo = view.findViewById(R.id.radioLogo);
        logo.show(state.status == RadioState.Status.PLAYING, state.status == RadioState.Status.CONNECTING);
    }

    private void chooseSleep() {
        CharSequence[] items = {getString(R.string.sleep_timer_preset_15), getString(R.string.sleep_timer_preset_30),
                getString(R.string.sleep_timer_preset_45), getString(R.string.sleep_timer_preset_60),
                getString(R.string.sleep_timer_preset_90), getString(R.string.radio_sleep_off)};
        new PaletteDialogBuilder(requireContext())
                .setTitle(R.string.sleep_timer)
                .setItems(items, (dialog, which) -> {
                    if (getContext() != null) {
                        RadioService.sleepIn(requireContext(), SLEEP_MINUTES[which]);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** The books' equalizer: its settings are one for the books and the radio. */
    private void openEqualizer() {
        int session = RadioService.audioSession();
        if (session <= 0) {
            Toast.makeText(requireContext(), R.string.equalizer_unavailable, Toast.LENGTH_SHORT).show();
        } else if (!getParentFragmentManager().isStateSaved()
                && getParentFragmentManager().findFragmentByTag(EQUALIZER) == null) {
            DialogEqualizerFragment.newInstance(session).showNow(getParentFragmentManager(), EQUALIZER);
        }
    }

    private void openSite() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(SITE)));
        } catch (ActivityNotFoundException e) {
            Log.w(TAG, "no browser", e);
        }
    }
}
