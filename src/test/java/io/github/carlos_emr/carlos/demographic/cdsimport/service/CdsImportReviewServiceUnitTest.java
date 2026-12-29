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
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.utility.CdsImportKeys;

import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsImportException;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.demographic.cdsimport.command.*;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.*;
import io.github.carlos_emr.carlos.commn.dto.CdsImportReviewSummaryDto;
import io.github.carlos_emr.carlos.commn.dto.CdsImportReviewOriginDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.*;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unit")
@SuppressWarnings("unchecked")
@ExtendWith(MockInvocationReleaseExtension.class)
class CdsImportReviewServiceUnitTest {
    @TempDir Path root;
    private static final String RUN = "19df2cb9-cc1a-40c6-898c-014242438e25";
    private static final String RECORD = "/OmdCds[1]/PatientRecord[1]/Demographics[1]";
    private final CdsImportLedgerService ledger = mock(CdsImportLedgerService.class);
    private final CdsImportJobService jobs = mock(CdsImportJobService.class);
    private final CdsImportAccessService access = mock(CdsImportAccessService.class);
    private final CdsImportReviewDao reviews = mock(CdsImportReviewDao.class);
    private final CdsImportRunDao runs = mock(CdsImportRunDao.class);
    private final CdsImportDiagnosticDao diagnostics = mock(CdsImportDiagnosticDao.class);
    private final CdsSnapshotService snapshots = mock(CdsSnapshotService.class);
    private final CdsCorrectionLookupService corrections = mock(CdsCorrectionLookupService.class);
    private final CdsImportCoordinatorService coordinator = mock(CdsImportCoordinatorService.class);
    private final CdsUnwrittenRevisionReviewService revisions =
            mock(CdsUnwrittenRevisionReviewService.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final TypedQuery<Long> count = mock(TypedQuery.class);
    private final TypedQuery<String> touchedPatients = mock(TypedQuery.class);
    private final TypedQuery<String> advancedUnits = mock(TypedQuery.class);
    private final AtomicReference<CdsImportReview> stored = new AtomicReference<>();
    private final Map<String, CdsImportReview> history = new LinkedHashMap<>();
    private final CdsFieldParser fields = new CdsFieldParser();
    private final CdsXmlParser parser = new CdsXmlParser();
    private final CdsImportActorDto actor =
            new CdsImportActorDto("web-42", "T099", "T099", 42, null, null);
    private final LoggedInInfo viewer = mock(LoggedInInfo.class);
    private CdsImportReviewService service;
    private CdsImportRun run;
    private CdsImportDiagnostic diagnostic;
    private CdsImportJobDocumentDto document;
    private CdsImportJobDto status;

    @BeforeEach
    void prepare() throws Exception {
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var config = mock(CdsImportConfigurationService.class);
        when(config.limits()).thenReturn(CdsInputLimitsDto.defaults());
        service =
                new CdsImportReviewService(
                        ledger,
                        jobs,
                        config,
                        access,
                        reviews,
                        runs,
                        diagnostics,
                        snapshots,
                        parser,
                        fields,
                        corrections,
                        coordinator,
                        revisions,
                        manager);
        var field = CdsImportReviewService.class.getDeclaredField("entityManager");
        field.setAccessible(true);
        field.set(service, entityManager);
        when(entityManager.createQuery(anyString(), eq(Long.class))).thenReturn(count);
        when(count.setParameter(anyString(), any())).thenReturn(count);
        when(count.getSingleResult()).thenReturn(0L);
        when(entityManager.createQuery(startsWith("select p.id"), eq(String.class)))
                .thenReturn(touchedPatients);
        when(entityManager.createQuery(startsWith("select u.id"), eq(String.class)))
                .thenReturn(advancedUnits);
        for (var query : List.of(touchedPatients, advancedUnits)) {
            when(query.setParameter(anyString(), any())).thenReturn(query);
            when(query.setMaxResults(1)).thenReturn(query);
            when(query.getResultList()).thenReturn(List.of());
        }
        run = new CdsImportRun();
        run.setId(RUN);
        run.setState("REVIEW_REQUIRED");
        when(runs.lock(RUN)).thenReturn(run);
        when(runs.get(RUN)).thenReturn(run);
        diagnostic = new CdsImportDiagnostic();
        diagnostic.setId(1L);
        diagnostic.setRunId(RUN);
        diagnostic.setStage("PREFLIGHT");
        diagnostic.setBlocking(true);
        diagnostic.setSourcePath(RECORD);
        when(diagnostics.lock(1L)).thenReturn(diagnostic);
        when(diagnostics.get(1L)).thenReturn(diagnostic);
        var command =
                new CdsImportCommand(
                        root.resolve("source.xml"),
                        UUID.randomUUID().toString(),
                        "T099",
                        null,
                        null,
                        "source",
                        "pcon-2024-02",
                        false,
                        false,
                        true,
                        0,
                        null,
                        false);
        document = new CdsImportJobDocumentDto(command, actor, null, null, root);
        status = mock(CdsImportJobDto.class);
        when(ledger.status(RUN)).thenReturn(status);
        when(jobs.load(RUN)).thenReturn(document);
        when(jobs.root(RUN)).thenReturn(root);
        when(access.webActor(viewer, command)).thenReturn(actor);
        when(ledger.claimReviewPlanning(RUN)).thenReturn(5L);
        when(ledger.lockPlanningOwned(RUN, 5L)).thenReturn(run);
        when(ledger.lockReviewAdministrativeOwned(RUN, 5L)).thenReturn(run);
        when(coordinator.acquire()).thenReturn(mock(CdsImportCoordinatorService.Owner.class));
        when(reviews.pendingRun(eq(RUN), anyInt())).thenReturn(List.of());
        when(reviews.summary(RUN))
                .thenReturn(new CdsImportReviewSummaryDto(null, "IDLE", null, 0, 0));
        doAnswer(
                        call -> {
                            stored.set(call.getArgument(0));
                            history.put(stored.get().getId(), stored.get());
                            return null;
                        })
                .when(reviews)
                .persist(any());
        when(reviews.get(anyString())).thenAnswer(call -> history.get(call.getArgument(0)));
        when(reviews.lock(anyString())).thenAnswer(call -> history.get(call.getArgument(0)));
        when(reviews.latestDraft(eq(RUN), anyString()))
                .thenAnswer(
                        call ->
                                history.values().stream()
                                        .filter(
                                                row ->
                                                        "DRAFT_REQUIRES_CORRECTION"
                                                                        .equals(row.getState())
                                                                && call.getArgument(1)
                                                                        .equals(row.getSourceKey()))
                                        .max(
                                                java.util.Comparator.comparingLong(
                                                        CdsImportReview::getReviewVersion))
                                        .orElse(null));
        when(reviews.origins(eq(RUN), anyCollection()))
                .thenAnswer(
                        call ->
                                ((java.util.Collection<String>) call.getArgument(1))
                                        .stream()
                                                .map(history::get)
                                                .filter(java.util.Objects::nonNull)
                                                .map(
                                                        row ->
                                                                new CdsImportReviewOriginDto(
                                                                        row.getId(),
                                                                        row.getOperator(),
                                                                        row.getSecurityNo(),
                                                                        row.getSourceKey(),
                                                                        row
                                                                                .getReviewedSourceXPath(),
                                                                        row.getState(),
                                                                        row.getReviewVersion()))
                                                .toList());
        when(ledger.patients(RUN, "", 100)).thenReturn(List.of());
        when(ledger.dependencyEvidence(RUN, "", 100)).thenReturn(List.of());
        doAnswer(
                        call -> {
                            run.setState("PLANNING");
                            return null;
                        })
                .when(ledger)
                .resetUnsealedPlan(eq(RUN), eq(5L), anyLong());
    }

    @Test
    void shouldDurablyAcceptOnlyPendingMetadata_whenAnAuthorizedCorrectionIsRequested()
            throws Exception {
        String id = service.accept(viewer, RUN, command("M"));
        assertThat(stored.get().getId()).isEqualTo(id);
        assertThat(stored.get().getState()).isEqualTo("REQUESTED");
        assertThat(run.getReviewVersion()).isEqualTo(1);
        assertThat(stored.get().getPlanSha256()).isEmpty();
        assertThat(diagnostic.isResolved()).isFalse();
        verify(ledger, never()).resetUnsealedPlan(anyString(), anyLong(), anyLong());
        verify(access).webActor(viewer, document.command());
    }

    @Test
    void shouldRejectStaleVersionAndCommittedTargets_whenReviewCannotSafelyReplan()
            throws Exception {
        run.setReviewVersion(2);
        assertThatThrownBy(() -> service.accept(viewer, RUN, command("M")))
                .hasMessage("REVIEW_VERSION_CONFLICT");
        run.setReviewVersion(0);
        when(touchedPatients.getResultList()).thenReturn(List.of("written-patient"));
        assertThatThrownBy(() -> service.accept(viewer, RUN, command("M")))
                .hasMessage("REVIEW_AFTER_WRITE_REQUIRES_RECONCILIATION");
        verify(reviews, never()).persist(any());
        assertThat(run.getReviewVersion()).isZero();
    }

    @Test
    void shouldRefuseActiveOrSealedRuns_whenAnOldDiagnosticStillExists() throws Exception {
        run.setState("PLANNING");
        assertThatThrownBy(() -> service.accept(viewer, RUN, command("M")))
                .hasMessage("REVIEW_JOB_NOT_STOPPED");
        run.setState("REVIEW_REQUIRED");
        run.setManifestDigest("a".repeat(64));
        assertThatThrownBy(() -> service.accept(viewer, RUN, command("M")))
                .hasMessage("REVIEW_AFTER_SEAL_REFUSED");
        verify(reviews, never()).persist(any());
    }

    @Test
    void shouldKeepOriginalBlockers_whenReviewerAuthorizationIsDenied() throws Exception {
        when(access.webActor(viewer, document.command()))
                .thenThrow(new SecurityException("denied"));
        assertThatThrownBy(() -> service.accept(viewer, RUN, command("M")))
                .isInstanceOf(SecurityException.class);
        assertThat(diagnostic.isResolved()).isFalse();
        verify(reviews, never()).persist(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"F", "INVALID"})
    void
            shouldValidatePinnedSchemaAndRetainRawSource_whenReviewedScalarRepairsValidOrInvalidOriginal(
                    String original) throws Exception {
        var source = source(original);
        String before = Files.readString(source.path());
        Path originalValues =
                Path.of(diagnostic.getProtectedDetailLocation()).getParent().resolve("values.bin");
        byte[] lexical = Files.readAllBytes(originalValues);
        String id = service.accept(viewer, RUN, command("M"));
        assertThat(service.process(id)).isEqualTo(RUN);
        assertThat(stored.get().getState()).isEqualTo("OVERLAY_READY");
        assertThat(stored.get().getManifestSha256()).hasSize(64);
        assertThat(stored.get().getPlanBytes()).isPositive();
        assertThat(Files.readString(source.path())).isEqualTo(before);
        assertThat(Files.readAllBytes(originalValues)).isEqualTo(lexical);
        verify(ledger).resetUnsealedPlan(RUN, 5L, 1L);
        assertThat(diagnostic.isResolved()).isFalse();
        verify(corrections, never()).revalidated(anyString(), anyLong(), anyLong(), anyString());
    }

    @Test
    void shouldRejectInvalidReplacementBeforeReset_whenPinnedSchemaStillRefusesTheValue()
            throws Exception {
        var source = source("F");
        byte[] before = Files.readAllBytes(source.path());
        String id = service.accept(viewer, RUN, command("NOT_A_GENDER"));
        assertThatThrownBy(() -> service.process(id)).isInstanceOf(CdsInputException.class);
        assertThat(stored.get().getState()).isEqualTo("DRAFT_REQUIRES_CORRECTION");
        assertThat(stored.get().getSafeErrorCode()).isEqualTo("CDS_XML_SCHEMA_INVALID");
        assertThat(stored.get().getPlanBytes()).isPositive();
        assertThat(Files.readAllBytes(source.path())).isEqualTo(before);
        verify(ledger, never()).resetUnsealedPlan(anyString(), anyLong(), anyLong());
        assertThat(diagnostic.isResolved()).isFalse();
    }

    @Test
    void
            shouldRetainInactiveEditsUntilEntireXmlValidates_whenTwoInvalidScalarsAreCorrectedSequentially()
                    throws Exception {
        var source = source("INVALID", "INVALID");
        String original = Files.readString(source.path());
        diagnostic.setSourcePath("/files[1]");
        String first = service.accept(viewer, RUN, command("M"));
        assertThatThrownBy(() -> service.process(first)).isInstanceOf(CdsInputException.class);
        assertThat(history.get(first).getState()).isEqualTo("DRAFT_REQUIRES_CORRECTION");
        var next =
                new CdsImportReviewCommand(
                        "CORRECT_VALUE",
                        1L,
                        "",
                        null,
                        1,
                        "/OmdCds[1]/PatientRecord[1]/AllergiesAndAdverseReactions[1]/Severity[1]",
                        "MO",
                        "Fixture verified second scalar");
        String second = service.accept(viewer, RUN, next);
        assertThat(service.process(second)).isEqualTo(RUN);
        assertThat(history.get(first).getState()).isEqualTo("OVERLAY_READY");
        assertThat(history.get(second).getState()).isEqualTo("OVERLAY_READY");
        verify(ledger).resetUnsealedPlan(RUN, 5L, 2L);
        verify(ledger, never()).resetUnsealedPlan(RUN, 5L, 1L);
        assertThat(Files.readString(source.path())).isEqualTo(original);
        assertThat(diagnostic.isResolved()).isFalse();
    }

    @Test
    void shouldAcceptEveryCorrection_whenSourceNeedsMoreThan128() throws Exception {
        // 130 allergies whose Severity the schema refuses: the reviewer corrects each in turn,
        // past the 128 corrections one source file once allowed. Each stays an inactive draft
        // until the last makes the whole XML valid.
        int count = 130;
        String xml;
        try (var input = getClass().getResourceAsStream("/demographic/cds-import-summary.xml")) {
            xml = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        int start = xml.indexOf("<AllergiesAndAdverseReactions>");
        int end =
                xml.indexOf("</AllergiesAndAdverseReactions>")
                        + "</AllergiesAndAdverseReactions>".length();
        String allergy =
                xml.substring(start, end)
                        .replace("<Severity>MO</Severity>", "<Severity>INVALID</Severity>");
        source(xml.substring(0, start) + allergy.repeat(count) + xml.substring(end), true);
        diagnostic.setSourcePath("/files[1]");
        for (int n = 1; n <= count; n++) {
            String id =
                    service.accept(
                            viewer,
                            RUN,
                            new CdsImportReviewCommand(
                                    "CORRECT_VALUE",
                                    1L,
                                    "",
                                    null,
                                    n - 1,
                                    "/OmdCds[1]/PatientRecord[1]/AllergiesAndAdverseReactions["
                                            + n
                                            + "]/Severity[1]",
                                    "MO",
                                    "Fixture verified severity " + n));
            if (n < count)
                assertThatThrownBy(() -> service.process(id))
                        .isInstanceOf(CdsInputException.class);
            else assertThat(service.process(id)).isEqualTo(RUN);
        }
        assertThat(history.values())
                .hasSize(count)
                .allSatisfy(row -> assertThat(row.getState()).isEqualTo("OVERLAY_READY"));
        verify(ledger).resetUnsealedPlan(RUN, 5L, count);
    }

    @Test
    void shouldRequireAnotherOperatorToRestateInactiveScalars_whenAReviewDraftChangesOwnership()
            throws Exception {
        source("INVALID", "INVALID");
        diagnostic.setSourcePath("/files[1]");
        String first = service.accept(viewer, RUN, command("M"));
        assertThatThrownBy(() -> service.process(first)).isInstanceOf(CdsInputException.class);
        var secondActor = new CdsImportActorDto("web-43", "T099", "T099", 43, null, null);
        when(access.webActor(viewer, document.command())).thenReturn(secondActor);
        var secondCommand =
                new CdsImportReviewCommand(
                        "CORRECT_VALUE",
                        1L,
                        "",
                        null,
                        1,
                        "/OmdCds[1]/PatientRecord[1]/AllergiesAndAdverseReactions[1]/Severity[1]",
                        "MO",
                        "Fixture reviewer verifies severity");
        String second = service.accept(viewer, RUN, secondCommand);
        assertThatThrownBy(() -> service.process(second))
                .hasMessage("REVIEW_OTHER_OPERATOR_CONFIRMATION_REQUIRED");
        verify(ledger, never()).resetUnsealedPlan(anyString(), anyLong(), anyLong());
        var restated =
                new CdsImportReviewCommand(
                        "CORRECT_VALUE",
                        1L,
                        "",
                        null,
                        2,
                        RECORD + "/Gender[1]",
                        "M",
                        "Fixture reviewer verifies inherited scalar");
        String third = service.accept(viewer, RUN, restated);
        assertThat(service.process(third)).isEqualTo(RUN);
        assertThat(history.get(first).getState()).isEqualTo("DRAFT_REQUIRES_CORRECTION");
        assertThat(history.get(second).getState()).isEqualTo("OVERLAY_READY");
        assertThat(history.get(third).getState()).isEqualTo("OVERLAY_READY");
        verify(ledger).resetUnsealedPlan(RUN, 5L, 3L);
    }

    @Test
    void shouldRefuseChangedArchivedEvidence_whenInterruptedPublishedResetIsResumed()
            throws Exception {
        source("F");
        String id = service.accept(viewer, RUN, command("M"));
        service.process(id);
        stored.get().setState("OVERLAY_PUBLISHED");
        Files.writeString(Path.of(stored.get().getPlanLocation()), "changed");
        clearInvocations(ledger);
        assertThatThrownBy(() -> service.process(id)).hasMessage("REVIEW_PLAN_PROOF_CHANGED");
        assertThat(stored.get().getState()).isEqualTo("OVERLAY_PUBLISHED");
        assertThat(stored.get().getSafeErrorCode()).isEqualTo("REVIEW_PLAN_PROOF_CHANGED");
        verify(ledger, never()).resetUnsealedPlan(anyString(), anyLong(), anyLong());
    }

    @Test
    void shouldPreserveRejectionStateInOperatorSummary_whenNoPendingReviewRemains() {
        var rejected = new CdsImportReview();
        rejected.setId(UUID.randomUUID().toString());
        rejected.setState("REJECTED");
        rejected.setSafeErrorCode("CDS_XML_SCHEMA_INVALID");
        when(reviews.summary(RUN))
                .thenReturn(
                        new CdsImportReviewSummaryDto(
                                rejected.getId(),
                                rejected.getState(),
                                rejected.getSafeErrorCode(),
                                0,
                                0));
        assertThat(service.summary(RUN))
                .containsEntry("reviewState", "REJECTED")
                .containsEntry("pendingReviewCount", 0)
                .containsEntry("reviewErrorCode", "CDS_XML_SCHEMA_INVALID");
    }

    @Test
    void shouldBlockResumeWithInactiveDrafts_whenNoWorkerRequestIsPending() {
        when(reviews.inactiveDraftCount(RUN)).thenReturn(1L);
        when(reviews.summary(RUN))
                .thenReturn(new CdsImportReviewSummaryDto(null, "IDLE", null, 0, 1));
        assertThat(service.hasPending(RUN)).isTrue();
        assertThat(service.summary(RUN)).containsEntry("inactiveDraftCount", 1L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"REVIEW_REQUIRED", "FAILED_BEFORE_WRITE", "CANCELLED_BEFORE_WRITE"})
    void shouldExposeRevisionRequestAvailability_whenStoppedWithAnUnwrittenConflict(String state) {
        run.setState(state);
        when(diagnostics.hasUnwrittenRevisionContext(RUN)).thenReturn(true);
        assertThat(service.summary(RUN)).containsEntry("unwrittenRevisionApprovalAllowed", true);
        verify(touchedPatients).setMaxResults(1);
        verify(advancedUnits).setMaxResults(1);
        verifyNoInteractions(revisions, snapshots, corrections);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "ACCEPTED",
                "PLANNING",
                "READY",
                "RUNNING",
                "RECONCILIATION_REQUIRED",
                "COMPLETE"
            })
    void shouldHideRevisionApproval_whenTheJobIsNotStoppedBeforeWrites(String state) {
        run.setState(state);
        when(diagnostics.hasUnwrittenRevisionContext(RUN)).thenReturn(true);
        assertThat(service.summary(RUN)).containsEntry("unwrittenRevisionApprovalAllowed", false);
        verify(diagnostics, never()).hasUnwrittenRevisionContext(anyString());
    }

    @Test
    void shouldHideRevisionApproval_whenTheConflictOrUnwrittenProofIsUnavailable() {
        assertThat(service.summary(RUN)).containsEntry("unwrittenRevisionApprovalAllowed", false);
        when(diagnostics.hasUnwrittenRevisionContext(RUN)).thenReturn(true);
        when(touchedPatients.getResultList()).thenReturn(List.of("held-target-or-checkpoint"));
        assertThat(service.summary(RUN)).containsEntry("unwrittenRevisionApprovalAllowed", false);
        when(touchedPatients.getResultList()).thenReturn(List.of());
        when(advancedUnits.getResultList()).thenReturn(List.of("uncertain-unit"));
        assertThat(service.summary(RUN)).containsEntry("unwrittenRevisionApprovalAllowed", false);
        when(advancedUnits.getResultList()).thenReturn(List.of());
        run.setExecutionDigest("a".repeat(64));
        assertThat(service.summary(RUN)).containsEntry("unwrittenRevisionApprovalAllowed", false);
        run.setExecutionDigest(null);
        run.setManifestDigest("b".repeat(64));
        assertThat(service.summary(RUN)).containsEntry("unwrittenRevisionApprovalAllowed", false);
        run.setManifestDigest(null);
        run.setReviewVersion(Long.MAX_VALUE);
        assertThat(service.summary(RUN)).containsEntry("unwrittenRevisionApprovalAllowed", false);
    }

    @Test
    void shouldHideRevisionApproval_whenAReviewOrInactiveDraftAlreadyBlocksExecution() {
        when(diagnostics.hasUnwrittenRevisionContext(RUN)).thenReturn(true);
        when(reviews.summary(RUN))
                .thenReturn(new CdsImportReviewSummaryDto("review", "REQUESTED", null, 1, 0));
        assertThat(service.summary(RUN)).containsEntry("unwrittenRevisionApprovalAllowed", false);
        when(reviews.summary(RUN))
                .thenReturn(
                        new CdsImportReviewSummaryDto(
                                "draft", "DRAFT_REQUIRES_CORRECTION", null, 0, 1));
        assertThat(service.summary(RUN)).containsEntry("unwrittenRevisionApprovalAllowed", false);
        verify(diagnostics, never()).hasUnwrittenRevisionContext(anyString());
    }

    @Test
    void shouldEnableActualBrowserControl_onlyFromBackendProducedEligibility() throws Exception {
        when(diagnostics.hasUnwrittenRevisionContext(RUN)).thenReturn(true);
        assertThat(browserRevisionEligibility(service.summary(RUN))).isTrue();
        when(touchedPatients.getResultList()).thenReturn(List.of("committed-target"));
        assertThat(browserRevisionEligibility(service.summary(RUN))).isFalse();
    }

    @Test
    void shouldRequireExactUnresolvedRevisionEvidence_whenQueryingRealJpaMetadata()
            throws Exception {
        var factory =
                new org.hibernate.cfg.Configuration()
                        .addAnnotatedClass(CdsImportDiagnostic.class)
                        .addAnnotatedClass(CdsImportPatient.class)
                        .addAnnotatedClass(CdsImportLineage.class)
                        .addAnnotatedClass(CdsImportCheckpoint.class)
                        .addAnnotatedClass(CdsImportUnit.class)
                        .setProperty(
                                "jakarta.persistence.jdbc.url",
                                "jdbc:h2:mem:revision-hint-" + UUID.randomUUID())
                        .setProperty("jakarta.persistence.jdbc.driver", "org.h2.Driver")
                        .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                        .buildSessionFactory();
        try (factory;
                var actual = factory.createEntityManager()) {
            var dao = new CdsImportDiagnosticDao();
            org.springframework.test.util.ReflectionTestUtils.setField(
                    dao, "entityManager", actual);
            org.springframework.test.util.ReflectionTestUtils.setField(
                    service, "entityManager", actual);
            org.springframework.test.util.ReflectionTestUtils.setField(service, "diagnostics", dao);
            actual.getTransaction().begin();
            var context = revisionDiagnostic("SOURCE_REVISION_REVIEW_REQUIRED");
            actual.persist(context);
            actual.flush();
            assertThat(dao.hasUnwrittenRevisionContext(RUN)).isTrue();
            context.setResolved(true);
            assertThat(dao.hasUnwrittenRevisionContext(RUN)).isFalse();
            context.setResolved(false);
            context.setBlocking(false);
            assertThat(dao.hasUnwrittenRevisionContext(RUN)).isFalse();
            context.setBlocking(true);
            context.setStage("EXECUTION");
            assertThat(dao.hasUnwrittenRevisionContext(RUN)).isFalse();
            context.setStage("PREFLIGHT");
            context.setPatientKey(null);
            assertThat(dao.hasUnwrittenRevisionContext(RUN)).isFalse();
            context.setPatientKey("a".repeat(64));
            context.setProtectedDetailLocation("");
            assertThat(dao.hasUnwrittenRevisionContext(RUN)).isFalse();
            context.setProtectedDetailLocation("/private/context");
            context.setCode("OTHER_SOURCE_ERROR");
            assertThat(dao.hasUnwrittenRevisionContext(RUN)).isFalse();
            context.setCode("SOURCE_REVISION_REVIEW_REQUIRED");
            assertThat(dao.hasUnwrittenRevisionContext(UUID.randomUUID().toString())).isFalse();
            var uncertain = revisionDiagnostic("UNIT_COMMIT_OUTCOME_UNKNOWN");
            actual.persist(uncertain);
            assertThat(dao.hasUnwrittenRevisionContext(RUN)).isFalse();
            uncertain.setCode("CONTROL_COMMIT_OUTCOME_UNKNOWN");
            assertThat(dao.hasUnwrittenRevisionContext(RUN)).isFalse();
            uncertain.setResolved(true);
            assertThat(dao.hasUnwrittenRevisionContext(RUN)).isTrue();
            var patient = new CdsImportPatient();
            patient.setId("b".repeat(64));
            patient.setRunId(RUN);
            patient.setPatientKey("a".repeat(64));
            patient.setLineageKey("a".repeat(64));
            patient.setSourcePatientId("fixture");
            patient.setCopyKey("original");
            patient.setSourceDigest("b".repeat(64));
            patient.setState("NOT_STARTED");
            actual.persist(patient);
            var lineage = new CdsImportLineage();
            lineage.setId(patient.getLineageKey());
            lineage.setSourceNamespace("fixture");
            lineage.setSourcePatientId("fixture");
            lineage.setCopyKey("original");
            lineage.setSourceDigest("a".repeat(64));
            lineage.setOptionsDigest("b".repeat(64));
            lineage.setRulesetDigest("c".repeat(64));
            actual.persist(lineage);
            assertThat(browserRevisionEligibility(service.summary(RUN))).isTrue();
            patient.setTargetDemographicNo(123);
            assertThat(browserRevisionEligibility(service.summary(RUN))).isFalse();
            patient.setTargetDemographicNo(null);
            patient.setHeld(true);
            assertThat(service.summary(RUN))
                    .containsEntry("unwrittenRevisionApprovalAllowed", false);
            patient.setHeld(false);
            patient.setState("RECONCILIATION_REQUIRED");
            assertThat(service.summary(RUN))
                    .containsEntry("unwrittenRevisionApprovalAllowed", false);
            patient.setState("NOT_STARTED");
            lineage.setTargetDemographicNo(123);
            assertThat(service.summary(RUN))
                    .containsEntry("unwrittenRevisionApprovalAllowed", false);
            lineage.setTargetDemographicNo(null);
            var checkpoint = new CdsImportCheckpoint();
            checkpoint.setId("c".repeat(64));
            checkpoint.setLineageKey(lineage.getId());
            checkpoint.setSourceDigest("a".repeat(64));
            checkpoint.setOptionsDigest("b".repeat(64));
            checkpoint.setRulesetDigest("c".repeat(64));
            checkpoint.setTargetReferences("{}");
            checkpoint.setTargetDigest("d".repeat(64));
            checkpoint.setFirstRunId(RUN);
            checkpoint.setCommittedAt(Instant.now());
            actual.persist(checkpoint);
            assertThat(service.summary(RUN))
                    .containsEntry("unwrittenRevisionApprovalAllowed", false);
            actual.remove(checkpoint);
            var unit = new CdsImportUnit();
            unit.setId("d".repeat(64));
            unit.setRunId(RUN);
            unit.setPatientKey(patient.getPatientKey());
            unit.setUnitKey(unit.getId());
            unit.setLineageKey(lineage.getId());
            unit.setCategory("Demographics");
            unit.setOrdinal(1);
            unit.setSourceDigest("a".repeat(64));
            unit.setSpoolLocation("/private/work");
            unit.setState("EXPECTED");
            actual.persist(unit);
            assertThat(service.summary(RUN))
                    .containsEntry("unwrittenRevisionApprovalAllowed", true);
            unit.setState("COMMITTED");
            assertThat(service.summary(RUN))
                    .containsEntry("unwrittenRevisionApprovalAllowed", false);
            unit.setState("UNKNOWN");
            assertThat(service.summary(RUN))
                    .containsEntry("unwrittenRevisionApprovalAllowed", false);
            actual.getTransaction().rollback();
        }
    }

    private static CdsImportDiagnostic revisionDiagnostic(String code) {
        var value = new CdsImportDiagnostic();
        value.setRunId(RUN);
        value.setCode(code);
        value.setStage("PREFLIGHT");
        value.setPatientKey("a".repeat(64));
        value.setProtectedDetailLocation("/private/context");
        value.setBlocking(true);
        value.setSeverity("ERROR");
        value.setSafeSummary("Protected review evidence");
        value.setCreatedAt(Instant.now());
        return value;
    }

    private boolean browserRevisionEligibility(Map<String, Object> summary) throws Exception {
        String script =
                "const fs=require('node:fs');const client=require('./src/main/webapp/js/demographic/cds-import.js');"
                        + "const summary=JSON.parse(fs.readFileSync(0,'utf8'));process.stdout.write(JSON.stringify(client.reviewEligibility("
                        + "{code:'SOURCE_REVISION_REVIEW_REQUIRED',patientKey:'a'.repeat(64)},summary).canApproveRevision));";
        Process process =
                new ProcessBuilder("node", "-e", script)
                        .redirectError(ProcessBuilder.Redirect.INHERIT)
                        .start();
        try {
            try (var input = process.getOutputStream()) {
                input.write(
                        new com.fasterxml.jackson.databind.ObjectMapper()
                                .writeValueAsBytes(summary));
            }
            assertThat(process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS))
                    .as("bounded backend-to-browser contract process")
                    .isTrue();
            assertThat(process.exitValue()).isZero();
            String result =
                    new String(process.getInputStream().readNBytes(16), StandardCharsets.UTF_8);
            assertThat(result).isIn("true", "false");
            return Boolean.parseBoolean(result);
        } finally {
            process.destroyForcibly();
        }
    }

