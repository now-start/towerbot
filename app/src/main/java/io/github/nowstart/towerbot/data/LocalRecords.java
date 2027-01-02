package io.github.nowstart.towerbot.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class LocalRecords implements RecordRepository {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context app;

    public LocalRecords(Context context) { app = context.getApplicationContext(); }

    private RecordStore store() {
        return new RecordStore(app.getDatabasePath("records.db"));
    }

    private <T> void submit(Supplier<T> operation, T failure, Consumer<T> done) {
        IO.execute(() -> {
            if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException();
            try {
                T result = operation.get();
                main.post(() -> done.accept(result));
            } catch (RuntimeException ignored) {
                main.post(() -> done.accept(failure));
            }
        });
    }

    public void load(long before, Consumer<Page> done) {
        submit(() -> store().page(before), null, done);
    }

    public void save(String id, String body, Consumer<Boolean> done) {
        submit(() -> store().save(id, body), false, done);
    }
}
