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
package io.github.carlos_emr.carlos.lab.ca.on;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.DefaultTransactionStatus;

/**
 * The Inbox's bulk File and Forward for a hospital report (issue #6990).
 *
 * <p>The HRM inbox is read from {@code HRMDocumentToProvider} alone. Both bulk actions wrote
 * {@code providerLabRouting} rows for a hospital report, which nothing reads: a filed report came
 * back on the next refresh and a forwarded one reached nobody. These tests pin that the two
 * actions now go through {@link HrmProviderRoutingService}, under the report lock, for a user the
 * HRM viewer would let make the same change, and that they leave lab routing alone.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("lab")
@Tag("hrm")
class CommonLabResultDataHospitalReportUnitTest extends CarlosUnitTestBase {

    private static final int REPORT = 77;
    private static final int PATIENT = 4410;
    private static final String ACTING_PROVIDER = "991001";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final io.github.carlos_emr.carlos.commn.dao.DocumentDao documents = mock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class);
    private final ProviderLabRoutingDao labRouting = mock(ProviderLabRoutingDao.class);
    private final HRMDocumentDao reports = mock(HRMDocumentDao.class);
    private final HRMDocumentToDemographicDao patientLinks = mock(HRMDocumentToDemographicDao.class);
    private final HrmProviderRoutingService hrmRouting = mock(HrmProviderRoutingService.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final Map<String, Object> originals = new LinkedHashMap<>();
    private JdbcDataSource source;

    @BeforeEach
    void fixture() {
        registerMock(SecurityInfoManager.class, security);
        PatientLabRoutingDao patientRouting = mock(PatientLabRoutingDao.class);
        QueueDocumentLinkDao queues = mock(QueueDocumentLinkDao.class);
        registerMock(PatientLabRoutingDao.class, patientRouting);
        registerMock(ProviderLabRoutingDao.class, labRouting);
        registerMock(QueueDocumentLinkDao.class, queues);
        registerMock(HRMDocumentDao.class, reports);
        registerMock(HRMDocumentToDemographicDao.class, patientLinks);
        registerMock(HRMDocumentToProviderDao.class, mock(HRMDocumentToProviderDao.class));
        registerMock(HrmProviderRoutingService.class, hrmRouting);
        // CommonLabResultData resolves these once, when the class loads; another test in the
        // same fork may have loaded it first, leaving that test's mocks in every one of them.
        for (String field : new String[]{"securityInfoManager", "providerLabRoutingDao",
                "patientLabRoutingDao", "queueDocumentLinkDao"}) {
            originals.put(field, ReflectionTestUtils.getField(CommonLabResultData.class, field));
        }
        ReflectionTestUtils.setField(CommonLabResultData.class, "securityInfoManager", security);
        ReflectionTestUtils.setField(CommonLabResultData.class, "providerLabRoutingDao", labRouting);
        ReflectionTestUtils.setField(CommonLabResultData.class, "patientLabRoutingDao", patientRouting);
        ReflectionTestUtils.setField(CommonLabResultData.class, "queueDocumentLinkDao", queues);
        // A real transaction manager, so commit and rollback are the ones production gets.
        source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:hrm-inbox-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        registerMock(PlatformTransactionManager.class, new DataSourceTransactionManager(source));

        when(user.getLoggedInProviderNo()).thenReturn(ACTING_PROVIDER);
        when(security.hasPrivilege(user, "_lab", "w", null)).thenReturn(true);
        when(security.hasPrivilege(user, "_hrm", "w", null)).thenReturn(true);
        when(reports.findForUpdate(REPORT)).thenReturn(new HRMDocument());
        registerMock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class, documents);
        var document = new io.github.carlos_emr.carlos.commn.model.Document(42);
        when(documents.findForPageMutation(42)).thenReturn(document);
        when(documents.find(42)).thenReturn(document);
        var links = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class);
        var link = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
        link.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", PATIENT, 42));
        when(links.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(link));
        when(security.hasPrivilege(user, "_edoc", "w", null)).thenReturn(true);
        when(security.hasPrivilege(user, "_edoc", "w", String.valueOf(PATIENT))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(true);
    }

    @AfterEach
    void release() {
        originals.forEach((field, value) -> ReflectionTestUtils.setField(CommonLabResultData.class, field, value));
        if (source != null) new JdbcTemplate(source).execute("SHUTDOWN");
    }

    private static ArrayList<String[]> selection(String... entries) {
        ArrayList<String[]> selected = new ArrayList<>();
        for (String entry : entries) selected.add(entry.split(":"));
        return selected;
    }

    /** Files the report to a patient whose chart the user is, or is not, locked out of. */
    private void filedToPatient(boolean chartOpen) {
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(REPORT);
        link.setDemographicNo(PATIENT);
        when(patientLinks.findByHrmDocumentId(REPORT)).thenReturn(List.of(link));
        when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(chartOpen);
        when(security.hasPrivilege(user, "_demographic", "r", String.valueOf(PATIENT))).thenReturn(true);
        when(security.hasPrivilege(user, "_hrm", "r", String.valueOf(PATIENT))).thenReturn(true);
        when(security.hasPrivilege(user, "_hrm", "w", String.valueOf(PATIENT))).thenReturn(true);
    }

    @Test
    void shouldRefuseWrite_whenPatientGrantsOnlyReadAccess() {
        filedToPatient(true);
        when(security.hasPrivilege(user, "_hrm", "w", String.valueOf(PATIENT))).thenReturn(false);
        assertThatThrownBy(() -> HRMReportAccess.requireWrite(security, patientLinks, user, REPORT))
                .isInstanceOf(SecurityException.class);
    }

    @Nested
    class Filing {

        @Test
        void shouldSignReportOffForActingProvider_whenHospitalReportIsFiled() {
            filedToPatient(true);

            assertThat(CommonLabResultData.fileLabs(selection("77:HRM"), user)).isTrue();

            InOrder order = inOrder(reports, hrmRouting);
            order.verify(reports).findForUpdate(REPORT);
            order.verify(hrmRouting).setSignedOff(eq(REPORT), eq(ACTING_PROVIDER), eq(1), any(Date.class));
            // No lab status row: the HRM inbox never reads one.
            verifyNoInteractions(labRouting);
        }

        @Test
        void shouldRefuseBeforeAnyWrite_whenUserLacksHrmWrite() {
            when(security.hasPrivilege(user, "_hrm", "w", null)).thenReturn(false);

            assertThatThrownBy(() -> CommonLabResultData.fileLabs(selection("77:HRM"), user))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_hrm)");

            verifyNoInteractions(reports, hrmRouting, labRouting);
        }

        @Test
        void shouldRefuseBeforeAnyWrite_whenReportPatientIsNotReadable() {
            filedToPatient(false);

            assertThatThrownBy(() -> CommonLabResultData.fileLabs(selection("77:HRM"), user))
                    .isInstanceOf(SecurityException.class);

            verifyNoInteractions(reports, hrmRouting, labRouting);
        }

        @Test
        void shouldFileNothingInTheSelection_whenItsHospitalReportIsRefused() {
            when(security.hasPrivilege(user, "_hrm", "w", null)).thenReturn(false);

            // The lab comes first and would have been filed before the report was reached.
            assertThatThrownBy(() -> CommonLabResultData.fileLabs(selection("42:HL7", "77:HRM"), user))
                    .isInstanceOf(SecurityException.class);

            verifyNoInteractions(reports, hrmRouting, labRouting);
        }

        @Test
        void shouldRefuseHospitalReport_whenCallerNamesNoAuthenticatedUser() {
            // The provider-number overload cannot say who is asking, so nothing can be decided.
            assertThatThrownBy(() -> CommonLabResultData.fileLabs(selection("77:HRM"), ACTING_PROVIDER))
                    .isInstanceOf(SecurityException.class);

            verifyNoInteractions(reports, hrmRouting, labRouting);
        }

        @Test
        void shouldReportNothingFiled_whenHospitalReportDoesNotExist() {
            when(reports.findForUpdate(REPORT)).thenReturn(null);

            // A sign-off row for no report breaks every later inbox load for its provider.
            assertThatThrownBy(() -> CommonLabResultData.fileLabs(selection("77:HRM"), user))
                    .isInstanceOfSatisfying(CommonLabResultData.FilingFailure.class, failure -> {
                        assertThat(failure.accepted()).isFalse();
                        assertThat(failure).hasRootCauseInstanceOf(IllegalArgumentException.class);
                    });

            verifyNoInteractions(hrmRouting);
        }

        @Test
        void shouldDecideAccessAgainUnderTheReportLock_whenReportIsMatchedWhileWaiting() {
            // Unmatched when the selection is checked; matched to a locked chart by the time the
            // report row is held.
            HRMDocumentToDemographic link = new HRMDocumentToDemographic();
            link.setHrmDocumentId(REPORT);
            link.setDemographicNo(PATIENT);
            when(patientLinks.findByHrmDocumentId(REPORT)).thenReturn(List.of(), List.of(link));
            when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(false);

            assertThatThrownBy(() -> CommonLabResultData.fileLabs(selection("77:HRM"), user))
                    .isInstanceOfSatisfying(CommonLabResultData.FilingFailure.class, failure -> {
                        assertThat(failure.accepted()).isFalse();
                        assertThat(failure).hasRootCauseInstanceOf(SecurityException.class);
                    });

            verify(reports).findForUpdate(REPORT);
            verifyNoInteractions(hrmRouting);
        }

        @Test
        void shouldReportNothingFiled_whenTheTransactionCannotBegin() {
            registerMock(PlatformTransactionManager.class, new DataSourceTransactionManager(source) {
                @Override
                protected void doBegin(Object transaction, org.springframework.transaction.TransactionDefinition definition) {
                    throw new org.springframework.transaction.CannotCreateTransactionException("No connection available");
                }
            });

            // Nothing ran, so nothing can have been stored: the report is safe to file again.
            assertThatThrownBy(() -> CommonLabResultData.fileLabs(selection("77:HRM"), user))
                    .isInstanceOfSatisfying(CommonLabResultData.FilingFailure.class,
                            failure -> assertThat(failure.accepted()).isFalse());

            verifyNoInteractions(reports, hrmRouting);
        }

        @Test
        void shouldReportAnUnconfirmedOutcome_whenCommitAcknowledgementIsLost() {
            registerMock(PlatformTransactionManager.class, new DataSourceTransactionManager(source) {
                @Override
                protected void doCommit(DefaultTransactionStatus status) {
                    super.doCommit(status);
                    throw new TransactionSystemException("Commit acknowledgement lost");
                }
            });

            // The sign-off may be stored, so the caller must not be told it is safe to file again.
            assertThatThrownBy(() -> CommonLabResultData.fileLabs(selection("77:HRM"), user))
                    .isInstanceOfSatisfying(CommonLabResultData.FilingFailure.class,
                            failure -> assertThat(failure.accepted()).isTrue());

            verify(hrmRouting).setSignedOff(eq(REPORT), eq(ACTING_PROVIDER), eq(1), any(Date.class));
        }
    }

    @Nested
    class Forwarding {

        @Test
        void shouldAssignEachRecipientThroughHrmRouting_whenHospitalReportIsForwarded() {
            try (var labRoutes = mockConstruction(ProviderLabRouting.class)) {
                assertThat(CommonLabResultData.updateLabRouting(selection("77:HRM"),
                        new String[]{"991002", "991003"}, user)).isTrue();

                InOrder order = inOrder(reports, hrmRouting);
                order.verify(reports).findForUpdate(REPORT);
                order.verify(hrmRouting).assignProvider(REPORT, "991002", ACTING_PROVIDER);
                order.verify(hrmRouting).assignProvider(REPORT, "991003", ACTING_PROVIDER);
                // Neither a lab routing row nor a lab routing lock for a hospital report's number.
                for (ProviderLabRouting route : labRoutes.constructed()) {
                    verify(route, never()).routeMagic(anyInt(), anyString(), anyString());
                }
                verifyNoInteractions(labRouting);
            }
        }

        @Test
        void shouldReportAnUnconfirmedForward_whenCommitAcknowledgementIsLost() {
            registerMock(PlatformTransactionManager.class, new DataSourceTransactionManager(source) {
                @Override
                protected void doCommit(DefaultTransactionStatus status) {
                    super.doCommit(status);
                    throw new TransactionSystemException("Commit acknowledgement lost");
                }
            });

            // Every write was made and may be stored: "not forwarded" would be untrue.
            assertThatThrownBy(() -> CommonLabResultData.updateLabRouting(selection("77:HRM"), new String[]{"991002"}, user))
                    .isInstanceOf(CommonLabResultData.RoutingNotConfirmedException.class)
                    .hasCauseInstanceOf(TransactionSystemException.class);

            verify(hrmRouting).assignProvider(REPORT, "991002", ACTING_PROVIDER);
        }

        @Test
        void shouldReportNothingForwarded_whenTheCommitFindsTheTransactionRolledBack() {
            registerMock(PlatformTransactionManager.class, new DataSourceTransactionManager(source) {
                @Override
                protected void doCommit(DefaultTransactionStatus status) {
                    // Marked rollback-only by a participant: the commit rolls back, certainly.
                    throw new org.springframework.transaction.UnexpectedRollbackException("rolled back");
                }
            });

            assertThat(CommonLabResultData.updateLabRouting(selection("77:HRM"), new String[]{"991002"}, user)).isFalse();
        }

        @Test
        void shouldReportNothingForwarded_whenTheTransactionCannotBegin() {
            registerMock(PlatformTransactionManager.class, new DataSourceTransactionManager(source) {
                @Override
                protected void doBegin(Object transaction, org.springframework.transaction.TransactionDefinition definition) {
                    throw new org.springframework.transaction.CannotCreateTransactionException("No connection available");
                }
            });

            assertThat(CommonLabResultData.updateLabRouting(selection("77:HRM"), new String[]{"991002"}, user)).isFalse();
            verifyNoInteractions(reports, hrmRouting);
        }

        @Test
        void shouldLockAndAssignOnce_whenSelectionNamesTheSameHospitalReportTwice() {
            assertThat(CommonLabResultData.updateLabRouting(selection("77:HRM", "77:HRM"), new String[]{"991002"}, user)).isTrue();

            verify(reports).findForUpdate(REPORT);
            verify(hrmRouting).assignProvider(REPORT, "991002", ACTING_PROVIDER);
        }

        @Test
        void shouldRouteNothing_whenForwardedHospitalReportDoesNotExist() {
            when(reports.findForUpdate(REPORT)).thenReturn(null);

            assertThat(CommonLabResultData.updateLabRouting(selection("77:HRM"), new String[]{"991002"}, user)).isFalse();

            verifyNoInteractions(hrmRouting, labRouting);
        }

        @Test
        void shouldReportNothingForwarded_whenHrmRoutingRefusesTheRecipient() {
            // HRM routing refuses a blank provider (a patient with no MRP). The refusal undoes
            // the whole selection and the caller is told nothing was forwarded.
            when(hrmRouting.assignProvider(REPORT, "", ACTING_PROVIDER))
                    .thenThrow(new IllegalArgumentException("an HRM report cannot be routed to a blank provider"));
            try (var labRoutes = mockConstruction(ProviderLabRouting.class)) {
                assertThat(CommonLabResultData.updateLabRouting(selection("42:DOC", "77:HRM"), "", user)).isFalse();

                // Hospital reports are routed first, so no lab row was written before the refusal.
                for (ProviderLabRouting route : labRoutes.constructed()) {
                    verify(route, never()).routeMagic(anyInt(), any(), anyString());
                }
            }
        }

        @Test
        void shouldDecideAccessAgainUnderTheReportLock_whenForwardedReportIsMatchedWhileWaiting() {
            // The caller checked the selection while the report was unmatched. By the time its row
            // is held it is filed to a patient whose chart this user is locked out of.
            filedToPatient(false);
            try (var labRoutes = mockConstruction(ProviderLabRouting.class)) {
                assertThatThrownBy(() -> CommonLabResultData.updateLabRouting(selection("42:DOC", "77:HRM"),
                        new String[]{"991002"}, user))
                        .isInstanceOf(SecurityException.class)
                        .hasMessage("missing required patient read access");

                // Decided with the row held, and before anything in the selection was routed.
                verify(reports).findForUpdate(REPORT);
                verifyNoInteractions(hrmRouting);
                for (ProviderLabRouting route : labRoutes.constructed()) {
                    verify(route, never()).routeMagic(anyInt(), anyString(), anyString());
                }
            }
        }

        @Test
        void shouldRefuseUnderTheReportLock_whenTheUserLacksHrmWrite() {
            when(security.hasPrivilege(user, "_hrm", "w", null)).thenReturn(false);

            assertThatThrownBy(() -> CommonLabResultData.updateLabRouting(selection("77:HRM"), new String[]{"991002"}, user))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_hrm)");

            verifyNoInteractions(hrmRouting);
        }

        @Test
        void shouldForwardNoHospitalReport_whenCallerNamesNoAuthenticatedUser() {
            assertThatThrownBy(() -> CommonLabResultData.updateLabRouting(selection("77:HRM"), "991002", null))
                    .isInstanceOf(SecurityException.class);

            verifyNoInteractions(hrmRouting);
        }

        @Test
        void shouldForwardToEachProviderOfACommaSeparatedValue_whenTheUserMayChangeTheReport() {
            filedToPatient(true);

            assertThat(CommonLabResultData.updateLabRouting(selection("77:HRM"), "991002,991003", user)).isTrue();

            verify(hrmRouting).assignProvider(REPORT, "991002", ACTING_PROVIDER);
            verify(hrmRouting).assignProvider(REPORT, "991003", ACTING_PROVIDER);
        }

        @Test
        void shouldKeepLabAndHospitalRoutingApart_whenSelectionHoldsBoth() {
            try (var labRoutes = mockConstruction(ProviderLabRouting.class)) {
                assertThat(CommonLabResultData.updateLabRouting(selection("42:DOC", "77:HRM"),
                        new String[]{"991002"}, user)).isTrue();

                assertThat(labRoutes.constructed()).hasSize(1);
                ProviderLabRouting route = labRoutes.constructed().get(0);
                verify(route).routeMagic(42, "991002", "DOC");
                verify(route, never()).routeMagic(eq(REPORT), anyString(), anyString());
                var acquisition = org.mockito.Mockito.inOrder(documents, labRouting);
                acquisition.verify(documents).findForPageMutation(42);
                acquisition.verify(labRouting).lockRoutingReport(42);
                verify(labRouting, never()).lockRoutingReport(REPORT);
                verify(labRouting, never()).findByLabNoAndLabTypeAndProviderNo(eq(REPORT), anyString(), anyString());
                verify(hrmRouting).assignProvider(REPORT, "991002", ACTING_PROVIDER);
            }
        }

        @Test
        void shouldRouteNoLab_whenTheHospitalReportInTheSelectionDoesNotExist() {
            when(reports.findForUpdate(REPORT)).thenReturn(null);
            try (var labRoutes = mockConstruction(ProviderLabRouting.class)) {
                assertThat(CommonLabResultData.updateLabRouting(selection("42:DOC", "77:HRM"),
                        new String[]{"991002"}, user)).isFalse();

                // The report is checked before any lab row is written, so nothing needs undoing.
                for (ProviderLabRouting route : labRoutes.constructed()) {
                    verify(route, never()).routeMagic(anyInt(), anyString(), anyString());
                }
            }
        }
    }

    /** Send to MRP: the report must still be filed to the patient whose MRP it goes to. */
    @Nested
    class SendingToMrp {

        private static final int OTHER_PATIENT = 4411;

        /** Files the report to another patient, whose chart the user may also read. */
        private void relinkToOtherPatient() {
            HRMDocumentToDemographic link = new HRMDocumentToDemographic();
            link.setHrmDocumentId(REPORT);
            link.setDemographicNo(OTHER_PATIENT);
            when(patientLinks.findByHrmDocumentId(REPORT)).thenReturn(List.of(link));
            when(security.isAllowedAccessToPatientRecord(user, OTHER_PATIENT)).thenReturn(true);
            when(security.hasPrivilege(user, "_demographic", "r", String.valueOf(OTHER_PATIENT))).thenReturn(true);
            when(security.hasPrivilege(user, "_hrm", "r", String.valueOf(OTHER_PATIENT))).thenReturn(true);
            when(security.hasPrivilege(user, "_hrm", "w", String.valueOf(OTHER_PATIENT))).thenReturn(true);
        }

        @Test
        void shouldSendTheReportToTheMrp_whenItIsStillFiledToThePatientOnceItsRowIsHeld() {
            filedToPatient(true);

            assertThat(CommonLabResultData.sendToPatientMrp(selection("77:HRM"), "991002", PATIENT, user)).isTrue();

            InOrder order = inOrder(reports, patientLinks, hrmRouting);
            order.verify(reports).findForUpdate(REPORT);
            order.verify(patientLinks, atLeastOnce()).findByHrmDocumentId(REPORT);
            order.verify(hrmRouting).assignProvider(REPORT, "991002", ACTING_PROVIDER);
        }

        @Test
        void shouldRouteNothing_whenTheReportIsLinkedToAnotherPatientWhileTheRequestWaitsForItsLock() {
            // The action found the report filed to PATIENT. While this request waited for the
            // report row, another user unlinked it and linked it to OTHER_PATIENT.
            filedToPatient(true);
            when(reports.findForUpdate(REPORT)).thenAnswer(held -> {
                relinkToOtherPatient();
                return new HRMDocument();
            });
            try (var labRoutes = mockConstruction(ProviderLabRouting.class)) {
                assertThatThrownBy(() -> CommonLabResultData.sendToPatientMrp(selection("42:DOC", "77:HRM"),
                        "991002", PATIENT, user))
                        .isInstanceOf(HRMReportAccess.NotFiledToPatientException.class)
                        .hasMessage("hospital report is not filed to the named patient");

                // Nothing went to the first patient's MRP, and no lab in the selection either.
                verify(reports).findForUpdate(REPORT);
                verifyNoInteractions(hrmRouting);
                for (ProviderLabRouting route : labRoutes.constructed()) {
                    verify(route, never()).routeMagic(anyInt(), anyString(), anyString());
                }
            }
        }

        @Test
        void shouldRouteNothing_whenTheReportIsUnlinkedWhileTheRequestWaitsForItsLock() {
            filedToPatient(true);
            when(reports.findForUpdate(REPORT)).thenAnswer(held -> {
                when(patientLinks.findByHrmDocumentId(REPORT)).thenReturn(List.of());
                return new HRMDocument();
            });

            assertThatThrownBy(() -> CommonLabResultData.sendToPatientMrp(selection("77:HRM"), "991002", PATIENT, user))
                    .isInstanceOf(HRMReportAccess.NotFiledToPatientException.class);

            verifyNoInteractions(hrmRouting);
        }

        @Test
        void shouldSendADocumentToTheMrp_withoutAskingWhereAHospitalReportIsFiled() {
            try (var labRoutes = mockConstruction(ProviderLabRouting.class)) {
                assertThat(CommonLabResultData.sendToPatientMrp(selection("42:DOC"), "991002", PATIENT, user)).isTrue();

                assertThat(labRoutes.constructed()).hasSize(1);
                verify(labRoutes.constructed().get(0)).routeMagic(42, "991002", "DOC");
                verifyNoInteractions(patientLinks, reports, hrmRouting);
            }
        }

        @Test
        void shouldStillDecideAccessFirst_whenTheReportIsRelinkedToAPatientTheUserMayNotRead() {
            // Access is decided before the patient: a user locked out of the new patient's chart
            // gets the refusal, not a conflict that would confirm the report moved.
            filedToPatient(true);
            when(reports.findForUpdate(REPORT)).thenAnswer(held -> {
                relinkToOtherPatient();
                when(security.isAllowedAccessToPatientRecord(user, OTHER_PATIENT)).thenReturn(false);
                return new HRMDocument();
            });

            assertThatThrownBy(() -> CommonLabResultData.sendToPatientMrp(selection("77:HRM"), "991002", PATIENT, user))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required patient read access");

            verifyNoInteractions(hrmRouting);
        }
    }
}
