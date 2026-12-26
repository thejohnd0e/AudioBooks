package link.intertop.audiobooks.fragment;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.Formatter;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.BookActivity;
import link.intertop.audiobooks.activity.MainActivity;
import link.intertop.audiobooks.adapter.ListFocus;
import link.intertop.audiobooks.dialogs.PaletteDialogBuilder;
import link.intertop.audiobooks.search.TextNorm;
import link.intertop.audiobooks.smb.SmbFailure;
import link.intertop.audiobooks.service.MediaPlayerService;
import link.intertop.audiobooks.smb.SmbServers;
import link.intertop.audiobooks.smb.SmbSession;
import link.intertop.audiobooks.smb.SmbShare;
import link.intertop.audiobooks.smb.SmbShares;
import link.intertop.audiobooks.smb.SmbUri;
import link.intertop.audiobooks.util.NetworkBooks;
import link.intertop.audiobooks.util.NetworkIndex;
import link.intertop.audiobooks.util.RussianResources;
import link.intertop.audiobooks.util.TvFocus;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.navigation.NavigationView;
import io.reactivex.Completable;
import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * "Сетевая папка": the network folders set up on this device, and below them the server's own folders as they are; what
 * is above or beside a folder set up is seen only while one is being chosen. One folder is read at a time, when it is
 * opened. A folder with nothing but audio is a book and opens as one. The search goes over all the folders set up
 * ({@link NetworkIndex}).
 */
public class NetworkFragment extends Fragment {

    public static final String TAG = "network";
    private static final String STATE_SHARE = "share";
    private static final String STATE_PATH = "path";
    private static final String STATE_PICKING = "network_picking";
    private static final String STATE_REPLACED = "network_replaced";
    private static final String STATE_QUERY = "network_query";
    /** From so many rows on the list has a filter where there is nothing to search. */
    private static final int FILTER_FROM = 15;

    private static final int SHARE = 0, ADD = 1, PLAY = 2, FOLDER = 3, FILE = 4, PLAY_ALL = 5, SERVER = 6, MANUAL = 7,
            AGAIN = 8, PICK = 9, FOUND_FOLDER = 10, FOUND_FILE = 11;

    private static final class Row {
        final int kind;
        /** The folder's id, or the name of the folder or file; of what was found, its path. */
        final String key;
        final String title;
        final String text;
        /** The network folder it was found in; null for what is not found but listed. */
        @Nullable
        final SmbShare foundIn;

        Row(int kind, String key, String title, String text) {
            this(kind, key, title, text, null);
        }

        private Row(int kind, String key, String title, String text, @Nullable SmbShare foundIn) {
            this.kind = kind;
            this.key = key;
            this.title = title;
            this.text = text;
            this.foundIn = foundIn;
        }

        static Row of(NetworkIndex.Found found) {
            SmbShare share = found.share;
            int slash = found.path.lastIndexOf('/');
            String name = found.path.substring(slash + 1);
            String above = slash <= share.folder.length() ? "" : found.path.substring(
                    share.folder.isEmpty() ? 0 : share.folder.length() + 1, slash);
            return new Row(found.file ? FOUND_FILE : FOUND_FOLDER, found.path,
                    found.file ? name.substring(0, name.lastIndexOf('.')) : name,
                    above.isEmpty() ? share.title() : share.title() + " / " + above.replace("/", " / "), share);
        }
    }

    /** Where the search was when a folder it had found was entered: "back" from that folder returns there. */
    private static final class Search {
        final String query;
        @Nullable
        final SmbShare share;
        final String path;
        final String entered;

        Search(String query, @Nullable SmbShare share, String path, String entered) {
            this.query = query;
            this.share = share;
            this.path = path;
            this.entered = entered;
        }
    }

