/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.github.carlos_emr.carlos.commn.dao.CdsExportRunDao;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportLeaseDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportNativeCaptureDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportPatientCaptureDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportStagedFileDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportRunControl;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Captures an explicit installed native-table scope into three encrypted, independently read-back
 * members. All schema checks, counts and rows share one bounded patient snapshot; permissions are
 * freshly checked outside it before and after. Only metadata ownership probes use another
 * transaction. No renderer/network call/publication occurs here. This bounded encrypted-spooling
 * transaction is deliberate. Unknown engines/schema/columns refuse capture instead of losing data.
 * This is not a complete clinical patient capture until the complete clinical reader/inventory
 * catalogue, associated files and retained-source reconciliation have separately been qualified.
 */
@Service
public class CdsExportNativeCaptureService {
    private static final org.apache.logging.log4j.Logger LOG =
            org.apache.logging.log4j.LogManager.getLogger(CdsExportNativeCaptureService.class);

    /**
     * The longest one string of a manifest may be when it is read back. A manifest holds names,
     * digests and note scopes, none of them long; the manifest itself has no size limit and is
     * written and read as a stream, because its note scopes grow with the chart.
     */
    private static final int MAX_MANIFEST_STRING = 4_194_304;
    private static final ObjectMapper JSON =
            com.fasterxml.jackson.databind.json.JsonMapper.builder(
                            com.fasterxml.jackson.core.JsonFactory.builder()
                                    .enable(
                                            com.fasterxml.jackson.core.StreamReadFeature
                                                    .STRICT_DUPLICATE_DETECTION)
                                    .streamReadConstraints(
                                            com.fasterxml.jackson.core.StreamReadConstraints
                                                    .builder()
                                                    .maxNestingDepth(24)
                                                    .maxStringLength(MAX_MANIFEST_STRING)
                                                    .maxNumberLength(20)
                                                    .build())
                                    .build())
                    .addModule(new JavaTimeModule())
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                    .disable(com.fasterxml.jackson.databind.MapperFeature.ALLOW_COERCION_OF_SCALARS)
                    .enable(
                            com.fasterxml.jackson.databind.DeserializationFeature
                                    .FAIL_ON_NULL_FOR_PRIMITIVES)
                    .enable(
                            com.fasterxml.jackson.databind.DeserializationFeature
                                    .FAIL_ON_TRAILING_TOKENS)
                    .build();
    private final Map<String, CdsExportNativeSourceReader> readers;
    private final CdsExportStagingFactory stores;
    private final CdsExportRunDao clock;
    private final TransactionTemplate read;
    private final CdsExportSourceSnapshotService snapshots;
    private io.github.carlos_emr.carlos.commn.dao.CdsExportDataSummaryReadDao summaries;
    private CdsExportEngineFormComposer engine;

    /**
     * Combines installed readers with one data-summary reader for each DOCUMENT table in the
     * pinned source catalogue. The physical contract supplies these additional readers.
     *
     * @param installed ordered provider of {@link CdsExportNativeSourceReader} beans
     * @param stores {@link CdsExportStagingFactory} for the protected capture
     * @param clock {@link CdsExportRunDao} providing database time
     * @param transactions {@link PlatformTransactionManager} for the capture snapshot
     * @param snapshots {@link CdsExportSourceSnapshotService} for the source schema and metadata
     * @param settings export {@link Properties} retained for constructor compatibility
     * @param summaries {@link io.github.carlos_emr.carlos.commn.dao.CdsExportDataSummaryReadDao}
     *        used to build readers for the DOCUMENT tables
     * @param engine {@link CdsExportEngineFormComposer} that pins the rendering decision during capture
     * @throws NullPointerException if a required dependency, including {@code engine}, is null
     */
    @Autowired
    public CdsExportNativeCaptureService(
            ObjectProvider<CdsExportNativeSourceReader> installed,
            CdsExportStagingFactory stores,
            CdsExportRunDao clock,
            PlatformTransactionManager transactions,
            CdsExportSourceSnapshotService snapshots,
            @org.springframework.beans.factory.annotation.Qualifier("cdsExportProperties")
                    Properties settings,
            io.github.carlos_emr.carlos.commn.dao.CdsExportDataSummaryReadDao summaries,
            CdsExportEngineFormComposer engine) {
        this(installed, stores, clock, transactions, snapshots, settings, summaries);
        this.engine = Objects.requireNonNull(engine);
    }

    public CdsExportNativeCaptureService(
            ObjectProvider<CdsExportNativeSourceReader> installed,
            CdsExportStagingFactory stores,
            CdsExportRunDao clock,
            PlatformTransactionManager transactions,
            CdsExportSourceSnapshotService snapshots,
            @org.springframework.beans.factory.annotation.Qualifier("cdsExportProperties")
                    Properties settings,
            io.github.carlos_emr.carlos.commn.dao.CdsExportDataSummaryReadDao summaries) {
        this(
                java.util.stream.Stream.concat(
                                installed.orderedStream(),
                                CdsExportDataSummarySourceReader.readers(
                                        Objects.requireNonNull(summaries))
                                        .stream())
                        .toList(),
                stores,
                clock,
                transactions,
                snapshots);
        // No capture setting is read here: cds.export.captureTimeoutSeconds is retired
        // (CdsExportActivePlanService.RETIRED) and a capture has no time limit.
        Objects.requireNonNull(settings);
        this.summaries = summaries;
    }

    public CdsExportNativeCaptureService(
            ObjectProvider<CdsExportNativeSourceReader> installed,
            CdsExportStagingFactory stores,
            CdsExportRunDao clock,
            PlatformTransactionManager transactions,
            CdsExportSourceSnapshotService snapshots,
            Properties settings) {
        this(installed.orderedStream().toList(), stores, clock, transactions, snapshots);
        // No capture setting is read here: cds.export.captureTimeoutSeconds is retired
        // (CdsExportActivePlanService.RETIRED) and a capture has no time limit.
        Objects.requireNonNull(settings);
    }

    public CdsExportNativeCaptureService(
            ObjectProvider<CdsExportNativeSourceReader> installed,
            CdsExportStagingFactory stores,
            CdsExportRunDao clock,
            PlatformTransactionManager transactions,
            CdsExportSourceSnapshotService snapshots) {
        this(installed.orderedStream().toList(), stores, clock, transactions, snapshots);
    }

    public CdsExportNativeCaptureService(
            ObjectProvider<CdsExportNativeSourceReader> installed,
            CdsExportStagingFactory stores,
            CdsExportRunDao clock,
            PlatformTransactionManager transactions) {
        this(installed.orderedStream().toList(), stores, clock, transactions, null);
    }

    CdsExportNativeCaptureService(
            List<CdsExportNativeSourceReader> installed,
            CdsExportStagingFactory stores,
            CdsExportRunDao clock,
            PlatformTransactionManager transactions) {
        this(installed, stores, clock, transactions, null);
    }