    @Test
    void shouldRefuseIncompletePlanArchive_whenIndependentLedgerCountsDiffer() throws Exception {
        source("F");
        String id = service.accept(viewer, RUN, command("M"));
        var actual = mock(TypedQuery.class);
        when(entityManager.createQuery(
                        "select count(p) from CdsImportPatient p where p.runId=:run", Long.class))
                .thenReturn(actual);
        when(actual.setParameter(anyString(), any())).thenReturn(actual);
        when(actual.getSingleResult()).thenReturn(1L);
        assertThatThrownBy(() -> service.process(id)).hasMessage("REVIEW_PLAN_ARCHIVE_INCOMPLETE");
        assertThat(stored.get().getState()).isEqualTo("REJECTED");
        verify(ledger, never()).resetUnsealedPlan(anyString(), anyLong(), anyLong());
    }

    @Test
    void
            shouldPublishExplicitUnwrittenRevisionOnlyAfterProof_whenAnAlreadyAcceptedRunConflictsWithCanonicalHistory()
                    throws Exception {
        source("F");
        String id = revision();
        assertThat(service.process(id)).isEqualTo(RUN);
        assertThat(stored.get().getState()).isEqualTo("REVISION_READY");
        assertThat(stored.get().getPatientKey()).isEqualTo("a".repeat(64));
        verify(revisions).approve(eq(RUN), eq(5L), eq(1L), any());
        verify(ledger).resetUnsealedPlan(RUN, 5L, 1L);
        assertThat(diagnostic.isResolved()).isFalse();
    }

