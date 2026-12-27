/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report.reportByTemplate;

import java.io.Writer;
import java.lang.management.ManagementFactory;
import java.sql.ResultSet;
import java.sql.SQLTimeoutException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/** Standalone small-heap report probe. JDBC scenarios use a disposable MariaDB database with sequence tables. */
public final class ReportTemplateBudgetProbe {
    private ReportTemplateBudgetProbe() {
    }

    /**
     * Runs one synthetic scenario against a disposable MariaDB schema with sequence tables.
     * Requires REPORT_PROBE_JDBC_URL, REPORT_PROBE_USER and REPORT_PROBE_PASSWORD.
     *
     * @param args one scenario: idle-expiry (in memory), 10, 10000, 100000, large-cell, timeout, stream-timeout or maximums (every
     *             other carlos.properties limit at its maximum and the CSV at its 5 MiB default, so the
     *             held-back path runs at scale, #5849; run it with a larger heap, see the doc)
     * @throws Exception if configuration, JDBC access or rendering fails
     * @throws AssertionError if the expected limit or timely interruption is not observed
     */
    public static void main(String[] args) throws Exception {
        String scenario = args[0];
        if ("idle-expiry".equals(scenario)) {
            checkIdleExpiry();
            return;
        }
        CarlosDataSource source = new CarlosDataSource();
        source.setMaxTotal(1);
        source.setMaxWait(java.time.Duration.ofSeconds(2));
        source.setTestOnBorrow(true);
        source.setUrl(System.getenv("REPORT_PROBE_JDBC_URL"));
        source.setUsername(System.getenv("REPORT_PROBE_USER"));
        source.setPassword(System.getenv("REPORT_PROBE_PASSWORD"));
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("dataSource", source);
        SpringUtils.setBeanFactory(beans);
        // Warm up connection setup separately from measured report work.
        try (var connection = source.getConnection()) {
            if (!connection.isValid(2)) {
                throw new IllegalStateException("Probe database is unavailable");
            }
        }
        String sql = switch (scenario) {
            case "large-cell" -> "SELECT REPEAT('x', 16777216) AS sample";
            case "timeout" -> "SELECT SLEEP(5) AS slow";
            case "stream-timeout" -> "SELECT seq, REPEAT('x', 32768) AS sample, SLEEP(IF(seq = 1, 0, 0.2)) AS slow FROM seq_1_to_1000";
            case "10" -> "SELECT seq, REPEAT('é', 64) AS sample FROM seq_1_to_10";
            case "10000" -> "SELECT seq, REPEAT('é', 64) AS sample FROM seq_1_to_10000";
            case "100000" -> "SELECT seq, REPEAT('é', 64) AS sample FROM seq_1_to_100000";
            // About 41 MiB of HTML and 39 MiB of CSV: under the 50 MiB page maximum, so the report completes,
            // and over the 5 MiB default CSV limit (kept below its maximum here), so its CSV is held back.
            case "maximums" -> "SELECT seq, REPEAT('é', 200) AS sample FROM seq_1_to_100000";
            default -> throw new IllegalArgumentException("Unsupported probe scenario");
        };
        ReportResultBudget.Limits limits = scenario.equals("maximums")
                ? new ReportResultBudget.Limits(ReportResultBudget.MAX_ROWS_CEILING,
                        ReportResultBudget.TIMEOUT_SECONDS_CEILING, ReportResultBudget.MAX_HTML_MB_CEILING * 1024 * 1024,
                        ReportResultBudget.MAX_COLUMNS_CEILING, SQLReporter.MAX_CSV_EXPORT_LENGTH,
                        ReportResultBudget.MAX_CELL_CHARACTERS_CEILING)
                : ReportResultBudget.Limits.defaults();
        System.gc();
        long baseline = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
        var heapPools = ManagementFactory.getMemoryPoolMXBeans().stream()
                .filter(pool -> pool.getType() == java.lang.management.MemoryType.HEAP).toList();
        heapPools.forEach(pool -> pool.resetPeakUsage());
        long started = System.nanoTime();
        String outcome;
        ReportResultBudget budget = new ReportResultBudget(limits);
        try (ResultSet rs = LegacyJdbcQuery.getBoundedReportResultSet(LegacyJdbcQuery.trustedReportSelectSql(sql),
                limits.maxRows() + 1, System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(
                        scenario.contains("timeout") ? 1 : limits.timeoutSeconds()))) {
            if (scenario.equals("stream-timeout") && System.nanoTime() - started > 500_000_000L) {
                throw new AssertionError("Streaming query must return before the deadline expires");
            }
            try {
                ReportResultBudget.Rendered output = budget.render(rs, null);
                outcome = "complete html=" + output.html().length() + " csv=" + output.csv().length()
                        + " csvWithheld=" + output.csvWithheld();
            } catch (ReportResultBudget.LimitExceededException e) {
                outcome = "limited: " + e.getMessage();
            }
        } catch (SQLTimeoutException e) {
            outcome = "timed out";
        } finally {
            LegacyJdbcQuery.releaseThreadResources();
        }
        // A discarded physical connection must leave the one-slot pool usable.
        try (var connection = source.getConnection()) {
            if (!connection.isValid(2)) {
                throw new AssertionError("Pool returned an unusable connection after report cleanup");
            }
        }
        if (source.getNumActive() != 0) {
            throw new AssertionError("Report leaked an active pooled connection");
        }
        source.close();
        long peak = heapPools.stream().mapToLong(pool -> pool.getPeakUsage().getUsed()).sum();
        long millis = (System.nanoTime() - started) / 1_000_000;
        System.out.printf("scenario=%s duration_ms=%d baseline_heap=%d peak_heap=%d peak_delta=%d outcome=%s%n",
                scenario, millis, baseline, peak, peak - baseline, outcome);
        if (scenario.contains("timeout") && (!outcome.equals("timed out") || millis > 4000)) {
            throw new AssertionError("Expected cancellation within four seconds");
        }
        if ((scenario.equals("100000") || scenario.equals("large-cell")) && !outcome.startsWith("limited:")) {
            throw new AssertionError("Expected row or cell budget exhaustion");
        }
        if (scenario.equals("maximums") && !(outcome.startsWith("complete") && outcome.endsWith("csvWithheld=true"))) {
            throw new AssertionError("Expected the report to complete with its CSV held back");
        }
    }

