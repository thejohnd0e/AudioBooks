package link.intertop.audiobooks;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.widget.TextViewCompat;
import androidx.preference.PreferenceFragmentCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.slider.Slider;
import com.google.android.material.tabs.TabLayout;

/**
 * Paints the app with the active palette: window, system bars, toolbar, cards, dialogs and every
 * control or label the theme colours by attribute.
 *
 * <p>The three colours of a custom palette live in the preferences. An XML theme is a compiled
 * resource and cannot hold them, so the theme overlay keeps placeholder colours of its own and this
 * class replaces them at runtime, everywhere and every time a screen or a list row is drawn. That is
 * why a custom palette wins over any preset: the preset's colours never reach the screen.
 */
public final class PaletteBinder {

    private PaletteBinder() {
    }

    /** The palette's background colour; a custom palette always wins over the theme's. */
    public static int background(@NonNull Context context) {
        return AppThemes.PALETTE_CUSTOM.equals(AppThemes.currentPalette(context))
                ? AppThemes.getCustomColor(context, AppThemes.SLOT_BG)
                : MaterialColors.getColor(context, R.attr.colorBackgroundMain, 0xFF101412);
    }

    /** The palette's surface colour: cards, list rows, dialogs. */
    public static int surface(@NonNull Context context) {
        return AppThemes.PALETTE_CUSTOM.equals(AppThemes.currentPalette(context))
                ? AppThemes.getCustomColor(context, AppThemes.SLOT_SURFACE)
                : MaterialColors.getColor(context, R.attr.colorSurfaceCard, 0xFF18201B);
    }

    /** The palette's accent colour. */
    public static int accent(@NonNull Context context) {
        return AppThemes.PALETTE_CUSTOM.equals(AppThemes.currentPalette(context))
                ? AppThemes.getCustomColor(context, AppThemes.SLOT_ACCENT)
                : MaterialColors.getColor(context, R.attr.colorAccentPrimary, 0xFF7EAC91);
    }

    private static final RecyclerView.OnChildAttachStateChangeListener PREF_ATTACH_LISTENER =
            new RecyclerView.OnChildAttachStateChangeListener() {
                @Override
                public void onChildViewAttachedToWindow(@NonNull View view) {
                    Context context = view.getContext();
                    recolorSurfaces(view, background(context), surface(context));
                    tintControls(view, accent(context));
                }

                @Override
                public void onChildViewDetachedFromWindow(@NonNull View view) {}
            };

