package link.intertop.audiobooks.dialogs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.util.ShareLink;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.Decoder;
import org.junit.Test;

public class QrDialogTest {

    private static String read(BitMatrix code) throws Exception {
        int size = code.getWidth() - 8; // without the white border
        BitMatrix inner = new BitMatrix(size);
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < size; y++) {
                if (code.get(x + 4, y + 4)) {
                    inner.set(x, y);
                }
            }
        }
        return new Decoder().decode(inner).getText();
    }

    @Test
    public void theCodeIsReadBackAsTheLink() throws Exception {
        String book = ShareLink.ofQr("https://knigavuhe.org/book/232-gadkie-lebedi/", "Гадкие лебеди",
                "Аркадий Стругацкий", "Владимир Левашёв");
        assertEquals(book, read(QrDialog.encode(book)));
        assertEquals(ShareLink.APP_QR, read(QrDialog.encode(ShareLink.APP_QR)));
    }

    /** The longest texts still give squares a camera can tell apart: 300 dp / 85 is over 3 dp each. */
    @Test
    public void aLongBookStaysReadable() {
        String text = new String(new char[200]).replace('\0', 'я');
        BitMatrix code = QrDialog.encode(ShareLink.ofQr("https://knigavuhe.org/book/232-gadkie-lebedi/", text, text, text));
        assertTrue("" + code.getWidth(), code.getWidth() <= 85);
    }
}
