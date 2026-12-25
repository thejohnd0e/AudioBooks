package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FolderTemplateTest {

    private static final String BY_SERIES = FolderTemplate.AUTHOR_SERIES_TITLE;

    /** Of «Две крепости» by Толкин, read by Петров, the series «Кольцо»; a detail is left out by null. */
    private static String of(String template, String author, String reader, String series) {
        return FolderTemplate.folder(template, "Две крепости", author, reader, series);
    }

    @Test
    public void everyDetailGoesToItsPlace() {
        assertEquals("Толкин (Петров) - Две крепости",
                of(FolderTemplate.AUTHOR_READER_TITLE, "Толкин", "Петров", null));
        assertEquals("Толкин/Кольцо/Две крепости (Петров)", of(BY_SERIES, "Толкин", "Петров", "Кольцо"));
        assertEquals("Две крепости, Толкин", of("{Название}, {АВТОР}", "Толкин", "Петров", null));
        assertEquals("Книги Толкин/Две крепости", of("Книги {автор} / {название}", "Толкин", null, null));
    }

    @Test
    public void aDetailNotKnownLeavesNoTrace() {
        assertEquals("Толкин - Две крепости", of(FolderTemplate.AUTHOR_READER_TITLE, "Толкин", " ", null));
        assertEquals("(Петров) - Две крепости", of(FolderTemplate.AUTHOR_READER_TITLE, null, "Петров", null));
        assertEquals("Две крепости", of(FolderTemplate.AUTHOR_READER_TITLE, null, null, null));
        assertEquals("Толкин/Две крепости", of(BY_SERIES, "Толкин", null, null));
        assertEquals("Две крепости", of(BY_SERIES, "", "", ""));
        assertEquals("Толкин - Две крепости", of("{автор} - {серия} - {название}", "Толкин", null, null));
        assertEquals("Две крепости", of("{автор} - {серия} - {название}", null, null, null));
        assertEquals("Толкин - Две крепости", of("{автор} - {название} - {чтец}", "Толкин", null, null));
        assertEquals("Толкин - Две крепости", of("{автор} - [{серия}] - {название}", "Толкин", null, null));
        assertEquals("Две крепости", of("{название} ({чтец}, {серия})", null, null, null));
        assertEquals("Две крепости (Кольцо)", of("{название} ({чтец}, {серия})", null, null, "Кольцо"));
        assertEquals("Две крепости (Петров)", of("{название} ({чтец}, {серия})", null, "Петров", null));
        assertEquals("Две крепости", of("Серия {серия}/{название}", null, null, null));
    }

    @Test
    public void theDetailsOwnSignsStay() {
        assertEquals("Лем - Мир - дом (часть) (Ким)",
                FolderTemplate.folder("{автор} - {название} ({чтец})", "Мир - дом (часть)", "Лем", "Ким", null));
        assertEquals("Лем - {автор}", FolderTemplate.folder("{автор} - {название}", "{автор}", "Лем", null, null));
    }

    @Test
    public void aDetailMakesNoFolderOfItsOwn() {
        assertEquals("Лем/Войнамир", FolderTemplate.folder("{автор}/{название}", "Война/мир", "Лем", null, null));
        assertEquals("Две крепости", FolderTemplate.folder("{автор}/{название}", "Две крепости", "..", null, null));
        assertEquals("скрытая", FolderTemplate.folder("{название}", ".скрытая", null, null, null));
        assertEquals("Unknown", FolderTemplate.folder("{название}", null, null, null, null));
    }

    @Test
    public void theBooksPlaceInItsSeriesIsNoPartOfTheFolder() {
        assertEquals("Толкин/Кольцо/Две крепости", of(BY_SERIES, "Толкин", null, "Кольцо (2)"));
        assertEquals("Толкин/Кольцо/Две крепости", of(BY_SERIES, "Толкин", null, "Кольцо №2"));
        assertEquals("Толкин/Метро 2033/Две крепости", of(BY_SERIES, "Толкин", null, "Метро 2033"));
        assertEquals("Толкин/Кольцо (Аст)/Две крепости", of(BY_SERIES, "Толкин", null, "Кольцо (Аст)"));
    }

    @Test
    public void anAuthorWhoReadsIsNamedOnce() {
        assertEquals("Толкин - Две крепости", of(FolderTemplate.AUTHOR_READER_TITLE, "Толкин", "толкин", null));
        assertEquals("Толкин/Две крепости", of("{чтец}/{название}", "Толкин", "Толкин", null));
    }

    @Test
    public void aLongNameIsCutToWhatEveryStorageTakes() {
        StringBuilder title = new StringBuilder();
        for (int i = 0; i < 30; i++) {
            title.append("Слово ");
        }
        String[] parts = FolderTemplate.folder(BY_SERIES, title.toString(), "Толкин", "Петров", title.toString())
                .split("/");
        assertEquals(3, parts.length);
        for (String part : parts) {
            assertTrue(part, StorageNames.utf8Length(part) <= StorageNames.MAX_FOLDER_BYTES);
        }
        String sixty = title.substring(0, 60).trim(); // fits alone, not with both people
        assertEquals("Толкин - " + sixty, FolderTemplate.folder(FolderTemplate.AUTHOR_READER_TITLE, sixty, "Толкин",
                "Очень Длинное Имя Чтеца", null));
    }

    @Test
    public void aTemplateNeedsTheTitleAndFewFolders() {
        assertEquals(FolderTemplate.Fault.NO_TITLE, FolderTemplate.fault(""));
        assertEquals(FolderTemplate.Fault.NO_TITLE, FolderTemplate.fault("{автор}/{чтец}"));
        assertEquals(FolderTemplate.Fault.TOO_DEEP, FolderTemplate.fault("{автор}/{серия}/{чтец}/{название}"));
        assertNull(FolderTemplate.fault("/{автор}//{серия}/{название}/"));
        assertNull(FolderTemplate.fault(FolderTemplate.AUTHOR_READER_TITLE));
        assertNull(FolderTemplate.fault(BY_SERIES));
        assertEquals("Толкин - Две крепости (Петров)", of("{автор}", "Толкин", "Петров", null));
        assertFalse(FolderTemplate.has("{название}", FolderTemplate.READER));
    }

    @Test
    public void aTemplateIsKeptInOrder() {
        assertEquals("{автор}/{название}", FolderTemplate.clean(" /{автор} / \n{название}/ "));
        assertEquals("{автор}/{название}", FolderTemplate.clean("{автор}\\{название}"));
    }
}
