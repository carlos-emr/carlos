/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.mockito.ArgumentMatchers.anyString;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link RxAddAllergyController}, focused on the "archive old allergy"
 * branch that regressed to an IDOR (issue #2467): the audit log must only record
 * an archive when {@link RxPatientData.Patient#deleteAllergy(int)} actually
 * archived a record owned by the session patient.
 *
 * @since 2026-07-06
 */
@DisplayName("RxAddAllergyController Unit Tests")
@Tag("unit")
@Tag("rx")
class RxAddAllergyControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    @Mock
    private RxPatientData.Patient mockRxPatient;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private RxAddAllergyController action;

    @BeforeEach
    void setUp() {
        // Bootstrap mock in case this is the first time RxPatientData.Patient is
        // initialized in this JVM/fork: its <clinit> resolves AllergyDao via
        // SpringUtils.getBean, and an unmocked failure here permanently poisons
        // the class (NoClassDefFoundError) for every other test in the same fork.
        registerMock(AllergyDao.class, mock(AllergyDao.class));

        mocks = MockitoAnnotations.openMocks(this);
        registerLinkedCharts();
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_allergy"), eq("w"), isNull()))
                .thenReturn(true);
        // Patient-level Rx access (the shared Rx write check, #3908) is granted unless a test denies it.
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("provider1");

        mockRequest.setParameter("type", "1");
        mockRequest.setParameter("startDate", "");
        mockRequest.setParameter("formDemographicNo", "123");
        // The request names its patient; the write resolver refuses one that does not (#3875).
        mockRequest.setParameter("demographicNo", "123");
        openRxForPatient();

        when(registerAllergyTransaction().findForUpdate(123)).thenReturn(new Demographic());
        when(mockRxPatient.getActiveAllergies()).thenReturn(new Allergy[0]);
        action = newController(RxAddAllergyController.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    private DemographicDao openCarlosRx() {
        mockRequest.setAttribute(CarlosRxFilter.class.getName(), Boolean.TRUE);
        return registerAllergyTransaction();
    }

    private DemographicMergeResolver registerLinkedCharts(int... children) {
        var merges = mock(DemographicMergeResolver.class);
        when(merges.findHead(123)).thenReturn(123);
        var tail = new java.util.ArrayList<String>();
        for (int child : children) {
            when(merges.findHead(child)).thenReturn(123);
            tail.add(Integer.toString(child));
        }
        when(merges.getTail(123)).thenReturn(tail);
        registerMock(DemographicMergeResolver.class, merges);
        return merges;
    }

    private DemographicDao registerAllergyTransaction() {
        var transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        registerMock(PlatformTransactionManager.class, transactions);
        var patients = mock(DemographicDao.class);
        registerMock(DemographicDao.class, patients);
        return patients;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRejectStaleDrugAllergy_afterNkdaInEitherWorkspace(boolean carlosRx) throws Exception {
        if (carlosRx) mockRequest.setAttribute(CarlosRxFilter.class.getName(), Boolean.TRUE);
        var nkda = new Allergy();
        nkda.setDemographicNo(123);
        nkda.setId(42);
        nkda.setTypeCode(0);
        nkda.setDescription("No Known Drug Allergies");
        when(mockRxPatient.getActiveAllergies()).thenReturn(new Allergy[]{nkda});
        mockRequest.setParameter("type", "14");
        mockRequest.setParameter("name", "Penicillin");
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        verify(mockRxPatient, never()).addAllergy(any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRequireLinkedNkdaResolutionOnItsOwnChart_beforeAddingDrugAllergy(boolean carlosRx) throws Exception {
        if (carlosRx) mockRequest.setAttribute(CarlosRxFilter.class.getName(), Boolean.TRUE);
        registerLinkedCharts(456);
        var linked = new Allergy();
        linked.setId(42);
        linked.setDemographicNo(456);
        linked.setTypeCode(0);
        linked.setDescription("NKDA");
        when(mockRxPatient.getActiveAllergies()).thenReturn(new Allergy[]{linked}, new Allergy[0]);
        mockRequest.setParameter("type", "14");
        mockRequest.setParameter("name", "Penicillin");

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        verify(mockRxPatient, never()).addAllergy(any(), any());

        // The owner chart has since inactivated the linked entry. Retry on the original chart.
        mockResponse = new MockHttpServletResponse();
        action = newController(RxAddAllergyController.class);
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        assertThat(action.getDemographicNo()).isEqualTo(123);
        verify(mockRxPatient).addAllergy(any(), any());
        verify(mockRxPatient, never()).amendActiveAllergy(any(), any(), anyInt());
        assertThat(linked.getArchived()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "", "2147483648"})
    void shouldRejectAnAmendmentBeforeWriting_whenTypeIsInvalid(String type) throws Exception {
        var original = new Allergy();
        original.setId(42);
        when(mockRxPatient.getAllergy(42)).thenReturn(original);
        mockRequest.setParameter("allergyToArchive", "42");
        mockRequest.setParameter("type", type);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(mockRxPatient, never()).amendActiveAllergy(any(), any(), anyInt());
        verify(mockRxPatient, never()).addAllergy(any(), any());
    }

    @Test
    void shouldWarnAndRetainKnownReactions_whenALinkedChartCannotBeRead() {
        openCarlosRx();
        var merges = registerLinkedCharts(456, 789);
        var dao = mock(AllergyDao.class);
        registerMock(AllergyDao.class, dao);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 789)).thenReturn(false);
        var nkda = new Allergy();
        nkda.setDemographicNo(123);
        nkda.setId(42);
        nkda.setTypeCode(0);
        nkda.setDescription("NKDA");
        var reaction = new Allergy();
        reaction.setDemographicNo(123);
        reaction.setTypeCode(14);
        var linked = new Allergy();
        linked.setDemographicNo(456);
        linked.setTypeCode(14);
        linked.setSeverityOfReaction("3");
        when(dao.findActiveAllergies(456)).thenReturn(java.util.List.of(linked));
        Allergy[] visible = {nkda, reaction};

        var sidebar = CarlosRxAllergyWrite.forSidebar(mockLoggedInInfo, 123, visible);

        assertThat(sidebar.complete()).isFalse();
        assertThat(sidebar.entries()).containsExactly(linked, reaction);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> CarlosRxAllergyWrite.forReview(mockLoggedInInfo, 123, visible))
                .isInstanceOf(SecurityException.class);
        verify(dao, never()).findActiveAllergies(789);
        when(merges.findHead(123)).thenReturn(null);
        var unresolved = CarlosRxAllergyWrite.forSidebar(mockLoggedInInfo, 123, new Allergy[]{nkda});
        assertThat(unresolved.complete()).isFalse();
        assertThat(unresolved.entries()).isEmpty();
    }

    @Test
    void shouldDiscardDetachedReactions_whenMembershipChangesDuringReview() {
        var merges = registerLinkedCharts(456);
        when(merges.getTail(123)).thenReturn(new java.util.ArrayList<>(java.util.List.of("456")), new java.util.ArrayList<>());
        var dao = mock(AllergyDao.class);
        registerMock(AllergyDao.class, dao);
        var linked = new Allergy();
        linked.setDemographicNo(456);
        when(dao.findActiveAllergies(456)).thenReturn(java.util.List.of(linked));
        var local = new Allergy();
        local.setDemographicNo(123);

        var sidebar = CarlosRxAllergyWrite.forSidebar(mockLoggedInInfo, 123, new Allergy[]{local});

        assertThat(sidebar.complete()).isFalse();
        assertThat(sidebar.entries()).containsExactly(local);
        verify(dao).findActiveAllergies(456);
    }

    private static DemographicMerged merge(int child, int primary) {
        var link = new DemographicMerged();
        link.setDemographicNo(child);
        link.setMergedTo(primary);
        return link;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseAmbiguousCharts_evenWhenTheMergedDaoPreloadedThem(boolean preloaded) throws Exception {
        var links = mock(DemographicMergedDao.class);
        var valid = merge(456, 123);
        var ambiguous = merge(789, 123);
        when(links.findCurrentByMergedTo(123)).thenReturn(List.of(ambiguous, valid));
        when(links.findCurrentByDemographicNo(456)).thenReturn(List.of(valid));
        when(links.findCurrentByDemographicNo(789)).thenReturn(List.of(ambiguous, merge(789, 999)));
        registerMock(DemographicMergeResolver.class, new DemographicMergeResolver(links));
        var dao = createAndRegisterMock(AllergyDao.class);
        var reaction = new Allergy();
        reaction.setId(1);
        reaction.setDemographicNo(456);
        reaction.setTypeCode(14);
        when(dao.findActiveAllergies(456)).thenReturn(List.of(reaction));
        var other = new Allergy();
        other.setId(2);
        other.setDemographicNo(789);
        other.setTypeCode(14);
        Allergy[] visible = preloaded ? new Allergy[]{other} : new Allergy[0];
        when(mockRxPatient.getActiveAllergies()).thenReturn(visible);

        var sidebar = CarlosRxAllergyWrite.forSidebar(mockLoggedInInfo, 123, visible);
        assertThat(sidebar.complete()).isFalse();
        assertThat(sidebar.entries()).containsExactly(reaction);
        assertThatThrownBy(() -> CarlosRxAllergyWrite.forReview(mockLoggedInInfo, 123, visible))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> CarlosRxAllergyWrite.history(mockLoggedInInfo, 123, visible))
                .isInstanceOf(IllegalStateException.class);
        mockRequest.setParameter("name", "Penicillin");
        mockRequest.setParameter("type", "14");
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        verify(mockRxPatient, never()).addAllergy(any(), any());
        verify(dao, never()).findActiveAllergies(789);
        verify(dao, never()).findAllergies(789);
    }

    @Test
    void shouldDropRowsDetachedBeforeTheFirstMembershipRead_andWithholdNkda() {
        registerLinkedCharts(456);
        var local = new Allergy();
        local.setId(1);
        local.setDemographicNo(123);
        local.setTypeCode(0);
        local.setDescription("NKDA");
        var retained = new Allergy();
        retained.setId(2);
        retained.setDemographicNo(456);
        retained.setNonDrug(true);
        var detached = new Allergy();
        detached.setId(3);
        detached.setDemographicNo(789);
        Allergy[] visible = {local, retained, detached};
        when(mockRxPatient.getActiveAllergies()).thenReturn(visible);

        var sidebar = CarlosRxAllergyWrite.forSidebar(mockLoggedInInfo, 123, visible);
        assertThat(sidebar.complete()).isFalse();
        assertThat(sidebar.entries()).containsExactly(retained);
        assertThatThrownBy(() -> CarlosRxAllergyWrite.summary(mockLoggedInInfo, 123, visible))
                .isInstanceOf(IllegalStateException.class);
        assertThat(CarlosRxAllergyWrite.apply(mockLoggedInInfo, mockRxPatient, retained, null,
                () -> { throw new AssertionError("incomplete review must block the write"); })).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepOtherReactions_whenAChildBecomesAmbiguousOrUnavailableDuringReview(boolean ambiguousLink) {
        var merges = registerLinkedCharts(456, 789);
        var initial = when(merges.findHead(789)).thenReturn(123);
        if (ambiguousLink) initial.thenReturn(null);
        else initial.thenThrow(new IllegalStateException("lookup unavailable"));
        var retained = new Allergy();
        retained.setId(1);
        retained.setDemographicNo(456);
        var ambiguous = new Allergy();
        ambiguous.setId(2);
        ambiguous.setDemographicNo(789);

        var sidebar = CarlosRxAllergyWrite.forSidebar(mockLoggedInInfo, 123, new Allergy[]{retained, ambiguous});
        assertThat(sidebar.complete()).isFalse();
        assertThat(sidebar.entries()).containsExactly(retained);
    }

    @Test
    void shouldWithholdNkdaAndRefuseChecks_whenPrimaryChangesDuringReview() {
        openCarlosRx();
        var merges = mock(DemographicMergeResolver.class);
        when(merges.findHead(123)).thenReturn(123, 456, 123, 456, 123, 456);
        registerMock(DemographicMergeResolver.class, merges);
        var nkda = new Allergy();
        nkda.setDemographicNo(123);
        nkda.setTypeCode(0);
        nkda.setDescription("NKDA");
        Allergy[] visible = {nkda};

        var sidebar = CarlosRxAllergyWrite.forSidebar(mockLoggedInInfo, 123, visible);
        assertThat(sidebar.complete()).isFalse();
        assertThat(sidebar.entries()).isEmpty();
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> CarlosRxAllergyWrite.forReview(mockLoggedInInfo, 123, visible))
                .isInstanceOf(IllegalStateException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> CarlosRxAllergyWrite.history(mockLoggedInInfo, 123, visible))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldIncludeNewlyLinkedAllergy_whenMergeCompletesAfterTheInitialRead() {
        var patients = openCarlosRx();
        registerLinkedCharts(456);
        when(patients.getMergedDemographics(123)).thenReturn(java.util.List.of(456));
        var dao = mock(AllergyDao.class);
        registerMock(AllergyDao.class, dao);
        var reaction = new Allergy();
        reaction.setDemographicNo(456);
        reaction.setTypeCode(14);
        when(dao.findActiveAllergies(456)).thenReturn(java.util.List.of(reaction));

        var sidebar = CarlosRxAllergyWrite.forSidebar(mockLoggedInInfo, 123, new Allergy[0]);

        assertThat(sidebar.complete()).isTrue();
        assertThat(sidebar.entries()).containsExactly(reaction);
        assertThat(CarlosRxAllergyWrite.forReview(mockLoggedInInfo, 123, sidebar.entries())).containsExactly(reaction);
        verify(dao).findActiveAllergies(456);
    }

    @Test
    void shouldRejectNkda_whenTheMergedDaoIncludesADirectChildReaction() {
        var patients = openCarlosRx();
        when(patients.findForUpdate(123)).thenReturn(new Demographic());
        registerLinkedCharts(456);
        var reaction = new Allergy();
        reaction.setDemographicNo(456);
        reaction.setTypeCode(14);
        Allergy[] active = {reaction};
        when(mockRxPatient.getActiveAllergies()).thenReturn(active);
        var nkda = new Allergy();
        nkda.setTypeCode(0);
        nkda.setDescription("NKDA");
        assertThat(CarlosRxAllergyWrite.apply(mockLoggedInInfo, mockRxPatient, nkda, null,
                () -> { throw new AssertionError("conflicting NKDA must not be saved"); })).isFalse();
        var sidebar = CarlosRxAllergyWrite.forSidebar(mockLoggedInInfo, 123, active);
        assertThat(sidebar.complete()).isTrue();
        assertThat(sidebar.entries()).containsExactly(reaction);
    }

    @Test
    void shouldIncludeNestedChartsAndRefuseConflictingNkda_underThePrimaryLock() throws Exception {
        var patients = openCarlosRx();
        when(patients.findForUpdate(123)).thenReturn(new Demographic());
        var merges = registerLinkedCharts(456, 789);
        var allergies = mock(AllergyDao.class);
        registerMock(AllergyDao.class, allergies);
        var drug = new Allergy();
        drug.setDemographicNo(789);
        drug.setTypeCode(14);
        when(allergies.findActiveAllergies(789)).thenReturn(java.util.List.of(drug));
        mockRequest.setParameter("type", "0");
        mockRequest.setParameter("name", "No Known Drug Allergies");
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        var order = org.mockito.Mockito.inOrder(patients, allergies);
        order.verify(patients).findForUpdate(123);
        order.verify(allergies).findActiveAllergies(789);
        verify(mockRxPatient, never()).addAllergy(any(), any());
        verify(allergies).findActiveAllergies(456);
        assertThat(CarlosRxAllergyWrite.forReview(mockLoggedInInfo, 123, new Allergy[0])).containsExactly(drug);
        var nkda = new Allergy();
        nkda.setDemographicNo(123);
        nkda.setId(1);
        nkda.setTypeCode(0);
        nkda.setDescription("NKDA");
        Allergy[] visible = {nkda};
        assertThat(CarlosRxAllergyWrite.summary(mockLoggedInInfo, 123, visible)).containsExactly(drug);
        var sidebar = CarlosRxAllergyWrite.forSidebar(mockLoggedInInfo, 123, visible);
        assertThat(sidebar.complete()).isTrue();
        assertThat(sidebar.entries()).containsExactly(nkda, drug);
        when(allergies.findAllergies(789)).thenReturn(java.util.List.of(drug));
        assertThat(CarlosRxAllergyWrite.history(mockLoggedInInfo, 123, visible)).containsExactly(nkda, drug);
        when(allergies.findActiveAllergies(789)).thenReturn(java.util.List.of());
        assertThat(CarlosRxAllergyWrite.summary(mockLoggedInInfo, 123, visible)).containsExactly(nkda);
        when(merges.findHead(123)).thenReturn(null);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> CarlosRxAllergyWrite.forReview(mockLoggedInInfo, 123, visible))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRejectNkda_whenAnotherWindowAddedADrugAllergy() throws Exception {
        var patients = openCarlosRx();
        when(patients.findForUpdate(123)).thenReturn(new Demographic());
        mockRequest.setParameter("type", "0");
        mockRequest.setParameter("name", "No Known Drug Allergies");
        Allergy drug = new Allergy();
        drug.setDemographicNo(123);
        drug.setTypeCode(14);
        when(mockRxPatient.getActiveAllergies()).thenReturn(new Allergy[]{drug});

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        var order = org.mockito.Mockito.inOrder(patients, mockRxPatient);
        order.verify(patients).findForUpdate(123);
        order.verify(mockRxPatient).getActiveAllergies();
        verify(mockRxPatient, never()).addAllergy(any(), any());
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseAllergySave_whenThePatientCannotBeLocked() throws Exception {
        openCarlosRx();
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        verify(mockRxPatient, never()).addAllergy(any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReplaceOnlyTheConfirmedNkda_whenSavingADrugAllergy(boolean anotherNkda) throws Exception {
        var patients = openCarlosRx();
        when(patients.findForUpdate(123)).thenReturn(new Demographic());
        var nkda = new Allergy();
        nkda.setDemographicNo(123);
        nkda.setId(42);
        nkda.setTypeCode(0);
        nkda.setDescription("No Known Drug Allergies");
        var other = new Allergy();
        other.setDemographicNo(123);
        other.setId(43);
        other.setTypeCode(0);
        other.setDescription(anotherNkda ? "No Known Drug Allergies" : "Latex");
        other.setNonDrug(true);
        when(mockRxPatient.getAllergy(42)).thenReturn(nkda);
        when(mockRxPatient.getActiveAllergies()).thenReturn(new Allergy[]{nkda, other});
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(true);
        mockRequest.setParameter("allergyToArchive", "42");
        mockRequest.setParameter("name", "Compounded drug");
        mockRequest.setParameter("type", "0");
        mockRequest.setParameter("nonDrug", "off");

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(anotherNkda ? PageSupport.NONE : PageSupport.SUCCESS);
        verify(mockRxPatient, times(anotherNkda ? 0 : 1)).amendActiveAllergy(any(), any(), eq(42));
        verify(mockRxPatient, never()).addAllergy(any(), any());
    }

    @Test
    @DisplayName("should throw SecurityException when missing _allergy privilege")
    void shouldThrowSecurityException_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_allergy"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> PageRequests.answer(action, mockSecurityInfoManager, mockRequest, mockResponse))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_allergy");
        verify(mockRxPatient, never()).addAllergy(any(), any());
    }

    @Test
    @DisplayName("should reject a non-POST request before adding an allergy")
    void shouldRejectAdd_whenRequestMethodIsNotPost() throws Exception {
        mockRequest.setMethod("GET");

        String result = PageRequests.answer(action, mockSecurityInfoManager, mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(mockRxPatient, never()).addAllergy(any(), any());
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should reject a lower-case post request before adding an allergy")
    void shouldRejectAdd_whenRequestMethodIsLowerCasePost() throws Exception {
        mockRequest.setMethod("post");

        String result = PageRequests.answer(action, mockSecurityInfoManager, mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(mockRxPatient, never()).addAllergy(any(), any());
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should reject a missing rendered patient context before adding an allergy")
    void shouldRejectAdd_whenFormDemographicNoIsMissing() throws Exception {
        mockRequest.removeParameter("formDemographicNo");

        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(403);
        verify(mockRxPatient, never()).addAllergy(any(), any());
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should reject a missing session patient before adding an allergy")
    void shouldRejectAdd_whenSessionPatientIsMissing() throws Exception {
        // Rx/allergies was never opened for the form's patient in this session.
        mockRequest.getSession().removeAttribute(RxSessionBeanResolver.BEANS_ATTRIBUTE);

        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(403);
        verify(mockRxPatient, never()).addAllergy(any(), any());
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({"formDemographicNo,456", "formDemographicNo,not-a-number", "allergyToArchive,42"})
    @DisplayName("should reject mismatched patient context or a foreign allergy before adding a replacement")
    void shouldRejectAdd_whenPatientOrOriginalAllergyDoesNotMatch(String parameter, String value) throws Exception {
        mockRequest.setParameter(parameter, value);

        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(403);
        verify(mockRxPatient, never()).addAllergy(any(), any());
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should refuse when the request names one open patient and the form carries another")
    void shouldRejectAdd_whenRequestPatientDiffersFromFormPatient() throws Exception {
        // Both patients have Rx open: the old code wrote to whichever formDemographicNo named.
        RxSessionBean otherBean = new RxSessionBean();
        otherBean.setDemographicNo(456);
        RxSessionBeanResolver.register(mockRequest.getSession(), otherBean);
        mockRequest.setParameter("demographicNo", "123");
        mockRequest.setParameter("formDemographicNo", "456");
        mockRequest.setParameter("allergyToArchive", "42");

        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(403);
        assertThat(action.getDemographicNo()).isZero();
        verify(mockRxPatient, never()).addAllergy(any(), any());
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should refuse when the form names an open patient but the request names none")
    void shouldRejectAdd_whenRequestNamesNoPatient() throws Exception {
        mockRequest.removeParameter("demographicNo");

        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(403);
        verify(mockRxPatient, never()).addAllergy(any(), any());
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should add allergy and log ADD when no prior allergy is archived")
    void shouldAddAllergyAndLogAdd_whenNoAllergyToArchive() throws Exception {
        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        // The success redirect returns to this patient's allergy page.
        assertThat(action.getDemographicNo()).isEqualTo(123);
        assertThat(action.getChartContext()).isNull();
        verify(mockRxPatient).addAllergy(any(), any());
        // The row names the allergy, the patient and the client address; the allergen and the
        // reaction typed in are clinical text and stay out of the audit log.
        logActionMock.verify(() -> LogAction.addLog(
                eq("provider1"), eq(LogConst.ADD), eq(LogConst.CON_ALLERGY),
                any(String.class), any(String.class), eq("123"), isNull()));
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
    }

    static Stream<Arguments> allergySaveRedirects() {
        return Stream.of(
                Arguments.of("/rx/addAllergy", "/rx/showAllergy"),
                Arguments.of("/rx/addAllergy2", "/rx/showAllergy"),
                Arguments.of("/carlosrx/addAllergy", "/carlosrx/allergies"),
                Arguments.of("/carlosrx/addAllergy2", "/carlosrx/allergies"));
    }

    @ParameterizedTest
    @MethodSource("allergySaveRedirects")
    @DisplayName("should go back to the allergies of the patient that the request named")
    void shouldReturnToThisPatientsAllergies_whenSaved(String address, String allergies) throws Exception {
        assertThat(PageRoutes.of(address).call(action, mockRequest, mockResponse))
                .isEqualTo("redirect:" + allergies + "?demographicNo=123&identifiersUnresolved=false");
    }

    @ParameterizedTest
    @MethodSource("allergySaveRedirects")
    @DisplayName("should tell the allergy page about the chart window and about missing drug codes")
    void shouldPassContextAndWarning_toTheAllergyPage(String address, String allergies) throws Exception {
        MockHttpServletRequest chart = new MockHttpServletRequest();
        chart.setSession(mockRequest.getSession());
        chart.setParameter("demographicNo", "123");
        ChartProgramContext.remember(chart, "0");
        String window = ChartProgramContext.token(chart);
        assertThat(window).isNotBlank();
        mockRequest.setParameter("chartContext", window);
        mockRequest.setParameter("type", "13");
        mockRequest.setParameter("ID", "");
        mockRequest.setParameter("name", "AMOXIL");

        assertThat(PageRoutes.of(address).call(action, mockRequest, mockResponse)).isEqualTo(
                "redirect:" + allergies + "?demographicNo=123&identifiersUnresolved=true&chartContext="
                        + URLEncoder.encode(window, StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("should not leave the page when nothing was saved")
    void shouldNotRedirect_whenTheSaveIsRefused() throws Exception {
        mockRequest.setParameter("startDate", "2026-02-30");

        assertThat(PageRoutes.of("/rx/addAllergy").call(action, mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("should return to the originating chart after a second window opens the same patient")
    void shouldKeepOriginatingChart_whenSavingAnAllergy() throws Exception {
        MockHttpServletRequest chart = new MockHttpServletRequest();
        chart.setSession(mockRequest.getSession());
        chart.setParameter("demographicNo", "123");
        ChartProgramContext.remember(chart, "0");
        String firstWindow = ChartProgramContext.token(chart);
        mockRequest.setParameter("chartContext", firstWindow);
        ChartProgramContext.remember(chart, "0");
        assertThat(ChartProgramContext.token(chart)).isNotEqualTo(firstWindow);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        mockRequest.removeParameter("chartContext");
        assertThat(action.getChartContext()).isEqualTo(firstWindow);
    }

    @Test
    void shouldRejectAnotherChartsContext_beforeWritingAnAllergy() {
        MockHttpServletRequest other = new MockHttpServletRequest();
        other.setSession(mockRequest.getSession());
        other.setParameter("demographicNo", "456");
        ChartProgramContext.remember(other, "0");
        mockRequest.setParameter("chartContext", ChartProgramContext.token(other));

        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse)).isInstanceOf(SecurityException.class);
        verify(mockRxPatient, never()).addAllergy(any(), any());
        verify(mockRxPatient, never()).amendActiveAllergy(any(), any(), anyInt());
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"on, true", "off, false", ", true"})
    @DisplayName("should preserve the imported non-drug classification unless explicitly changed")
    void shouldRetainClassification_whenEditingAnImportedReaction(String submitted, boolean expected) throws Exception {
        Allergy imported = new Allergy();
        imported.setTypeCode(0);
        imported.setReactionType("AR");
        imported.setDescription("Latex");
        imported.setRegionalIdentifier("12345678");
        imported.setNonDrug(true);
        when(mockRxPatient.getAllergy(42)).thenReturn(imported);
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(true);
        mockRequest.setParameter("allergyToArchive", "42");
        mockRequest.setParameter("type", "0");
        mockRequest.setParameter("ID", "");
        mockRequest.setParameter("name", "Latex");
        mockRequest.setParameter("reactionDescription", "Hives");
        if (submitted != null) mockRequest.setParameter("nonDrug", submitted);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        var replacement = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).amendActiveAllergy(any(), replacement.capture(), eq(42));
        assertThat(replacement.getValue().getReaction()).isEqualTo("Hives");
        assertThat(replacement.getValue().getReactionType()).isEqualTo("AR");
        assertThat(replacement.getValue().isNonDrug()).isEqualTo(expected);
        assertThat(replacement.getValue().getRegionalIdentifier()).isEqualTo("12345678");
    }

    @ParameterizedTest
    @CsvSource({"J01C, J01C, AL", "J01C, J01E,", "J01,, AL", "J,, AL"})
    void shouldRetainReactionType_onlyForSameAtcClass(String stored, String atc, String expected) throws Exception {
        Allergy original = new Allergy();
        original.setTypeCode(8);
        original.setAtc(stored);
        original.setNonDrug(null);
        original.setDescription("Antibiotics");
        original.setReactionType("AL");
        when(mockRxPatient.getAllergy(42)).thenReturn(original);
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(true);
        mockRequest.setParameter("allergyToArchive", "42");
        mockRequest.setParameter("type", "8");
        mockRequest.setParameter("ID", "");
        if (atc != null) mockRequest.setParameter("atc", atc);
        mockRequest.setParameter("name", "Antibiotics");

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        var replacement = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).amendActiveAllergy(any(), replacement.capture(), eq(42));
        assertThat(replacement.getValue().getReactionType()).isEqualTo(expected);
        assertThat(replacement.getValue().getAtc()).isEqualTo(atc == null ? stored : atc);
        if (expected != null) assertThat(replacement.getValue().isNonDrug()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"0, No Known Drug Allergies", "14, Latex"})
    @DisplayName("should not transfer a different archived allergen's classification to a new free-text row")
    void shouldKeepReplacementsIndependent_whenTheNameOrTypeChanges(int priorType, String priorName) throws Exception {
        Allergy original = new Allergy();
        original.setTypeCode(priorType);
        original.setReactionType("AL");
        original.setDescription(priorName);
        original.setRegionalIdentifier("12345678");
        original.setNonDrug(null);
        when(mockRxPatient.getAllergy(42)).thenReturn(original);
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(true);
        mockRequest.setParameter("allergyToArchive", "42");
        mockRequest.setParameter("type", "0");
        mockRequest.setParameter("name", "Latex");

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        var replacement = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).amendActiveAllergy(any(), replacement.capture(), eq(42));
        assertThat(replacement.getValue().isNonDrug()).isFalse();
        assertThat(replacement.getValue().getRegionalIdentifier()).isEmpty();
        assertThat(replacement.getValue().getReactionType()).isNullOrEmpty();
    }

    @ParameterizedTest(name = "type {0}")
    @ValueSource(strings = {"8", "10", "11", "12", "14"})
    @DisplayName("should not look up DrugRef identifiers for non-brand allergens")
    void shouldSkipIdentifierLookup_forNonBrandAllergenTypes(String type) throws Exception {
        mockRequest.setParameter("type", type);
        mockRequest.setParameter("ID", "39007");
        mockRequest.setParameter("name", "PENICILLINS");

        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class)) {
            String result = action.execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(drugData.constructed()).isEmpty();
        }
        assertThat(action.isIdentifiersUnresolved()).isFalse();
        org.mockito.ArgumentCaptor<Allergy> saved = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).addAllergy(any(), saved.capture());
        assertThat(saved.getValue().getDrugrefId()).isEqualTo("39007");
        assertThat(saved.getValue().getRegionalIdentifier()).isNullOrEmpty();
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"PENICILLINS, J01C", "SULFONAMIDES, J01E"})
    @DisplayName("should file a class shortcut allergy under its ATC class with no DrugRef id (#4576)")
    void shouldStoreAtcClass_whenClassShortcutPostsItsCode(String name, String atc) throws Exception {
        mockRequest.setParameter("type", "8");
        mockRequest.setParameter("ID", "");
        mockRequest.setParameter("name", name);
        mockRequest.setParameter("atc", atc);

        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class)) {
            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
            // A class has no product to look up.
            assertThat(drugData.constructed()).isEmpty();
        }

        org.mockito.ArgumentCaptor<Allergy> saved = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).addAllergy(any(), saved.capture());
        assertThat(saved.getValue().getTypeCode()).isEqualTo(8);
        assertThat(saved.getValue().getAtc()).isEqualTo(atc);
        assertThat(saved.getValue().getDescription()).isEqualTo(name);
        assertThat(saved.getValue().getDrugrefId()).isNull();
        // A class has no DIN; the getter reads an unset one as empty.
        assertThat(saved.getValue().getRegionalIdentifier()).isEmpty();
        assertThat(action.isIdentifiersUnresolved()).isFalse();
    }

    @ParameterizedTest(name = "{0}/{1} -> {2}")
    @CsvSource({"44452, PENICILLINS, J01C", "44159, SULFONAMIDES, J01E"})
    @DisplayName("should file the identity an old shortcut posts under the shortcut's ATC class (#4576)")
    void shouldStoreAtcClass_whenOldShortcutIdentityIsPosted(String id, String name, String atc) throws Exception {
        // A page loaded before the fix still posts the fixed DrugRef id, which names another product.
        mockRequest.setParameter("type", "10");
        mockRequest.setParameter("ID", id);
        mockRequest.setParameter("name", name);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        org.mockito.ArgumentCaptor<Allergy> saved = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).addAllergy(any(), saved.capture());
        assertThat(saved.getValue().getTypeCode()).isEqualTo(8);
        assertThat(saved.getValue().getAtc()).isEqualTo(atc);
        assertThat(saved.getValue().getDrugrefId()).isNull();
    }

    @Test
    @DisplayName("should save the amendment of an old shortcut's allergy under the ATC class (#4576)")
    void shouldStoreAtcClass_whenOldShortcutAllergyIsAmended() throws Exception {
        Allergy original = new Allergy();
        original.setDrugrefId("44452");
        original.setTypeCode(10);
        original.setDescription("PENICILLINS");
        when(mockRxPatient.getAllergy(42)).thenReturn(original);
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(true);
        // What the amendment form posts: the stored identity, and the class AddReaction2.jsp read from it.
        mockRequest.setParameter("allergyToArchive", "42");
        mockRequest.setParameter("type", "10");
        mockRequest.setParameter("ID", "44452");
        mockRequest.setParameter("name", "PENICILLINS");
        mockRequest.setParameter("atc", "J01C");

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        org.mockito.ArgumentCaptor<Allergy> replacement = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).amendActiveAllergy(any(), replacement.capture(), eq(42));
        assertThat(replacement.getValue().getTypeCode()).isEqualTo(8);
        assertThat(replacement.getValue().getAtc()).isEqualTo("J01C");
        assertThat(replacement.getValue().getDrugrefId()).isNull();
    }

    @Test
    @DisplayName("should store a posted ATC code only for an ATC class allergen")
    void shouldNotStoreAtc_forOtherAllergenTypes() throws Exception {
        mockRequest.setParameter("type", "11");
        mockRequest.setParameter("ID", "39007");
        mockRequest.setParameter("name", "AMOXICILLIN");
        mockRequest.setParameter("atc", "J01C");

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        org.mockito.ArgumentCaptor<Allergy> saved = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).addAllergy(any(), saved.capture());
        assertThat(saved.getValue().getAtc()).isEmpty();
        assertThat(saved.getValue().getTypeCode()).isEqualTo(11);
        assertThat(saved.getValue().getDrugrefId()).isEqualTo("39007");
    }

    @ParameterizedTest(name = "atc={0}")
    @ValueSource(strings = {"J", "J01", "j01c", "J01CA0", "J01C'--", "<b>J01C</b>"})
    @DisplayName("should reject an ATC code that is not a class code, without burning the saveToken")
    void shouldRejectSave_whenAtcIsNotAClassCode(String atc) throws Exception {
        mockRequest.setParameter("saveToken", "11111111-2222-3333-4444-555555555555");
        mockRequest.setParameter("type", "8");
        mockRequest.setParameter("ID", "");
        mockRequest.setParameter("name", "PENICILLINS");
        mockRequest.setParameter("atc", atc);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(mockRxPatient, never()).addAllergy(any(), any());
        logActionMock.verifyNoInteractions();

        mockRequest.setParameter("atc", "J01C");
        assertThat(newController(RxAddAllergyController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        verify(mockRxPatient, times(1)).addAllergy(any(), any());
    }

    @Test
    @DisplayName("should refuse a retry whose ATC class changed after the token was used")
    void shouldRejectRetry_whenAtcChangedForUsedToken() throws Exception {
        mockRequest.setParameter("saveToken", "11111111-2222-3333-4444-555555555555");
        mockRequest.setParameter("type", "8");
        mockRequest.setParameter("ID", "");
        mockRequest.setParameter("name", "PENICILLINS");
        mockRequest.setParameter("atc", "J01C");
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        mockRequest.setParameter("atc", "J01E");
        assertThat(newController(RxAddAllergyController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);

        assertThat(mockResponse.getStatus()).isEqualTo(409);
        verify(mockRxPatient, times(1)).addAllergy(any(), any());
    }

    @Test
    @DisplayName("should store the ATC code and DIN when a brand allergen resolves")
    void shouldStoreIdentifiers_whenBrandAllergenResolves() throws Exception {
        mockRequest.setParameter("type", "13");
        mockRequest.setParameter("ID", "100");
        mockRequest.setParameter("name", "AMOXIL");
        RxDrugData.DrugMonograph monograph = monograph("AMOXIL", "00012345", "J01CA04");

        try (MockedConstruction<RxDrugData> ignored = mockConstruction(RxDrugData.class,
                (m, c) -> when(m.getDrug("100")).thenReturn(monograph))) {
            action.execute(mockRequest, mockResponse);
        }

        org.mockito.ArgumentCaptor<Allergy> saved = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).addAllergy(any(), saved.capture());
        assertThat(saved.getValue().getAtc()).isEqualTo("J01CA04");
        assertThat(saved.getValue().getRegionalIdentifier()).isEqualTo("00012345");
        assertThat(action.isIdentifiersUnresolved()).isFalse();
    }

    @Test
    @DisplayName("should still save the allergy but flag it when a brand allergen cannot be resolved")
    void shouldSaveAndFlagAllergy_whenBrandLookupFails() throws Exception {
        mockRequest.setParameter("type", "13");
        mockRequest.setParameter("ID", "39007");
        mockRequest.setParameter("name", "AMOXIL");

        try (MockedConstruction<RxDrugData> ignored = mockConstruction(RxDrugData.class,
                (m, c) -> when(m.getDrug("39007")).thenThrow(new java.util.NoSuchElementException("none")))) {
            String result = action.execute(mockRequest, mockResponse);
            assertThat(result).isEqualTo(PageSupport.SUCCESS);
        }

        org.mockito.ArgumentCaptor<Allergy> saved = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).addAllergy(any(), saved.capture());
        assertThat(saved.getValue().getAtc()).isNullOrEmpty();
        // The search id is kept as the DrugRef id but is not presented as a DIN.
        assertThat(saved.getValue().getDrugrefId()).isEqualTo("39007");
        assertThat(saved.getValue().getRegionalIdentifier()).isNullOrEmpty();
        assertThat(action.isIdentifiersUnresolved()).isTrue();
    }

    @Test
    @DisplayName("should still save the allergy but flag it when DrugRef answers with no product")
    void shouldSaveAndFlagAllergy_whenDrugRefKnowsNoSuchProduct() throws Exception {
        mockRequest.setParameter("type", "13");
        mockRequest.setParameter("ID", "39007");
        mockRequest.setParameter("name", "AMOXIL");

        // An unstubbed client answers null: the search id is not a product DrugRef holds.
        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class)) {
            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
            assertThat(drugData.constructed()).isNotEmpty();
        }

        org.mockito.ArgumentCaptor<Allergy> saved = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).addAllergy(any(), saved.capture());
        assertThat(saved.getValue().getAtc()).isNullOrEmpty();
        assertThat(saved.getValue().getRegionalIdentifier()).isNullOrEmpty();
        assertThat(action.isIdentifiersUnresolved()).isTrue();
    }

    @ParameterizedTest(name = "ID={0}")
    @ValueSource(strings = {"", "0", "null"})
    @DisplayName("should flag a brand allergen submitted without a usable DrugRef id")
    void shouldFlagAllergy_whenBrandAllergenHasNoLookupId(String id) throws Exception {
        mockRequest.setParameter("type", "13");
        mockRequest.setParameter("ID", id);
        mockRequest.setParameter("name", "AMOXIL");

        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class)) {
            String result = action.execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(drugData.constructed()).isEmpty();
        }
        verify(mockRxPatient).addAllergy(any(), any());
        assertThat(action.isIdentifiersUnresolved()).isTrue();
    }

    @Test
    @DisplayName("should save a brand allergen without codes and flag it when its DrugRef id names another product (#6989)")
    void shouldSaveWithoutIdentifiers_whenSearchIdNamesAnotherProduct() throws Exception {
        mockRequest.setParameter("type", "13");
        mockRequest.setParameter("ID", "100");
        mockRequest.setParameter("name", "AMOXIL");
        // The id is a row number of one DrugRef build; in this one it is another drug.
        RxDrugData.DrugMonograph other = monograph("SYNTHETIC OTHER PRODUCT", "00099999", "B01AA03");

        try (MockedConstruction<RxDrugData> ignored = mockConstruction(RxDrugData.class,
                (m, c) -> when(m.getDrug("100")).thenReturn(other))) {
            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        }

        org.mockito.ArgumentCaptor<Allergy> saved = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).addAllergy(any(), saved.capture());
        assertThat(saved.getValue().getDescription()).isEqualTo("AMOXIL");
        assertThat(saved.getValue().getAtc()).isNullOrEmpty();
        assertThat(saved.getValue().getRegionalIdentifier()).isNullOrEmpty();
        assertThat(action.isIdentifiersUnresolved()).isTrue();
    }

    @Test
    @DisplayName("should keep a brand allergy's stored codes when it is amended, without asking DrugRef (#6989)")
    void shouldKeepStoredIdentifiers_whenBrandAllergyIsAmended() throws Exception {
        when(mockRxPatient.getAllergy(42)).thenReturn(brandAllergy("AMOXIL", "100", "00012345", "J01CA04"));
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(true);
        postAmendmentOfBrandAllergy();
        // What a lookup would answer since the drug data was refreshed: another product.
        RxDrugData.DrugMonograph other = monograph("SYNTHETIC OTHER PRODUCT", "00099999", "B01AA03");

        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class,
                (m, c) -> when(m.getDrug("100")).thenReturn(other))) {
            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

            assertThat(drugData.constructed()).isEmpty();
        }

        org.mockito.ArgumentCaptor<Allergy> replacement = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).amendActiveAllergy(any(), replacement.capture(), eq(42));
        assertThat(replacement.getValue().getDescription()).isEqualTo("AMOXIL");
        assertThat(replacement.getValue().getRegionalIdentifier()).isEqualTo("00012345");
        assertThat(replacement.getValue().getAtc()).isEqualTo("J01CA04");
        assertThat(replacement.getValue().getReaction()).isEqualTo("corrected reaction");
        assertThat(action.isIdentifiersUnresolved()).isFalse();
    }

    @Test
    @DisplayName("should read a missing ATC code by the stored DIN, never by the DrugRef id, when a brand allergy is amended (#6989)")
    void shouldReadAtcByDin_whenAmendedBrandAllergyHoldsOnlyADin() throws Exception {
        when(mockRxPatient.getAllergy(42)).thenReturn(brandAllergy("AMOXIL", "100", "00012345", null));
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(true);
        postAmendmentOfBrandAllergy();
        RxDrugData.DrugMonograph sameDrug = monograph("AMOXIL", "00012345", "J01CA04");
        RxDrugData.DrugMonograph other = monograph("SYNTHETIC OTHER PRODUCT", "00099999", "B01AA03");

        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class, (m, c) -> {
            when(m.getDrugByDIN("00012345")).thenReturn(sameDrug);
            when(m.getDrug("100")).thenReturn(other);
        })) {
            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

            for (RxDrugData client : drugData.constructed()) {
                verify(client, never()).getDrug(anyString());
            }
        }

        org.mockito.ArgumentCaptor<Allergy> replacement = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).amendActiveAllergy(any(), replacement.capture(), eq(42));
        assertThat(replacement.getValue().getRegionalIdentifier()).isEqualTo("00012345");
        assertThat(replacement.getValue().getAtc()).isEqualTo("J01CA04");
        assertThat(action.isIdentifiersUnresolved()).isFalse();
    }

    @Test
    @DisplayName("should not give an amended brand allergy the codes of the product its DrugRef id now names (#6989)")
    void shouldNotTakeAnotherProductsCodes_whenAmendedBrandAllergyHoldsNone() throws Exception {
        when(mockRxPatient.getAllergy(42)).thenReturn(brandAllergy("AMOXIL", "100", null, null));
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(true);
        postAmendmentOfBrandAllergy();
        RxDrugData.DrugMonograph other = monograph("SYNTHETIC OTHER PRODUCT", "00099999", "B01AA03");

        try (MockedConstruction<RxDrugData> ignored = mockConstruction(RxDrugData.class,
                (m, c) -> when(m.getDrug("100")).thenReturn(other))) {
            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        }

        org.mockito.ArgumentCaptor<Allergy> replacement = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).amendActiveAllergy(any(), replacement.capture(), eq(42));
        assertThat(replacement.getValue().getDescription()).isEqualTo("AMOXIL");
        assertThat(replacement.getValue().getAtc()).isNullOrEmpty();
        assertThat(replacement.getValue().getRegionalIdentifier()).isNullOrEmpty();
        // The clinician is told the allergy may not be checked against prescriptions.
        assertThat(action.isIdentifiersUnresolved()).isTrue();
    }

    @Test
    @DisplayName("should look the new drug up when a first allergy replaces the No Known Drug Allergies entry (#6989)")
    void shouldResolveNewAllergen_whenItReplacesNoKnownDrugAllergies() throws Exception {
        Allergy noKnownDrugAllergies = new Allergy();
        noKnownDrugAllergies.setTypeCode(0);
        noKnownDrugAllergies.setDrugrefId("0");
        noKnownDrugAllergies.setDescription("No Known Drug Allergies");
        when(mockRxPatient.getAllergy(42)).thenReturn(noKnownDrugAllergies);
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(true);
        mockRequest.setParameter("allergyToArchive", "42");
        mockRequest.setParameter("type", "13");
        mockRequest.setParameter("ID", "100");
        mockRequest.setParameter("name", "AMOXIL");
        RxDrugData.DrugMonograph newDrug = monograph("AMOXIL", "00012345", "J01CA04");

        try (MockedConstruction<RxDrugData> ignored = mockConstruction(RxDrugData.class,
                (m, c) -> when(m.getDrug("100")).thenReturn(newDrug))) {
            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        }

        org.mockito.ArgumentCaptor<Allergy> replacement = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).amendActiveAllergy(any(), replacement.capture(), eq(42));
        assertThat(replacement.getValue().getRegionalIdentifier()).isEqualTo("00012345");
        assertThat(replacement.getValue().getAtc()).isEqualTo("J01CA04");
        assertThat(action.isIdentifiersUnresolved()).isFalse();
    }

    /** A DrugRef answer: the label the drug search lists, the DIN and the ATC code. */
    private static RxDrugData.DrugMonograph monograph(String product, String din, String atc) {
        RxDrugData.DrugMonograph monograph = mock(RxDrugData.DrugMonograph.class);
        monograph.product = product;
        monograph.regionalIdentifier = din;
        when(monograph.getAtc()).thenReturn(atc);
        return monograph;
    }

    private static Allergy brandAllergy(String name, String drugrefId, String din, String atc) {
        Allergy allergy = new Allergy();
        allergy.setTypeCode(13);
        allergy.setDescription(name);
        allergy.setDrugrefId(drugrefId);
        allergy.setRegionalIdentifier(din);
        allergy.setAtc(atc);
        return allergy;
    }

    /** What the Modify link and AddReaction2.jsp post for a stored brand allergy: its own identity. */
    private void postAmendmentOfBrandAllergy() {
        mockRequest.setParameter("allergyToArchive", "42");
        mockRequest.setParameter("type", "13");
        mockRequest.setParameter("ID", "100");
        mockRequest.setParameter("name", "AMOXIL");
        mockRequest.setParameter("reactionDescription", "corrected reaction");
    }

    @Test
    @DisplayName("should amend the active allergy and log ADD and ARCHIVE when it belongs to the session patient")
    void shouldLogArchive_whenAllergyBelongsToSessionPatient() throws Exception {
        mockRequest.setParameter("allergyToArchive", "42");
        when(mockRxPatient.getAllergy(42)).thenReturn(new Allergy());
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(true);

        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verify(mockRxPatient).amendActiveAllergy(any(), any(), eq(42));
        // The replacement is added only through the conditional amendment, never on its own.
        verify(mockRxPatient, never()).addAllergy(any(), any());
        logActionMock.verify(() -> LogAction.addLog(
                eq("provider1"), eq(LogConst.ADD), eq(LogConst.CON_ALLERGY),
                any(String.class), any(String.class), eq("123"), isNull()));
        logActionMock.verify(() -> LogAction.addLog(
                eq("provider1"), eq(LogConst.ARCHIVE), eq(LogConst.CON_ALLERGY),
                eq("42"), any(String.class), eq("123"), isNull()));
    }

    @Test
    @DisplayName("should refuse with 409 and write nothing when the allergy being amended is already archived (issue #4410)")
    void shouldRefuseAmendment_whenOriginalAllergyIsAlreadyArchived() throws Exception {
        mockRequest.setParameter("allergyToArchive", "42");
        Allergy archived = new Allergy();
        archived.setArchived(true);
        when(mockRxPatient.getAllergy(42)).thenReturn(archived);

        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        verify(mockRxPatient, never()).addAllergy(any(), any());
        verify(mockRxPatient, never()).amendActiveAllergy(any(), any(), anyInt());
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should refuse with 409 and audit nothing when another session archives the original first (issue #4410)")
    void shouldRefuseAmendment_whenOriginalIsArchivedConcurrently() throws Exception {
        when(openCarlosRx().findForUpdate(123)).thenReturn(new Demographic());
        when(mockRxPatient.getActiveAllergies()).thenReturn(new Allergy[0]);
        mockRequest.setParameter("allergyToArchive", "42");
        when(mockRxPatient.getAllergy(42)).thenReturn(new Allergy());
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(false);

        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        verify(mockRxPatient, never()).addAllergy(any(), any());
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "0", "-1", "2147483648"})
    @DisplayName("should reject a malformed allergy edit before adding its replacement")
    void shouldRejectEdit_whenAllergyToArchiveIsMalformed(String archiveId) throws Exception {
        mockRequest.setParameter("allergyToArchive", archiveId);

        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(mockRxPatient, never()).addAllergy(any(), any());
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should save once when the same saveToken is retried after a successful save")
    void shouldSaveOnce_whenSaveTokenRetriedAfterSuccess() throws Exception {
        mockRequest.setParameter("saveToken", "11111111-2222-3333-4444-555555555555");

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        // The first response was lost, so the clinician presses Add Allergy again.
        assertThat(newController(RxAddAllergyController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        verify(mockRxPatient, times(1)).addAllergy(any(), any());
        assertThat(mockResponse.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should save on retry when the first attempt with the saveToken failed")
    void shouldSaveOnRetry_whenFirstAttemptFailed() throws Exception {
        mockRequest.setParameter("saveToken", "11111111-2222-3333-4444-555555555555");
        doThrow(new IllegalStateException("db down")).doNothing().when(mockRxPatient).addAllergy(any(), any());

        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse)).isInstanceOf(IllegalStateException.class);
        assertThat(newController(RxAddAllergyController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        verify(mockRxPatient, times(2)).addAllergy(any(), any());
    }

    @Test
    @DisplayName("should not burn the saveToken when validation rejects the request")
    void shouldKeepSaveTokenUsable_whenValidationRejects() throws Exception {
        mockRequest.setParameter("saveToken", "11111111-2222-3333-4444-555555555555");
        mockRequest.setParameter("allergyToArchive", "42");
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(403);

        mockRequest.removeParameter("allergyToArchive");
        assertThat(newController(RxAddAllergyController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        verify(mockRxPatient, times(1)).addAllergy(any(), any());
    }

    @Test
    @DisplayName("should answer a retried amendment that did persist as saved instead of 409")
    void shouldSucceedOnce_whenPersistedAmendmentIsRetried() throws Exception {
        mockRequest.setParameter("saveToken", "11111111-2222-3333-4444-555555555555");
        mockRequest.setParameter("allergyToArchive", "42");
        Allergy original = new Allergy();
        when(mockRxPatient.getAllergy(42)).thenReturn(original);
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(true);
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        // The response was lost; the original is archived now, and the retry must not read as stale.
        original.setArchived(true);
        assertThat(newController(RxAddAllergyController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        assertThat(mockResponse.getStatus()).isEqualTo(200);
        verify(mockRxPatient, times(1)).amendActiveAllergy(any(), any(), eq(42));
        verify(mockRxPatient, never()).addAllergy(any(), any());
    }

    @Test
    @DisplayName("should keep a stale amendment refused on retry without burning the saveToken")
    void shouldRefuseStaleAmendment_whenRetriedWithSameToken() throws Exception {
        mockRequest.setParameter("saveToken", "11111111-2222-3333-4444-555555555555");
        mockRequest.setParameter("allergyToArchive", "42");
        when(mockRxPatient.getAllergy(42)).thenReturn(new Allergy());
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(false);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        // Not the save-token conflict: the dialogue must report it as the stale-amendment refusal.
        assertThat(mockResponse.getHeader("X-Allergy-Save-Token")).isNull();

        // The refusal released the token, so the retry reaches the conditional archive again
        // rather than being answered from the ledger.
        MockHttpServletResponse retryResponse = new MockHttpServletResponse();
        assertThat(newController(RxAddAllergyController.class).execute(mockRequest, retryResponse)).isEqualTo(PageSupport.NONE);

        assertThat(retryResponse.getStatus()).isEqualTo(409);
        verify(mockRxPatient, times(2)).amendActiveAllergy(any(), any(), eq(42));
        verify(mockRxPatient, never()).addAllergy(any(), any());
    }

    @Test
    @DisplayName("should refuse a retry whose values changed after the token was used")
    void shouldRejectRetry_whenValuesChangedForUsedToken() throws Exception {
        mockRequest.setParameter("saveToken", "11111111-2222-3333-4444-555555555555");
        mockRequest.setParameter("reactionDescription", "rash");
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        mockRequest.setParameter("reactionDescription", "anaphylaxis");
        assertThat(newController(RxAddAllergyController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);

        assertThat(mockResponse.getStatus()).isEqualTo(409);
        // Marked so the dialogue does not read it as the stale-amendment refusal (#4410).
        assertThat(mockResponse.getHeader("X-Allergy-Save-Token")).isEqualTo("conflict");
        verify(mockRxPatient, times(1)).addAllergy(any(), any());
    }

    @Test
    @DisplayName("should reject a malformed saveToken before adding an allergy")
    void shouldRejectAdd_whenSaveTokenIsMalformed() throws Exception {
        mockRequest.setParameter("saveToken", "<script>");

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(mockRxPatient, never()).addAllergy(any(), any());
    }

    @Test
    @DisplayName("should still save when no saveToken is supplied")
    void shouldSave_whenNoSaveTokenSupplied() throws Exception {
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        assertThat(newController(RxAddAllergyController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        verify(mockRxPatient, times(2)).addAllergy(any(), any());
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"2024-02-30", "2024-04-31", "2023-02-29", "2024-13-45", "2024-00-10", "2024-05-00",
            "2024-13", "2024-00", "0000", "0000-05-01", "2024/02/15", "2024-", "20240215", "2024-05-1x", "abcd", "12"})
    @DisplayName("should refuse a start date that is not on the calendar, name the field and keep the saveToken usable")
    void shouldRejectSave_whenStartDateIsNotOnTheCalendar(String startDate) throws Exception {
        mockRequest.setParameter("saveToken", "11111111-2222-3333-4444-555555555555");
        mockRequest.setParameter("startDate", startDate);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);

        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockResponse.getHeader("X-Allergy-Invalid-Field")).isEqualTo("startDate");
        verify(mockRxPatient, never()).addAllergy(any(), any());
        logActionMock.verifyNoInteractions();

        // The dialogue keeps its token: the corrected date is saved with it.
        mockRequest.setParameter("startDate", "2024-03-01");
        assertThat(newController(RxAddAllergyController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        verify(mockRxPatient, times(1)).addAllergy(any(), any());
    }

    @ParameterizedTest(name = "{0} -> {1} ({2})")
    @CsvSource({"2024-02-29, 2024-02-29, ", "2024-5-3, 2024-05-03, ", "2024-05, 2024-05, YYYY-MM",
            "2024-5, 2024-05, YYYY-MM", "2019, 2019, YYYY", "'2019 ', 2019, YYYY"})
    @DisplayName("should store a real start date with the precision it was typed in")
    void shouldStoreStartDate_withItsTypedPrecision(String typed, String shown, String format) throws Exception {
        mockRequest.setParameter("startDate", typed);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        org.mockito.ArgumentCaptor<Allergy> saved = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).addAllergy(any(), saved.capture());
        assertThat(saved.getValue().getStartDateFormatted()).isEqualTo(shown);
        assertThat(saved.getValue().getStartDateFormat()).isEqualTo(format);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"abc", "12y", "-1", "1.5", "1234"})
    @DisplayName("should refuse a new age of onset that is not a whole number of years")
    void shouldRejectSave_whenAgeOfOnsetIsNotANumber(String ageOfOnset) throws Exception {
        mockRequest.setParameter("ageOfOnset", ageOfOnset);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);

        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockResponse.getHeader("X-Allergy-Invalid-Field")).isEqualTo("ageOfOnset");
        verify(mockRxPatient, never()).addAllergy(any(), any());
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"0", "7", "102"})
    @DisplayName("should store a numeric age of onset as typed")
    void shouldStoreAgeOfOnset_whenItIsANumber(String ageOfOnset) throws Exception {
        mockRequest.setParameter("ageOfOnset", ageOfOnset);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        org.mockito.ArgumentCaptor<Allergy> saved = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).addAllergy(any(), saved.capture());
        assertThat(saved.getValue().getAgeOfOnset()).isEqualTo(ageOfOnset);
    }

    @Test
    @DisplayName("should keep an imported age of onset that an amendment leaves unchanged, and refuse another text")
    void shouldKeepImportedAgeOfOnset_whenAmendmentLeavesItUnchanged() throws Exception {
        Allergy original = new Allergy();
        original.setAgeOfOnset("40s");
        when(mockRxPatient.getAllergy(42)).thenReturn(original);
        when(mockRxPatient.amendActiveAllergy(any(), any(), eq(42))).thenReturn(true);
        mockRequest.setParameter("allergyToArchive", "42");

        mockRequest.setParameter("ageOfOnset", "50s");
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(mockRxPatient, never()).amendActiveAllergy(any(), any(), anyInt());

        mockRequest.setParameter("ageOfOnset", "40s");
        assertThat(newController(RxAddAllergyController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        org.mockito.ArgumentCaptor<Allergy> replacement = org.mockito.ArgumentCaptor.forClass(Allergy.class);
        verify(mockRxPatient).amendActiveAllergy(any(), replacement.capture(), eq(42));
        assertThat(replacement.getValue().getAgeOfOnset()).isEqualTo("40s");
    }

    /**
     * Opens Rx for patient 123 in this session (per-patient Rx state, #3875) and seeds the
     * resolver's per-request patient cache with the mock, so no demographic lookup runs.
     */
    private void openRxForPatient() {
        RxSessionBean rxBean = new RxSessionBean();
        rxBean.setDemographicNo(123);
        RxSessionBeanResolver.register(mockRequest.getSession(), rxBean);
        when(mockRxPatient.getDemographicNo()).thenReturn(123);
        mockRequest.setAttribute(RxSessionBeanResolver.PATIENT_REQUEST_ATTRIBUTE, mockRxPatient);
    }

    @Test
    void shouldSaveWithoutAnOnsetDate_whenStartDateIsOmitted() throws Exception {
        mockRequest.removeParameter("startDate");
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        verify(mockRxPatient).addAllergy(any(), any());
    }
}