    private final Adapter adapter = new Adapter();
    /** What was read since the screen was opened: the way back shows it at once. */
    private final Map<String, NetworkBooks.Listing> read = new HashMap<>();
    /** The network folder on screen; null: the list of them. */
    @Nullable
    private SmbShare share;
    private String path = "";
    /** The servers of the network are on screen, to add a folder of one. */
    private boolean finding;
    /** The user goes through the folders to the one to set up; {@link #replaced} then leaves the list. */
    private boolean picking;
    @Nullable
    private SmbShare replaced;
    private List<Row> rows = new ArrayList<>();
    @Nullable
    private Disposable work;
    /** Shown while something is being deleted from the server. */
    @Nullable
    private AlertDialog deleting;
    /** The folders set up, as of the last {@link #show}. */
    private List<SmbShare> known = new ArrayList<>();
    @Nullable
    private Search returnTo;
    /** Why the folder on screen could not be read; 0: it was, or is being read. */
    private int failure;

    private View root;
    private RecyclerView list;
    private TextView where;
    private HorizontalScrollView crumbsScroll;
    private ViewGroup crumbs;
    private EditText filter;
    private View progress;
    private TextView progressText;
    private TextView message;
    private View retry;

    private final OnBackPressedCallback back = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            DrawerLayout drawer = requireActivity().findViewById(R.id.drawer_layout);
            if (drawer != null && drawer.isDrawerOpen(GravityCompat.START)) {
                drawer.closeDrawer(GravityCompat.START);
            } else if (work != null) {
                cancel(); // the folder being opened; the one on screen stays
            } else {
                up();
            }
        }
    };

    @Override
    public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        if (state != null) {
            share = SmbShares.get(requireContext(), state.getString(STATE_SHARE));
            picking = state.getBoolean(STATE_PICKING);
            replaced = SmbShares.get(requireContext(), state.getString(STATE_REPLACED));
            if (picking && share == null && replaced != null) {
                share = replaced.at(""); // the share's root itself is not set up
            }
            picking = picking && share != null;
            path = share == null ? "" : state.getString(STATE_PATH, "");
            if (share != null && !NetworkBooks.within(path, share.folder)) {
                path = share.folder;
            }
        } else {
            List<SmbShare> shares = SmbShares.all(requireContext());
            if (shares.size() == 1) {
                share = shares.get(0);
                path = SmbShares.place(requireContext(), share);
            }
            finding = shares.isEmpty(); // nothing to choose from yet
        }
        getParentFragmentManager().setFragmentResultListener(NetworkShareDialogFragment.RESULT_SAVED, this,
                (key, result) -> {
                    share = SmbShares.get(requireContext(), result.getString(NetworkShareDialogFragment.ARG_ID));
                    path = share == null ? "" : share.folder;
                    // a share's root is seldom where the books are; one that stood in the list before stays there
                    picking = share != null && share.folder.isEmpty();
                    replaced = picking && result.getBoolean(NetworkShareDialogFragment.RESULT_NEW) ? share : null;
                    finding = false;
                    returnTo = null;
                    read.clear();
                    opened = true; // the remote goes to the new rows
                    show(null);
                });
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        if (share != null) {
            out.putString(STATE_SHARE, share.key());
            out.putString(STATE_PATH, path);
            out.putBoolean(STATE_PICKING, picking);
            out.putString(STATE_REPLACED, replaced == null ? null : replaced.key());
        }
        if (root != null) {
            out.putString(STATE_QUERY, query());
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_network, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        root = view;
        list = view.findViewById(R.id.list);
        where = view.findViewById(R.id.networkHint);
        crumbsScroll = view.findViewById(R.id.networkPathScroll);
        crumbs = view.findViewById(R.id.networkPath);
        filter = view.findViewById(R.id.networkFilter);
        progress = view.findViewById(R.id.networkBusy);
        progressText = view.findViewById(R.id.networkBusyText);
        message = view.findViewById(R.id.placeholderText);
        retry = view.findViewById(R.id.placeholderRetry);
        retry.setOnClickListener(v -> show(null));
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);
        filter.setSaveEnabled(false); // it is put back once there are rows
        filter.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                applyFilter();
            }
        });
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), back);
        NetworkIndex.setListener(this::onIndexChanged);
        show(null);
        if (state != null) {
            filter.setText(state.getString(STATE_QUERY, ""));
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        requireActivity().setTitle(R.string.menu_network);
        if (getActivity() instanceof MainActivity) {
            MainActivity activity = (MainActivity) getActivity();
            NavigationView navigationView = activity.getNavigationView();
            if (navigationView != null) {
                navigationView.setCheckedItem(R.id.nav_network);
            } else {
                activity.highlightNav(R.id.layout_nav_network);
            }
        }
    }

    @Override
    public void onDestroyView() {
        NetworkIndex.setListener(null);
        cancel();
        if (deleting != null) {
            deleting.dismiss();
            deleting = null;
        }
        root = null;
        list.setAdapter(null);
        list = null;
        progressText = null;
        super.onDestroyView();
    }

    private static String keyOf(SmbShare share, String folder) {
        return share.id + "/" + folder;
    }

    private String query() {
        return filter.getText().toString().trim();
    }

    /** The field looks through all the folders set up, not only through the rows on screen. */
    private boolean searches() {
        return !finding && !picking && !known.isEmpty();
    }

    /** {@code from}: the row to stand on, the folder just left. */
    private void show(@Nullable String from) {
        cancel();
        known = SmbShares.all(requireContext());
        rows = new ArrayList<>();
        failure = 0;
        filter.setHint(searches() ? R.string.network_search : R.string.network_filter);
        filter.setText("");
        showCrumbs();
        if (searches()) {
            NetworkIndex.refresh(requireContext(), known);
        }
        if (share == null && finding) {
            find();
            return;
        }
        if (share == null) {
            List<Row> shares = new ArrayList<>();
            for (SmbShare s : known) {
                shares.add(new Row(SHARE, s.key(), s.title(), s.address()));
            }
            shares.add(new Row(ADD, "", getString(R.string.network_add), getString(R.string.network_add_text)));
            setRows(shares, from);
            return;
        }
        if (!picking) {
            SmbShares.setPlace(requireContext(), share, path);
        }
        NetworkBooks.Listing listed = read.get(keyOf(share, path));
        if (listed != null) {
            setRows(rowsOf(listed), from);
            return;
        }
        setRows(new ArrayList<>(), null);
        final SmbShare s = share;
        final String folder = path;
        run(() -> NetworkBooks.list(s, folder), listing -> {
            read.put(keyOf(s, folder), listing);
            setRows(rowsOf(listing), from);
        }, e -> {
            if (e instanceof SmbFailure && ((SmbFailure) e).kind == SmbFailure.Kind.MISSING && !path.equals(s.folder)) {
                path = s.folder; // the folder it was left at is gone
                show(null);
                return;
            }
            fail(e, true);
        });
    }

    /** The servers of the home network, so nobody has to type an address. */
    private void find() {
        where.setText(R.string.network_find_hint);
        setRows(new ArrayList<>(), null);
        final Context app = requireContext().getApplicationContext();
        run(() -> SmbServers.find(app), servers -> {
            List<Row> found = new ArrayList<>();
            for (SmbServers.Server server : servers) {
                found.add(new Row(SERVER, server.host, server.host,
                        server.host.equals(server.address) ? null : server.address));
            }
            if (servers.isEmpty()) {
                where.setText(R.string.network_find_none);
            }
            found.add(new Row(AGAIN, "", getString(R.string.network_find_again), null));
            found.add(new Row(MANUAL, "", getString(R.string.network_add_manually), null));
            setRows(found, null);
        }, e -> fail(e, true));
        progressText.setText(R.string.network_finding);
    }

    /** "nas / books / Author": each name but the last leads to its level, the first one to the folders set up. */
    private void showCrumbs() {
        crumbs.removeAllViews();
        crumbsScroll.setVisibility(share == null ? View.GONE : View.VISIBLE);
        if (share == null) {
            return;
        }
        crumb(share.host, v -> {
            String left = share.key();
            share = null;
            path = "";
            picking = false;
            returnTo = null;
            opened = true;
            show(left);
        });
        String top = share.folder;
        crumb(share.title(), path.equals(top) ? null : v -> goUpTo(top));
        for (int start = top.isEmpty() ? 0 : top.length() + 1; start < path.length(); ) {
            int slash = path.indexOf('/', start);
            int end = slash < 0 ? path.length() : slash;
            String level = path.substring(0, end);
            crumb(path.substring(start, end), slash < 0 ? null : v -> goUpTo(level));
            start = end + 1;
        }
        HorizontalScrollView scroll = crumbsScroll;
        scroll.post(() -> scroll.scrollTo(crumbs.getWidth(), 0)); // a long path: its end
    }

    private void crumb(String name, @Nullable View.OnClickListener click) {
        LayoutInflater inflater = LayoutInflater.from(crumbs.getContext());
        if (crumbs.getChildCount() > 0) {
            inflater.inflate(R.layout.item_network_crumb_divider, crumbs);
        }
        TextView crumb = (TextView) inflater.inflate(R.layout.item_network_crumb, crumbs, false);
        crumb.setText(name);
        if (click == null) {
            crumb.setTextColor(MaterialColors.getColor(crumb, R.attr.colorPrimaryText));
            crumb.setFocusable(false);
            crumb.setBackground(null);
        } else {
            crumb.setOnClickListener(click);
        }
        crumbs.addView(crumb);
    }

    /** {@code level}: a folder the one on screen is in; the row that led down from it is stood on. */
    private void goUpTo(String level) {
        String below = level.isEmpty() ? path : path.substring(level.length() + 1);
        int slash = below.indexOf('/');
        path = level;
        returnTo = null;
        opened = true;
        show(slash < 0 ? below : below.substring(0, slash));
    }

    private List<Row> rowsOf(NetworkBooks.Listing listing) {
        List<Row> result = new ArrayList<>();
        String name = path.isEmpty() ? share.share : path.substring(path.lastIndexOf('/') + 1);
        if (picking) {
            result.add(new Row(PICK, "", getString(R.string.network_pick), name));
            for (String folder : listing.folders) {
                result.add(new Row(FOLDER, folder, folder, null));
            }
            return result;
        }
        if (listing.tracks > 0) {
            result.add(new Row(PLAY, "", getString(R.string.network_play), name + " · " + files(listing.tracks)));
        }
        for (String folder : listing.folders) {
            result.add(new Row(FOLDER, folder, folder, null));
        }
        for (String file : listing.books) {
            result.add(new Row(FILE, file, file.substring(0, file.lastIndexOf('.')), null));
        }
        if (!listing.folders.isEmpty() && !path.equals(share.folder)) { // all of that is too much for one book
            result.add(new Row(PLAY_ALL, "", getString(R.string.network_play_all),
                    getString(R.string.network_play_all_text)));
        }
        return result;
    }

    private String files(int count) {
        return RussianResources.of(requireContext()).getQuantityString(R.plurals.network_files, count, count);
    }

    private void setRows(List<Row> all, @Nullable String from) {
        rows = all;
        filter.setVisibility(searches() || all.size() >= FILTER_FROM ? View.VISIBLE : View.GONE);
        applyFilter();
        if (!query().isEmpty()) {
            return; // typed while the folder was being read: the search stays as it is
        }
        int position = from == null ? -1 : adapter.positionOf(from);
        if (position >= 0) {
            list.scrollToPosition(position);
        }
        if (all.isEmpty()) {
            return;
        }
        if (ListFocus.isTv() && (position >= 0 || opened)) {
            focusRow(Math.max(position, 0));
        } else {
            ListFocus.afterSectionUpdate(list, this); // opened from the TV's side menu: its first row
        }
        opened = false;
    }

    private void focusRow(int position) {
        RecyclerView rowsView = list;
        rowsView.post(() -> {
            RecyclerView.ViewHolder row = rowsView.findViewHolderForAdapterPosition(position);
            if (row != null) {
                row.itemView.requestFocus();
            }
        });
    }

    /** The row whose folder or book is being opened. */
    @Nullable
    private Row pressed;
    /** A row was pressed: the remote stays in the list when its rows are replaced. */
    private boolean opened;

    /** The rows that answer what is typed: those of the folder on screen, then the rest of the network folders. */
    private void applyFilter() {
        String query = query();
        List<Row> shown = new ArrayList<>();
        if (query.isEmpty()) {
            shown.addAll(rows);
        } else {
            List<String> words = TextNorm.tokens(query);
            Set<String> listed = new HashSet<>();
            for (Row row : rows) {
                if (!words.isEmpty() && isPlace(row) && hasAll(TextNorm.key(row.title), words)) {
                    shown.add(row);
                    if (share != null) {
                        listed.add(keyOf(share, NetworkBooks.join(path, row.key)));
                    }
                }
            }
            if (searches() && !words.isEmpty()) {
                for (NetworkIndex.Found found : NetworkIndex.search(known, query)) {
                    if (!listed.contains(keyOf(found.share, found.path))) {
                        shown.add(Row.of(found));
                    }
                }
            }
        }
        adapter.set(shown);
        showState(query, shown.isEmpty());
    }

    private static boolean isPlace(Row row) {
        return row.kind == SHARE || row.kind == FOLDER || row.kind == FILE || row.kind == SERVER;
    }

    private static boolean hasAll(String name, List<String> words) {
        for (String word : words) {
            if (!name.contains(word)) {
                return false;
            }
        }
        return true;
    }

    /** The hint above the list, what stands in place of an empty one, and what "back" does. */
    private void showState(String query, boolean none) {
        boolean searching = !query.isEmpty();
        boolean reading = searching && searches() && NetworkIndex.isFirstReading();
        boolean partial = searching && searches() && NetworkIndex.isPartial(known);
        back.setEnabled(share != null || searching || finding && !known.isEmpty());
        if (!finding) { // there the hint tells how the finding goes
            where.setText(reading ? R.string.network_search_reading : partial ? R.string.network_search_partial
                    : picking ? R.string.network_pick_hint : R.string.network_hint);
            where.setVisibility(partial || reading || share == null || picking ? View.VISIBLE : View.GONE);
        } else {
            where.setVisibility(View.VISIBLE);
        }
        int text = 0;
        if (searching) {
            text = none && !reading ? R.string.network_search_none : 0;
        } else if (failure != 0) {
            text = failure;
        } else if (none && work == null && share != null && read.containsKey(keyOf(share, path))) {
            text = R.string.network_empty;
        }
        root.findViewById(R.id.placeholder).setVisibility(text == 0 ? View.GONE : View.VISIBLE);
        retry.setVisibility(text != 0 && text == failure ? View.VISIBLE : View.GONE);
        if (text != 0) {
            message.setText(text);
        }
    }

    /** More is known of the network folders. The rows do not change under a remote that is on one of them. */
    private void onIndexChanged() {
        if (root == null || query().isEmpty()) {
            return;
        }
        if (list.getFocusedChild() == null) {
            applyFilter();
        } else {
            showState(query(), adapter.getItemCount() == 0);
        }
    }

    private void up() {
        if (!query().isEmpty()) {
            filter.setText("");
            if (ListFocus.isTv()) {
                filter.requestFocus(); // the row that had it is gone
            }
            return;
        }
        if (returnTo != null && share != null && path.equals(returnTo.entered)) {
            Search search = returnTo;
            returnTo = null;
            share = search.share;
            path = search.path;
            show(null);
            filter.setText(search.query);
            int position = adapter.positionOf(search.entered);
            if (position >= 0) {
                list.scrollToPosition(position);
                if (ListFocus.isTv()) {
                    focusRow(position);
                }
            }
            return;
        }
        if (share == null) {
            finding = false;
            opened = true;
            show(null);
            return;
        }
        String left = share.key();
        if (path.equals(share.folder) || path.isEmpty()) {
            share = null;
            path = "";
            picking = false;
        } else {
            int slash = path.lastIndexOf('/');
            left = path.substring(slash + 1);
            path = slash < 0 ? "" : path.substring(0, slash);
        }
        opened = true;
        show(left);
    }

    private void press(Row row) {
        if (work != null && row == pressed) {
            return; // pressed again while its disks start: the wait is not begun anew
        }
        pressed = row;
        switch (row.kind) {
            case SHARE:
                returnTo = null;
                share = SmbShares.get(requireContext(), row.key);
                path = share == null ? "" : SmbShares.place(requireContext(), share);
                opened = true;
                show(null);
                break;
            case ADD:
            case AGAIN:
                finding = true;
                opened = true;
                show(null);
                break;
            case SERVER:
                showDialog(NetworkShareDialogFragment.forServer(row.key));
                break;
            case MANUAL:
                edit(null);
                break;
            case PICK:
                picked();
                break;
            case PLAY:
                openBook(share, path, SmbUri.Scope.ONE);
                break;
            case PLAY_ALL:
                openBook(share, path, SmbUri.Scope.ALL);
                break;
            case FILE:
            case FOUND_FILE:
                openBook(shareOf(row), pathOf(row), SmbUri.Scope.FILE);
                break;
            default:
                enter(shareOf(row), pathOf(row));
        }
    }

    private SmbShare shareOf(Row row) {
        return row.foundIn != null ? row.foundIn : share;
    }

    /** Of a folder or file, below the share. */
    private String pathOf(Row row) {
        return row.foundIn != null ? row.key : NetworkBooks.join(path, row.key);
    }

    /** The folder on screen is the one to set up. */
    private void picked() {
        SmbShare chosen = share.at(path);
        try {
            if (replaced != null && !replaced.key().equals(chosen.key())) {
                SmbShares.remove(requireContext(), replaced.key());
            }
            SmbShares.put(requireContext(), chosen);
        } catch (GeneralSecurityException e) {
            fail(e, false);
            return;
        }
        picking = false;
        share = chosen;
        opened = true;
        show(null);
    }

    /** Into a folder; one with nothing but a book's files is that book, and the list stays where it is. */
    private void enter(SmbShare s, String folder) {
        NetworkBooks.Listing known = read.get(keyOf(s, folder));
        if (known != null) {
            entered(s, folder, known);
            return;
        }
        run(() -> NetworkBooks.list(s, folder), listing -> {
            read.put(keyOf(s, folder), listing);
            entered(s, folder, listing);
        }, e -> fail(e, false));
    }

    private void entered(SmbShare s, String folder, NetworkBooks.Listing listing) {
        if (!picking && listing.folders.isEmpty() && listing.books.isEmpty() && listing.tracks > 0) {
            openBook(s, folder, SmbUri.Scope.ONE);
            return;
        }
        if (searches() && !query().isEmpty()) {
            returnTo = new Search(query(), share, path, folder);
        }
        share = s;
        path = folder;
        opened = true;
        show(null);
    }

    private void openBook(SmbShare s, String folder, SmbUri.Scope scope) {
        final Context app = requireContext().getApplicationContext();
        run(() -> NetworkBooks.open(app, s, folder, scope),
                book -> BookActivity.startNewActivity(requireActivity(), book), e -> fail(e, false));
    }

    private void edit(@Nullable String id) {
        showDialog(NetworkShareDialogFragment.newInstance(id));
    }

    private void showDialog(NetworkShareDialogFragment dialog) {
        if (!getParentFragmentManager().isStateSaved()) {
            dialog.show(getParentFragmentManager(), NetworkShareDialogFragment.TAG);
        }
    }

    private void longPress(Row row) {
        new PaletteDialogBuilder(requireContext())
                .setTitle(row.title)
                .setItems(new CharSequence[]{getString(R.string.network_pick_other),
                                getString(R.string.network_edit), getString(R.string.network_remove)},
                        (d, which) -> {
                            SmbShare s = SmbShares.get(requireContext(), row.key);
                            if (which == 0 && s != null) {
                                replaced = s;
                                picking = true;
                                share = s.at("");
                                path = s.folder;
                                opened = true;
                                show(null);
                            } else if (which == 1) {
                                edit(row.key);
                            } else {
                                SmbShares.remove(requireContext(), row.key);
                                show(null);
                            }
                        })
                .show();
    }

    private boolean deletable(Row row) {
        return (row.kind == FOLDER || row.kind == FILE || row.foundIn != null) && shareOf(row) != null && !picking
                && NetworkBooks.deletable(shareOf(row), pathOf(row), known);
    }

    private void longPressToDelete(Row row) {
        final SmbShare s = shareOf(row);
        final String target = pathOf(row);
        new PaletteDialogBuilder(requireContext())
                .setTitle(row.title)
                .setItems(new CharSequence[]{getString(R.string.network_delete)}, (d, which) -> {
                    run(() -> NetworkBooks.contents(s, target), contents -> confirmDelete(s, target, contents),
                            e -> fail(e, false));
                    progressText.setText(R.string.network_counting);
                })
                .show();
    }

    private void confirmDelete(SmbShare s, String target, SmbSession.Contents contents) {
        StringBuilder text = new StringBuilder(s.at(target).address()).append("\n\n")
                .append(files(contents.files)).append(", ")
                .append(Formatter.formatShortFileSize(requireContext(), contents.size));
        if (contents.folders > 0) {
            text.append("\n\n").append(RussianResources.of(requireContext()).getQuantityString(
                    R.plurals.network_delete_folders, contents.folders, contents.folders));
        }
        text.append("\n\n").append(getString(R.string.network_delete_note));
        AlertDialog dialog = new PaletteDialogBuilder(requireContext())
                .setTitle(R.string.network_delete_title)
                .setMessage(text)
                .setPositiveButton(R.string.delete, (d, which) -> delete(s, target))
                .setNegativeButton(R.string.cancel, null)
                .show();
        if (ListFocus.isTv()) {
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus(); // OK pressed once more deletes nothing
        }
    }

    /** Goes on when the screen is left: stopped halfway it would leave half a book. */
    @SuppressLint("CheckResult")
    private void delete(SmbShare s, String target) {
        final Context app = requireContext().getApplicationContext();
        final boolean playing = NetworkBooks.touches(MediaPlayerService.currentBookUrl(), s.id, target)
                || NetworkBooks.touches(MediaPlayerService.restoringBookUrl(), s.id, target);
        if (playing) {
            MediaPlayerService.stopPlayback(app);
        }
        deleting = new PaletteDialogBuilder(requireContext())
                .setTitle(R.string.network_deleting)
                .setMessage(R.string.network_deleting_text)
                .setPositiveButton(R.string.network_deleting_hide, null)
                .show();
        Completable.fromAction(() -> {
            if (playing) {
                waitForPlayer();
            }
            NetworkBooks.delete(s, target);
        }).subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(() -> {
                    Toast.makeText(app, R.string.network_deleted, Toast.LENGTH_SHORT).show();
                    deleted(s, target);
                }, e -> {
                    Log.w(TAG, "cannot delete: " + e);
                    boolean denied = e instanceof SmbFailure && ((SmbFailure) e).kind == SmbFailure.Kind.DENIED;
                    Toast.makeText(app, denied ? R.string.network_delete_denied : R.string.network_delete_failed,
                            Toast.LENGTH_LONG).show();
                    deleted(s, target); // a part of it may be gone
                });
    }

    /** Until the player told to stop has closed its file: a server may refuse to delete one that is open. */
    private static void waitForPlayer() {
        for (int i = 0; i < 30 && MediaPlayerService.isRunning(); i++) {
            SystemClock.sleep(100);
        }
        SystemClock.sleep(1000); // its connection is closed by a thread of its own
    }

    /** What was read of {@code target} and of the folder it is in is no longer so. */
    private void deleted(SmbShare s, String target) {
        String parent = target.substring(0, Math.max(0, target.lastIndexOf('/')));
        for (Iterator<String> keys = read.keySet().iterator(); keys.hasNext(); ) {
            String key = keys.next();
            if (key.equals(s.id + "/" + parent) || NetworkBooks.within(key, s.id + "/" + target)) {
                keys.remove();
            }
        }
        if (root == null) {
            return;
        }
        if (deleting != null) {
            deleting.dismiss();
            deleting = null;
        }
        NetworkIndex.removed(requireContext(), known, s.id, target);
        String query = query();
        if (!query.isEmpty()) {
            if (share != null && share.id.equals(s.id) && NetworkBooks.within(path, target)) {
                path = parent;
            }
            show(null);
            filter.setText(query);
            if (ListFocus.isTv()) {
                filter.requestFocus();
            }
            return;
        }
        if (share == null || !share.id.equals(s.id)) {
            return;
        }
        if (NetworkBooks.within(path, target)) {
            path = parent; // the user went into it meanwhile
        } else if (!path.equals(parent) || work != null) {
            return;
        }
        opened = true;
        show(neighbour(target.substring(target.lastIndexOf('/') + 1)));
    }

    /** The row to stand on once {@code name} is gone: the next one, else the one before. */
    @Nullable
    private String neighbour(String name) {
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).key.equals(name)) {
                Row next = i + 1 < rows.size() ? rows.get(i + 1) : null;
                if (next == null || next.key.isEmpty()) {
                    next = i > 0 ? rows.get(i - 1) : null;
                }
                return next == null || next.key.isEmpty() ? null : next.key;
            }
        }
        return null;
    }

    private interface Job<T> {
        T run() throws SmbFailure;
    }

    private interface Done<T> {
        void done(T result);
    }

    /** One at a time: what was asked for before is dropped. */
    private <T> void run(Job<T> job, Done<T> done, Done<Throwable> failed) {
        cancel();
        progressText.setText(R.string.network_reading);
        progress.setVisibility(View.VISIBLE);
        root.findViewById(R.id.placeholder).setVisibility(View.GONE);
        work = Single.fromCallable(job::run).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    cancel();
                    done.done(result);
                }, e -> {
                    cancel();
                    failed.done(e);
                });
    }

    private void cancel() {
        if (work != null) {
            work.dispose();
            work = null;
        }
        if (root != null) {
            progress.setVisibility(View.GONE);
        }
    }

    /** {@code whole}: there is no list to stay on. */
    private void fail(Throwable e, boolean whole) {
        Log.w(TAG, "cannot read: " + e);
        int text = NetworkShareDialogFragment.message(e);
        if (!whole) {
            Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show();
            return;
        }
        failure = text;
        showState(query(), adapter.getItemCount() == 0);
        if (ListFocus.isTv() && query().isEmpty()) {
            retry.requestFocus();
        }
    }

    private final class Adapter extends RecyclerView.Adapter<Adapter.Holder> {
        private List<Row> shown = new ArrayList<>();

        @SuppressLint("NotifyDataSetChanged") // another folder: every row is another one
        void set(List<Row> rows) {
            shown = rows;
            notifyDataSetChanged();
        }

        int positionOf(String key) {
            for (int i = 0; i < shown.size(); i++) {
                if (shown.get(i).key.equals(key)) {
                    return i;
                }
            }
            return -1;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_network, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Row row = shown.get(position);
            TvFocus.onRowReused(holder.itemView);
            holder.title.setText(row.title);
            holder.text.setText(row.text);
            holder.text.setVisibility(row.text == null ? View.GONE : View.VISIBLE);
            holder.icon.setImageResource(icon(row.kind));
            holder.itemView.setOnClickListener(v -> press(row));
            if (row.kind == SHARE || deletable(row)) {
                holder.itemView.setOnLongClickListener(v -> {
                    if (row.kind == SHARE) {
                        longPress(row);
                    } else {
                        longPressToDelete(row);
                    }
                    return true;
                });
            } else {
                holder.itemView.setOnLongClickListener(null);
                holder.itemView.setLongClickable(false);
            }
        }

        @DrawableRes
        private int icon(int kind) {
            switch (kind) {
                case SHARE:
                case SERVER:
                    return R.drawable.ic_menu_network;
                case AGAIN:
                    return R.drawable.ic_network_search;
                case ADD:
                case MANUAL:
                    return R.drawable.ic_network_add;
                case PICK:
                    return R.drawable.ic_network_pick;
                case PLAY:
                case PLAY_ALL:
                    return R.drawable.ic_network_play;
                case FILE:
                case FOUND_FILE:
                    return R.drawable.ic_menu_audiobooks;
                default:
                    return R.drawable.ic_network_folder;
            }
        }

        @Override
        public int getItemCount() {
            return shown.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final ImageView icon;
            final TextView title;
            final TextView text;

            Holder(View view) {
                super(view);
                icon = view.findViewById(R.id.networkIcon);
                title = view.findViewById(R.id.networkTitle);
                text = view.findViewById(R.id.networkText);
            }
        }
    }
}
