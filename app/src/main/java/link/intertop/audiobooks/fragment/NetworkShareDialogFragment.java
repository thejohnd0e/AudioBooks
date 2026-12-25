package link.intertop.audiobooks.fragment;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.dialogs.PaletteDialogBuilder;
import link.intertop.audiobooks.smb.SmbFailure;
import link.intertop.audiobooks.smb.SmbSession;
import link.intertop.audiobooks.smb.SmbShare;
import link.intertop.audiobooks.smb.SmbShares;
import link.intertop.audiobooks.util.NetworkBooks;
import com.google.android.material.textfield.TextInputLayout;
import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;
import io.reactivex.functions.Consumer;
import io.reactivex.schedulers.Schedulers;
import java.util.List;

/** A network folder's address and login. It is saved once the server has shown the folder with them. */
public class NetworkShareDialogFragment extends DialogFragment {

    public static final String TAG = "NetworkShareDialogFragment";
    /** Sent to the parent's fragment manager with the saved folder's key as {@link #ARG_ID}. */
    public static final String RESULT_SAVED = "network_share_saved";
    public static final String ARG_ID = "id";
    /** In the result: the folder was set up just now, so where the books are in it is still to be asked. */
    public static final String RESULT_NEW = "new";
    private static final String ARG_HOST = "host";

    private TextInputLayout addressLayout;
    private EditText address;
    /** The field the remote starts on. */
    private EditText first;
    private EditText user;
    private EditText password;
    private View progress;
    private TextView status;
    private Disposable check;

    /** {@code id}: the folder to edit, or null for a new one. */
    @NonNull
    public static NetworkShareDialogFragment newInstance(@Nullable String id) {
        NetworkShareDialogFragment fragment = new NetworkShareDialogFragment();
        Bundle args = new Bundle();
        args.putString(ARG_ID, id);
        fragment.setArguments(args);
        return fragment;
    }

    /** The login to a server found in the network; its shared folder is then picked from a list. */
    @NonNull
    public static NetworkShareDialogFragment forServer(@NonNull String host) {
        NetworkShareDialogFragment fragment = newInstance(null);
        fragment.requireArguments().putString(ARG_HOST, host);
        return fragment;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        AlertDialog.Builder builder = new PaletteDialogBuilder(requireContext());
        View view = LayoutInflater.from(builder.getContext()).inflate(R.layout.dialog_network_share, null, false);
        addressLayout = view.findViewById(R.id.networkAddressLayout);
        address = view.findViewById(R.id.networkAddress);
        user = view.findViewById(R.id.networkUser);
        password = view.findViewById(R.id.networkPassword);
        progress = view.findViewById(R.id.networkProgress);
        status = view.findViewById(R.id.networkStatus);
        String host = requireArguments().getString(ARG_HOST);
        if (host != null) {
            addressLayout.setVisibility(View.GONE);
            for (SmbShare known : SmbShares.all(requireContext())) {
                if (savedInstanceState == null && known.host.equalsIgnoreCase(host)) {
                    user.setText(known.user); // another folder of the same server
                    password.setText(known.password);
                }
            }
        }
        first = host != null ? user : address;
        first.setTag(R.id.dialog_first_focus, true); // else a remote starts on the button (PaletteBinder)
        SmbShare edited = edited();
        if (savedInstanceState == null && edited != null) {
            address.setText(edited.address());
            user.setText(edited.user);
            password.setText(edited.password);
        }
        return builder.setTitle(host != null ? getString(R.string.network_login_to, host)
                : getString(edited == null ? R.string.network_add_manually : R.string.network_edit))
                .setView(view)
                .setPositiveButton(R.string.network_connect, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
    }

    @Nullable
    private SmbShare edited() {
        return SmbShares.get(requireContext(), requireArguments().getString(ARG_ID));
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
        // the dialog stays open until the server lets in
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> connect());
        if (dialog.getCurrentFocus() != user && dialog.getCurrentFocus() != password) {
            first.requestFocus();
        }
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        if (check != null) {
            check.dispose();
        }
        super.onDismiss(dialog);
    }

    private void connect() {
        String host = requireArguments().getString(ARG_HOST);
        if (host != null) {
            final SmbShare server = new SmbShare("", host, "", "", user.getText().toString().trim(),
                    password.getText().toString());
            start(Single.fromCallable(() -> SmbSession.shares(server)), shares -> pick(server, shares));
            return;
        }
        SmbShare edited = edited();
        SmbShare share = SmbShare.parse(address.getText().toString(), user.getText().toString(),
                password.getText().toString(), edited == null ? null : edited.id);
        addressLayout.setError(share == null ? getString(R.string.network_address_wrong) : null);
        if (share == null) {
            address.requestFocus();
            return;
        }
        connectTo(share);
    }

    /** The server's only folder is taken as it is, of several the user's is asked. */
    private void pick(SmbShare server, List<String> shares) {
        progress.setVisibility(View.GONE);
        status.setText(shares.isEmpty() ? getString(R.string.network_no_shares) : "");
        if (shares.size() == 1) {
            connectTo(of(server, shares.get(0)));
        } else if (shares.size() > 1) {
            new PaletteDialogBuilder(requireContext())
                    .setTitle(R.string.network_pick_share)
                    .setItems(shares.toArray(new CharSequence[0]),
                            (d, which) -> connectTo(of(server, shares.get(which))))
                    .show();
        }
    }

    private static SmbShare of(SmbShare server, String share) {
        return SmbShare.parse(server.host + "/" + share, server.user, server.password, null);
    }

    private void connectTo(SmbShare share) {
        final Context app = requireContext().getApplicationContext();
        final SmbShare edited = edited();
        start(Single.fromCallable(() -> {
            NetworkBooks.list(share, share.folder);
            boolean known = edited != null || SmbShares.get(app, share.key()) != null;
            if (edited != null && !edited.key().equals(share.key())) {
                SmbShares.remove(app, edited.key());
            }
            SmbShares.put(app, share);
            return known;
        }), known -> {
            Bundle result = new Bundle();
            result.putString(ARG_ID, share.key());
            result.putBoolean(RESULT_NEW, !known);
            getParentFragmentManager().setFragmentResult(RESULT_SAVED, result);
            dismissAllowingStateLoss();
        });
    }

    private <T> void start(Single<T> work, Consumer<T> done) {
        if (check != null) {
            check.dispose();
        }
        progress.setVisibility(View.VISIBLE);
        status.setText(R.string.network_connecting);
        check = work.subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread()).subscribe(done, e -> {
            Log.w(TAG, "cannot connect: " + e);
            progress.setVisibility(View.GONE);
            status.setText(message(e));
        });
    }

    /** What went wrong, for the user. */
    @StringRes
    public static int message(@NonNull Throwable e) {
        if (!(e instanceof SmbFailure)) {
            return R.string.network_error_other;
        }
        switch (((SmbFailure) e).kind) {
            case HOST:
                return R.string.network_error_host;
            case LOGIN:
                return R.string.network_error_login;
            case DENIED:
                return R.string.network_error_denied;
            case MISSING:
                return R.string.network_error_missing;
            case NOT_SET_UP:
                return R.string.network_error_not_set_up;
            case TOO_LARGE:
                return R.string.network_error_too_large;
            default:
                return R.string.network_error_unreachable;
        }
    }
}