    private static void checkIdleExpiry() throws Exception {
        int size = 2 * 1024 * 1024;
        String csv = "x".repeat(size - 2) + "\r\n";
        long start = System.nanoTime();
        long deadline = start + TimeUnit.MINUTES.toNanos(ReportCsvDownloads.LIFETIME_MINUTES);
        var clock = new AtomicLong(deadline - 1);
        var store = new ReportCsvDownloads.Store(ReportCsvDownloads.heapBudget(Runtime.getRuntime().maxMemory()));
        var downloading = new MockHttpSession();
        String token = ReportCsvDownloads.keep(store, downloading, "1", List.of(csv), size, start).token();
        ReportCsvDownloads.keep(store, new MockHttpSession(), "2", List.of(csv), size, start);
        Runnable sweep = ReportCsvDownloads.idleExpiryTask(store, clock::get);
        try (var reader = ReportCsvDownloads.find(downloading, "1", token, null, clock.get()).orElseThrow().reader()) {
            if (reader.read() != 'x') throw new AssertionError("Transfer did not begin");
            sweep.run();
            long before = store.bytes();
            clock.set(deadline);
            sweep.run();
            long after = store.bytes();
            long transferred = 1 + reader.transferTo(Writer.nullWriter());
            System.out.printf("scenario=idle-expiry before_bytes=%d after_bytes=%d active_transfer_bytes=%d%n",
                    before, after, transferred);
            if (before != 2L * size || after != 0 || transferred != size || downloading.isInvalid()) {
                throw new AssertionError("Incorrect idle expiry, session state or active download length");
            }
        }
    }
}