    @Test
    void shouldRefuseChangedRevisionSidecarProof_whenPublishedAdministrativeResetIsRecovered()
            throws Exception {
        source("F");
        String id = revision();
        service.process(id);
        stored.get().setState("REVISION_PUBLISHED");
        Files.writeString(Path.of(stored.get().getManifestLocation()), "tampered");
        clearInvocations(ledger);
        assertThatThrownBy(() -> service.process(id)).hasMessage("REVIEW_PLAN_PROOF_CHANGED");
        assertThat(stored.get().getState()).isEqualTo("REVISION_PUBLISHED");
        verify(ledger, never()).resetUnsealedPlan(anyString(), anyLong(), anyLong());
    }

    @Test
    void
            shouldLatchFatalReviewWithoutDiscardingPublishedProof_whenHealthySupervisorStopsAutomaticRetries()
                    throws Exception {
        source("F");
        String id = service.accept(viewer, RUN, command("M"));
        service.process(id);
        stored.get().setState("OVERLAY_PUBLISHED");
        String digest = stored.get().getManifestSha256();
        service.superviseFatal(id);
        assertThat(stored.get().getState()).isEqualTo("OVERLAY_PUBLISHED");
        assertThat(stored.get().getManifestSha256()).isEqualTo(digest);
        assertThat(stored.get().getSafeErrorCode()).isEqualTo("REVIEW_WORKER_FATAL");
    }

