package io.github.nowstart.towerbot.data;

import java.util.function.Consumer;

public interface RecordRepository {
    void load(long before, Consumer<Page> done);

    // Completion is delivered on the caller's UI thread after confirmation.
    void save(String id, String body, Consumer<Boolean> done);
}