    private static final androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks FRAGMENT_PALETTE_CALLBACKS =
            new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                @Override
                public void onFragmentViewCreated(@NonNull androidx.fragment.app.FragmentManager fm,
                        @NonNull androidx.fragment.app.Fragment f, @NonNull View v,
                        @Nullable android.os.Bundle savedInstanceState) {
                    Context ctx = f.getContext();
                    if (ctx == null) return;
                    bindView(v, ctx);
                    watchLists(v);
                    if (f instanceof androidx.fragment.app.DialogFragment) {
                        android.app.Dialog d = ((androidx.fragment.app.DialogFragment) f).getDialog();
                        if (d != null) {
                            applyPaletteToDialog(d);
                        }
                    }
                }
            };

    /** Applies the current palette to the activity window, toolbar, cards and controls. */
    public static void bind(@NonNull Activity activity) {
        int bg = background(activity);
        int surface = surface(activity);
        int accent = accent(activity);

        if (activity instanceof androidx.fragment.app.FragmentActivity) {
            androidx.fragment.app.FragmentManager fm =
                    ((androidx.fragment.app.FragmentActivity) activity).getSupportFragmentManager();
            fm.unregisterFragmentLifecycleCallbacks(FRAGMENT_PALETTE_CALLBACKS);
            fm.registerFragmentLifecycleCallbacks(FRAGMENT_PALETTE_CALLBACKS, true);
        }

        // Seamless window and system bars
        activity.getWindow().setBackgroundDrawable(new ColorDrawable(bg));
        activity.getWindow().setStatusBarColor(bg);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activity.getWindow().setNavigationBarColor(bg);
        }

        Toolbar toolbar = activity.findViewById(R.id.toolbar);
        if (toolbar != null) {
            toolbar.setBackgroundColor(bg);
            AppThemes.applyPalette(activity, toolbar.getContext().getTheme());
            bindToolbarOverflowPopup(toolbar, activity);
        }

        com.google.android.material.navigation.NavigationView navView = activity.findViewById(R.id.nav_view);
        if (navView != null) {
            navView.setBackgroundColor(surface);
            for (int i = 0; i < navView.getHeaderCount(); i++) {
                paint(navView.getHeaderView(i), bg, surface, accent);
            }
        }

        TabLayout tabs = activity.findViewById(R.id.tabs);
        if (tabs != null) {
            tabs.setBackgroundColor(bg);
            int text = MaterialColors.getColor(tabs, R.attr.colorPrimaryText, 0xFFECEDE8);
            tabs.setTabTextColors(text, text); // small buttons, see tabButton
        }

        ImageButton playTop = activity.findViewById(R.id.playTop);
        if (playTop != null) {
            ViewCompat.setBackgroundTintList(playTop, ColorStateList.valueOf(accent));
        }

        ImageButton playBottom = activity.findViewById(R.id.playBottom);
        if (playBottom != null) {
            ViewCompat.setBackgroundTintList(playBottom, ColorStateList.valueOf(accent));
        }

        ProgressBar playerProgress = activity.findViewById(R.id.progressBar);
        if (playerProgress != null) {
            playerProgress.setProgressTintList(ColorStateList.valueOf(accent));
        }

        final View decor = activity.getWindow().getDecorView();
        paint(decor, bg, surface, accent);
        // fragments and list rows appear right after this call: one pass once they are laid out
        decor.post(() -> {
            paint(decor, background(activity), surface(activity), accent(activity));
            watchLists(decor);
        });
    }

    /** Makes a tab a small button like the others of the page: outlined, the open one tinted with the accent. */
    public static void tabButton(@NonNull TabLayout.Tab item) {
        tabText(item);
        View tab = item.view;
        Context context = tab.getContext();
        float dp = context.getResources().getDisplayMetrics().density;
        int accent = accent(context);
        int tint = (accent & 0x00FFFFFF) | 0x33000000;
        StateListDrawable look = new StateListDrawable();
        // under a remote's cursor (TvFocus draws the ring around it)
        look.addState(new int[] {android.R.attr.state_focused, android.R.attr.state_selected},
                pill((accent & 0x00FFFFFF) | 0x73000000, accent, dp));
        look.addState(new int[] {android.R.attr.state_focused}, pill(0x33FFFFFF, 0x99FFFFFF, dp));
        look.addState(new int[] {android.R.attr.state_selected}, pill(tint, accent, dp));
        look.addState(new int[] {}, pill(0, link.intertop.audiobooks.util.Tv.is(context)
                ? MaterialColors.getColor(tab, R.attr.colorTextMuted, 0x99FFFFFF) : quietFrame(context), dp));
        // the whole height of the toolbar takes the touch, the button is drawn smaller
        InsetDrawable button = new InsetDrawable(new RippleDrawable(ColorStateList.valueOf(tint), look,
                pill(0xFFFFFFFF, 0xFFFFFFFF, dp)), (int) (2 * dp), (int) (7 * dp), (int) (2 * dp), (int) (7 * dp));
        int start = tab.getPaddingStart(), top = tab.getPaddingTop();
        int end = tab.getPaddingEnd(), bottom = tab.getPaddingBottom();
        tab.setBackground(button); // takes the insets for the view's paddings
        tab.setPaddingRelative(start, top, end, bottom);
    }

    /** The tab's words in a view of its own: the layout sets its own one's font anew whenever a tab is chosen. */
    private static void tabText(@NonNull TabLayout.Tab tab) {
        TextView words = new TextView(tab.view.getContext());
        words.setId(android.R.id.text1); // the layout puts the tab's text there
        TextViewCompat.setTextAppearance(words, R.style.BookTabText);
        words.setTextColor(MaterialColors.getColor(tab.view, R.attr.colorPrimaryText, 0xFFECEDE8));
        words.setMaxLines(1);
        words.setGravity(android.view.Gravity.CENTER); // a short word's tab is wider than the word
        if (link.intertop.audiobooks.util.Tv.is(words.getContext())) { // read from afar
            link.intertop.audiobooks.view.MediumText.apply(words, false);
        } else {
            words.setTypeface(android.graphics.Typeface.DEFAULT);
            words.setTextColor(quietText(words.getContext()));
        }
        tab.setCustomView(words);
    }

    private static GradientDrawable pill(int fill, int stroke, float dp) {
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(24 * dp);
        pill.setColor(fill);
        pill.setStroke(Math.max(1, Math.round(dp)), stroke);
        return pill;
    }

    /** Repaints a list row as it comes into view; a list has no rows when its screen is built. */
    private static void bindToolbarOverflowPopup(@NonNull Toolbar toolbar, @NonNull Activity activity) {
        // the window outlives an activity that is built anew: its listeners must not keep the old one
        java.lang.ref.WeakReference<Toolbar> bar = new java.lang.ref.WeakReference<>(toolbar);
        java.lang.ref.WeakReference<Activity> screen = new java.lang.ref.WeakReference<>(activity);
        toolbar.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            Toolbar held = bar.get();
            Activity owner = screen.get();
            if (held == null || owner == null) {
                return;
            }
            try {
                java.lang.reflect.Field menuViewField = Toolbar.class.getDeclaredField("mMenuView");
                menuViewField.setAccessible(true);
                Object menuView = menuViewField.get(held);
                if (menuView == null) return;
                java.lang.reflect.Field presenterField = menuView.getClass().getDeclaredField("mPresenter");
                presenterField.setAccessible(true);
                Object presenter = presenterField.get(menuView);
                if (presenter == null) return;
                java.lang.reflect.Field popupField = presenter.getClass().getDeclaredField("mOverflowPopup");
                popupField.setAccessible(true);
                Object overflowPopup = popupField.get(presenter);
                if (overflowPopup == null) return;
                java.lang.reflect.Method getPopup = overflowPopup.getClass().getMethod("getPopup");
                Object menuPopup = getPopup.invoke(overflowPopup);
                if (menuPopup == null) return;
                java.lang.reflect.Method getListView = menuPopup.getClass().getMethod("getListView");
                View listView = (View) getListView.invoke(menuPopup);
                if (listView == null) return;
                int surface = surface(owner);
                float density = owner.getResources().getDisplayMetrics().density;
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.RECTANGLE);
                bg.setCornerRadius(12f * density);
                bg.setColor(surface);
                bg.setStroke(Math.max(1, Math.round(density)), 0x26FFFFFF);
                View target = listView.getParent() instanceof View ? (View) listView.getParent() : listView;
                target.setBackground(bg);
                listView.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            } catch (Throwable ignored) {
            }
        });
    }

    /** Paints the rows of the lists in {@code view} as they come: those that scroll in later too. */
    public static void watchLists(@NonNull View view) {
        if (view instanceof RecyclerView) {
            RecyclerView list = (RecyclerView) view;
            list.removeOnChildAttachStateChangeListener(PREF_ATTACH_LISTENER);
            list.addOnChildAttachStateChangeListener(PREF_ATTACH_LISTENER);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                watchLists(group.getChildAt(i));
            }
        }
    }

    /** Applies the current palette to a fragment's view hierarchy. */
    public static void bindView(@NonNull View view, @NonNull Context context) {
        int accent = accent(context);

        View btnListen = view.findViewById(R.id.btnListenBook);
        if (btnListen instanceof MaterialButton) {
            MaterialButton button = (MaterialButton) btnListen;
            int bg = button.getParent() instanceof link.intertop.audiobooks.view.PlayBar
                    ? ink(context) : background(context);
            button.setBackgroundTintList(ColorStateList.valueOf(accent));
            button.setTextColor(bg);
            button.setIconTint(ColorStateList.valueOf(bg));
        }

        View genre = view.findViewById(R.id.genre);
        if (genre != null && link.intertop.audiobooks.util.Tv.is(context) && AppThemes.PALETTE_CUSTOM.equals(AppThemes.currentPalette(context))) {
            GradientDrawable chip = new GradientDrawable();
            chip.setShape(GradientDrawable.RECTANGLE);
            chip.setCornerRadius(14 * context.getResources().getDisplayMetrics().density);
            chip.setColor(surface(context));
            chip.setStroke((int) (1.5f * context.getResources().getDisplayMetrics().density), accent);
            genre.setBackground(chip);
        }

        paint(view, background(context), surface(context), accent);
    }

    /** Binds and paints PreferenceFragmentCompat RecyclerView items as they attach. */
    public static void bindPreferences(@NonNull PreferenceFragmentCompat fragment) {
        Context context = fragment.getContext();
        if (context == null) return;

        try {
            RecyclerView list = fragment.getListView();
            if (list != null) {
                paint(list, background(context), surface(context), accent(context));
                list.removeOnChildAttachStateChangeListener(PREF_ATTACH_LISTENER);
                list.addOnChildAttachStateChangeListener(PREF_ATTACH_LISTENER);
            }
        } catch (IllegalStateException ignored) {
            // list view not yet created
        }
    }

    private static void paint(@Nullable View view, int background, int surface, int accent) {
        recolorSurfaces(view, background, surface);
        tintControls(view, accent);
    }

    /**
     * Repaints backgrounds painted with the theme's background or surface colour.
     *
     * <p>Cards, rows and dialog surfaces take their colour from theme attributes, which a palette
     * chosen at runtime cannot change; this pass brings them the palette's own colours, so a black
     * custom palette turns every surface black instead of leaving the theme's grey.
     */
    public static void recolorSurfaces(@Nullable View view, int background, int surface) {
        if (view == null) return;
        Context context = view.getContext();
        int themeBackground = MaterialColors.getColor(context, R.attr.colorBackgroundMain, 0);
        int themeSurface = MaterialColors.getColor(context, R.attr.colorSurfaceCard, 0);
        int materialSurface = MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorSurface, 0);
        // the placeholders the custom palette's theme overlay carries: nothing may keep them
        int placeholderBackground = ContextCompat.getColor(context, R.color.palette_custom_background);
        int placeholderSurface = ContextCompat.getColor(context, R.color.palette_custom_surface);
        if (background == themeBackground && surface == themeSurface) {
            return; // a built-in palette: the theme already paints it
        }

        Drawable drawable = view.getBackground();
        int fill = fillOf(drawable);

        if ((fill == themeBackground || fill == placeholderBackground) && background != fill) {
            paintColor(view, drawable, background);
        } else if ((fill == themeSurface || fill == placeholderSurface
                || (materialSurface != 0 && fill == materialSurface)) && surface != fill) {
            paintColor(view, drawable, surface);
        }

        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                recolorSurfaces(group.getChildAt(i), background, surface);
            }
        }
    }

    /** The solid colour of a drawable, or -1 when it fills with something else. */
    private static int fillOf(@Nullable Drawable drawable) {
        if (drawable instanceof GradientDrawable) {
            ColorStateList colors = ((GradientDrawable) drawable).getColor();
            return colors == null ? -1 : colors.getDefaultColor();
        }
        if (drawable instanceof ColorDrawable) {
            return ((ColorDrawable) drawable).getColor();
        }
        if (drawable instanceof MaterialShapeDrawable) {
            ColorStateList colors = ((MaterialShapeDrawable) drawable).getFillColor();
            return colors == null ? -1 : colors.getDefaultColor();
        }
        return -1;
    }

    /** Paints {@code color} on a copy of {@code drawable}, keeping its shape, corners and stroke. */
    private static void paintColor(@NonNull View view, @Nullable Drawable drawable, int color) {
        if (drawable instanceof GradientDrawable || drawable instanceof MaterialShapeDrawable) {
            Drawable copy = drawable.getConstantState() != null
                    ? drawable.getConstantState().newDrawable().mutate()
                    : drawable.mutate();
            if (copy instanceof GradientDrawable) {
                ((GradientDrawable) copy).setColor(color);
            } else if (copy instanceof MaterialShapeDrawable) {
                ((MaterialShapeDrawable) copy).setFillColor(ColorStateList.valueOf(color));
            }
            view.setBackground(copy);
            return;
        }
        // a flat colour: corners and strokes are not part of it
        view.setBackgroundColor(color);
    }

    /**
     * Tints every control and label the theme colours by an accent attribute: sliders, checkboxes,
     * switches, progress bars, buttons with icons, and text or icon tints resolved from the theme.
     */
    public static void tintControls(@Nullable View view, int accent) {
        if (view == null) return;

        ColorStateList accentList = ColorStateList.valueOf(accent);

        if (view instanceof Slider) {
            Slider slider = (Slider) view;
            slider.setThumbTintList(accentList);
            slider.setTrackActiveTintList(accentList);
            slider.setHaloTintList(ColorStateList.valueOf((accent & 0x00FFFFFF) | 0x33000000));
            slider.setTrackInactiveTintList(ColorStateList.valueOf((accent & 0x00FFFFFF) | 0x44000000));
        } else if (view instanceof SeekBar) {
            SeekBar sb = (SeekBar) view;
            sb.setProgressTintList(accentList);
            sb.setThumbTintList(accentList);
        } else if (view instanceof CompoundButton) {
            CompoundButton cb = (CompoundButton) view;
            cb.setButtonTintList(accentList);
            if (cb instanceof SwitchCompat) {
                SwitchCompat sc = (SwitchCompat) cb;
                sc.setThumbTintList(onOff(accent, 0xFFBDBDBD));
                sc.setTrackTintList(onOff(accent, 0x66888888));
            }
        } else if (view instanceof com.google.android.material.progressindicator.LinearProgressIndicator) {
            // Material's own bar takes no tint
            ((com.google.android.material.progressindicator.LinearProgressIndicator) view).setIndicatorColor(accent);
        } else if (view instanceof ProgressBar) {
            ProgressBar pb = (ProgressBar) view;
            pb.setProgressTintList(accentList);
            pb.setIndeterminateTintList(accentList);
        } else if (view instanceof ImageView) {
            ImageView iv = (ImageView) view;
            if (matchesThemeAccent(iv.getContext(), iv.getImageTintList())) {
                iv.setImageTintList(accentList);
            }
        }

        // anything coloured by a theme accent attribute keeps the palette's built-in colour,
        // because theme attributes cannot hold a colour chosen at runtime; replace it here
        if (view instanceof com.google.android.material.chip.Chip) {
            com.google.android.material.chip.Chip chip = (com.google.android.material.chip.Chip) view;
            int surfaceColor = surface(chip.getContext());
            int[][] states = new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}};
            chip.setChipBackgroundColor(new ColorStateList(states,
                    new int[] {(accent & 0x00FFFFFF) | 0x33000000, surfaceColor}));
            chip.setChipStrokeColor(new ColorStateList(states,
                    new int[] {accent, 0x44FFFFFF}));
            chip.setChipStrokeWidth(chip.getResources().getDisplayMetrics().density);
            chip.setTextColor(MaterialColors.getColor(chip, R.attr.colorPrimaryText, 0xFFECEDE8));
        } else if (view instanceof MaterialButton) {
            MaterialButton mb = (MaterialButton) view;
            if (mb.getIcon() != null && matchesThemeAccent(mb.getContext(), mb.getIconTint())) {
                mb.setIconTint(accentList);
            }
            if (matchesThemeAccent(mb.getContext(), mb.getStrokeColor())) {
                mb.setStrokeColor(accentList);
            }
        }

        if (view instanceof TextView) {
            TextView tv = (TextView) view;
            ColorStateList colors = tv.getTextColors();
            if (colors != null && colors.isStateful() && isPaletteAccent(tv.getContext(), colors.getDefaultColor())) {
                tv.setTextColor(accent);
            } else if (tv.getCurrentTextColor() != accent && isPaletteAccent(tv.getContext(), tv.getCurrentTextColor())) {
                tv.setTextColor(accent);
            }
        }

        if (view.getBackground() != null && view.getBackgroundTintList() != null
                && isPaletteAccent(view.getContext(), view.getBackgroundTintList().getDefaultColor())) {
            view.setBackgroundTintList(accentList);
        }

        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                tintControls(vg.getChildAt(i), accent);
            }
        }
    }

    /** A switch in the accent colour while on, in {@code off}, a grey, while off: the thumb's side alone is easy to miss. */
    private static ColorStateList onOff(int accent, int off) {
        return new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{accent, off});
    }

    private static boolean matchesThemeAccent(@NonNull Context context, @Nullable ColorStateList tint) {
        return tint != null && isPaletteAccent(context, tint.getDefaultColor());
    }

    /** Whether {@code color} is one of the theme's accent attributes (i.e. the palette's built-in accent). */
    private static boolean isPaletteAccent(@NonNull Context context, int color) {
        int[] accents = new int[] {
                MaterialColors.getColor(context, android.R.attr.colorAccent, 0),
                MaterialColors.getColor(context, R.attr.colorAccentPrimary, 0),
                MaterialColors.getColor(context, R.attr.hrefColor, 0)
        };
        for (int value : accents) {
            if (value != 0 && value == color) {
                return true;
            }
        }
        return false;
    }

    /**
     * Paints a dialog with the palette: its surface (Material's own lightening knows only the
     * built-in colours), its border and its accent-coloured buttons and labels.
     */
    public static void applyPaletteToDialog(@NonNull android.app.Dialog dialog) {
        android.view.Window window = dialog.getWindow();
        if (window == null) return;

        Context context = dialog.getContext();
        if (dialog instanceof com.google.android.material.bottomsheet.BottomSheetDialog) {
            // its window is the whole screen and stays clear: the sheet alone is painted
            window.getDecorView().post(() -> paintSheet(dialog));
            return;
        }
        int surface = surface(context);
        int accent = accent(context);
        float density = context.getResources().getDisplayMetrics().density;

        GradientDrawable card = card(density, surface, 16);

        window.setBackgroundDrawable(card.getConstantState().newDrawable());

        View decor = window.getDecorView();
        // the dialog's own content view carries a Material shape of the theme's surface colour
        View content = window.findViewById(android.R.id.content);
        if (content != null && content != decor) {
            content.setBackground(card.getConstantState().newDrawable());
        }
        // over the content: its opaque rows would cover a stroke of the background
        decor.setForeground(card(density, android.graphics.Color.TRANSPARENT, 16));
        paint(decor, background(context), surface, accent);
        styleAlertDialogWidgets(dialog, accent);

        // Material applies its own card while the dialog starts, so paint once more afterwards
        decor.post(() -> {
            if (!decor.isAttachedToWindow()) {
                return; // closed meanwhile: its window can no longer be changed
            }
            window.setBackgroundDrawable(card.getConstantState().newDrawable());
            decor.setBackground(card.getConstantState().newDrawable());
            if (content != null && content != decor) {
                content.setBackground(card.getConstantState().newDrawable());
            }
            paint(decor, background(context), surface, accent(context));
            styleAlertDialogWidgets(dialog, accent(context));
        });
    }

    /**
     * What a window over the dimmed screen stands on: the palette's surface, the colour of the cards, one for all windows;
     * the border tells it from the cards under it.
     */
    @NonNull
    public static GradientDrawable card(@NonNull Context context, int cornerDp) {
        return card(context.getResources().getDisplayMetrics().density, surface(context), cornerDp);
    }

    /** What a bar over the screen stands on. Nothing is dimmed under it, so a dark one is lighter than the cards there. */
    @NonNull
    public static GradientDrawable bar(@NonNull Context context, int cornerDp) {
        int surface = surface(context);
        return card(context.getResources().getDisplayMetrics().density,
                androidx.core.graphics.ColorUtils.calculateLuminance(surface) < 0.2
                        ? androidx.core.graphics.ColorUtils.blendARGB(surface, 0xFFFFFFFF, 0.09f) : surface, cornerDp);
    }

    @NonNull
    private static GradientDrawable card(float density, int surface, int cornerDp) {
        GradientDrawable card = new GradientDrawable();
        card.setShape(GradientDrawable.RECTANGLE);
        card.setCornerRadius(cornerDp * density);
        card.setColor(surface);
        card.setStroke(Math.max(1, Math.round(density)), 0x33FFFFFF);
        return card;
    }

    /** What a block inside a window ({@link #card}) stands on, told from the window as a card is from the screen. */
    public static int blockSurface(@NonNull Context context) {
        int window = surface(context);
        boolean dark = androidx.core.graphics.ColorUtils.calculateLuminance(window) < 0.2;
        return androidx.core.graphics.ColorUtils.blendARGB(window, dark ? 0xFFFFFFFF : 0xFF000000, 0.06f);
    }

    /** The words of the buttons beside the main one: a little softer than the page's text. */
    public static int quietText(@NonNull Context context) {
        return androidx.core.graphics.ColorUtils.blendARGB(
                MaterialColors.getColor(context, R.attr.colorPrimaryText, 0xFFECEDE8), background(context), 0.12f);
    }

    /** The frames of these buttons. */
    public static int quietFrame(@NonNull Context context) {
        return androidx.core.graphics.ColorUtils.blendARGB(
                MaterialColors.getColor(context, R.attr.colorTextMuted, 0xFF909090), background(context), 0.25f);
    }

    /** For words on a field of the accent: its own hue, very dark, softer than black; the page's colour where that is read badly. */
    public static int ink(@NonNull Context context) {
        int page = background(context), accent = accent(context);
        float[] hsl = new float[3];
        androidx.core.graphics.ColorUtils.colorToHSL(accent, hsl);
        hsl[1] = Math.min(hsl[1] * 1.5f, 0.6f);
        hsl[2] = 0.12f;
        int soft = androidx.core.graphics.ColorUtils.HSLToColor(hsl);
        return androidx.core.graphics.ColorUtils.calculateContrast(soft, accent) >= 4.5 ? soft : page;
    }

    /** Black or white, whichever is read better on {@code fill}. */
    public static int on(int fill) {
        return androidx.core.graphics.ColorUtils.calculateLuminance(fill) > 0.18 ? 0xFF000000 : 0xFFFFFFFF;
    }

    private static void styleAlertDialogWidgets(@NonNull android.app.Dialog dialog, int accent) {
        if (dialog instanceof androidx.appcompat.app.AlertDialog) {
            androidx.appcompat.app.AlertDialog alert = (androidx.appcompat.app.AlertDialog) dialog;
            for (int which : new int[] {
                    androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE,
                    androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE,
                    androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL}) {
                android.widget.Button btn = alert.getButton(which);
                if (btn != null) {
                    btn.setTextColor(accent);
                }
            }
            link.intertop.audiobooks.util.TvFocus.attach(alert.getWindow() == null ? null : alert.getWindow().getDecorView());
            focusFirstButtonOnTv(alert);
        }
        View icon = dialog.findViewById(android.R.id.icon);
        if (icon instanceof ImageView) {
            ((ImageView) icon).setImageTintList(ColorStateList.valueOf(accent));
        }
    }

    /** On a TV a dialog opens with the focus on a button, so OK answers it at once; nothing off a TV. */
    private static void focusFirstButtonOnTv(@NonNull androidx.appcompat.app.AlertDialog alert) {
        if (!link.intertop.audiobooks.util.Tv.is(alert.getContext())) {
            return;
        }
        if (link.intertop.audiobooks.util.TvFocus.focusList(alert)) {
            return; // a list of choices: the remote starts on it
        }
        View focused = alert.getCurrentFocus();
        if (focused instanceof android.widget.Button // the message's scroll area has it by default
                || focused != null && Boolean.TRUE.equals(focused.getTag(R.id.dialog_first_focus))) {
            return;
        }
        for (int which : new int[] {
                androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE,
                androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE,
                androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL}) {
            android.widget.Button btn = alert.getButton(which);
            if (btn != null && btn.getVisibility() == View.VISIBLE) {
                btn.requestFocus();
                return;
            }
        }
    }

    public static void bindBottomSheet(@NonNull View content, @NonNull android.app.Dialog dialog) {
        Context context = content.getContext();
        content.setBackground(null); // the sheet's own card is under it
        paint(content, background(context), surface(context), accent(context));
        dialog.setOnShowListener(d -> {
            paintSheet(dialog);
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                forRemote(sheet, content);
            }
        });
    }

    /** A sheet at the screen's bottom: the surface of the app's windows, with their round corners above. */
    private static void paintSheet(@NonNull android.app.Dialog dialog) {
        View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) {
            return;
        }
        Context context = dialog.getContext();
        GradientDrawable card = card(context, 16);
        float corner = 16 * context.getResources().getDisplayMetrics().density;
        card.setCornerRadii(new float[] {corner, corner, corner, corner, 0, 0, 0, 0});
        sheet.setBackgroundTintList(null); // Material's own, of the theme's surface
        sheet.setBackground(card);
        paint(((ViewGroup) sheet).getChildAt(0), background(context), surface(context), accent(context));
    }

    /**
     * On a TV a bottom sheet opens whole (a remote cannot drag it up) and its first control has the focus; nothing off
     * a TV. For a {@link com.google.android.material.bottomsheet.BottomSheetDialog} built without bindBottomSheet.
     */
    public static void forRemote(@NonNull com.google.android.material.bottomsheet.BottomSheetDialog dialog,
            @NonNull View content) {
        View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            forRemote(sheet, content);
        }
    }

    private static void forRemote(@NonNull View sheet, @NonNull View content) {
        if (!link.intertop.audiobooks.util.Tv.is(content.getContext())) {
            return;
        }
        com.google.android.material.bottomsheet.BottomSheetBehavior<View> behavior =
                com.google.android.material.bottomsheet.BottomSheetBehavior.from(sheet);
        behavior.setSkipCollapsed(true);
        behavior.setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        content.postDelayed(() -> {
            if (content.findFocus() == null) {
                // a request for the focus does not take in a window that has just come: the remote's own key does
                View root = content.getRootView();
                root.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,
                        android.view.KeyEvent.KEYCODE_DPAD_DOWN));
                root.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP,
                        android.view.KeyEvent.KEYCODE_DPAD_DOWN));
            }
        }, 150);
    }
}