    @Test
    void
            shouldRequireExplicitAuditedTransactionToRetryFatalReview_whenOriginalRequestRemainsImmutable()
                    throws Exception {
        source("F");
        String id = service.accept(viewer, RUN, command("M"));
        String payload = stored.get().getPayload();
        stored.get().setSafeErrorCode("REVIEW_WORKER_FATAL");
        run.setCancelRequested(true);
        when(reviews.pendingRun(RUN, 2)).thenReturn(List.of(stored.get()));
        assertThatThrownBy(() -> service.retryFatal(RUN, actor))
                .hasMessage("REVIEW_REQUIRES_TRANSACTION");
        org.springframework.transaction.support.TransactionSynchronizationManager
                .setActualTransactionActive(true);
        try {
            assertThat(service.retryFatal(RUN, actor)).isEqualTo(id);
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager
                    .setActualTransactionActive(false);
        }
        assertThat(stored.get().getSafeErrorCode()).isNull();
        assertThat(stored.get().getPayload()).isEqualTo(payload);
        assertThat(run.isCancelRequested()).isFalse();
        verify(ledger).actorEvent(run, actor, "REVIEW_FATAL_RETRY_REQUESTED");
    }

    @Test
    void shouldReportFailedNormalRetirement_whenReviewPublicationAlreadySucceeded()
            throws Exception {
        source("F");
        String id = service.accept(viewer, RUN, command("M"));
        var retirement = new CdsImportException("SYNTHETIC_RETIREMENT_FAILED");
        doThrow(retirement).when(ledger).release(RUN, 5L);
        assertThatThrownBy(() -> service.process(id)).isSameAs(retirement);
        assertThat(stored.get().getState()).isEqualTo("OVERLAY_READY");
        verify(ledger).resetUnsealedPlan(RUN, 5L, 1L);
    }

