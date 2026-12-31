// SPDX-License-Identifier: AGPL-3.0-or-later
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

class ReplayTest {
    static void check(boolean valid) {
        if (!valid) throw new AssertionError();
    }

    public static void main(String[] args) throws Exception {
        var r = new Replay(null);
        var original = new Replay.Key(1, 1, 1, 1, 1, 1, 0);
        var loads = new AtomicInteger();
        try (var pool = Executors.newFixedThreadPool(4)) {
            var barrier = new CyclicBarrier(4);
            Callable<List<Replay.Row>> task = () -> {
                barrier.await();
                return r.cache.get(original, k -> {
                    loads.incrementAndGet();
                    return List.of();
                });
            };
            for (var result : pool.invokeAll(java.util.Collections.nCopies(4, task))) result.get();
        }
        check(loads.get() == 1);
        for (var other : List.of(
                new Replay.Key(2, 1, 1, 1, 1, 1, 0),
                new Replay.Key(1, 2, 1, 1, 1, 1, 0),
                new Replay.Key(1, 1, 2, 1, 1, 1, 0),
                new Replay.Key(1, 1, 1, 2, 1, 1, 0),
                new Replay.Key(1, 1, 1, 1, 2, 1, 0),
                new Replay.Key(1, 1, 1, 1, 1, 2, 0),
                new Replay.Key(1, 1, 1, 1, 1, 1, 1))) {
            check(r.cache.getIfPresent(other) == null);
        }
        r.minute = 19;
        check(r.cache.getIfPresent(original) != null);
        r.minute = 20;
        check(r.cache.getIfPresent(original) == null);
        for (var v : Replay.day(64)) {
            if (v.patient() == 8) {
                r.minute = v.open();
                r.cache.put(v.key(r.minute), List.of());
                r.open(v);
                check(r.opens.isEmpty() && r.hits.get() == 0);
            }
        }
    }
}
