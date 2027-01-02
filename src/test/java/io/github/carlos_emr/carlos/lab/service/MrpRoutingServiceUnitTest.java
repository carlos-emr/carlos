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
package io.github.carlos_emr.carlos.lab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;
import org.mockito.MockedConstruction;
import static org.mockito.Mockito.mockConstruction;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

@Tag("unit")
@Tag("lab")
@DisplayName("MrpRoutingService")
class MrpRoutingServiceUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 42;
    private static final String MRP = "101";

    private ProviderLinkingRulesService rules;
    private DemographicDao demographicDao;
    private ProviderDao providerDao;
    private HrmProviderRoutingService hrmRouting;
    private org.springframework.transaction.PlatformTransactionManager transactionManager;
    private PatientLabRoutingDao patientLabRoutingDao;
    private ProviderLabRoutingDao providerLabRoutingDao;
    private io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao cmlDao;
    private MockedStatic<CommonLabResultData> labResults;
    private MrpRoutingService service;
    private MockedConstruction<CommonLabResultData> matchingLabs;
    private MockedConstruction<ProviderLabRouting> routers;

    @BeforeEach
    void setUp() {
        // CommonLabResultData resolves these in its static initializer.
        patientLabRoutingDao = createAndRegisterMock(PatientLabRoutingDao.class);
        var messages = mock(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        when(messages.find(anyInt())).thenReturn(new io.github.carlos_emr.carlos.commn.model.Hl7TextMessage());
        providerLabRoutingDao = createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        cmlDao = mock(io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao.class);
        var measurements = mock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class);
        var review = new LabAssignmentReviewService(
                patientLabRoutingDao,
                measurements,
                security,
                mock(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao.class),
                mock(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao.class),
                messages,
                mock(io.github.carlos_emr.carlos.commn.dao.MdsMSHDao.class),
                cmlDao,
                mock(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MessageDao.class));
        labResults = mockStatic(CommonLabResultData.class);
        matchingLabs = mockConstruction(CommonLabResultData.class, (mock, context) ->
                when(mock.getMatchingLabsForMutation(anyString(), anyString())).thenReturn("555"));
        routers = mockConstruction(ProviderLabRouting.class);

        rules = mock(ProviderLinkingRulesService.class);
        demographicDao = mock(DemographicDao.class);
        providerDao = mock(ProviderDao.class);
        hrmRouting = mock(HrmProviderRoutingService.class);
        transactionManager = mock(org.springframework.transaction.PlatformTransactionManager.class);
        service = new MrpRoutingService(rules, demographicDao, providerDao, hrmRouting, transactionManager,
                providerLabRoutingDao, patientLabRoutingDao,
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao.class),
                measurements, messages, mock(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class),
                review, mock(io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService.class));
    }

    @AfterEach
    void tearDown() {
        routers.close();
        matchingLabs.close();
        labResults.close();
    }

    private void givenPatientWithMrp(String providerNo) {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(PATIENT);
        demographic.setProviderNo(providerNo);
        when(demographicDao.getDemographicById(PATIENT)).thenReturn(demographic);
    }

    private void givenProvider(String providerNo, String status) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setStatus(status);
        when(providerDao.getProvider(providerNo)).thenReturn(provider);
    }

    @Nested
    @DisplayName("HL7 upload decision")
    class UploadDecision {

        @Test
        @DisplayName("should not route to the MRP when the rules are off")
        void shouldNotRoute_whenRulesAreOff() {
            givenProvider(MRP, "1");
            assertThat(service.shouldRouteUploadToMrp(MRP)).isFalse();
            verifyNoInteractions(providerDao);
        }

        @Test
        @DisplayName("should route to an active MRP when the rules are on")
        void shouldRoute_whenRulesAreOnAndMrpIsActive() {
            when(rules.isEnabled()).thenReturn(true);
            givenProvider(MRP, "1");
            assertThat(service.shouldRouteUploadToMrp(" 101 ")).isTrue();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"0", "-1", "  "})
        @DisplayName("should skip a patient with no MRP")
        void shouldNotRoute_whenThereIsNoMrp(String mrp) {
            when(rules.isEnabled()).thenReturn(true);
            assertThat(service.shouldRouteUploadToMrp(mrp)).isFalse();
            verifyNoInteractions(providerDao);
        }

        @Test
        @DisplayName("should skip an inactive or unknown MRP")
        void shouldNotRoute_whenMrpIsInactiveOrUnknown() {
            when(rules.isEnabled()).thenReturn(true);
            givenProvider(MRP, "0");
            assertThat(service.shouldRouteUploadToMrp(MRP)).isFalse();
            assertThat(service.shouldRouteUploadToMrp("999")).isFalse();
        }

        @Test
        @DisplayName("should audit an upload routing without report content")
        void shouldAuditUploadRouting_withIdentifiersOnly() {
            service.recordUploadRouting("555", " 101 ", "999998");
            logActionMock.verify(() -> LogAction.addLog(eq("999998"), eq(MrpRoutingService.AUDIT_ACTION),
                    eq(MrpRoutingService.AUDIT_CONTENT), eq("HL7:555"), isNull(), isNull(), eq("mrp=101")));
        }
    }


    @Nested
    @DisplayName("matched provider reach (#7112)")
    class MatchedProviderReach {

        private IncomingLabRulesDao forwardingRules;

        @BeforeEach
        void setUpForwardingRules() {
            // ForwardingRules looks its DAO up through SpringUtils.
            forwardingRules = createAndRegisterMock(IncomingLabRulesDao.class);
            when(forwardingRules.findRules(anyString())).thenReturn(new java.util.ArrayList<>());
        }

        private void givenForwarding(String fromProviderNo, String toProviderNo, String forwardType) {
            IncomingLabRules rule = new IncomingLabRules();
            rule.setProviderNo(fromProviderNo);
            rule.setFrwdProviderNo(toProviderNo);
            rule.addForwardType(forwardType);
            Provider recipient = new Provider();
            recipient.setProviderNo(toProviderNo);
            java.util.List<Object[]> rows = new java.util.ArrayList<>();
            rows.add(new Object[] {rule, recipient});
            when(forwardingRules.findRules(fromProviderNo)).thenReturn(rows);
        }

        @Test
        @DisplayName("should reach an inbox when the matched provider is active")
        void shouldReachInbox_whenProviderIsActive() {
            givenProvider("201", "1");
            assertThat(service.reachesActiveInbox(" 201 ", "HL7")).isTrue();
        }

        @Test
        @DisplayName("should reach an inbox when an inactive provider forwards to an active covering provider")
        void shouldReachInbox_whenInactiveProviderForwardsToActiveProvider() {
            givenProvider("201", "0");
            givenProvider("202", "1");
            givenForwarding("201", "202", "HL7");
            assertThat(service.reachesActiveInbox("201", "HL7")).isTrue();
        }

        @Test
        @DisplayName("should follow a chain of inactive providers to an active one")
        void shouldReachInbox_whenForwardingChainEndsAtActiveProvider() {
            givenProvider("201", "0");
            givenProvider("202", "0");
            givenProvider("203", "1");
            givenForwarding("201", "202", "HL7");
            givenForwarding("202", "203", "HL7");
            assertThat(service.reachesActiveInbox("201", "HL7")).isTrue();
        }

        @Test
        @DisplayName("should not reach an inbox when an inactive provider has no forwarding rule")
        void shouldNotReachInbox_whenInactiveProviderHasNoForwardingRule() {
            givenProvider("201", "0");
            assertThat(service.reachesActiveInbox("201", "HL7")).isFalse();
        }

        @Test
        @DisplayName("should ignore a forwarding rule that does not cover HL7 labs")
        void shouldNotReachInbox_whenForwardingRuleIsForAnotherType() {
            givenProvider("201", "0");
            givenProvider("202", "1");
            givenForwarding("201", "202", "DOC");
            assertThat(service.reachesActiveInbox("201", "HL7")).isFalse();
        }

        @Test
        @DisplayName("should stop on a forwarding cycle of inactive providers")
        void shouldNotReachInbox_whenForwardingCycleHasNoActiveProvider() {
            givenProvider("201", "0");
            givenProvider("202", "0");
            givenForwarding("201", "202", "HL7");
            givenForwarding("202", "201", "HL7");
            assertThat(service.reachesActiveInbox("201", "HL7")).isFalse();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"  "})
        @DisplayName("should not reach an inbox for a blank provider number")
        void shouldNotReachInbox_forBlankProviderNumber(String providerNo) {
            assertThat(service.reachesActiveInbox(providerNo, "HL7")).isFalse();
            verifyNoInteractions(forwardingRules);
        }
    }

    @Test
    void shouldTrackFallbackProvenance_whenRulesAreOff() {
        givenPatientWithMrp(MRP);
        givenProvider(MRP, "1");
        var match = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        match.setDemographicNo(PATIENT);
        when(patientLabRoutingDao.findByLabNoAndLabType(555, "HL7")).thenReturn(java.util.List.of(match));
        assertThat(service.routeUploadedFallbackToMrp("555", "actor")).isTrue();
        verify(routers.constructed().get(0)).reconcileMrpRouting(555, "HL7", PATIENT, MRP);
        verifyNoInteractions(rules);
    }

    @Test
    void shouldDeclineInactiveFallback_whenNoOrdererMatched() {
        givenPatientWithMrp(MRP);
        givenProvider(MRP, "0");
        var match = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        match.setDemographicNo(PATIENT);
        when(patientLabRoutingDao.findByLabNoAndLabType(555, "HL7")).thenReturn(java.util.List.of(match));
        assertThat(service.routeUploadedFallbackToMrp("555", "actor")).isFalse();
        assertThat(routers.constructed()).isEmpty();
        verifyNoInteractions(rules);
    }

    @Nested
    @DisplayName("manual lab match")
    class LabMatch {

        @Test
        @DisplayName("should do nothing when the rules are off")
        void shouldDoNothing_whenRulesAreOff() {
            assertThat(service.routeMatchedLabToMrp("555", "HL7", PATIENT, "999998")).isFalse();
            labResults.verifyNoInteractions();
            verifyNoInteractions(demographicDao);
            logActionMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should route every version of the lab to the MRP and audit it")
        void shouldRouteLabToMrp_whenRulesAreOn() {
            when(rules.isEnabled()).thenReturn(true);
            givenPatientWithMrp(MRP);
            givenProvider(MRP, "1");
            routers.close();
            routers = mockConstruction(ProviderLabRouting.class, (mock, context) ->
                    when(mock.reconcileMrpRouting(555, "HL7", PATIENT, MRP)).thenReturn(true));

            assertThat(service.routeMatchedLabToMrp("555", "HL7", PATIENT, "999998")).isTrue();

            verify(routers.constructed().get(0)).reconcileMrpRouting(555, "HL7", PATIENT, MRP);
            logActionMock.verify(() -> LogAction.addLog(eq("999998"), eq(MrpRoutingService.AUDIT_ACTION),
                    eq(MrpRoutingService.AUDIT_CONTENT), eq("HL7:555"), isNull(), eq("42"), eq("mrp=101")));
        }

        @Test
        @DisplayName("should not audit a routing that failed")
        void shouldReportFailure_whenRoutingFails() {
            when(rules.isEnabled()).thenReturn(true);
            givenPatientWithMrp(MRP);
            givenProvider(MRP, "1");
            routers.close();
            routers = mockConstruction(ProviderLabRouting.class, (mock, context) ->
                    when(mock.reconcileMrpRouting(555, "HL7", PATIENT, MRP))
                            .thenThrow(new IllegalStateException("routing failed")));

            assertThatThrownBy(() -> service.routeMatchedLabToMrp("555", "HL7", PATIENT, "999998"))
                    .isInstanceOf(IllegalStateException.class);
            logActionMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(strings = {"0", "-1"})
        @NullAndEmptySource
        @DisplayName("should skip a patient whose MRP is missing")
        void shouldSkip_whenPatientHasNoMrp(String mrp) {
            when(rules.isEnabled()).thenReturn(true);
            givenPatientWithMrp(mrp);

            assertThat(service.routeMatchedLabToMrp("555", "HL7", PATIENT, "999998")).isFalse();
            labResults.verifyNoInteractions();
        }

        @Test
        @DisplayName("should skip a patient whose MRP is no longer active")
        void shouldSkip_whenMrpIsInactive() {
            when(rules.isEnabled()).thenReturn(true);
            givenPatientWithMrp(MRP);
            givenProvider(MRP, "0");

            assertThat(service.routeMatchedLabToMrp("555", "HL7", PATIENT, "999998")).isFalse();
            labResults.verifyNoInteractions();
        }

        @Test
        @DisplayName("should skip a patient that does not exist")
        void shouldSkip_whenPatientIsUnknown() {
            when(rules.isEnabled()).thenReturn(true);
            assertThat(service.routeMatchedLabToMrp("555", "HL7", PATIENT, "999998")).isFalse();
            assertThat(service.routeMatchedLabToMrp("555", "HL7", null, "999998")).isFalse();
            labResults.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(strings = {"DOC", "HRM"})
        @DisplayName("should leave eDocuments and HRM reports to their own paths")
        void shouldIgnore_forNonLabTypes(String labType) {
            when(rules.isEnabled()).thenReturn(true);
            givenPatientWithMrp(MRP);
            givenProvider(MRP, "1");

            assertThat(service.routeMatchedLabToMrp("555", labType, PATIENT, "999998")).isFalse();
            labResults.verifyNoInteractions();
        }
    }

    @Nested
    @DisplayName("manual HRM match")
    class HrmMatch {
        @Test
        void shouldNotAudit_whenMrpAlreadyHasAccess() {
            when(rules.isEnabled()).thenReturn(true);
            givenPatientWithMrp(MRP);
            givenProvider(MRP, "1");
            assertThat(service.routeMatchedHrmToMrp(7, PATIENT, "999998")).isFalse();
            logActionMock.verifyNoInteractions();
        }


        @Test
        @DisplayName("should do nothing when the rules are off")
        void shouldDoNothing_whenRulesAreOff() {
            assertThat(service.routeMatchedHrmToMrp(7, PATIENT, "999998")).isFalse();
            verify(hrmRouting).reconcileMrpRouting(7, PATIENT, null);
            verifyNoInteractions(demographicDao);
        }

        @Test
        @DisplayName("should assign the report to the MRP through the HRM routing service")
        void shouldAssignReportToMrp_whenRulesAreOn() {
            when(rules.isEnabled()).thenReturn(true);
            givenPatientWithMrp(MRP);
            givenProvider(MRP, "1");
            when(hrmRouting.reconcileMrpRouting(7, PATIENT, MRP)).thenReturn(true);

            assertThat(service.routeMatchedHrmToMrp(7, PATIENT, "999998")).isTrue();

            verify(hrmRouting).reconcileMrpRouting(7, PATIENT, MRP);
            logActionMock.verify(() -> LogAction.addLog(eq("999998"), eq(MrpRoutingService.AUDIT_ACTION),
                    eq(MrpRoutingService.AUDIT_CONTENT), eq("HRM:7"), isNull(), eq("42"), eq("mrp=101")));
        }

        @Test
        @DisplayName("should audit an HRM routing only once the match commits")
        void shouldDeferAudit_untilTransactionCommits() {
            when(rules.isEnabled()).thenReturn(true);
            givenPatientWithMrp(MRP);
            givenProvider(MRP, "1");
            when(hrmRouting.reconcileMrpRouting(7, PATIENT, MRP)).thenReturn(true);
            org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
            try {
                service.routeMatchedHrmToMrp(7, PATIENT, "999998");
                logActionMock.verifyNoInteractions();

                org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations()
                        .forEach(org.springframework.transaction.support.TransactionSynchronization::afterCommit);

                logActionMock.verify(() -> LogAction.addLog(eq("999998"), eq(MrpRoutingService.AUDIT_ACTION),
                        eq(MrpRoutingService.AUDIT_CONTENT), eq("HRM:7"), isNull(), eq("42"), eq("mrp=101")));
            } finally {
                org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
            }
        }

        @Test
        @DisplayName("should leave no audit entry for a match that rolls back")
        void shouldNotAudit_whenTransactionRollsBack() {
            // The packaged install once logged "route to MRP" for an HRM match whose transaction
            // then failed at flush: the MRP never received the report, yet the audit said so.
            when(rules.isEnabled()).thenReturn(true);
            givenPatientWithMrp(MRP);
            givenProvider(MRP, "1");
            when(hrmRouting.reconcileMrpRouting(7, PATIENT, MRP)).thenReturn(true);
            org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
            try {
                service.routeMatchedHrmToMrp(7, PATIENT, "999998");
                org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations()
                        .forEach(sync -> sync.afterCompletion(
                                org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK));
                logActionMock.verifyNoInteractions();
            } finally {
                org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
            }
        }

        @Test
        @DisplayName("should not route an HRM report to an MRP of 0")
        void shouldSkip_whenMrpIsZero() {
            when(rules.isEnabled()).thenReturn(true);
            givenPatientWithMrp("0");

            assertThat(service.routeMatchedHrmToMrp(7, PATIENT, "999998")).isFalse();
            verify(hrmRouting, never()).assignProvider(anyInt(), anyString(), any());
        }
    }

    @Nested
    @DisplayName("Patient lab match transaction routing")
    class PatientLabMatchRouting {

        @Test
        @DisplayName("should execute HL7 patient match through LabMeasurementFilingService")
        void shouldDelegateToLabMeasurementFiling_whenLabTypeIsHl7() {
            givenPatientWithMrp(MRP);
            labResults.when(() -> CommonLabResultData.updatePatientLabRouting(
                            org.mockito.ArgumentMatchers.anyList(), eq(Integer.toString(PATIENT)), eq("HL7")))
                    .thenReturn(true);
            try (var filing = mockStatic(io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService.class)) {
                filing.when(() -> io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService
                                .executeWithFiling(any(), any()))
                        .thenAnswer(inv -> {
                            org.springframework.transaction.support.TransactionCallback<?> cb = inv.getArgument(1);
                            return cb.doInTransaction(null);
                        });

                service.matchPatientLab("555", "HL7", PATIENT, "999998");

                filing.verify(() -> io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService
                        .executeWithFiling(any(), any()));
                labResults.verify(() -> CommonLabResultData.updatePatientLabRouting(
                        eq(java.util.List.of(555)), eq(Integer.toString(PATIENT)), eq("HL7")));
            }
        }

        @Test
        @DisplayName("should execute non-HL7 patient match directly in TransactionTemplate without measurement filing")
        void shouldExecuteDirectlyWithoutFiling_whenLabTypeIsCml() {
            givenPatientWithMrp(MRP);
            when(cmlDao.find(555)).thenReturn(new io.github.carlos_emr.carlos.commn.model.LabPatientPhysicianInfo());
            labResults.when(() -> CommonLabResultData.updatePatientLabRouting(
                            org.mockito.ArgumentMatchers.anyList(), eq(Integer.toString(PATIENT)), eq("CML")))
                    .thenReturn(true);
            try (var filing = mockStatic(io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService.class)) {
                service.matchPatientLab("555", "CML", PATIENT, "999998");

                filing.verifyNoInteractions();
                verify(transactionManager).getTransaction(any());
                verify(transactionManager).commit(any());
                labResults.verify(() -> CommonLabResultData.updatePatientLabRouting(
                        eq(java.util.List.of(555)), eq(Integer.toString(PATIENT)), eq("CML")));
            }
        }
    }
}
