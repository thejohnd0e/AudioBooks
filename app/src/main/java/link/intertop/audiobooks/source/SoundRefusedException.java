package link.intertop.audiobooks.source;

import androidx.annotation.NonNull;

/** The site has the book's page but does not give its sound, to its own player either: no fault of the parser. */
public class SoundRefusedException extends IllegalStateException {

    public SoundRefusedException(@NonNull String message) {
        super(message);
    }
}