    @Test
    void
            shouldPreservePrimarySourceFailureAndRecordRetirementAsSuppressed_whenMetadataCleanupAlsoFails()
                    throws Exception {
        source("F");
        String id = service.accept(viewer, RUN, command("M"));
        var primary = new java.io.IOException("synthetic source failure");
        var retirement = new IllegalStateException("synthetic metadata retirement failure");
        when(jobs.snapshot(RUN, document)).thenThrow(primary);
        doThrow(retirement).when(ledger).release(RUN, 5L);
        assertThatThrownBy(() -> service.process(id))
                .isSameAs(primary)
                .satisfies(
                        failure -> assertThat(failure.getSuppressed()).containsExactly(retirement));
        assertThat(stored.get().getState()).isEqualTo("REJECTED");
        var order = inOrder(ledger);
        order.verify(ledger).lockPlanningOwned(RUN, 5L);
        order.verify(ledger).release(RUN, 5L);
    }

    @Test
    void shouldPreserveFatalWorkerFailure_whenOwnerRetirementAlsoFails() throws Exception {
        source("F");
        String id = service.accept(viewer, RUN, command("M"));
        var fatal = new AssertionError("synthetic fatal worker");
        var retirement = new CdsImportException("SYNTHETIC_RETIREMENT_FAILED");
        when(jobs.snapshot(RUN, document)).thenThrow(fatal);
        doThrow(retirement).when(ledger).release(RUN, 5L);
        assertThatThrownBy(() -> service.process(id))
                .isSameAs(fatal)
                .satisfies(
                        failure -> assertThat(failure.getSuppressed()).containsExactly(retirement));
        assertThat(stored.get().getState()).isEqualTo("VALIDATING");
    }

