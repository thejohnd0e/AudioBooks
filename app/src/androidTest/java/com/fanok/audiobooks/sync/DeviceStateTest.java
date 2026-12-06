package com.fanok.audiobooks.sync;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import androidx.core.content.ContextCompat;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.fanok.audiobooks.model.BooksDBModel;
import com.fanok.audiobooks.pojo.BookPOJO;
import com.fanok.audiobooks.room.AppDatabase;
import com.fanok.audiobooks.service.Checkpoint;
import com.fanok.audiobooks.pojo.StorageUtil;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** What a sync brought is told to the screens that show it: «Продолжить» reads the places and the history again. */
@RunWith(AndroidJUnit4.class)
public class DeviceStateTest {

    private static final String URL = "https://example.com/sync-test/book";

    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        cleanUp();
        BookPOJO book = new BookPOJO();
        book.setUrl(URL);
        book.setName("Книга синхронизации");
        new BooksDBModel(context).addHistory(book, 1000);
    }

    @After
    public void cleanUp() {
        AppDatabase.getDatabase(context).historyDao().deleteByUrl(URL);
        context.getSharedPreferences(StorageUtil.STORAGE, Context.MODE_PRIVATE).edit()
                .remove(Checkpoint.key(URL)).commit();
    }

    /** Only a place came from the other device (the book played there): the screens are told all the same. */
    @Test
    public void aPlaceFromAnotherDeviceIsAnnounced() throws Exception {
        Snapshot mine = DeviceState.read(context);
        Snapshot merged = mine.copy();
        merged.pos.put(URL, new Snapshot.Pos(2, 65_000, System.currentTimeMillis(), "Глава 3"));
        assertTrue("the screens hear of it", announced(() -> DeviceState.apply(context, mine, merged)));
    }

    @Test
    public void aSyncThatBroughtNothingIsNotAnnounced() throws Exception {
        Snapshot mine = DeviceState.read(context);
        assertFalse(announced(() -> DeviceState.apply(context, mine, mine.copy())));
    }

    private interface Step {
        void run() throws Exception;
    }

    private boolean announced(Step step) throws Exception {
        CountDownLatch heard = new CountDownLatch(1);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                heard.countDown();
            }
        };
        ContextCompat.registerReceiver(context, receiver, new IntentFilter(BooksDBModel.ACTION_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        try {
            step.run();
            return heard.await(2, TimeUnit.SECONDS);
        } finally {
            context.unregisterReceiver(receiver);
        }
    }
}