    private CdsExportNativeCaptureService(
            List<CdsExportNativeSourceReader> installed,
            CdsExportStagingFactory stores,
            CdsExportRunDao clock,
            PlatformTransactionManager transactions,
            CdsExportSourceSnapshotService snapshots) {
        var registered = new TreeMap<String, CdsExportNativeSourceReader>();
        for (var reader : List.copyOf(installed)) {
            if (reader.table() == null
                    || !reader.table().matches("[A-Za-z0-9_]{1,64}")
                    || registered.putIfAbsent(reader.table(), reader) != null
                    || reader.categories().isEmpty()) {
                throw new IllegalStateException("CDS_EXPORT_SOURCE_READER_AMBIGUOUS");
            }
        }
        readers = Map.copyOf(registered);
        this.stores = Objects.requireNonNull(stores);
        this.clock = Objects.requireNonNull(clock);
        this.snapshots = snapshots;
        read = new TransactionTemplate(transactions);
        read.setReadOnly(true);
        read.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        // No transaction timeout: reading a large chart, or counting a large clinic's listed
        // tables, takes as long as it takes. A statement's own deadline is a wait that is sent
        // again, never a failure (CdsExportStatementWaitReadSupport).
    }

    /**
     * Populated base tables outside the matched physical profile and the reviewed local-operational
     * list. They are never read for values; the package lists them so they are not lost silently.
     */
    public List<io.github.carlos_emr.carlos.commn.dto.CdsExportLocalSourceDto>
            unreviewedLocalSources() {
        if (!(readers.get("clinical_source_catalogue") instanceof CdsExportSourceCatalogueReader catalogue))
            throw new IllegalStateException("CDS_EXPORT_CAPTURE_DEPENDENCY_MISSING");
        return read.execute(status -> catalogue.unreviewedLocalSources());
    }

    /**
     * Populated LISTED tables (removed features) with no patient link, and their exact row counts.
     * They belong to no chart; the package lists them for the whole job instead of ignoring them.
     */
    public List<io.github.carlos_emr.carlos.commn.dto.CdsExportListedSourceDto>
            listedClinicSources() {
        var source = summaries;
        if (source == null) return List.of();
        return read.execute(status -> source.listedClinicSources());
    }

    /**
     * Rows of the reviewed inbox tables that name no patient, counted per table in one read-only
     * snapshot. They hold no chart and are never read for values; the job reports the counts so
     * their exclusion from every chart is visible to the operator.
     */
    public List<io.github.carlos_emr.carlos.commn.dto.CdsExportUnlinkedSourceDto>
            unlinkedSourceRows() {
        if (!(readers.get("clinical_source_catalogue") instanceof CdsExportSourceCatalogueReader catalogue))
            throw new IllegalStateException("CDS_EXPORT_CAPTURE_DEPENDENCY_MISSING");
        return read.execute(status -> catalogue.unlinkedSourceRows());
    }

    /**
     * Resolves the registered request projections without reading clinical values. Dependencies
     * must belong to the same selected category scope; an incomplete installation or a partial
     * history selection is refused before any source/file capture. This is a reader recipe,
     * not an assertion that all native clinical domains have been qualified.
     */
    public Set<String> requiredTables(
            io.github.carlos_emr.carlos.demographic.cdsexport.command.CdsExportCommand command) {
        Objects.requireNonNull(command);
        var selected = new TreeMap<String, CdsExportNativeSourceReader>();
        for (var entry : new TreeMap<>(readers).entrySet()) {
            if (java.util.Collections.disjoint(
                    entry.getValue().supportedCategories(), command.categories())) continue;
            var reader = entry.getValue().forRequest(command);
            if (reader == null
                    || !entry.getKey().equals(reader.table())
                    || reader.categories().isEmpty()
                    || !command.categories().containsAll(reader.categories())) {
                throw new IllegalStateException("CDS_EXPORT_CAPTURE_SCOPE_INVALID");
            }
            selected.put(entry.getKey(), reader);
        }
        if (selected.isEmpty() || selected.size() > 256)
            throw new IllegalStateException("CDS_EXPORT_CAPTURE_SCOPE_INVALID");
        for (var reader : selected.values())
            if (!selected.keySet().containsAll(reader.requiredTables())) {
                throw new IllegalStateException("CDS_EXPORT_CAPTURE_DEPENDENCY_MISSING");
            }
        return Set.copyOf(selected.keySet());
    }

