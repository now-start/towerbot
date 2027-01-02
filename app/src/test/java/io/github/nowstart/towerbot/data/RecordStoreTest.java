package io.github.nowstart.towerbot.data;

import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import java.io.File;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.SQLiteMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
public class RecordStoreTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private File file() { return new File(folder.getRoot(), "records.db"); }
    private RecordStore reopen() { return new RecordStore(file()); }
    private SQLiteDatabase open() { return SQLiteDatabase.openOrCreateDatabase(file(), null); }

    @Test public void rollbackBeforeCommitAndLostResponseAfterCommit() {
        assertEquals("", reopen().page(0).text);
        try (SQLiteDatabase db = open()) {
            db.execSQL("CREATE TRIGGER fail AFTER INSERT ON records BEGIN SELECT RAISE(ABORT,'stop'); END");
        }
        assertThrows(SQLiteException.class, () -> reopen().save("key", "test"));
        assertEquals("", reopen().page(0).text);
        try (SQLiteDatabase db = open()) {
            assertEquals(0, DatabaseUtils.queryNumEntries(db, "records"));
            db.execSQL("DROP TRIGGER fail");
        }
        reopen().save("key", "test"); // Discard acknowledgement.
        for (int i = 0; i < 2; i++) {
            assertEquals("test", reopen().page(0).text);
            assertTrue(reopen().save("key", "test"));
            assertFalse(reopen().save("key", "other"));
        }
        try (SQLiteDatabase db = open()) {
            assertEquals(1, DatabaseUtils.queryNumEntries(db, "records"));
        }
    }

    @Test public void concurrentRetriesLeaveOneRow() throws Exception {
        reopen().page(0);
        java.util.concurrent.ExecutorService workers = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.Callable<Boolean> retry = () -> {
                start.await();
                return reopen().save("key", "same");
            };
            java.util.concurrent.Future<Boolean> first = workers.submit(retry);
            java.util.concurrent.Future<Boolean> second = workers.submit(retry);
            start.countDown();
            assertTrue(first.get());
            assertTrue(second.get());
            try (SQLiteDatabase db = open()) {
                assertEquals(1, DatabaseUtils.queryNumEntries(db, "records"));
            }
        } finally {
            workers.shutdownNow();
        }
    }

    @Test public void newerSchemaBlocksReadsAndWrites() {
        reopen().save("key", "original");
        try (SQLiteDatabase db = open()) { db.setVersion(2); }
        assertThrows(SQLiteException.class, () -> reopen().page(0));
        assertThrows(SQLiteException.class, () -> reopen().save("new", "test"));
        try (SQLiteDatabase db = open()) {
            assertEquals(2, db.getVersion());
            assertEquals("original", DatabaseUtils.stringForQuery(db, "SELECT body FROM records", null));
        }
    }

    @Test public void pagesStayStableAcrossConcurrentInsert() {
        assertEquals(0, reopen().page(0).count);
        try (SQLiteDatabase db = open()) {
            db.execSQL("WITH RECURSIVE n(x) AS (VALUES(1) UNION ALL SELECT x+1 FROM n WHERE x<3000)"
                    + " INSERT INTO records SELECT x,x,0 FROM n");
        }
        Page first = reopen().page(0);
        assertEquals(50, first.count);
        assertEquals(2951, first.next);
        reopen().save("fresh", "new");
        Page second = reopen().page(first.next);
        assertTrue(second.text.startsWith("2950\n"));
        assertEquals(0, reopen().page(51).next);
        assertEquals(50, reopen().page(51).count);
    }

    @Test public void corruptFileSurvives() throws Exception {
        byte[] bytes = new byte[4096];
        java.util.Arrays.fill(bytes, (byte) 77);
        Files.write(file().toPath(), bytes);
        assertThrows(SQLiteException.class, () -> reopen().page(0));
        assertArrayEquals(bytes, Files.readAllBytes(file().toPath()));
    }
}
