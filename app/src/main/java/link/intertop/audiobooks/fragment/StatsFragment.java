package link.intertop.audiobooks.fragment;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.BookActivity;
import link.intertop.audiobooks.activity.LoadBook;
import link.intertop.audiobooks.activity.MainActivity;
import link.intertop.audiobooks.dialogs.PaletteDialogBuilder;
import link.intertop.audiobooks.model.ListenStore;
import link.intertop.audiobooks.model.BookNotes;
import link.intertop.audiobooks.model.ListenedExport;
import link.intertop.audiobooks.model.ListeningStats;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.util.ListeningClock;
import link.intertop.audiobooks.util.RemainingTime;
import link.intertop.audiobooks.view.DayBarsView;
import com.google.android.material.navigation.NavigationView;
import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.CompositeDisposable;
import io.reactivex.schedulers.Schedulers;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * "Статистика": the time really listened to today, in the week, the month and all, the 30 days as bars, the books
 * listened to the end (tap to open the list), export (CSV/Markdown/TXT), and the days in a row. Read from the
 * database, so it opens at once; the figures come from model.ListeningStats.
 */
public class StatsFragment extends Fragment {

    public static final String TAG = "stats";

    private final CompositeDisposable mDisposables = new CompositeDisposable();

    /** So much of a note is shown in the list of finished books. */
    private static final int MAX_NOTE = 160;

    private ListenedExport.Format pendingExportFormat = ListenedExport.Format.CSV;
    private ListenedExport.Scope pendingExportScope = ListenedExport.Scope.FINISHED;

