// SPDX-License-Identifier: AGPL-3.0-or-later
import com.github.benmanes.caffeine.cache.*;
import com.zaxxer.hikari.HikariDataSource;

import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.sql.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;


/** Synthetic, virtual clinic minutes. No CARLOS connection or patient inputs. */
public class Replay {
    enum Arm { A, B, C, D15, D5, E }
    record Key(int node, int tenant, int site, int provider, int patient, int scope, int generation) {}
    record Row(int id, long observed, int provider, int program, int role) {}
    record Visit(int patient, int provider, int slot, int booked, int arrival, int open,
                 boolean walkIn, boolean remote, boolean cancelled) {
        Key key(int minute) {
            // Independent synthetic epochs for an edit and a merge just before open.
            int epoch = (patient == 5 || patient == 6) && minute >= slot - 1 ? 1 : 0;
            int owner = patient == 7 && minute < slot - 2 ? provider + 10 : provider;
            return new Key(1, 1, 1, owner, patient, owner % 2, epoch);
        }

        boolean allowed(int minute) {
            return patient != 8 || minute < slot - 1;
        }

        int trigger(Arm arm) {
            return switch (arm) {
                case A, B -> -1;
                case C -> booked <= 450 && !walkIn ? 450 : -1;
                case D15, D5 -> walkIn ? -1 : Math.max(booked, slot - (arm == Arm.D15 ? 15 : 5));
                case E -> walkIn || remote ? open - 1 : arrival;
            };
        }
    }

    static List<Visit> day(int size) {
        List<Visit> visits = new ArrayList<>();
        for (int p = 1; p <= size; p++) {
            int slot = 480 + ((p - 1) / 4) * (size == 64 ? 30 : 90);
            if (p == 9) slot += 40; // final slot after a move three minutes before original time
            int open = slot + (p % 10 == 0 ? 25 : 2);
            boolean absent = p % 11 == 0;
            visits.add(new Visit(p, (p - 1) % 4, slot, p % 13 == 0 ? slot - 3 : 420,
                    absent ? -1 : open - 6, absent ? -1 : open, p == 3, p == 4, p == 2));
        }
        visits.add(new Visit(1, 0, 980, 420, 973, 982, false, false, false));
        visits.sort(Comparator.comparingInt(Visit::slot));
        return visits;
    }

    final HikariDataSource db;
    volatile int minute;
    final Cache<Key,List<Row>> cache = Caffeine.newBuilder()
            .maximumSize(64).expireAfterWrite(Duration.ofMinutes(20))
            .ticker(() -> TimeUnit.MINUTES.toNanos(minute)).executor(Runnable::run).build();
    final List<Long> opens = Collections.synchronizedList(new ArrayList<>());
    final List<Long> waits = Collections.synchronizedList(new ArrayList<>());
    final List<Long> probes = new ArrayList<>();
    final AtomicInteger sql = new AtomicInteger(), hits = new AtomicInteger(), afternoon = new AtomicInteger();
    int prepared, invalidated, skipped, peakRows, duplicates, failures;
    final AtomicInteger completedReads = new AtomicInteger();
    long morning, pm, prime;
    Replay(HikariDataSource db) { this.db = db; }

    static void reference() {
        ResourceBundle.getBundle("oscarResources", Locale.ENGLISH).getString("encounter.MinDisplay.title");
    }

    List<Row> read(int patient) throws SQLException {
        long start = System.nanoTime();
        try (var connection = db.getConnection()) {
            waits.add(System.nanoTime() - start);
            try (var query = connection.prepareStatement("""
                    SELECT id, observed, provider, program, role_id, uuid, updated
                    FROM revisions WHERE patient=? ORDER BY updated DESC, id DESC
                    """)) {
                query.setInt(1, patient);
                sql.incrementAndGet();
                var rows = new ArrayList<Row>();
                var seen = new HashSet<String>();
                try (var rs = query.executeQuery()) {
                    while (rs.next()) {
                        String uuid = rs.getString(6);
                        if (uuid == null || uuid.isBlank() || seen.add(uuid)) {
                            rows.add(new Row(rs.getInt(1), rs.getTimestamp(2).getTime(),
                                    rs.getInt(3), rs.getInt(4), rs.getInt(5)));
                        }
                    }
                }
                completedReads.incrementAndGet();
                return List.copyOf(rows);
            }
        }
    }

    void prepare(Visit visit) {
        var runtime = Runtime.getRuntime();
        if (!visit.allowed(minute) || visit.patient == 12 // no advance grant
                || db.getHikariPoolMXBean().getIdleConnections() < 2
                || runtime.totalMemory() - runtime.freeMemory() > runtime.maxMemory() * 0.8
                || os.getProcessCpuLoad() > 0.9) {
            skipped++;
            return;
        }
        // Single worker, one event per booking, coalesce duplicate keys.
        int previous = prepared + skipped;
        cache.get(visit.key(minute), key -> {
            try {
                var index = read(key.patient);
                prepared++;
                return index;
            } catch (SQLException unavailable) {
                skipped++;
                failures++;
                return null;
            }
        });
        if (previous == prepared + skipped) duplicates++;
    }