    @Test
    void shouldIgnoreOnlyAnActualFencedRetirement_whenASuccessorOwnsRecovery() throws Exception {
        source("F");
        String id = service.accept(viewer, RUN, command("M"));
        doThrow(new CdsImportException("OWNER_FENCED")).when(ledger).release(RUN, 5L);
        assertThat(service.process(id)).isEqualTo(RUN);
        assertThat(stored.get().getState()).isEqualTo("OVERLAY_READY");
    }

    @Test
    void shouldPreserveFatalSupervisorFailure_whenOwnerRetirementAlsoFails() throws Exception {
        source("F");
        String id = service.accept(viewer, RUN, command("M"));
        var fatal = new AssertionError("synthetic fatal supervisor");
        var retirement = new CdsImportException("SYNTHETIC_RETIREMENT_FAILED");
        doThrow(fatal).when(ledger).event(run, null, "REVIEW_WORKER_FATAL");
        doThrow(retirement).when(ledger).release(RUN, 5L);
        assertThatThrownBy(() -> service.superviseFatal(id))
                .isSameAs(fatal)
                .satisfies(
                        failure -> assertThat(failure.getSuppressed()).containsExactly(retirement));
    }

    @Test
    void shouldRefuseMissingOrBlankRevisionEvidence_whenNoFilesystemProofCanBeSelected()
            throws Exception {
        source("F");
        String id = revision();
        diagnostic.setProtectedDetailLocation(null);
        assertThatThrownBy(() -> service.process(id))
                .hasMessage("REVIEW_REVISION_CONTEXT_REQUIRED");
        verifyNoInteractions(revisions);
        verify(ledger, never()).resetUnsealedPlan(anyString(), anyLong(), anyLong());
        stored.get().setState("REQUESTED");
        diagnostic.setProtectedDetailLocation(" ");
        assertThatThrownBy(() -> service.process(id))
                .hasMessage("REVIEW_REVISION_CONTEXT_REQUIRED");
    }