    public CdsExportPatientCaptureDto capture(
            CdsExportLeaseDto lease,
            CdsExportCohortService.Patient patientScope,
            Set<String> selectedTables,
            long maximumFields,
            long maximumValueBytes,
            CdsExportRunControl control)
            throws IOException {
        Objects.requireNonNull(lease);
        Objects.requireNonNull(patientScope);
        patientScope.require(lease);
        int patient = patientScope.patient();
        Objects.requireNonNull(control);
        var tables = Set.copyOf(selectedTables);
        if (patient < 1
                || tables.isEmpty()
                || tables.size() > 256
                || !readers.keySet().containsAll(tables)
                || maximumFields < 1
                || maximumValueBytes < 1) {
            throw new IllegalArgumentException("CDS_EXPORT_CAPTURE_SCOPE_INVALID");
        }
        if (TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("CDS_EXPORT_AMBIENT_TRANSACTION_REFUSED");
        if (lease.document().protocol() != 2 || lease.document().storage() == null)
            throw new IOException("CDS_EXPORT_STORAGE_BINDING_REQUIRED");
        // The whole capture is one idempotent unit: when the connection holding its snapshot
        // is lost, nothing read so far can be continued on another connection (another
        // connection is another snapshot), so everything this attempt staged is discarded and
        // the chart is read again from its authorization on. Only a database that is lost on
        // every one of these readings ends the job, as CDS_EXPORT_DATABASE_UNAVAILABLE.
        for (int restarts = 0; ; restarts++) {
            try {
                return captureOnce(
                        lease, patientScope, tables, maximumFields, maximumValueBytes, control);
            } catch (SnapshotLostException lost) {
                if (restarts == SNAPSHOT_RESTARTS)
                    throw new io.github.carlos_emr.carlos.demographic.cdsexport.support
                            .CdsExportDatabaseUnavailableException(lost.getCause());
                LOG.warn(
                        "CDS_EXPORT_CAPTURE_SNAPSHOT_LOST run={} epoch={} restart={}",
                        lease.runId(),
                        lease.epoch(),
                        restarts + 1);
                pause.accept(Math.min(30_000L, 1_000L << restarts));
                control.checkpoint();
            }
        }
    }

    /**
     * Every chart of a patient file of charts linked by Merge Records, captured as each would be
     * alone ({@link #capture}), but in one read-only snapshot: every chart's categories and read
     * scopes are authorized first, then every chart's schema, counts and rows are read in the same
     * repeatable-read transaction (the head first, then the other charts ascending), each into its
     * own value and index members, so the group's links and records agree with each other. Each
     * chart is then authorized again, read back and given its own manifest, and the group gets a
     * manifest naming them in order ({@code GROUP_MANIFEST}). A lost snapshot reads the whole group
     * again. Nothing of a refused chart's group is kept.
     *
     * @param head the scope of the group's head; the others are its {@link
     *     CdsExportCohortService.Patient#member} scopes
     */
    public Group captureGroup(
            CdsExportLeaseDto lease,
            CdsExportCohortService.Patient head,
            Set<String> selectedTables,
            long maximumFields,
            long maximumValueBytes,
            CdsExportRunControl control)
            throws IOException {
        Objects.requireNonNull(lease);
        Objects.requireNonNull(head);
        head.require(lease);
        Objects.requireNonNull(control);
        var tables = Set.copyOf(selectedTables);
        if (head.patient() != head.head()
                || tables.isEmpty()
                || tables.size() > 256
                || !readers.keySet().containsAll(tables)
                || maximumFields < 1
                || maximumValueBytes < 1) {
            throw new IllegalArgumentException("CDS_EXPORT_CAPTURE_SCOPE_INVALID");
        }
        if (TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("CDS_EXPORT_AMBIENT_TRANSACTION_REFUSED");
        if (lease.document().protocol() != 2 || lease.document().storage() == null)
            throw new IOException("CDS_EXPORT_STORAGE_BINDING_REQUIRED");
        for (int restarts = 0; ; restarts++) {
            try {
                return captureGroupOnce(
                        lease, head, tables, maximumFields, maximumValueBytes, control);
            } catch (SnapshotLostException lost) {
                if (restarts == SNAPSHOT_RESTARTS)
                    throw new io.github.carlos_emr.carlos.demographic.cdsexport.support
                            .CdsExportDatabaseUnavailableException(lost.getCause());
                LOG.warn(
                        "CDS_EXPORT_CAPTURE_SNAPSHOT_LOST run={} epoch={} restart={}",
                        lease.runId(),
                        lease.epoch(),
                        restarts + 1);
                pause.accept(Math.min(30_000L, 1_000L << restarts));
                control.checkpoint();
            }
        }
    }

    /**
     * The captures of one group: each chart's, in the group's order (the head first), and the
     * group manifest that names them.
     */
    public record Group(List<CdsExportPatientCaptureDto> charts, CdsExportStagedFileDto manifest) {
        public Group {
            charts = List.copyOf(charts);
            Objects.requireNonNull(manifest);
        }

        @Override
        public String toString() {
            return "CdsExportNativeCaptureService.Group[protected]";
        }
    }

    // Cleanup only throws without a primary failure; otherwise its error is suppressed on that
    // failure.
    @SuppressWarnings("java:S1143")
    private Group captureGroupOnce(
            CdsExportLeaseDto lease,
            CdsExportCohortService.Patient head,
            Set<String> tables,
            long maximumFields,
            long maximumValueBytes,
            CdsExportRunControl control)
            throws IOException {
        var scopes = new ArrayList<CdsExportCohortService.Patient>();
        scopes.add(head);
        for (int member : head.members()) scopes.add(head.member(member));
        var available = new ArrayList<List<CdsExportNativeSourceReader>>();
        for (var scope : scopes) {
            var chart = selected(lease, tables);
            authorizeCategories(scope.patient(), chart, control);
            available.add(chart);
        }
        Runnable probe =
                () -> {
                    if (TransactionSynchronizationManager.isActualTransactionActive())
                        control.captureCheckpoint();
                    else control.checkpoint();
                };
        var store =
                stores.openExisting(
                        lease.runId(), lease.epoch(), lease.document().storage(), probe);
        var spooled = new ArrayList<CdsExportStagedFileDto>();
        var spool =
                new CdsExportNativeSourceReader.Spool() {
                    @Override
                    public CdsExportStagedFileDto stage(
                            String purpose, CdsExportStagingService.Content content)
                            throws IOException {
                        var member = store.stage(purpose, content);
                        spooled.add(member);
                        return member;
                    }

                    @Override
                    public java.io.InputStream open(CdsExportStagedFileDto file)
                            throws IOException {
                        if (!spooled.contains(file))
                            throw new IOException("CDS_EXPORT_CAPTURE_SPOOL_SCOPE_INVALID");
                        return store.open(file);
                    }
                };
        Throwable spoolFailure = null;
        try {
            var prepared = new ArrayList<List<CdsExportNativeSourceReader>>();
            for (int index = 0; index < scopes.size(); index++)
                prepared.add(
                        prepareCapture(
                                scopes.get(index).patient(),
                                available.get(index),
                                control,
                                spool));
            return captureGroupSelected(
                    lease,
                    scopes,
                    tables,
                    prepared,
                    maximumFields,
                    maximumValueBytes,
                    control,
                    probe,
                    store);
        } catch (IOException | RuntimeException | Error failure) {
            spoolFailure = failure;
            throw failure;
        } finally {
            for (var member : spooled.reversed())
                try {
                    store.discardUnpublished(member);
                } catch (IOException cleanup) {
                    if (spoolFailure != null) spoolFailure.addSuppressed(cleanup);
                    else throw cleanup;
                }
        }
    }

    // Cleanup only throws without a primary failure; otherwise its error is suppressed on that
    // failure.
    @SuppressWarnings("java:S1143")
    private Group captureGroupSelected(
            CdsExportLeaseDto lease,
            List<CdsExportCohortService.Patient> scopes,
            Set<String> tables,
            List<List<CdsExportNativeSourceReader>> selected,
            long maximumFields,
            long maximumValueBytes,
            CdsExportRunControl control,
            Runnable probe,
            CdsExportStagingService store)
            throws IOException {
        for (int index = 0; index < scopes.size(); index++)
            for (var reader : selected.get(index))
                reader.authorizeReadScope(scopes.get(index).patient(), control);
        control.checkpoint();
        var owned = new ArrayList<CdsExportStagedFileDto>();
        boolean complete = false;
        Throwable primary = null;
        try {
            if (tables.contains("clinical_source_catalogue") && snapshots == null)
                throw new IOException("CDS_EXPORT_SOURCE_SNAPSHOT_GUARD_MISSING");
            List<CdsExportNativeCaptureDto> captured;
            try (var held =
                    tables.contains("clinical_source_catalogue")
                            ? snapshots.acquire(control::checkpoint)
                            : io.github.carlos_emr.carlos.demographic.cdsexport.support
                                    .CdsExportSourceReadLock.none()) {
                // One snapshot for the whole group: its links and every chart's records are
                // read as of one moment.
                captured =
                        read.execute(
                                status -> {
                                    try {
                                        // One schema read for the whole transaction, read
                                        // again after the last chart's last source read.
                                        var schemaPass = schemaPass(tables);
                                        if (schemaPass != null)
                                            schemaPass.openSchemaPass(control.schemaProbes());
                                        var charts = new ArrayList<CdsExportNativeCaptureDto>();
                                        for (int index = 0; index < scopes.size(); index++) {
                                            charts.add(
                                                    captureSnapshot(
                                                            lease,
                                                            scopes.get(index),
                                                            tables,
                                                            selected.get(index),
                                                            maximumFields,
                                                            control,
                                                            probe,
                                                            store,
                                                            owned,
                                                            held,
                                                            false));
                                            // The chart is read: what a reader bound to the
                                            // transaction for it ends before the next chart.
                                            for (var reader : selected.get(index))
                                                reader.endChart(scopes.get(index).patient());
                                        }
                                        if (schemaPass != null) schemaPass.verifySchemaPass();
                                        return charts;
                                    } catch (IOException failure) {
                                        throw new UncheckedIOException(failure);
                                    } catch (java.sql.SQLException failure) {
                                        throw new UncheckedIOException(
                                                new IOException(
                                                        "CDS_EXPORT_SOURCE_SNAPSHOT_GUARD_FAILED",
                                                        failure));
                                    }
                                });
                held.verify();
            } catch (java.sql.SQLException failed) {
                if (io.github.carlos_emr.carlos.demographic.cdsexport.support
                        .CdsExportDatabaseUnavailableException.lost(failed))
                    throw new SnapshotLostException(failed);
                throw new IOException("CDS_EXPORT_SOURCE_SNAPSHOT_GUARD_FAILED", failed);
            } catch (RuntimeException failed) {
                if (io.github.carlos_emr.carlos.demographic.cdsexport.support
                        .CdsExportDatabaseUnavailableException.lost(failed))
                    throw new SnapshotLostException(failed);
                throw failed;
            }
            if (captured == null || captured.size() != scopes.size())
                throw new IOException("CDS_EXPORT_CAPTURE_READBACK_INVALID");
            var charts = new ArrayList<CdsExportPatientCaptureDto>();
            for (int index = 0; index < scopes.size(); index++)
                charts.add(
                        finish(
                                lease,
                                scopes.get(index),
                                selected.get(index),
                                captured.get(index),
                                maximumFields,
                                maximumValueBytes,
                                control,
                                store,
                                owned));
            var head = scopes.getFirst();
            var manifest =
                    store.stage(
                            "GROUP_MANIFEST",
                            output -> output.write(groupManifest(lease, head, charts)));
            owned.add(manifest);
            head.require(lease);
            control.checkpoint();
            var result = new Group(charts, manifest);
            complete = true;
            return result;
        } catch (UncheckedIOException failure) {
            primary = failure.getCause();
            throw failure.getCause();
        } catch (IOException | RuntimeException | Error failure) {
            primary = failure;
            throw failure;
        } finally {
            if (!complete)
                for (var member : owned.reversed())
                    try {
                        store.discardUnpublished(member);
                    } catch (IOException cleanup) {
                        if (primary != null) primary.addSuppressed(cleanup);
                        else throw cleanup;
                    }
        }
    }

    /**
     * The group manifest: the run, the head, the frozen plan's digest and, in the group's order,
     * each chart with its manifest member, the manifest's SHA-256 and its capture fingerprint.
     */
    private static byte[] groupManifest(
            CdsExportLeaseDto lease,
            CdsExportCohortService.Patient head,
            List<CdsExportPatientCaptureDto> charts)
            throws IOException {
        var root = JSON.createObjectNode();
        root.put("protocol", 1);
        root.put("runId", lease.runId());
        root.put("epoch", lease.epoch());
        root.put("head", head.patient());
        root.put(
                "planSha256",
                head.group() == null
                        ? null
                        : io.github.carlos_emr.carlos.demographic.cds.contract
                                .CdsMergedChartContract.sha256(JSON.writeValueAsBytes(head.group())));
        var list = root.putArray("charts");
        for (var chart : charts) {
            var value = list.addObject();
            value.put("patient", chart.capture().patient());
            value.put("manifest", chart.manifest().memberId());
            value.put("sha256", chart.manifest().plaintextSha256());
            value.put("fingerprint", CdsExportChartFingerprints.capture(chart.capture()));
        }
        return JSON.writeValueAsBytes(root);
    }

    /** How many times one chart is read again after its snapshot's connection was lost. */
    static final int SNAPSHOT_RESTARTS = 3;

    /** The wait before a chart is read again; replaced in tests. */
    java.util.function.LongConsumer pause =
            milliseconds -> {
                try {
                    Thread.sleep(milliseconds);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new java.util.concurrent.CancellationException(
                            "CDS_EXPORT_WAIT_INTERRUPTED");
                }
            };

    /** The capture's snapshot was lost with its connection; nothing of the attempt is kept. */
    private static final class SnapshotLostException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private SnapshotLostException(Throwable cause) {
            super("CDS_EXPORT_CAPTURE_SNAPSHOT_LOST", cause, false, false);
        }
    }

    // Cleanup only throws without a primary failure; otherwise its error is suppressed on that
    // failure.
    @SuppressWarnings("java:S1143")
    private CdsExportPatientCaptureDto captureOnce(
            CdsExportLeaseDto lease,
            CdsExportCohortService.Patient patientScope,
            Set<String> tables,
            long maximumFields,
            long maximumValueBytes,
            CdsExportRunControl control)
            throws IOException {
        int patient = patientScope.patient();
        var available = selected(lease, tables);
        authorizeCategories(patient, available, control);
        Runnable probe =
                () -> {
                    if (TransactionSynchronizationManager.isActualTransactionActive())
                        control.captureCheckpoint();
                    else control.checkpoint();
                };
        var store =
                stores.openExisting(
                        lease.runId(), lease.epoch(), lease.document().storage(), probe);
        // Pre-capture output (rendered eForms) is spooled encrypted under the job's key and never
        // held in heap; the spool is this capture's alone and is erased whatever its outcome.
        var spooled = new ArrayList<CdsExportStagedFileDto>();
        var spool =
                new CdsExportNativeSourceReader.Spool() {
                    @Override
                    public CdsExportStagedFileDto stage(
                            String purpose, CdsExportStagingService.Content content)
                            throws IOException {
                        var member = store.stage(purpose, content);
                        spooled.add(member);
                        return member;
                    }

                    @Override
                    public java.io.InputStream open(CdsExportStagedFileDto file)
                            throws IOException {
                        if (!spooled.contains(file))
                            throw new IOException("CDS_EXPORT_CAPTURE_SPOOL_SCOPE_INVALID");
                        return store.open(file);
                    }
                };
        Throwable spoolFailure = null;
        try {
            return captureSelected(
                    lease,
                    patientScope,
                    tables,
                    prepareCapture(patient, available, control, spool),
                    maximumFields,
                    maximumValueBytes,
                    control,
                    probe,
                    store);
        } catch (IOException | RuntimeException | Error failure) {
            spoolFailure = failure;
            throw failure;
        } finally {
            for (var member : spooled.reversed())
                try {
                    store.discardUnpublished(member);
                } catch (IOException cleanup) {
                    if (spoolFailure != null) spoolFailure.addSuppressed(cleanup);
                    else throw cleanup;
                }
        }
    }

    // Cleanup only throws without a primary failure; otherwise its error is suppressed on that
    // failure.
    @SuppressWarnings("java:S1143")
    private CdsExportPatientCaptureDto captureSelected(
            CdsExportLeaseDto lease,
            CdsExportCohortService.Patient patientScope,
            Set<String> tables,
            List<CdsExportNativeSourceReader> selected,
            long maximumFields,
            long maximumValueBytes,
            CdsExportRunControl control,
            Runnable probe,
            CdsExportStagingService store)
            throws IOException {
        int patient = patientScope.patient();
        for (var reader : selected) reader.authorizeReadScope(patient, control);
        control.checkpoint();
        var owned = new ArrayList<CdsExportStagedFileDto>(3);
        boolean complete = false;
        Throwable primary = null;
        try {
            if (tables.contains("clinical_source_catalogue") && snapshots == null)
                throw new IOException("CDS_EXPORT_SOURCE_SNAPSHOT_GUARD_MISSING");
            CdsExportNativeCaptureDto captured;
            try (var held =
                    tables.contains("clinical_source_catalogue")
                            ? snapshots.acquire(control::checkpoint)
                            : io.github.carlos_emr.carlos.demographic.cdsexport.support
                                    .CdsExportSourceReadLock.none()) {
                // No deadline: the read-only snapshot blocks no writer, and a capture that
                // keeps reaching checkpoints is alive however long its chart takes. A worker
                // that stops is ended by the job's stall detector, not by a time budget here.
                captured =
                        read.execute(
                                status -> {
                                    try {
                                        return captureSnapshot(
                                                lease,
                                                patientScope,
                                                tables,
                                                selected,
                                                maximumFields,
                                                control,
                                                probe,
                                                store,
                                                owned,
                                                held,
                                                true);
                                    } catch (IOException failure) {
                                        throw new UncheckedIOException(failure);
                                    } catch (java.sql.SQLException failure) {
                                        throw new UncheckedIOException(
                                                new IOException(
                                                        "CDS_EXPORT_SOURCE_SNAPSHOT_GUARD_FAILED",
                                                        failure));
                                    }
                                });
                held.verify();
            } catch (java.sql.SQLException failed) {
                if (io.github.carlos_emr.carlos.demographic.cdsexport.support
                        .CdsExportDatabaseUnavailableException.lost(failed))
                    throw new SnapshotLostException(failed);
                throw new IOException("CDS_EXPORT_SOURCE_SNAPSHOT_GUARD_FAILED", failed);
            } catch (RuntimeException failed) {
                // Lost inside the snapshot (a statement, the snapshot's own begin or end, or
                // the legacy table's lock): the caller reads the chart again.
                if (io.github.carlos_emr.carlos.demographic.cdsexport.support
                        .CdsExportDatabaseUnavailableException.lost(failed))
                    throw new SnapshotLostException(failed);
                throw failed;
            }
            var receipt =
                    finish(
                            lease,
                            patientScope,
                            selected,
                            captured,
                            maximumFields,
                            maximumValueBytes,
                            control,
                            store,
                            owned);
            complete = true;
            return receipt;
        } catch (UncheckedIOException failure) {
            primary = failure.getCause();
            throw failure.getCause();
        } catch (IOException | RuntimeException | Error failure) {
            primary = failure;
            throw failure;
        } finally {
            if (!complete)
                for (var member : owned.reversed())
                    try {
                        store.discardUnpublished(member);
                    } catch (IOException cleanup) {
                        if (primary != null) primary.addSuppressed(cleanup);
                        else throw cleanup;
                    }
        }
    }

    /**
     * After one chart's snapshot: fresh authorization, the complete read-back proof of its two
     * members, its manifest, and fresh authorization again. Shared by a chart captured alone and
     * each chart of a group captured in one snapshot ({@link #captureGroup}).
     */
    private CdsExportPatientCaptureDto finish(
            CdsExportLeaseDto lease,
            CdsExportCohortService.Patient patientScope,
            List<CdsExportNativeSourceReader> selected,
            CdsExportNativeCaptureDto captured,
            long maximumFields,
            long maximumValueBytes,
            CdsExportRunControl control,
            CdsExportStagingService store,
            List<CdsExportStagedFileDto> owned)
            throws IOException {
        int patient = patientScope.patient();
        Objects.requireNonNull(captured);
        patientScope.require(lease);
        authorize(patient, selected, control);
        control.checkpoint();
        var plan = new TreeMap<String, CdsExportNativeCaptureReader.Table>();
        captured.tables()
                .forEach(
                        (table, scope) ->
                                plan.put(
                                        table,
                                        new CdsExportNativeCaptureReader.Table(
                                                scope.columns(), scope.rows())));
        {
            // The first complete read-back of the new members; the patient's later reads of
            // them replay what it checked (CdsExportVerifiedCaptures).
            CdsExportNativeCaptureReader.Result proof;
            if (captured.tables().containsKey("casemgmt_note")) {
                try (var notes =
                        new CdsExportCapturedNoteScopeValidator(
                                captured.patient(),
                                captured.tables().get("casemgmt_note").noteAccess(),
                                field -> java.io.OutputStream.nullOutputStream())) {
                    proof =
                            read(
                                    store,
                                    captured,
                                    plan,
                                    maximumFields,
                                    maximumValueBytes,
                                    control,
                                    notes);
                    notes.finish();
                }
            } else
                proof =
                        read(
                                store,
                                captured,
                                plan,
                                maximumFields,
                                maximumValueBytes,
                                control,
                                field -> java.io.OutputStream.nullOutputStream());
            if (proof.fields() != captured.fieldCount()
                    || proof.valueBytes() != captured.valueBytes())
                throw new IOException("CDS_EXPORT_CAPTURE_READBACK_INVALID");
        }
        // Streamed to staging, never held as one document: a chart of any number of notes
        // has a manifest.
        var manifest =
                store.stage(
                        "SOURCE_MANIFEST",
                        output -> {
                            // The member's stream stays the staging service's to close.
                            try (var generator =
                                    JSON.getFactory()
                                            .createGenerator(output)
                                            .disable(
                                                    com.fasterxml.jackson.core.JsonGenerator
                                                            .Feature.AUTO_CLOSE_TARGET)) {
                                JSON.writeValue(generator, captured);
                            }
                        });
        owned.add(manifest);
        authorize(patient, selected, control);
        control.checkpoint();
        patientScope.require(lease);
        return new CdsExportPatientCaptureDto(captured, manifest);
    }

    /** What one reader's source held when the snapshot read its schema and counted its rows. */
    private CdsExportCapturedTableDto measure(
            CdsExportNativeSourceReader reader,
            io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto actual,
            int patient, long maximumFields, Runnable probe)
            throws IOException {
        var columns = Set.copyOf(reader.columns());
        String schema =
                new CdsExportSourceSchemaValidator().verify(reader.table(), actual, columns);
        long count = reader.count(patient, probe);
        // A count that is not a count is a failure of the read. No count is too large: the
        // capture streams to staging.
        if (count < 0) throw new IOException("CDS_EXPORT_CAPTURE_COUNT_INVALID");
        reader.requireCapacity(count, maximumFields);
        if (reader.table().equals("demographic") && count != 1)
            throw new IOException("CDS_EXPORT_SELECTED_PATIENT_MISSING");
        var receiptColumns = List.copyOf(reader.receiptColumns());
        verifyReceiptColumns(reader.table(), columns, receiptColumns);
        // Pin the approved rendering for each encounter form independently of the
        // ledger in this capture's manifest. Replaying the manifest never resolves a new reader.
        List<CdsExportCapturedTableDto.ReportRevision> versions = count == 0 ? List.of() :
                reader.formRevisions(patient).stream().map(this::pinRendering).toList();
        var revision = versions.isEmpty() || CdsExportDataSummaryRegistry.ENGINE_REVISIONS.equals(reader.table())
                ? null : versions.getLast();
        return new CdsExportCapturedTableDto(
                columns, count, schema, receiptColumns, reader.noteAccess(), revision, versions);
    }

    private CdsExportCapturedTableDto.ReportRevision pinRendering(CdsExportCapturedTableDto.ReportRevision revision) {
        if (engine == null) return revision;
        try {
            return revision.withRendering(engine.resolve(revision));
        } catch (SecurityException denied) {
            return revision.withRendering(CdsExportCapturedTableDto.ReportRendering.refused(
                    CdsExportDataSummaryOccurrenceService.NOT_AUTHORIZED));
        }
    }

    /**
     * The reader whose schema pass binds one complete schema read to the capture's transaction,
     * or null when the capture does not read the source catalogue. A pass can be open only once
     * per transaction.
     */
    private CdsExportSourceCatalogueReader schemaPass(Set<String> tables) {
        return tables.contains("clinical_source_catalogue")
                        && readers.get("clinical_source_catalogue")
                                instanceof CdsExportSourceCatalogueReader catalogue
                ? catalogue
                : null;
    }

    /**
     * The capture's one read-only snapshot: every reader's schema and count, then every reader's
     * rows streamed to the two staged members.
     *
     * <p>The legacy table that may not be transactional is read under its READ lock, and only
     * while it is read ({@link io.github.carlos_emr.carlos.demographic.cdsexport.support
     * .CdsExportSourceReadLock}): a reader's statement pins the table before it reads it and
     * each reader's turn ends by releasing the pin. The reader of that table itself is counted
     * at its turn to write, not with the others, so that its count and every one of its rows
     * are read under one unbroken pin and agree. The lock therefore lasts as long as reading
     * one table's rows for one patient, never as long as the capture.</p>
     */
    private CdsExportNativeCaptureDto captureSnapshot(
            CdsExportLeaseDto lease,
            CdsExportCohortService.Patient patientScope,
            Set<String> tables,
            List<CdsExportNativeSourceReader> selected,
            long maximumFields,
            CdsExportRunControl control,
            Runnable probe,
            CdsExportStagingService store,
            List<CdsExportStagedFileDto> owned,
            io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceReadLock held,
            boolean ownSchemaPass)
            throws IOException, java.sql.SQLException {
        int patient = patientScope.patient();
        control.captureCheckpoint();
        var started = clock.now();
        var scopes = new TreeMap<String, CdsExportCapturedTableDto>();
        // One complete schema read answers every reader's verification in this transaction; it
        // is read again after the last source read, below. A merged group's capture opens it
        // once around all its charts instead (ownSchemaPass false).
        var schemaPass = ownSchemaPass ? schemaPass(tables) : null;
        if (schemaPass != null) schemaPass.openSchemaPass(control.schemaProbes());
        for (var reader : selected) {
            control.captureCheckpoint();
            if (reader.table()
                    .equals(
                            io.github.carlos_emr.carlos.demographic.cdsexport.support
                                    .CdsExportSourceReadLock.TABLE)) continue;
            scopes.put(reader.table(), measure(reader, reader.schema(), patient, maximumFields, probe));
            held.release();
        }
        var result = new CdsExportNativeCaptureComposer.Result[1];
        var index = new CdsExportStagedFileDto[1];
        var values =
                store.stage(
                        "SOURCE_VALUES",
                        valueOutput -> {
                            index[0] =
                                    store.stage(
                                            "SOURCE_INDEX",
                                            indexOutput ->
                                                    result[0] =
                                                            new CdsExportNativeCaptureComposer()
                                                                    .compose(
                                                                            valueOutput,
                                                                            indexOutput,
                                                                            tables,
                                                                            control
                                                                                    ::captureCheckpoint,
                                                                            writer -> {
                                                                                try {
                                                                                    write(
                                                                                            selected,
                                                                                            scopes,
                                                                                            patient,
                                                                                            maximumFields,
                                                                                            probe,
                                                                                            writer,
                                                                                            held);
                                                                                } catch (
                                                                                        java.sql
                                                                                                        .SQLException
                                                                                                failure) {
                                                                                    throw new IOException(
                                                                                            "CDS_EXPORT_SOURCE_SNAPSHOT_GUARD_FAILED",
                                                                                            failure);
                                                                                }
                                                                            }));
                            owned.add(index[0]);
                        });
        owned.add(values);
        control.captureCheckpoint();
        if (schemaPass != null) schemaPass.verifySchemaPass();
        return new CdsExportNativeCaptureDto(
                2,
                lease.runId(),
                lease.epoch(),
                patient,
                patientScope.cohortSha256(),
                started,
                clock.now(),
                scopes,
                result[0].fields(),
                result[0].valueBytes(),
                values,
                index[0]);
    }

    private void write(
            List<CdsExportNativeSourceReader> selected,
            Map<String, CdsExportCapturedTableDto> scopes,
            int patient,
            long maximumFields,
            Runnable probe,
            CdsExportNativeCaptureComposer.Writer writer,
            io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceReadLock held)
            throws IOException, java.sql.SQLException {
        for (var reader : selected) {
            var scope = scopes.get(reader.table());
            if (scope == null) {
                // The legacy table's own reader: pinned from its count to its last row.
                held.pin();
                var actual = reader.schema();
                if (reader instanceof CdsExportDataSummarySourceReader summary)
                    reader = summary.forColumns(
                            actual.columns().stream().map(c -> c.name()).collect(java.util.stream.Collectors.toSet()));
                scope = measure(reader, actual, patient, maximumFields, probe);
                scopes.put(reader.table(), scope);
            }
            writer.beginTable(reader.table(), scope.columns(), scope.rows());
            reader.capture(patient, writer, probe);
            writer.endTable();
            held.release();
        }
    }

    /**
     * Restores a captured generation for mapping using its protected manifest and current cohort
     * patient capability. Clinical rows are never queried here. The caller supplies the independently
     * required table recipe; a manifest cannot shrink it. Mapper sinks stay private until this read,
     * field-level clinical reconciliation and finished-output validation all complete successfully.
     */
    public CdsExportNativeCaptureDto scan(
            CdsExportLeaseDto lease,
            CdsExportCohortService.Patient patientScope,
            Set<String> requiredTables,
            CdsExportStagedFileDto manifest,
            long maximumFields,
            long maximumValueBytes,
            CdsExportRunControl control,
            CdsExportNativeCaptureReader.Fields fields)
            throws IOException {
        Objects.requireNonNull(lease);
        Objects.requireNonNull(patientScope);
        Objects.requireNonNull(manifest);
        Objects.requireNonNull(control);
        Objects.requireNonNull(fields);
        patientScope.require(lease);
        if (TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("CDS_EXPORT_AMBIENT_TRANSACTION_REFUSED");
        var tables = Set.copyOf(requiredTables);
        if (tables.isEmpty()
                || tables.size() > 256
                || !readers.keySet().containsAll(tables)
                || maximumFields < 1
                || maximumValueBytes < 1) {
            throw new IllegalArgumentException("CDS_EXPORT_CAPTURE_SCOPE_INVALID");
        }
        if (!manifest.purpose().equals("SOURCE_MANIFEST") || manifest.plaintextBytes() < 1)
            throw new IOException("CDS_EXPORT_CAPTURE_MANIFEST_INVALID");
        var selected = selected(lease, tables);
        authorize(patientScope.patient(), selected, control);
        control.checkpoint();
        if (lease.document().protocol() != 2 || lease.document().storage() == null)
            throw new IOException("CDS_EXPORT_STORAGE_BINDING_REQUIRED");
        var store =
                stores.openExisting(
                        lease.runId(),
                        lease.epoch(),
                        lease.document().storage(),
                        control::checkpoint);
        var verified = control.verifiedCaptures(patientScope.patient());
        CdsExportNativeCaptureDto captured =
                verified == null ? null : verified.manifest(manifest, CdsExportNativeCaptureDto.class);
        if (captured == null) {
            try (var input = store.open(manifest);
                    var parser =
                            JSON.getFactory()
                                    .createParser(input)
                                    .disable(
                                            com.fasterxml.jackson.core.JsonParser.Feature
                                                    .AUTO_CLOSE_SOURCE)) {
                captured = JSON.readValue(parser, CdsExportNativeCaptureDto.class);
                // One document and nothing after it, read to the member's end.
                if (parser.nextToken() != null || input.read() != -1)
                    throw new IOException("CDS_EXPORT_CAPTURE_MANIFEST_INVALID");
            }
            // Read to its end, so its authenticated digest was checked: the same member is the
            // same manifest for the rest of this patient. Every check below still runs.
            if (verified != null) verified.manifest(manifest, captured);
        }
        if (!captured.runId().equals(lease.runId())
                || captured.epoch() != lease.epoch()
                || captured.patient() != patientScope.patient()
                || !captured.cohortSha256().equals(patientScope.cohortSha256())
                || !captured.tables().keySet().equals(tables)
                || captured.fieldCount() > maximumFields
                || captured.valueBytes() > maximumValueBytes) {
            throw new IOException("CDS_EXPORT_CAPTURE_SCOPE_MISMATCH");
        }
        // The manifest's tables checked against the installed readers' contracts: a pure function
        // of this manifest and the job's readers, so checked once per member in the session.
        var plan = verified == null ? null : verified.plan(manifest, tables);
        if (plan == null) {
            var checked = new TreeMap<String, CdsExportNativeCaptureReader.Table>();
            for (var reader : selected) {
                var table = captured.tables().get(reader.table());
                if (reader instanceof CdsExportDataSummarySourceReader summary)
                    reader = summary.forColumns(table.columns());
                if (!reader.columns().equals(table.columns())
                        || !new CdsExportSourceSchemaValidator()
                                .acceptedSha256(reader.table(), reader.columns())
                                .contains(table.schemaSha256()))
                    throw new IOException("CDS_EXPORT_CAPTURE_SCHEMA_MISMATCH");
                verifyReceiptColumns(reader.table(), table.columns(), table.receiptColumns());
                checked.put(
                        reader.table(),
                        new CdsExportNativeCaptureReader.Table(table.columns(), table.rows()));
            }
            plan = Map.copyOf(checked);
            if (verified != null) verified.plan(manifest, tables, plan);
        }
        authorizeCapturedNotes(captured, control);
        {
            CdsExportNativeCaptureReader.Result proof;
            if (captured.tables().containsKey("casemgmt_note")) {
                try (var notes =
                        new CdsExportCapturedNoteScopeValidator(
                                captured.patient(),
                                captured.tables().get("casemgmt_note").noteAccess(),
                                fields)) {
                    proof =
                            read(
                                    store,
                                    captured,
                                    plan,
                                    maximumFields,
                                    maximumValueBytes,
                                    control,
                                    notes);
                    notes.finish();
                }
            } else
                proof =
                        read(
                                store,
                                captured,
                                plan,
                                maximumFields,
                                maximumValueBytes,
                                control,
                                fields);
            if (proof.fields() != captured.fieldCount()
                    || proof.valueBytes() != captured.valueBytes()) {
                throw new IOException("CDS_EXPORT_CAPTURE_READBACK_INVALID");
            }
        }
        patientScope.require(lease);
        authorize(patientScope.patient(), selected, control);
        authorizeCapturedNotes(captured, control);
        control.checkpoint();
        return captured;
    }

    /**
     * One complete read of a capture's members into {@code fields}. Within the patient's session
     * a read of members this worker already read back and checked replays that read
     * ({@link CdsExportVerifiedCaptures}): from memory when the capture fits the session's heap
     * budget, otherwise from the stored replay member the first complete read wrote ({@link
     * CdsExportCaptureReplay}). Otherwise the members are opened, decrypted and checked in full,
     * and a read that passes every check is kept, in one of those two forms, for the patient's
     * later reads.
     */
    private static CdsExportNativeCaptureReader.Result read(
            CdsExportStagingService store,
            CdsExportNativeCaptureDto captured,
            Map<String, CdsExportNativeCaptureReader.Table> plan,
            long maximumFields,
            long maximumValueBytes,
            CdsExportRunControl control,
            CdsExportNativeCaptureReader.Fields fields)
            throws IOException {
        var verified = control.verifiedCaptures(captured.patient());
        if (verified != null) {
            var replayed =
                    verified.replay(
                            captured.values(),
                            captured.index(),
                            plan,
                            maximumFields,
                            maximumValueBytes,
                            control::checkpoint,
                            fields);
            if (replayed != null) return replayed;
            var stored = verified.stored(captured.values(), captured.index(), plan);
            if (stored != null)
                try (var replay =
                                new java.io.BufferedInputStream(
                                        store.open(stored.member()), REPLAY_BUFFER);
                        var values = store.open(captured.values())) {
                    return CdsExportCaptureReplay.read(
                            replay,
                            values,
                            stored.result(),
                            maximumFields,
                            maximumValueBytes,
                            control::checkpoint,
                            fields);
                }
        }
        var recording =
                verified == null
                        ? null
                        : verified.record(captured.values(), captured.index(), plan);
        if (recording == null
                && verified != null
                && verified.storable(captured.values(), captured.index()))
            return readAndStore(
                    store, captured, plan, maximumFields, maximumValueBytes, control, fields,
                    verified);
        try (var values = store.open(captured.values());
                var index = store.open(captured.index())) {
            var result =
                    new CdsExportNativeCaptureReader()
                            .scan(
                                    values,
                                    index,
                                    plan,
                                    maximumFields,
                                    maximumValueBytes,
                                    control::checkpoint,
                                    recording == null ? fields : recording.tee(fields));
            if (recording != null) {
                verified.keep(recording, result);
                recording = null;
            }
            return result;
        } finally {
            // A read that failed keeps nothing.
            if (recording != null) recording.discard();
        }
    }

    private static final int REPLAY_BUFFER = 65_536;

    /**
     * The complete read of a capture too large to replay from memory: it runs every check of any
     * complete read and, as it goes, writes the verified fields to a staged replay member. The
     * member is kept for the patient's later reads only when the read passed every check; a read
     * that fails leaves none behind.
     */
    private static CdsExportNativeCaptureReader.Result readAndStore(
            CdsExportStagingService store,
            CdsExportNativeCaptureDto captured,
            Map<String, CdsExportNativeCaptureReader.Table> plan,
            long maximumFields,
            long maximumValueBytes,
            CdsExportRunControl control,
            CdsExportNativeCaptureReader.Fields fields,
            CdsExportVerifiedCaptures verified)
            throws IOException {
        var result = new CdsExportNativeCaptureReader.Result[1];
        boolean[] complete = new boolean[1];
        // Staging removes the member itself when the read inside it throws.
        var member =
                store.stage(
                        CdsExportCaptureReplay.PURPOSE,
                        output -> {
                            var writer =
                                    new CdsExportCaptureReplay.Writer(
                                            new java.io.BufferedOutputStream(
                                                    output, REPLAY_BUFFER));
                            try (var values = store.open(captured.values());
                                    var index = store.open(captured.index())) {
                                result[0] =
                                        new CdsExportNativeCaptureReader()
                                                .scan(
                                                        values,
                                                        index,
                                                        plan,
                                                        maximumFields,
                                                        maximumValueBytes,
                                                        control::checkpoint,
                                                        writer.tee(fields));
                            }
                            complete[0] = writer.finish(result[0]);
                        });
        if (!complete[0]
                || !verified.store(
                        captured.values(),
                        captured.index(),
                        plan,
                        member,
                        result[0],
                        () -> store.discardUnpublished(member))) store.discardUnpublished(member);
        return result[0];
    }

    /** The existing receipt's SELECT * omits this specific reviewed virtual/invisible derived key. */
    private static void verifyReceiptColumns(
            String table,
            Set<String> captured,
            List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column>
                    recipe)
            throws IOException {
        if (recipe.isEmpty()) return; // Legacy/partial captures remain explicitly unverifiable.
        var expected = new java.util.HashSet<>(captured);
        if (table.equals("demographicExt")) expected.remove("dashboard_single_value_key");
        // This epoch is captured but explicitly absent from the importer's sealed file recipe.
        if (table.equals("cds_import_file")) expected.remove("verified_epoch");
        var actual =
                recipe.stream()
                        .map(
                                io.github.carlos_emr.carlos.demographic.cds.contract
                                                .CdsNativeRowDigest.Column
                                        ::name)
                        .toList();
        if (actual.size() != expected.size() || !Set.copyOf(actual).equals(expected)) {
            throw new IOException("CDS_EXPORT_CAPTURE_RECEIPT_RECIPE_INVALID");
        }
    }

    private List<CdsExportNativeSourceReader> selected(
            CdsExportLeaseDto lease, Set<String> tables) {
        return selected(lease.document().command(), tables);
    }

    private List<CdsExportNativeSourceReader> selected(
            io.github.carlos_emr.carlos.demographic.cdsexport.command.CdsExportCommand command,
            Set<String> tables) {
        return tables.stream()
                .sorted()
                .map(
                        table -> {
                            var registered = readers.get(table);
                            if (registered == null)
                                throw new IllegalStateException("CDS_EXPORT_CAPTURE_SCOPE_INVALID");
                            var reader = registered.forRequest(command);
                            if (reader == null
                                    || !table.equals(reader.table())
                                    || reader.categories().isEmpty()
                                    || !command.categories().containsAll(reader.categories())
                                    || !tables.containsAll(reader.requiredTables())) {
                                throw new IllegalStateException("CDS_EXPORT_CAPTURE_SCOPE_INVALID");
                            }
                            return reader;
                        })
                .toList();
    }

    /** Fresh access check for processing captured source/files, without rereading mutable clinical values. */
    public void authorizeSources(
            CdsExportLeaseDto lease,
            CdsExportCohortService.Patient patient,
            Set<String> requiredTables,
            CdsExportRunControl control) {
        patient.require(lease);
        authorizeScope(lease.document().command(), patient.patient(), requiredTables, control);
    }

    /**
     * Authorization only for a separately authenticated retained-artifact scope. This neither
     * reads payload values nor mints a capture ticket or an executing lease for a READY job.
     */
    public void authorizeScope(
            io.github.carlos_emr.carlos.demographic.cdsexport.command.CdsExportCommand command,
            int patient,
            Set<String> requiredTables,
            CdsExportRunControl control) {
        Objects.requireNonNull(command);
        Objects.requireNonNull(control);
        var tables = Set.copyOf(requiredTables);
        if (TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("CDS_EXPORT_AMBIENT_TRANSACTION_REFUSED");
        if (patient < 1
                || tables.isEmpty()
                || tables.size() > 256
                || !readers.keySet().containsAll(tables)) {
            throw new IllegalArgumentException("CDS_EXPORT_CAPTURE_SCOPE_INVALID");
        }
        authorize(patient, selected(command, tables), control);
        control.checkpoint();
    }

    /** Rechecks the exact verified generation after a caller's last buffered-row callback. */
    public void authorizeCapturedSources(
            CdsExportLeaseDto lease,
            CdsExportCohortService.Patient patient,
            Set<String> requiredTables,
            CdsExportNativeCaptureDto captured,
            CdsExportRunControl control) {
        patient.require(lease);
        if (captured == null
                || !captured.runId().equals(lease.runId())
                || captured.epoch() != lease.epoch()
                || captured.patient() != patient.patient()
                || !captured.cohortSha256().equals(patient.cohortSha256())
                || !captured.tables().keySet().equals(requiredTables))
            throw new IllegalArgumentException("CDS_EXPORT_CAPTURE_SCOPE_MISMATCH");
        authorizeSources(lease, patient, requiredTables, control);
        authorizeCapturedNotes(captured, control);
        control.checkpoint();
    }

    private static void authorizeCapturedNotes(
            CdsExportNativeCaptureDto captured, CdsExportRunControl control) {
        if (TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("CDS_EXPORT_AUTHORIZATION_INSIDE_CAPTURE_REFUSED");
        var notes = captured.tables().get("casemgmt_note");
        if (notes != null)
            for (var scope : notes.noteAccess()) {
                control.checkpoint();
                control.authorizeNote(
                        io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory
                                .CLINICAL_NOTES,
                        scope);
            }
    }

    private static List<CdsExportNativeSourceReader> prepareCapture(
            int patient,
            List<CdsExportNativeSourceReader> available,
            CdsExportRunControl control,
            CdsExportNativeSourceReader.Spool spool)
            throws IOException {
        var result = new ArrayList<CdsExportNativeSourceReader>();
        for (var reader : available) {
            control.checkpoint();
            var prepared = reader.forCapture(patient, control, spool);
            if (prepared == null
                    || !reader.table().equals(prepared.table())
                    || !reader.columns().equals(prepared.columns())
                    || !reader.categories().equals(prepared.categories())
                    || !reader.requiredTables().equals(prepared.requiredTables())
                    || reader.requiresSensitiveLaboratoryRead()
                            != prepared.requiresSensitiveLaboratoryRead())
                throw new IOException("CDS_EXPORT_CAPTURE_PREPARED_SCOPE_INVALID");
            result.add(prepared);
        }
        return List.copyOf(result);
    }

    private static void authorize(
            int patient, List<CdsExportNativeSourceReader> readers, CdsExportRunControl control) {
        authorizeCategories(patient, readers, control);
        for (var reader : readers) reader.authorizeReadScope(patient, control);
    }

    private static void authorizeCategories(
            int patient, List<CdsExportNativeSourceReader> readers, CdsExportRunControl control) {
        control.authorizePatient(patient);
        var required =
                new java.util.EnumMap<
                        io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory, Boolean>(
                        io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory.class);
        for (var reader : readers)
            for (var category : reader.categories())
                required.merge(
                        category,
                        category
                                        == io.github.carlos_emr.carlos.demographic.cds.contract
                                                .CdsCategory.LABORATORY_RESULTS
                                && reader.requiresSensitiveLaboratoryRead(),
                        Boolean::logicalOr);
        required.forEach(
                (category, sensitive) -> control.authorizeCategory(patient, category, sensitive));
    }
}
