package link.intertop.audiobooks.service;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What is on the air, from the stream's title: "Метерлинк М. - Синяя птица - (сказка), (исп.: А.Степанова), (Зап.:
 * 1977г.)" is the name «Метерлинк М. — Синяя птица» and the details «сказка · исп.: А.Степанова · зап.: 1977г.».
 */
public final class RadioProgramme {

    @NonNull
    public final String name;
    @NonNull
    public final String details;

    private RadioProgramme(@NonNull String name, @NonNull String details) {
        this.name = name;
        this.details = details;
    }

    /** Null when the stream says nothing a listener can read (the music stream sends only a track number). */
    @Nullable
    static RadioProgramme parse(@Nullable String title) {
        String text = title == null ? "" : title.replaceAll("\\s+", " ").trim();
        if (text.codePoints().noneMatch(Character::isLetter)) {
            return null;
        }
        // the details are the bracketed groups at the end; a bracket inside the name stays in it
        int split = text.indexOf(" - (");
        String name = split > 0 ? text.substring(0, split) : text;
        List<String> details = new ArrayList<>();
        if (split > 0) {
            for (String part : text.substring(split + 3).split("\\)\\s*,\\s*\\(")) {
                String detail = part.replaceAll("^[(\\s,]+|[)\\s,]+$", "");
                if (!detail.isEmpty()) {
                    details.add(detail.startsWith("Зап") || detail.startsWith("Исп")
                            ? detail.substring(0, 1).toLowerCase(Locale.ROOT) + detail.substring(1) : detail);
                }
            }
        }
        return new RadioProgramme(name.replace(" - ", " — ").trim(), String.join(" · ", details));
    }
}