    private String revision() throws Exception {
        String patient = "a".repeat(64);
        diagnostic.setPatientKey(patient);
        diagnostic.setCode("SOURCE_REVISION_REVIEW_REQUIRED");
        when(revisions.prepare(
                        eq(RUN),
                        eq(5L),
                        eq(patient),
                        anyString(),
                        eq(document),
                        any(),
                        any(),
                        any()))
                .thenAnswer(
                        call -> {
                            Path attempt = call.getArgument(6);
                            Map<String, Map<String, Object>> artifacts = new LinkedHashMap<>();
                            for (String name :
                                    List.of(
                                            "revision-context.json",
                                            "lineage-approval.json",
                                            "prior-run-provenance.jsonl")) {
                                Path file =
                                        Files.writeString(attempt.resolve(name), "immutable-proof");
                                artifacts.put(
                                        name,
                                        Map.of(
                                                "sha256",
                                                CdsPaths.hex(
                                                        CdsPaths.sha256()
                                                                .digest(Files.readAllBytes(file))),
                                                "bytes",
                                                Files.size(file)));
                            }
                            var proof =
                                    new CdsImportRevisionDto(
                                            RUN,
                                            patient,
                                            patient,
                                            "source",
                                            "source-patient",
                                            "ordinary",
                                            "0".repeat(64),
                                            "1".repeat(64),
                                            "2".repeat(64),
                                            "3".repeat(64),
                                            "4".repeat(64),
                                            "5".repeat(64),
                                            null,
                                            0,
                                            true,
                                            List.of(),
                                            0,
                                            false);
                            var xml =
                                    new CdsSnapshotFileDto(
                                            "source.xml",
                                            root.resolve("source.xml"),
                                            "6".repeat(64),
                                            Files.size(root.resolve("source.xml")),
                                            true);
                            return new CdsUnwrittenRevisionReviewService.Prepared(
                                    proof, xml, RECORD, artifacts);
                        });
        return service.accept(
                viewer,
                RUN,
                new CdsImportReviewCommand(
                        "APPROVE_UNWRITTEN_REVISION",
                        1L,
                        patient,
                        null,
                        0,
                        null,
                        null,
                        "Verified explicit zero-write source revision"));
    }