    private final ActivityResultLauncher<Intent> createExportDocumentLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
                    return;
                }
                Uri uri = result.getData().getData();
                if (uri != null) {
                    saveExportToUri(uri, pendingExportFormat, pendingExportScope);
                }
            });

    /** What one read returned. */
    private static final class Data {
        final Map<Integer, Long> days;
        final int today;
        final int finished;
        final int finishedMonth;

        Data(Map<Integer, Long> days, int today, int finished, int finishedMonth) {
            this.days = days;
            this.today = today;
            this.finished = finished;
            this.finishedMonth = finishedMonth;
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_stats, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        view.findViewById(R.id.statsFinishedCard).setOnClickListener(v -> openFinishedBooksList());
        view.findViewById(R.id.statsExportCard).setOnClickListener(v -> showExportDialog());
    }

    @Override
    public void onResume() {
        super.onResume();
        requireActivity().setTitle(R.string.menu_stats);
        if (getActivity() instanceof MainActivity) {
            MainActivity activity = (MainActivity) getActivity();
            NavigationView navigationView = activity.getNavigationView();
            if (navigationView != null) {
                navigationView.setCheckedItem(R.id.nav_stats);
            } else {
                activity.highlightNav(R.id.layout_nav_stats);
            }
        }
        final Context app = requireContext().getApplicationContext();
        mDisposables.add(Single.fromCallable(() -> {
            long now = System.currentTimeMillis();
            int today = ListeningClock.dayOf(now, TimeZone.getDefault().getOffset(now));
            AppDatabase db = AppDatabase.getDatabase(app);
            return new Data(ListenStore.days(app), today, db.finishedBookDao().count(),
                    db.finishedBookDao().countSince(now - ListeningStats.CHART_DAYS * 24L * 3600_000L));
        }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
                .subscribe(this::show, e -> Log.w(TAG, "cannot read the statistics", e)));
    }

    @Override
    public void onDestroyView() {
        mDisposables.clear();
        super.onDestroyView();
    }

    private static String time(long ms) {
        return RemainingTime.format(ms / 1000);
    }

    private void show(@NonNull Data data) {
        View view = getView();
        if (view == null) {
            return;
        }
        long todayMs = ListeningStats.sum(data.days, data.today, 1);
        long total = ListeningStats.total(data.days);
        ((TextView) view.findViewById(R.id.statsToday)).setText(time(todayMs));
        ((TextView) view.findViewById(R.id.statsWeek)).setText(time(ListeningStats.sum(data.days, data.today, 7)));
        ((TextView) view.findViewById(R.id.statsMonth)).setText(
                time(ListeningStats.sum(data.days, data.today, ListeningStats.CHART_DAYS)));
        ((TextView) view.findViewById(R.id.statsTotal)).setText(time(total));
        ((TextView) view.findViewById(R.id.statsFinished)).setText(String.valueOf(data.finished));
        ((TextView) view.findViewById(R.id.statsFinishedMonth)).setText(
                getString(R.string.stats_finished_month, data.finishedMonth));
        view.findViewById(R.id.statsFinishedTapHint).setVisibility(data.finished > 0 ? View.VISIBLE : View.GONE);
        ((TextView) view.findViewById(R.id.statsStreak)).setText(
                getString(R.string.stats_days, ListeningStats.streak(data.days, data.today)));
        DayBarsView chart = view.findViewById(R.id.statsChart);
        chart.setValues(ListeningStats.lastDays(data.days, data.today, ListeningStats.CHART_DAYS));
        chart.setContentDescription(getString(R.string.stats_chart_desc, time(todayMs)));
        view.findViewById(R.id.statsEmpty).setVisibility(total == 0 && data.finished == 0 ? View.VISIBLE : View.GONE);
    }

    private void openFinishedBooksList() {
        final Context app = requireContext().getApplicationContext();
        mDisposables.add(Single.fromCallable(() -> ListenedExport.collectFinished(app))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(entries -> {
                    if (!isAdded()) {
                        return;
                    }
                    if (entries.isEmpty()) {
                        Toast.makeText(requireContext(), R.string.stats_finished_empty, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    showFinishedBooksDialog(entries);
                }, e -> Log.w(TAG, "cannot load finished books", e)));
    }

    private void showFinishedBooksDialog(@NonNull List<ListenedExport.Entry> entries) {
        SimpleDateFormat df = new SimpleDateFormat("dd.MM.yyyy", Locale.getDefault());
        CharSequence[] items = new CharSequence[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            ListenedExport.Entry e = entries.get(i);
            String title = e.name.isEmpty() ? e.urlBook : e.name;
            String date = e.dateMs > 0 ? df.format(new Date(e.dateMs)) : "";
            StringBuilder sub = new StringBuilder();
            if (!e.author.isEmpty()) {
                sub.append(link.intertop.audiobooks.policy.PersonNames.show(e.author));
            }
            if (!date.isEmpty()) {
                if (sub.length() > 0) {
                    sub.append(" · ");
                }
                sub.append(date);
            }
            String note = BookNotes.line(e.note);
            if (!note.isEmpty()) {
                sub.append(sub.length() > 0 ? "\n" : "").append('«')
                        .append(note.length() > MAX_NOTE ? note.substring(0, MAX_NOTE).trim() + "…" : note).append('»');
            }
            items[i] = sub.length() > 0 ? title + "\n" + sub : title;
        }
        new PaletteDialogBuilder(requireContext())
                .setTitle(R.string.stats_finished_list_title)
                .setItems(items, (dialog, which) -> openEntry(entries.get(which)))
                .setNeutralButton(R.string.stats_export, (dialog, which) -> showExportDialog())
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void openEntry(@NonNull ListenedExport.Entry entry) {
        if (!isAdded()) {
            return;
        }
        if (entry.book != null) {
            BookActivity.startNewActivity(requireContext(), entry.book);
        } else if (!entry.urlBook.isEmpty()) {
            startActivity(new Intent(requireContext(), LoadBook.class).putExtra("url", entry.urlBook));
        }
    }

    private void showExportDialog() {
        Context context = requireContext();
        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(24 * density);
        int padV = Math.round(12 * density);
        int gap = Math.round(10 * density);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(padH, padV, padH, 0);

        TextView scopeLabel = new TextView(context);
        scopeLabel.setText(R.string.export_scope_title);
        scopeLabel.setTextSize(13f);
        root.addView(scopeLabel);

        RadioGroup scopeGroup = new RadioGroup(context);
        RadioButton rbFinished = new RadioButton(context);
        rbFinished.setId(View.generateViewId());
        rbFinished.setText(R.string.export_scope_finished);
        RadioButton rbHistory = new RadioButton(context);
        rbHistory.setId(View.generateViewId());
        rbHistory.setText(R.string.export_scope_history);
        scopeGroup.addView(rbFinished);
        scopeGroup.addView(rbHistory);
        scopeGroup.check(rbFinished.getId());
        root.addView(scopeGroup);

        TextView formatLabel = new TextView(context);
        formatLabel.setText(R.string.export_format_title);
        formatLabel.setTextSize(13f);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = gap;
        formatLabel.setLayoutParams(labelParams);
        root.addView(formatLabel);

        RadioGroup formatGroup = new RadioGroup(context);
        RadioButton rbCsv = new RadioButton(context);
        rbCsv.setId(View.generateViewId());
        rbCsv.setText(R.string.export_format_csv);
        RadioButton rbMd = new RadioButton(context);
        rbMd.setId(View.generateViewId());
        rbMd.setText(R.string.export_format_md);
        RadioButton rbTxt = new RadioButton(context);
        rbTxt.setId(View.generateViewId());
        rbTxt.setText(R.string.export_format_txt);
        formatGroup.addView(rbCsv);
        formatGroup.addView(rbMd);
        formatGroup.addView(rbTxt);
        formatGroup.check(rbCsv.getId());
        root.addView(formatGroup);

        new PaletteDialogBuilder(context)
                .setTitle(R.string.export_title)
                .setView(root)
                .setPositiveButton(R.string.export_save, (dialog, which) -> {
                    ListenedExport.Scope scope = scopeGroup.getCheckedRadioButtonId() == rbHistory.getId()
                            ? ListenedExport.Scope.ALL_HISTORY : ListenedExport.Scope.FINISHED;
                    ListenedExport.Format format = selectedFormat(
                            formatGroup.getCheckedRadioButtonId(), rbMd.getId(), rbTxt.getId());
                    launchSaveDocument(format, scope);
                })
                .setNeutralButton(R.string.export_share, (dialog, which) -> {
                    ListenedExport.Scope scope = scopeGroup.getCheckedRadioButtonId() == rbHistory.getId()
                            ? ListenedExport.Scope.ALL_HISTORY : ListenedExport.Scope.FINISHED;
                    ListenedExport.Format format = selectedFormat(
                            formatGroup.getCheckedRadioButtonId(), rbMd.getId(), rbTxt.getId());
                    shareExport(format, scope);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @NonNull
    private static ListenedExport.Format selectedFormat(int checkedId, int mdId, int txtId) {
        if (checkedId == mdId) {
            return ListenedExport.Format.MARKDOWN;
        }
        if (checkedId == txtId) {
            return ListenedExport.Format.TXT;
        }
        return ListenedExport.Format.CSV;
    }

    private void launchSaveDocument(@NonNull ListenedExport.Format format, @NonNull ListenedExport.Scope scope) {
        final Context app = requireContext().getApplicationContext();
        mDisposables.add(Single.fromCallable(() -> collectEntries(app, scope).isEmpty())
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(empty -> {
                    if (!isAdded()) {
                        return;
                    }
                    if (empty) {
                        Toast.makeText(requireContext(), R.string.export_empty, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    pendingExportFormat = format;
                    pendingExportScope = scope;
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType(format.mimeType)
                            .putExtra(Intent.EXTRA_TITLE, format.fileName(scope));
                    createExportDocumentLauncher.launch(intent);
                }, e -> {
                    if (isAdded()) {
                        Toast.makeText(requireContext(),
                                getString(R.string.stats_export_failed, errorMessage(e)), Toast.LENGTH_LONG).show();
                    }
                }));
    }

    private void saveExportToUri(
            @NonNull Uri uri,
            @NonNull ListenedExport.Format format,
            @NonNull ListenedExport.Scope scope) {
        final Context app = requireContext().getApplicationContext();
        mDisposables.add(Single.fromCallable(() -> {
            List<ListenedExport.Entry> entries = collectEntries(app, scope);
            String text = ListenedExport.format(format, entries, scope, TimeZone.getDefault());
            try (OutputStream out = app.getContentResolver().openOutputStream(uri)) {
                if (out == null) {
                    throw new IllegalStateException("Cannot open output stream");
                }
                out.write(text.getBytes(StandardCharsets.UTF_8));
            }
            return Boolean.TRUE;
        }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
                .subscribe(ok -> {
                    if (isAdded()) {
                        Toast.makeText(requireContext(), R.string.export_saved, Toast.LENGTH_SHORT).show();
                    }
                }, e -> {
                    Log.w(TAG, "export save failed", e);
                    if (isAdded()) {
                        Toast.makeText(requireContext(),
                                getString(R.string.stats_export_failed, errorMessage(e)), Toast.LENGTH_LONG).show();
                    }
                }));
    }

    private void shareExport(@NonNull ListenedExport.Format format, @NonNull ListenedExport.Scope scope) {
        final Context app = requireContext().getApplicationContext();
        mDisposables.add(Single.fromCallable(() -> {
            List<ListenedExport.Entry> entries = collectEntries(app, scope);
            if (entries.isEmpty()) {
                return null;
            }
            String text = ListenedExport.format(format, entries, scope, TimeZone.getDefault());
            File dir = new File(app.getCacheDir(), "export");
            if (!dir.exists() && !dir.mkdirs()) {
                throw new IllegalStateException("Cannot create export cache dir");
            }
            File file = new File(dir, format.fileName(scope));
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            }
            return file;
        }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
                .subscribe(file -> {
                    if (!isAdded()) {
                        return;
                    }
                    if (file == null) {
                        Toast.makeText(requireContext(), R.string.export_empty, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Context ctx = requireContext();
                    Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".update", file);
                    Intent send = new Intent(Intent.ACTION_SEND)
                            .setType(format.mimeType)
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .putExtra(Intent.EXTRA_SUBJECT, format.fileName(scope))
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(send, getString(R.string.export_share)));
                }, e -> {
                    Log.w(TAG, "export share failed", e);
                    if (isAdded()) {
                        Toast.makeText(requireContext(),
                                getString(R.string.stats_export_failed, errorMessage(e)), Toast.LENGTH_LONG).show();
                    }
                }));
    }

    @NonNull
    private static List<ListenedExport.Entry> collectEntries(
            @NonNull Context app, @NonNull ListenedExport.Scope scope) {
        return scope == ListenedExport.Scope.ALL_HISTORY
                ? ListenedExport.collectAllHistory(app)
                : ListenedExport.collectFinished(app);
    }

    @NonNull
    private static String errorMessage(@NonNull Throwable e) {
        String msg = e.getMessage();
        return msg != null && !msg.isEmpty() ? msg : e.getClass().getSimpleName();
    }
}
