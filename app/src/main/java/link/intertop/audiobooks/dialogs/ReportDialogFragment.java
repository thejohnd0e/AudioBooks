package link.intertop.audiobooks.dialogs;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import io.reactivex.schedulers.Schedulers;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.util.ReportDraft;
import link.intertop.audiobooks.util.ReportSender;
import link.intertop.audiobooks.util.Tv;

/**
 * «Отправить отчёт»: an optional line of the user's, all that will be sent under a button, and the report's number once
 * it is sent. Nothing leaves the device before «Отправить».
 */
public class ReportDialogFragment extends DialogFragment {

    private static final String TAG = "ReportDialog";
    private static final String ARG_DRAFT = "draft";
    private static final String STATE_OPEN = "open";
    private static final int MAX_NOTE = 1000;

    /** The sending outlives a turn of the screen: the report is not sent twice. */
    public static final class Sending extends ViewModel {
        /** Null before «Отправить» and after a failure was told. */
        final MutableLiveData<Integer> result = new MutableLiveData<>();
        boolean running;
        /** The report's number once it is sent; 0 before. */
        int sent;

        void start(Context app, ReportDraft draft, String note) {
            if (running) {
                return;
            }
            running = true;
            Schedulers.io().scheduleDirect(() -> result.postValue(ReportSender.send(app, draft, note)));
        }
    }

    private Sending sending;
    private View view;
    private EditText note;
    private TextView details;

    /** False when nothing opened: the screen is on its way out, or the window is open already. */
    public static boolean open(@NonNull FragmentManager fm, @NonNull ReportDraft draft) {
        if (fm.isStateSaved() || fm.isDestroyed() || fm.findFragmentByTag(TAG) != null) {
            return false;
        }
        ReportDialogFragment dialog = new ReportDialogFragment();
        Bundle args = new Bundle();
        args.putSerializable(ARG_DRAFT, draft);
        dialog.setArguments(args);
        dialog.show(fm, TAG);
        return true;
    }

    @NonNull
    private ReportDraft draft() {
        return (ReportDraft) requireArguments().getSerializable(ARG_DRAFT);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle state) {
        sending = new ViewModelProvider(this).get(Sending.class);
        ReportDraft draft = draft();
        view = View.inflate(requireContext(), R.layout.dialog_report, null);
        boolean crash = ReportDraft.CRASH.equals(draft.kind);
        ((TextView) view.findViewById(R.id.reportMessage)).setText(crash ? R.string.report_crash : R.string.report_message);
        note = view.findViewById(R.id.reportNote);
        note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_NOTE)});
        details = view.findViewById(R.id.reportDetails);
        details.setText(draft.shown());
        details.setTextIsSelectable(!Tv.is(requireContext())); // a remote would walk it line by line, not scroll it
        Button more = view.findViewById(R.id.reportMore);
        more.setOnClickListener(v -> showDetails(more, details.getVisibility() != View.VISIBLE));
        showDetails(more, state != null && state.getBoolean(STATE_OPEN));
        AlertDialog dialog = new PaletteDialogBuilder(requireContext())
                .setTitle(crash ? R.string.report_crash_title : R.string.report_send)
                .setView(view)
                .setPositiveButton(R.string.send, null) // its listener is in onStart: the window stays until it is sent
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setCanceledOnTouchOutside(false); // a slip of the finger would lose the text
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); // the line is optional
        }
        return dialog;
    }

    private void showDetails(Button more, boolean open) {
        details.setVisibility(open ? View.VISIBLE : View.GONE);
        more.setText(open ? R.string.error_details_hide : R.string.report_contents);
    }

    @Override
    public void onStart() {
        super.onStart();
        Button send = ((AlertDialog) requireDialog()).getButton(AlertDialog.BUTTON_POSITIVE);
        if (sending.sent > 0) {
            showSent();
            return;
        }
        send.setOnClickListener(v -> {
            sending.start(requireContext().getApplicationContext(), draft(), note.getText().toString().trim());
            showSending(send);
        });
        showSending(send);
        sending.result.removeObservers(this);
        sending.result.observe(this, number -> {
            if (number == null) {
                return;
            }
            sending.running = false;
            sending.result.setValue(null);
            if (number > 0) {
                sending.sent = number;
                showSent();
                return;
            }
            showSending(send);
            Toast.makeText(requireContext(), number == ReportSender.LIMIT ? R.string.report_limit
                    : R.string.report_failed, Toast.LENGTH_LONG).show();
        });
    }

    /** The same window says the number, so that what waits for it to close does not open over it. */
    private void showSent() {
        AlertDialog dialog = (AlertDialog) requireDialog();
        dialog.setTitle(getString(R.string.report_sent_title, sending.sent));
        ((TextView) view.findViewById(R.id.reportMessage)).setText(R.string.report_sent);
        for (int id : new int[]{R.id.reportNote, R.id.reportPrivacy, R.id.reportMore, R.id.reportDetails}) {
            view.findViewById(id).setVisibility(View.GONE);
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setVisibility(View.GONE);
        Button ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        ok.setEnabled(true);
        ok.setText(R.string.ok);
        ok.setOnClickListener(v -> dismiss());
        ok.requestFocus();
    }

    private void showSending(Button send) {
        send.setEnabled(!sending.running);
        send.setText(sending.running ? R.string.report_sending : R.string.send);
        note.setEnabled(!sending.running);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean(STATE_OPEN, details.getVisibility() == View.VISIBLE);
    }
}