    @Test
    void
            shouldCancelOnlyUnpublishedRequests_whenPublishedAdministrativeResetMustRemainRecoverable() {
        var requested = new CdsImportReview();
        requested.setId("requested");
        requested.setState("REQUESTED");
        var published = new CdsImportReview();
        published.setId("published");
        published.setState("OVERLAY_PUBLISHED");
        when(reviews.lock("requested")).thenReturn(requested);
        when(reviews.lock("published")).thenReturn(published);
        when(reviews.pendingRun(RUN, 2)).thenReturn(List.of(requested, published));
        service.cancel(RUN);
        assertThat(requested.getState()).isEqualTo("CANCELLED");
        assertThat(published.getState()).isEqualTo("OVERLAY_PUBLISHED");
    }

    @Test
    void shouldRefuseReviewPatientBinding_beyondPersistedKeyCapacity() throws Exception {
        int capacity =
                CdsImportReview.class
                        .getDeclaredField("patientKey")
                        .getAnnotation(jakarta.persistence.Column.class)
                        .length();
        assertThat(capacity).isEqualTo(64);
        assertThat(
                        new CdsImportReviewCommand(
                                        "DECLINE_PATIENT",
                                        1L,
                                        "a".repeat(capacity),
                                        null,
                                        0,
                                        null,
                                        null,
                                        "Verified patient disposition")
                                .patientKey())
                .hasSize(capacity);
        String oversized = "a".repeat(capacity + 1);
        assertThatThrownBy(
                        () ->
                                new CdsImportReviewCommand(
                                        "DECLINE_PATIENT",
                                        1L,
                                        oversized,
                                        null,
                                        0,
                                        null,
                                        null,
                                        "Verified patient disposition"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private CdsImportReviewCommand command(String replacement) {
        return new CdsImportReviewCommand(
                "CORRECT_VALUE",
                1L,
                "",
                null,
                0,
                RECORD + "/Gender[1]",
                replacement,
                "Fixture verified clinical source correction");
    }

    private CdsSnapshotFileDto source(String gender) throws Exception {
        return source(gender, null);
    }

    private CdsSnapshotFileDto source(String gender, String severity) throws Exception {
        String xml;
        try (var input = getClass().getResourceAsStream("/demographic/cds-import-summary.xml")) {
            xml = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        xml = xml.replace("<Gender>F</Gender>", "<Gender>" + gender + "</Gender>");
        if (severity != null)
            xml = xml.replace("<Severity>MO</Severity>", "<Severity>" + severity + "</Severity>");
        return source(xml, gender.equals("INVALID") || "INVALID".equals(severity));
    }

    /** The accepted source file of the review, parsed once as the original import parsed it. */
    private CdsSnapshotFileDto source(String xml, boolean invalid) throws Exception {
        Path file = Files.writeString(root.resolve("source.xml"), xml);
        String sha = CdsPaths.hex(CdsPaths.sha256().digest(Files.readAllBytes(file)));
        Path parsed = Files.createDirectory(root.resolve("parsed"));
        Path folder = parsed.resolve(CdsImportKeys.hash("source.xml", sha));
        try {
            parser.parse(file, folder, CdsInputLimitsDto.defaults(), () -> false, record -> {});
        } catch (CdsInputException expected) {
            if (!invalid) throw expected;
        }
        diagnostic.setProtectedDetailLocation(folder.resolve("parse-result.json").toString());
        var source = new CdsSnapshotFileDto("source.xml", file, sha, Files.size(file), true);
        var snapshot = mock(CdsSnapshotDto.class);
        when(jobs.snapshot(RUN, document)).thenReturn(snapshot);
        doAnswer(
                        call -> {
                            ((Consumer<CdsSnapshotFileDto>) call.getArgument(1)).accept(source);
                            return null;
                        })
                .when(snapshots)
                .forEachXml(eq(snapshot), any());
        return source;
    }
}