    void open(Visit visit) throws SQLException {
        long start = System.nanoTime();
        if (!visit.allowed(minute)) return;
        reference();
        List<Row> rows = cache.asMap().remove(visit.key(minute));
        if (rows == null) rows = read(visit.patient);
        else {
            hits.incrementAndGet();
            if (minute >= 720) afternoon.incrementAndGet();
        }
        // Compare against an independent fixture oracle, never log individual rows.
        int count = switch (visit.patient % 3) { case 0 -> 16; case 1 -> 256; default -> 2048; };
        if (rows.size() != count / 3 + 1) throw new AssertionError();
        for (int i = 0; i < rows.size(); i++) {
            int expected = Math.min(count, (count / 3 - i) * 3 + 2);
            Row row = rows.get(i);
            if (row.id != expected || row.provider != expected % 4 || row.program != expected % 3
                    || row.role != expected % 2) throw new AssertionError("wrong revision");
        }
        opens.add(System.nanoTime() - start);
    }

    void run(Arm arm, int size) throws Exception {
        var visits = day(size);
        if (arm != Arm.A) {
            long start = System.nanoTime();
            reference();
            prime = System.nanoTime() - start;
        }
        try (var pool = Executors.newFixedThreadPool(4)) {
            for (minute = 450; minute <= 990; minute++) {
                cache.cleanUp();
                for (var v : visits) {
                    if (v.cancelled && minute >= v.slot - 3) {
                        if (cache.asMap().remove(v.key(minute)) != null) invalidated++;
                        continue;
                    }
                    // A move after both rolling windows opened cancels the old work.
                    if (v.patient == 9 && (arm == Arm.D15 || arm == Arm.D5)) {
                        if (minute == v.trigger(arm) - 40) prepare(v);
                        if (minute == v.slot - 43 && cache.asMap().remove(v.key(minute)) != null) invalidated++;
                    }
                    if (v.trigger(arm) == minute) {
                        prepare(v);
                        if (v.patient == 1 && v.slot == 480) prepare(v); // duplicate booking
                    }
                    if (minute > 450 && (!v.key(minute).equals(v.key(minute - 1)) || !v.allowed(minute))
                            && cache.asMap().remove(v.key(minute - 1)) != null) invalidated++;
                }
                peakRows = Math.max(peakRows, cache.asMap().values().stream().mapToInt(List::size).sum());
                var jobs = new ArrayList<Callable<Void>>();
                for (var v : visits) {
                    if (v.open == minute && !v.cancelled) jobs.add(() -> { open(v); return null; });
                }
                if (minute % 15 == 0) jobs.add(() -> {
                    long before = System.nanoTime();
                    read(65);
                    probes.add(System.nanoTime() - before);
                    return null;
                });
                int before = opens.size();
                for (var job : pool.invokeAll(jobs)) job.get();
                if (opens.size() > before) {
                    if (morning == 0) morning = opens.get(before);
                    if (minute >= 720 && pm == 0) pm = opens.get(before);
                }
            }
        }
        cache.invalidateAll();
        if (opens.size() != (size == 64 ? 58 : 14)
                || completedReads.get() != probes.size() + prepared + opens.size() - hits.get()
                || cache.estimatedSize() != 0) throw new AssertionError("inconsistent replay");
    }

    static final com.sun.management.OperatingSystemMXBean os =
            (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
    static long gc() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream()
                .mapToLong(bean -> bean.getCollectionCount()).sum();
    }
    static long us(List<Long> values, double p) {
        return values.stream().sorted().skip((long)Math.ceil(values.size()*p)-1).findFirst().orElseThrow()/1000;
    }
    static long rss() throws Exception {
        return Files.readAllLines(Path.of("/proc/self/status")).stream().filter(s -> s.startsWith("VmHWM:"))
                .mapToLong(s -> Long.parseLong(s.split("\\s+")[1])).findFirst().orElseThrow();
    }

    public static void main(String[] args) throws Exception {
        Arm arm = Arm.valueOf(args[0]);
        int size = Integer.parseInt(args[1]);
        if (size != 16 && size != 64) throw new IllegalArgumentException();
        try (var db = new HikariDataSource()) {
            db.setJdbcUrl("jdbc:mariadb://127.0.0.1/warming7882_v2");
            db.setUsername("replay7882_v2");
            db.setPassword(Objects.requireNonNull(System.getenv("REPLAY_PASSWORD")));
            db.setMaximumPoolSize(6);
            db.setMinimumIdle(6);
            db.getConnection().close();
            for (int i = 0; i < 100 && db.getHikariPoolMXBean().getIdleConnections() < 6; i++) Thread.sleep(20);
            for (int run = 0; run < 6; run++) {
                var r = new Replay(db);
                var heap = ManagementFactory.getMemoryPoolMXBeans().stream()
                        .filter(b -> b.getType() == java.lang.management.MemoryType.HEAP).toList();
                heap.forEach(b -> b.resetPeakUsage());
                long collections = gc(), cpu = os.getProcessCpuTime(), wall = System.nanoTime();
                r.run(arm, size);
                long elapsed = System.nanoTime() - wall, used = os.getProcessCpuTime() - cpu;
                long peak = heap.stream().mapToLong(b -> b.getPeakUsage().getUsed()).sum();
                System.out.println(String.join(",", java.util.stream.Stream.of(
                        arm, size, run, r.opens.size(), r.prepared, r.hits, r.afternoon,
                        r.prepared - r.hits.get(), r.invalidated, r.skipped, r.sql, r.prime/1000,
                        us(r.opens,.5), us(r.opens,.95), r.morning/1000, r.pm/1000,
                        us(r.probes,.95), us(r.waits,.95), used/1000000, elapsed/1000,
                        peak/1024, r.peakRows, gc()-collections, rss(), r.duplicates, r.failures).map(Object::toString).toList()));
            }
        }
    }
}
