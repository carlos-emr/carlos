/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsLogicalProfile;
import io.github.carlos_emr.carlos.demographic.cdsexport.command.CdsExportCommand;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportActorDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportJobDocumentDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportLeaseDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportSelectionDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportStagedFileDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportStorageBindingDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportRunControl;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.crypto.spec.SecretKeySpec;

@Tag("unit")
@Tag("cds-export")
class CdsExportCohortServiceUnitTest {
    @TempDir Path root;
    private final String run = UUID.randomUUID().toString();
    private CdsExportLedgerService ledger;
    private CdsExportCohortService cohorts;
    private CdsExportStagingService store;
    private CdsExportLeaseDto lease;
    private final CdsExportRunControl control =
            new CdsExportRunControl() {
                @Override
                public void checkpoint() {}

                @Override
                public void captureCheckpoint() {
                    throw new AssertionError(
                            "Cohort verification cannot open a source transaction");
                }

                @Override
                public void authorizePatient(int patient) {}

                @Override
                public void authorizeCategory(
                        int patient, CdsCategory category, boolean sensitive) {}
            };

    @BeforeEach
    void prepare() throws Exception {
        Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("rwx------"));
        ledger = mock(CdsExportLedgerService.class);
        lease = lease(CdsExportCommand.Selection.SELECTED_PATIENTS, List.of(), List.of(27, 28));
        store =
                new CdsExportStagingService(
                        root,
                        run,
                        1,
                        new SecretKeySpec(new byte[32], "AES"),
                        0,
                        () -> {});
        var factory =
                new CdsExportStagingFactory(new Properties(), ledger) {
                    @Override
                    public CdsExportStagingService openExisting(
                            String id,
                            long epoch,
                            CdsExportStorageBindingDto binding,
                            Runnable probe) {
                        assertThat(id).isEqualTo(run);
                        assertThat(epoch).isEqualTo(1);
                        return store;
                    }
                };
        cohorts = new CdsExportCohortService(factory, ledger);
    }

    @Test
    void shouldPreservePhysicalPhysicianText_forStandaloneAndMergedCohortRows() throws Exception {
        for (String value : List.of("P".repeat(250), "😀".repeat(250), "\t".repeat(250))) {
            String physical = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(
                    new io.github.carlos_emr.carlos.commn.dto.CdsExportSelectionRowDto(27, value));
            var selected = selection(physical + "\n" + row(28, null), 2);
            var sealed = cohorts.prepare(lease, selected, control);
            when(ledger.cohort(lease)).thenReturn(sealed.member());
            try (var cursor = cohorts.open(sealed, control)) {
                assertThat(cursor.next().selection().physicianNo()).isEqualTo(value);
                assertThat(cursor.next().patient()).isEqualTo(28);
                assertThat(cursor.next()).isNull();
                assertThat(cursor.complete()).isTrue();
            }
            var group = new io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportMergeGroupDto(
                    27, value, List.of(28), List.of(27), List.of(1), List.of());
            assertThat(group.physicianNo()).isEqualTo(value);
        }
    }

    @Test
    void shouldIssueOnlyTheExactSealedPatientSequence_andExpireEachScopeOnAdvanceOrClose()
            throws Exception {
        var selected = selection(row(27, "100") + row(28, null), 2);
        var sealed = cohorts.prepare(lease, selected, control);
        when(ledger.cohort(lease)).thenReturn(sealed.member());
        assertThat(sealed.patients()).isEqualTo(2);
        assertThat(sealed.toString()).doesNotContain("27");
        try (var cursor = cohorts.open(sealed, control)) {
            var first = cursor.next();
            first.require(lease);
            assertThat(first.patient()).isEqualTo(27);
            assertThat(first.selection().physicianNo()).isEqualTo("100");
            assertThat(first.cohortSha256()).isEqualTo(sealed.member().plaintextSha256());
            var second = cursor.next();
            second.require(lease);
            assertThat(second.patient()).isEqualTo(28);
            assertThatThrownBy(() -> first.require(lease))
                    .hasMessage("CDS_EXPORT_PATIENT_SCOPE_EXPIRED");
            assertThat(cursor.next()).isNull();
            assertThat(cursor.complete()).isTrue();
            assertThatThrownBy(() -> second.require(lease))
                    .hasMessage("CDS_EXPORT_PATIENT_SCOPE_EXPIRED");
        }
        try (var restored = cohorts.open(lease, control)) {
            assertThat(restored.next().patient()).isEqualTo(27);
            assertThat(restored.next().patient()).isEqualTo(28);
            assertThat(restored.next()).isNull();
            assertThat(restored.complete()).isTrue();
        }
    }

    @Test
    void shouldNeverTreatAPartialClosedCursor_asACompleteSelection() throws Exception {
        var sealed = cohorts.prepare(lease, selection(row(27, "100") + row(28, "100"), 2), control);
        when(ledger.cohort(lease)).thenReturn(sealed.member());
        var cursor = cohorts.open(sealed, control);
        var patient = cursor.next();
        cursor.close();
        assertThat(cursor.complete()).isFalse();
        assertThatThrownBy(() -> patient.require(lease))
                .hasMessage("CDS_EXPORT_PATIENT_SCOPE_EXPIRED");
        assertThatThrownBy(cursor::next).hasMessage("CDS_EXPORT_COHORT_CURSOR_CLOSED");
    }

    @Test
    void shouldRejectMissingDuplicateUnorderedExtraAndSubstitutedPatients_beforeIssuingAnyScope()
            throws Exception {
        for (String body :
                List.of(
                        row(27, null),
                        row(27, null) + row(27, null),
                        row(28, null) + row(27, null),
                        row(27, null) + row(29, null),
                        row(27, null) + row(28, null) + row(29, null))) {
            var file = selection(body, 2);
            long before = files();
            assertThatThrownBy(() -> cohorts.prepare(lease, file, control))
                    .hasMessage("CDS_EXPORT_COHORT_INVENTORY_INVALID");
            assertThat(files()).isEqualTo(before);
        }
    }

    @Test
    void shouldRejectMalformedJsonAndCoercions_insteadOfNormalizingTheSelection() throws Exception {
        for (String bad :
                List.of(
                        "{\"demographicNo\":\"27\",\"physicianNo\":null}\n",
                        "{\"demographicNo\":27.0,\"physicianNo\":null}\n",
                        "{\"demographicNo\":null,\"physicianNo\":null}\n",
                        "{\"demographicNo\":27,\"physicianNo\":27}\n",
                        "{\"demographicNo\":27}\n",
                        "{\"demographicNo\":27,\"physicianNo\":null,\"extra\":true}\n",
                        "{\"demographicNo\":27,\"demographicNo\":27,\"physicianNo\":null}\n",
                        "{\"demographicNo\":27,\"physicianNo\":\"\\ud800\"}\n",
                        row(27, null).stripTrailing(),
                        "\n",
                        "{} {}\n")) {
            var file = selection(bad + row(28, null), 2);
            long before = files();
            assertThatThrownBy(() -> cohorts.prepare(lease, file, control))
                    .isInstanceOf(IOException.class);
            assertThat(files()).isEqualTo(before);
        }
    }

    @Test
    void shouldBindRosterMembership_toTheRequestedPhysiciansWithoutUsingCurrentRosterDiscovery()
            throws Exception {
        lease = lease(CdsExportCommand.Selection.PHYSICIAN_ROSTER, List.of("100"), List.of());
        var valid = cohorts.prepare(lease, selection(row(27, "100") + row(28, "100"), 2), control);
        when(ledger.cohort(lease)).thenReturn(valid.member());
        try (var cursor = cohorts.open(lease, control)) {
            assertThat(cursor.next().patient()).isEqualTo(27);
            assertThat(cursor.next().patient()).isEqualTo(28);
            assertThat(cursor.next()).isNull();
            assertThat(cursor.complete()).isTrue();
        }
        for (String provider : new String[] {null, "", "200"}) {
            var wrong = selection(row(27, provider), 1);
            assertThatThrownBy(() -> cohorts.prepare(lease, wrong, control))
                    .hasMessage("CDS_EXPORT_COHORT_INVENTORY_INVALID");
        }
    }

    @Test
    void shouldRefuseAnUncommittedOrSubstitutedManifestPointer_forCohortServiceContract() throws Exception {
        var sealed = cohorts.prepare(lease, selection(row(27, null) + row(28, null), 2), control);
        when(ledger.cohort(lease))
                .thenThrow(new IllegalStateException("CDS_EXPORT_SELECTION_NOT_SEALED"));
        assertThatThrownBy(() -> cohorts.open(sealed, control))
                .hasMessage("CDS_EXPORT_SELECTION_NOT_SEALED");
        org.mockito.Mockito.doReturn(
                        new CdsExportStagedFileDto(
                                "b".repeat(64), "COHORT_MANIFEST", "c".repeat(64), 1))
                .when(ledger)
                .cohort(lease);
        assertThatThrownBy(() -> cohorts.open(sealed, control))
                .hasMessage("CDS_EXPORT_COHORT_INVENTORY_INVALID");
    }

    @Test
    void shouldRefuseScopes_fromAnotherAttemptAndForeignThreadUse() throws Exception {
        var sealed = cohorts.prepare(lease, selection(row(27, null) + row(28, null), 2), control);
        when(ledger.cohort(lease)).thenReturn(sealed.member());
        try (var cursor = cohorts.open(sealed, control)) {
            var patient = cursor.next();
            assertThatThrownBy(
                            () ->
                                    patient.require(
                                            new CdsExportLeaseDto(
                                                    run, 2, lease.token(), lease.document())))
                    .hasMessage("CDS_EXPORT_COHORT_SCOPE_MISMATCH");
            var failure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
            var thread =
                    new Thread(
                            () -> {
                                try {
                                    cursor.next();
                                } catch (Throwable rejected) {
                                    failure.set(rejected);
                                }
                            });
            thread.start();
            thread.join();
            assertThat(failure.get()).hasMessage("CDS_EXPORT_COHORT_CURSOR_CLOSED");
            assertThatThrownBy(() -> patient.require(lease))
                    .hasMessage("CDS_EXPORT_PATIENT_SCOPE_EXPIRED");
            assertThat(cursor.complete()).isFalse();
        }
    }

    @Test
    void shouldAuthenticateTheWholeInventory_beforePreparingASeal() throws Exception {
        var selected = selection(row(27, null) + row(28, null), 2);
        Path path = root.resolve(selected.inventory().memberId() + ".stage");
        byte[] bytes = Files.readAllBytes(path);
        Files.write(path, java.util.Arrays.copyOf(bytes, bytes.length - 1));
        long before = files();
        assertThatThrownBy(() -> cohorts.prepare(lease, selected, control))
                .hasMessage("CDS_EXPORT_STAGED_TRUNCATED");
        assertThat(files()).isEqualTo(before);
    }

    @Test
    void shouldRejectEmptySelectionAndInvalidReadBounds_insteadOfInventingASelectionInstant()
            throws Exception {
        var empty = selection("", 0);
        assertThatThrownBy(() -> cohorts.prepare(lease, empty, control))
                .hasMessage("CDS_EXPORT_NO_PATIENTS_SELECTED");
        var start = Instant.parse("2026-11-05T10:00:00Z");
        assertThatThrownBy(
                        () ->
                                new CdsExportSelectionDto(
                                        start, start.minusSeconds(1), 1, empty.inventory()))
                .hasMessage("CDS_EXPORT_SELECTION_RECEIPT_INVALID");
        assertThatThrownBy(
                        () ->
                                new CdsExportSelectionDto(
                                        start, start.plusNanos(1), 1, empty.inventory()))
                .hasMessage("CDS_EXPORT_SELECTION_RECEIPT_INVALID");
    }

    @Test
    void shouldIssueOneScopePerPatientFile_withAMergedGroupOpenedOnItsHead() throws Exception {
        lease =
                lease(
                        CdsExportCommand.Selection.SELECTED_PATIENTS,
                        List.of(),
                        List.of(5, 34, 40, 56));
        // 34 and 56 are merged into 12, which the job did not name; 5 and 40 are alone.
        var selected =
                grouped(
                        row(5, "100") + row(34, null) + row(40, "100") + row(56, "200"),
                        4,
                        group(12, "300", List.of(34, 56), List.of(34, 56), List.of(7, 9)),
                        3);
        var sealed = cohorts.prepare(lease, selected, control);
        assertThat(sealed.patients()).isEqualTo(3);
        when(ledger.cohort(lease)).thenReturn(sealed.member());
        try (var cursor = cohorts.open(sealed, control)) {
            var first = cursor.next();
            assertThat(first.patient()).isEqualTo(5);
            assertThat(first.group()).isNull();
            assertThat(first.members()).isEmpty();
            var head = cursor.next();
            head.require(lease);
            assertThat(head.patient()).isEqualTo(12);
            assertThat(head.head()).isEqualTo(12);
            assertThat(head.selection().physicianNo()).isEqualTo("300");
            assertThat(head.members()).containsExactly(34, 56);
            assertThat(head.group().selected()).containsExactly(34, 56);
            assertThat(head.group().links()).containsExactly(7, 9);
            var merged = head.member(56);
            merged.require(lease);
            assertThat(merged.patient()).isEqualTo(56);
            assertThat(merged.head()).isEqualTo(12);
            assertThat(merged.selection().physicianNo()).isNull();
            assertThat(merged.cohortSha256()).isEqualTo(sealed.member().plaintextSha256());
            assertThatThrownBy(() -> head.member(40))
                    .hasMessage("CDS_EXPORT_PATIENT_SCOPE_INVALID");
            var last = cursor.next();
            assertThat(last.patient()).isEqualTo(40);
            // A merged chart's scope expires with its head's.
            assertThatThrownBy(() -> merged.require(lease))
                    .hasMessage("CDS_EXPORT_PATIENT_SCOPE_EXPIRED");
            assertThat(cursor.next()).isNull();
            assertThat(cursor.complete()).isTrue();
        }
        var heads = new java.util.ArrayList<Integer>();
        var members = new java.util.ArrayList<List<Integer>>();
        assertThat(
                        cohorts.readRetained(
                                store,
                                run,
                                1,
                                lease.document(),
                                sealed.member(),
                                3,
                                () -> {},
                                (CdsExportCohortService.RetainedFiles)
                                        (patient, others) -> {
                                            heads.add(patient.demographicNo());
                                            members.add(others);
                                        }))
                .isEqualTo(3);
        assertThat(heads).containsExactly(5, 12, 40);
        assertThat(members).containsExactly(List.of(), List.of(34, 56), List.of());
    }

    @Test
    void shouldRefuseAGroupPlanThatDisagreesWithItsSelection_beforeIssuingAnyScope()
            throws Exception {
        lease = lease(CdsExportCommand.Selection.SELECTED_PATIENTS, List.of(), List.of(5, 34));
        String rows = row(5, null) + row(34, null);
        for (var plan :
                List.of(
                        // A selected chart of the group the selection does not hold.
                        List.of(group(12, null, List.of(33), List.of(33), List.of(1))),
                        // A chart in two groups.
                        List.of(
                                group(5, null, List.of(34), List.of(5), List.of(1)),
                                group(12, null, List.of(34), List.of(34), List.of(2))),
                        // A selected chart of the group the plan does not name as selected.
                        List.of(group(5, null, List.of(34), List.of(34), List.of(1))))) {
            var selected = grouped(rows, 2, String.join("", plan), plan.size());
            long before = files();
            assertThatThrownBy(() -> cohorts.prepare(lease, selected, control))
                    .isInstanceOf(IOException.class);
            assertThat(files()).isEqualTo(before);
        }
        // Heads out of order.
        var unordered =
                grouped(
                        rows,
                        2,
                        group(34, null, List.of(), List.of(34), List.of(2))
                                + group(5, null, List.of(), List.of(5), List.of(1)),
                        2);
        assertThatThrownBy(() -> cohorts.prepare(lease, unordered, control))
                .hasMessage("CDS_EXPORT_COHORT_INVENTORY_INVALID");
    }

    private CdsExportSelectionDto grouped(String body, long count, String groups, long files)
            throws IOException {
        var file =
                store.stage(
                        "PATIENT_SELECTION",
                        output -> output.write(body.getBytes(StandardCharsets.UTF_8)));
        var plan =
                store.stage(
                        "COHORT_GROUPS",
                        output -> output.write(groups.getBytes(StandardCharsets.UTF_8)));
        var now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return new CdsExportSelectionDto(now, now, count, file, files, plan);
    }

    private static String group(
            int head, String physician, List<Integer> members, List<Integer> selected, List<Integer> links) {
        return "{\"head\":"
                + head
                + ",\"physicianNo\":"
                + (physician == null ? "null" : "\"" + physician + "\"")
                + ",\"members\":"
                + members
                + ",\"selected\":"
                + selected
                + ",\"links\":"
                + links
                + ",\"shape\":[]}\n";
    }

    private CdsExportSelectionDto selection(String body, long count) throws IOException {
        var file =
                store.stage(
                        "PATIENT_SELECTION",
                        output -> output.write(body.getBytes(StandardCharsets.UTF_8)));
        var now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return new CdsExportSelectionDto(now, now, count, file);
    }

    private long files() throws IOException {
        try (var files = Files.list(root)) {
            return files.count();
        }
    }

    private static String row(int patient, String provider) {
        return "{\"demographicNo\":"
                + patient
                + ",\"physicianNo\":"
                + (provider == null ? "null" : "\"" + provider + "\"")
                + "}\n";
    }

    private CdsExportLeaseDto lease(
            CdsExportCommand.Selection selection, List<String> physicians, List<Integer> patients) {
        var command =
                new CdsExportCommand(
                        "cohort-proof",
                        "999998",
                        null,
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        selection,
                        physicians,
                        patients,
                        Set.of(CdsCategory.DEMOGRAPHICS),
                        "receiver",
                        "audit");
        return new CdsExportLeaseDto(
                run,
                1,
                UUID.randomUUID().toString(),
                new CdsExportJobDocumentDto(
                        2,
                        new CdsExportActorDto("agent", "999998", null, null),
                        command,
                        "a".repeat(64),
                        "sender",
                        "b".repeat(64),
                        "c".repeat(64),
                        new CdsExportStorageBindingDto("primary", "primary", "d".repeat(64))));
    }

    @Test
    void shouldReadRetainedPatientIds_withoutRevivingAnExecutionLeaseOrCaptureCapability()
            throws Exception {
        var sealed = cohorts.prepare(lease, selection(row(27, "100") + row(28, null), 2), control);
        var ids = new java.util.ArrayList<Integer>();
        assertThat(
                        cohorts.readRetained(
                                store,
                                run,
                                1,
                                lease.document(),
                                sealed.member(),
                                2,
                                () -> {},
                                patient -> ids.add(patient.demographicNo())))
                .isEqualTo(2);
        assertThat(ids).containsExactly(27, 28);
        org.mockito.Mockito.verifyNoInteractions(ledger);
    }

    @Test
    void shouldRefuseAnotherRetainedEpochOrPatientCount_beforeReturningAnyIdentifiers()
            throws Exception {
        var sealed = cohorts.prepare(lease, selection(row(27, null) + row(28, null), 2), control);
        var ids = new java.util.ArrayList<Integer>();
        assertThatThrownBy(
                        () ->
                                cohorts.readRetained(
                                        store,
                                        run,
                                        2,
                                        lease.document(),
                                        sealed.member(),
                                        2,
                                        () -> {},
                                        patient -> ids.add(patient.demographicNo())))
                .hasMessage("CDS_EXPORT_COHORT_INVENTORY_INVALID");
        assertThatThrownBy(
                        () ->
                                cohorts.readRetained(
                                        store,
                                        run,
                                        1,
                                        lease.document(),
                                        sealed.member(),
                                        3,
                                        () -> {},
                                        patient -> ids.add(patient.demographicNo())))
                .hasMessage("CDS_EXPORT_COHORT_INVENTORY_INVALID");
        assertThat(ids).isEmpty();
    }

    @Test
    void shouldRequireExactRetainedIntent_insteadOfRediscoveringOrSubstitutingAPatient()
            throws Exception {
        var sealed = cohorts.prepare(lease, selection(row(27, null) + row(28, null), 2), control);
        var other = lease(CdsExportCommand.Selection.SELECTED_PATIENTS, List.of(), List.of(27, 29));
        assertThatThrownBy(
                        () ->
                                cohorts.readRetained(
                                        store,
                                        run,
                                        1,
                                        other.document(),
                                        sealed.member(),
                                        2,
                                        () -> {},
                                        patient -> {}))
                .hasMessage("CDS_EXPORT_COHORT_INVENTORY_INVALID");
    }

    @Test
    void shouldRejectAChangedRetainedSelectionTerminator_evenAfterReturningItsLastPatient()
            throws Exception {
        var selection = selection(row(27, null) + row(28, null), 2);
        var sealed = cohorts.prepare(lease, selection, control);
        Path file = root.resolve(selection.inventory().memberId() + ".stage");
        byte[] bytes = Files.readAllBytes(file);
        bytes[bytes.length - 1] ^= 1;
        Files.write(file, bytes);
        assertThatThrownBy(
                        () ->
                                cohorts.readRetained(
                                        store,
                                        run,
                                        1,
                                        lease.document(),
                                        sealed.member(),
                                        2,
                                        () -> {},
                                        patient -> {}))
                .isInstanceOf(java.io.IOException.class);
    }

    @Test
    void shouldSealAnExplicitSelectionFarPastTheOldManifestCap_inTwoVerifiedLines()
            throws Exception {
        // A short selection's manifest is one line of JSON, byte for byte as before.
        var small = cohorts.prepare(lease, selection(row(27, "100") + row(28, null), 2), control);
        try (var input = store.open(small.member())) {
            assertThat(new String(input.readAllBytes(), StandardCharsets.UTF_8))
                    .doesNotContain("\n");
        }
        // The manifest binding an explicit selection was refused past 512 KiB
        // (CDS_EXPORT_COHORT_MANIFEST_LIMIT). 300,000 patients make one of about 2.4 MB: it is
        // stored in two lines, as the ledger stores the job document, with no size limit.
        store =
                new CdsExportStagingService(
                        root, run, 1, new SecretKeySpec(new byte[32], "AES"), 0, () -> {});
        int count = 300_000;
        var patients = new java.util.ArrayList<Integer>(count);
        var rows = new StringBuilder();
        for (int i = 0; i < count; i++) {
            patients.add(1_000_000 + i);
            rows.append(row(1_000_000 + i, null));
        }
        lease = lease(CdsExportCommand.Selection.SELECTED_PATIENTS, List.of(), patients);
        var sealed = cohorts.prepare(lease, selection(rows.toString(), count), control);
        assertThat(sealed.patients()).isEqualTo(count);
        assertThat(sealed.member().plaintextBytes()).isGreaterThan(4L * 524_288);
        String stored;
        try (var input = store.open(sealed.member())) {
            stored = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        int newline = stored.indexOf('\n');
        assertThat(newline).isPositive().isLessThan(524_288);
        assertThat(stored.substring(0, newline))
                .contains("\"patientNos\":[]")
                .contains("\"lists\":{\"patients\":300000,\"physicians\":0,\"sha256\":");
        assertThat(stored.substring(newline + 1))
                .startsWith("{\"patientNos\":[1000000,1000001,")
                .endsWith(",1299999],\"physicianNos\":[]}");
        // A recovering attempt reads the whole manifest back and finds the exact intent.
        when(ledger.cohort(lease)).thenReturn(sealed.member());
        long seen = 0;
        try (var restored = cohorts.open(lease, control)) {
            for (var patient = restored.next(); patient != null; patient = restored.next()) seen++;
            assertThat(restored.complete()).isTrue();
        }
        assertThat(seen).isEqualTo(count);
        assertThat(
                        cohorts.readRetained(
                                store,
                                run,
                                1,
                                lease.document(),
                                sealed.member(),
                                count,
                                () -> {},
                                patient -> {}))
                .isEqualTo(count);
        // A second line other than the one the first line names is never used: one patient
        // number changed in an authenticated member of the same attempt is refused.
        String forged =
                stored.substring(0, newline + 1)
                        + stored.substring(newline + 1).replace("[1000000,", "[1000007,");
        var tampered =
                store.stage(
                        "COHORT_MANIFEST",
                        output -> output.write(forged.getBytes(StandardCharsets.UTF_8)));
        when(ledger.cohort(lease)).thenReturn(tampered);
        assertThatThrownBy(() -> cohorts.open(lease, control))
                .hasMessage("CDS_EXPORT_COHORT_INVENTORY_INVALID");
    }

    @Test
    void shouldPropagateRetainedPermissionFailure_withoutReturningACompletionReceipt()
            throws Exception {
        var sealed = cohorts.prepare(lease, selection(row(27, null) + row(28, null), 2), control);
        assertThatThrownBy(
                        () ->
                                cohorts.readRetained(
                                        store,
                                        run,
                                        1,
                                        lease.document(),
                                        sealed.member(),
                                        2,
                                        () -> {},
                                        patient -> {
                                            throw new SecurityException("REVOKED");
                                        }))
                .hasMessage("REVOKED");
    }
}
