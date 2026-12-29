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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import org.junit.jupiter.params.provider.NullSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Per-patient write isolation for the Rx actions that change a patient's staged prescriptions or
 * chart (#3875): {@link RxClearPendingController}, {@link RxDeleteRxController},
 * {@link RxAddFavoriteController} (staged-card path) and the legacy {@code action=delete} branch of
 * {@link RxStashController}. A request that names no patient must not fall back to the session's
 * last-opened Rx patient; a request that names its patient keeps working.
 * The deletion ownership and trusted discontinuation-note scenarios also verify the security
 * findings contributed by Simran Panda in PR #3304 (issue #2463), adapted to per-patient workspaces.
 *
 * @since 2026-09-24
 */
@DisplayName("Rx write actions refuse the no-patient fallback")
@Tag("unit")
@Tag("prescript")
@Tag("security")
class RxStashWriteIsolationUnitTest extends CarlosUnitTestBase {

    private static final int DEMOGRAPHIC_NO = 1001;
    private static final String PROVIDER_NO = "999998";

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;
    @Mock
    private LoggedInInfo mockLoggedInInfo;
    @Mock
    private DrugDao mockDrugDao;
    @Mock
    private org.springframework.transaction.PlatformTransactionManager mockTransactionManager;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private RxSessionBean bean;
    private RxPrescriptionData.Prescription stagedCard;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(DrugDao.class, mockDrugDao);
        registerMock(org.springframework.transaction.PlatformTransactionManager.class, mockTransactionManager);
        when(mockTransactionManager.getTransaction(any()))
                .thenAnswer(invocation -> new org.springframework.transaction.support.SimpleTransactionStatus());
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), anyString(), isNull())).thenReturn(true);
        // Patient-level Rx access (the shared Rx write check, #3908) is granted unless a test denies it.
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("POST");

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        // The patient is open in Rx and is the session's active (fallback) patient: exactly the
        // state in which a stale window for another chart would otherwise write here.
        bean = new RxSessionBean();
        bean.setDemographicNo(DEMOGRAPHIC_NO);
        bean.setProviderNo(PROVIDER_NO);
        stagedCard = mock(RxPrescriptionData.Prescription.class);
        when(stagedCard.getRandomId()).thenReturn(111111L);
        bean.getStashList().add(stagedCard);
        bean.getStashList().add(new RxPrescriptionData.Prescription(0, PROVIDER_NO, DEMOGRAPHIC_NO));
        bean.setStashIndex(1);
        bean.addReRxDrugIdList("55");
        RxSessionBeanResolver.register(request.getSession(), bean);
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

    private void namePatient() {
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
    }

    @Nested
    @DisplayName("RxClearPendingController")
    class ClearPending {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"GET", "HEAD"})
        @DisplayName("should refuse a non-POST clear before resolving or clearing anything")
        void shouldRejectClear_whenMethodIsNotPost(String httpMethod) throws Exception {
            // CSRFGuard does not check GET, so a link or image tag must not clear the stash (#3908).
            request.setMethod(httpMethod);
            namePatient();
            RxReprintWorkspace.Entry reprint = RxReprintWorkspace.store(request.getSession(), bean, "previous");
            RxClearPendingController action = newController(RxClearPendingController.class);
            RxClearPendingForm form = new RxClearPendingForm();
            form.setAction("");

            String result = action.execute(request, response, form);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(bean.getStashSize()).isEqualTo(2);
            assertThat(bean.getReRxDrugIdList()).containsExactly("55");
            assertThat(RxReprintWorkspace.find(request.getSession(), DEMOGRAPHIC_NO)).isSameAs(reprint);
            verifyNoInteractions(mockSecurityInfoManager, mockDrugDao, stagedCard);
            logActionMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should keep the stash when the request names no patient")
        void shouldKeepStash_whenRequestNamesNoPatient() throws Exception {
            RxClearPendingController action = newController(RxClearPendingController.class);
            RxClearPendingForm form = new RxClearPendingForm();
            form.setAction("");

            String result = action.execute(request, response, form);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(bean.getStashSize()).isEqualTo(2);
            assertThat(bean.getReRxDrugIdList()).containsExactly("55");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "close"})
        @DisplayName("should discard only the named patient's pending work without writing chart drugs")
        void shouldClearPendingState_whenRequestNamesPatient(String resultAction) throws Exception {
            namePatient();
            RxSessionBean other = new RxSessionBean();
            other.setDemographicNo(DEMOGRAPHIC_NO + 1);
            other.getStashList().add(new RxPrescriptionData.Prescription(0, PROVIDER_NO, DEMOGRAPHIC_NO + 1));
            other.addReRxDrugIdList("88");
            RxSessionBeanResolver.register(request.getSession(), other);
            RxReprintWorkspace.store(request.getSession(), bean, "discarded reprint");
            RxReprintWorkspace.Entry otherReprint = RxReprintWorkspace.store(request.getSession(), other, "other reprint");
            RxClearPendingController action = newController(RxClearPendingController.class);
            RxClearPendingForm form = new RxClearPendingForm();
            form.setAction(resultAction);

            String result = action.execute(request, response, form);

            assertThat(result).isEqualTo("close".equals(resultAction) ? "close" : PageSupport.SUCCESS);
            assertThat(bean.getStashSize()).isZero();
            assertThat(bean.getStashIndex()).isEqualTo(-1);
            assertThat(bean.getReRxDrugIdList()).isEmpty();
            assertThat(RxReprintWorkspace.find(request.getSession(), DEMOGRAPHIC_NO)).isNull();
            assertThat(other.getStashSize()).isEqualTo(1);
            assertThat(other.getReRxDrugIdList()).containsExactly("88");
            assertThat(RxReprintWorkspace.find(request.getSession(), DEMOGRAPHIC_NO + 1)).isSameAs(otherReprint);
            // Discarding draft copies must neither delete nor archive their saved source drugs.
            verifyNoInteractions(mockDrugDao, stagedCard);
            logActionMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should preserve a newer reprint opened while pending work is discarded")
        void shouldPreserveNewReprint_whenOpenedDuringReset() throws Exception {
            namePatient();
            RxSessionBean resetBean = spy(bean);
            RxSessionBeanResolver.register(request.getSession(), resetBean);
            RxReprintWorkspace.store(request.getSession(), resetBean, "previous");
            RxSessionBean newer = new RxSessionBean();
            newer.setDemographicNo(DEMOGRAPHIC_NO);
            doAnswer(invocation -> {
                invocation.callRealMethod();
                RxReprintWorkspace.store(request.getSession(), newer, "newer");
                return null;
            }).when(resetBean).clearStash();

            assertThat(newController(RxClearPendingController.class).execute(request, response, new RxClearPendingForm())).isEqualTo(PageSupport.SUCCESS);

            assertThat(resetBean.getStashSize()).isZero();
            assertThat(resetBean.getReRxDrugIdList()).isEmpty();
            assertThat(RxReprintWorkspace.find(request.getSession(), DEMOGRAPHIC_NO).bean()).isSameAs(newer);
        }

        @Test
        @DisplayName("should keep a concurrently staged card and its source together after the reset")
        void shouldResetAtomically_whenAnotherWindowStagesReRx() throws Exception {
            namePatient();
            AtomicReference<Thread> staging = new AtomicReference<>();
            RxSessionBean racingBean = new RxSessionBean() {
                @Override
                public void clearReRxDrugIdList() {
                    Thread worker = new Thread(() -> {
                        synchronized (this) {
                            getStashList().add(new RxPrescriptionData.Prescription(0, PROVIDER_NO, DEMOGRAPHIC_NO));
                            addReRxDrugIdList("99");
                        }
                    }, "rx-stage-during-reset");
                    staging.set(worker);
                    worker.start();
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                    while (worker.isAlive() && worker.getState() != Thread.State.BLOCKED && System.nanoTime() < deadline) {
                        LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
                    }
                    assertThat(worker.getState()).isIn(Thread.State.BLOCKED, Thread.State.TERMINATED);
                    super.clearReRxDrugIdList();
                }
            };
            racingBean.setDemographicNo(DEMOGRAPHIC_NO);
            racingBean.getStashList().add(stagedCard);
            racingBean.addReRxDrugIdList("55");
            RxSessionBeanResolver.register(request.getSession(), racingBean);

            try {
                assertThat(newController(RxClearPendingController.class).execute(request, response, new RxClearPendingForm())).isEqualTo(PageSupport.SUCCESS);
            } finally {
                if (staging.get() != null) {
                    staging.get().join(TimeUnit.SECONDS.toMillis(5));
                }
            }

            assertThat(staging.get()).isNotNull();
            assertThat(staging.get().isAlive()).isFalse();
            assertThat(racingBean.getStashSize()).isEqualTo(1);
            assertThat(racingBean.getReRxDrugIdList()).containsExactly("99");
            verifyNoInteractions(mockDrugDao, stagedCard);
        }
    }

    @Nested
    @DisplayName("RxDeleteRxController")
    class DeleteRx {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"clearStash", "clearReRxDrugList", "Delete2", "Discontinue", ""})
        @DisplayName("should refuse every write that names no patient without touching the stash or drugs")
        void shouldRefuseWrite_whenRequestNamesNoPatient(String parameterValue) throws Exception {
            request.setParameter("parameterValue", parameterValue);
            request.setParameter("deleteRxId", "prefix_77");
            request.setParameter("drugId", "77");
            RxDeleteRxController action = newController(RxDeleteRxController.class);
            RxDeleteRxForm form = new RxDeleteRxForm();
            form.setDrugList("77");

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(bean.getStashSize()).isEqualTo(2);
            assertThat(bean.getReRxDrugIdList()).containsExactly("55");
            verifyNoInteractions(mockDrugDao);
            logActionMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should answer conflict when an AJAX delete names an expired workspace")
        void shouldRejectDelete_whenNamedPatientWorkspaceMissing() throws Exception {
            namePatient();
            request.getSession().removeAttribute(RxSessionBeanResolver.BEANS_ATTRIBUTE);
            request.setParameter("deleteRxId", "del_77");

            assertThat(newController(RxDeleteRxController.class).Delete2(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getRedirectedUrl()).isNull();
            verifyNoInteractions(mockDrugDao);
            logActionMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should clear the named patient's stash")
        void shouldClearStash_whenRequestNamesPatient() throws Exception {
            namePatient();
            request.setParameter("parameterValue", "clearStash");

            String result = newController(RxDeleteRxController.class).execute(request, response, new RxDeleteRxForm());

            assertThat(result).isEqualTo("successClearStash");
            assertThat(bean.getStashSize()).isZero();
            assertThat(bean.getReRxDrugIdList()).isEmpty();
            verifyNoInteractions(mockDrugDao, stagedCard);
            logActionMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(strings = {"missing", "added", "replaced", "changed", "calculated", "matching"})
        void shouldClearOnlyDisplayedDrafts_whenClosingTheWorkspace(String scenario) throws Exception {
            namePatient();
            request.setAttribute(io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter.class.getName(), Boolean.TRUE);
            request.setParameter("parameterValue", "clearStash");
            when(stagedCard.getDraftRevision()).thenReturn("current");
            var second = bean.getStashItem(1);
            second.setRandomId(222222L);
            if (!"missing".equals(scenario)) {
                request.setParameter("draftCount", "added".equals(scenario) ? "1" : "2");
                request.setParameter("draftRevision_111111", "current");
                request.setParameter("calculationAck_111111", "0");
                request.setParameter("calculationAck_222222", "0");
                if ("calculated".equals(scenario)) second.advanceCalculationSequence();
                if (!"added".equals(scenario)) {
                    String key = "replaced".equals(scenario) ? "333333" : "222222";
                    request.setParameter("draftRevision_" + key, "changed".equals(scenario) ? "old" : second.getDraftRevision());
                }
            }

            String result = newController(RxDeleteRxController.class).execute(request, response, new RxDeleteRxForm());
            if ("matching".equals(scenario)) {
                assertThat(result).isEqualTo("successClearStash");
                assertThat(bean.getStashSize()).isZero();
                assertThat(bean.getReRxDrugIdList()).isEmpty();
            } else {
                assertThat(result).isEqualTo(PageSupport.NONE);
                assertThat(response.getStatus()).isEqualTo(409);
                assertThat(bean.getStashList()).containsExactly(stagedCard, second);
                assertThat(bean.getReRxDrugIdList()).containsExactly("55");
            }
        }

        @Test
        @DisplayName("should refuse to clear the stash without the _rx update privilege")
        void shouldRefuseClearStash_whenRxUpdatePrivilegeMissing() {
            namePatient();
            request.setParameter("parameterValue", "clearStash");
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("u"), isNull())).thenReturn(false);

            assertThatThrownBy(() -> newController(RxDeleteRxController.class).execute(request, response, new RxDeleteRxForm()))
                    .hasMessageContaining("missing required sec object (_rx)");
            assertThat(bean.getStashSize()).isEqualTo(2);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", " "})
        void shouldLeavePrescriptionsUntouched_whenBulkSelectionIsEmpty(String selection) throws Exception {
            namePatient();
            var action = newController(RxDeleteRxController.class);
            RxDeleteRxForm form = new RxDeleteRxForm();
            form.setDrugList(selection);

            assertThat(form.getDrugList()).isEqualTo(selection);
            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);
            verifyNoInteractions(mockDrugDao);
            logActionMock.verifyNoInteractions();
        }

        @Test
        void shouldRefuseMalformedDiscontinuationId_beforeLookingUpADrug() throws Exception {
            namePatient();
            request.setParameter("drugId", "77,78");
            request.setParameter("reason", "allergy");

            assertThat(newController(RxDeleteRxController.class).Discontinue(request, response)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockDrugDao);
            logActionMock.verifyNoInteractions();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"77,not-an-id", "not-an-id,77", "77,,78", "77,-1", "77,1234567890", "77,", ","})
        @DisplayName("should refuse the whole bulk delete when any drug id is malformed")
        void shouldRefuseWholeBulkDelete_whenAnyDrugIdMalformed(String drugList) throws Exception {
            // A malformed id used to stop validation early and still archive the ids before it (#3908).
            namePatient();
            RxDeleteRxController action = newController(RxDeleteRxController.class);
            RxDeleteRxForm form = new RxDeleteRxForm();
            form.setDrugList(drugList);

            String result = action.execute(request, response, form);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockDrugDao);
            logActionMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource({
                "bulk,foreign", "bulk,missing", "bulk,null-owner",
                "single,foreign", "single,missing", "single,null-owner",
                "discontinue,foreign", "discontinue,missing", "discontinue,null-owner"})
        @DisplayName("should refuse every unowned target before any prescription mutation or audit")
        void shouldRefuseUnownedDrug_whenDeleteTargetDoesNotBelongToNamedPatient(String route, String target) throws Exception {
            // PR #3304: a valid first item must not be archived before a later foreign row is checked.
            namePatient();
            RxSessionBean otherPatient = new RxSessionBean();
            otherPatient.setDemographicNo(2002);
            otherPatient.setProviderNo(PROVIDER_NO);
            RxSessionBeanResolver.register(request.getSession(), otherPatient);
            var owned = new io.github.carlos_emr.carlos.commn.model.Drug();
            owned.setId(77);
            owned.setDemographicId(DEMOGRAPHIC_NO);
            when(mockDrugDao.find(77)).thenReturn(owned);
            var unowned = new io.github.carlos_emr.carlos.commn.model.Drug();
            unowned.setId(78);
            unowned.setDemographicId("foreign".equals(target) ? 2002 : null);
            when(mockDrugDao.find(78)).thenReturn("missing".equals(target) ? null : unowned);
            request.setParameter("deleteRxId", "del_78");
            request.setParameter("drugId", "78");
            request.setParameter("reason", "adverse reaction");
            RxDeleteRxController action = newController(RxDeleteRxController.class);
            RxDeleteRxForm form = new RxDeleteRxForm();
            form.setDrugList("77,78");

            String result = switch (route) {
                case "bulk" -> action.execute(request, response, form);
                case "single" -> action.Delete2(request, response);
                default -> action.Discontinue(request, response);
            };

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(owned.isArchived()).isFalse();
            assertThat(unowned.isArchived()).isFalse();
            verify(mockDrugDao, never()).merge(any(io.github.carlos_emr.carlos.commn.model.Drug.class));
            logActionMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "77", "del_", "del_77_extra", "del_bad", "del_2147483648"})
        @DisplayName("should reject malformed single-delete ids without reporting success")
        void shouldRejectSingleDelete_whenIdMalformed(String rawId) throws Exception {
            namePatient();
            if (rawId != null) {
                request.setParameter("deleteRxId", rawId);
            }

            assertThat(newController(RxDeleteRxController.class).Delete2(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockDrugDao);
            logActionMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldPreserveEarlierArchiveAndSkipDeleteAudit_whenAnotherWriterWins(boolean bulk) throws Exception {
            namePatient();
            Drug drug = new Drug();
            drug.setId(77);
            drug.setDemographicId(DEMOGRAPHIC_NO);
            drug.archive("previous clinical reason", new java.util.Date(1234));
            when(mockDrugDao.find(77)).thenReturn(drug);
            request.setParameter("deleteRxId", "del_77");
            var action = newController(RxDeleteRxController.class);
            RxDeleteRxForm form = new RxDeleteRxForm();
            form.setDrugList("77");
            if (bulk) action.execute(request, response, form);
            else action.Delete2(request, response);
            verify(mockDrugDao).archiveIfActive(eq(77), eq(DEMOGRAPHIC_NO), eq(Drug.DELETED), any());
            verify(mockDrugDao, never()).merge(any());
            logActionMock.verifyNoInteractions();
            assertThat(drug.getArchivedReason()).isEqualTo("previous clinical reason");
        }

        @Test
        @DisplayName("should archive a valid single-delete target belonging to the requested patient")
        void shouldArchiveSingleDrug_whenPatientOwnsDrug() throws Exception {
            namePatient();
            request.setParameter("deleteRxId", "del_77");
            io.github.carlos_emr.carlos.commn.model.Drug drug = new io.github.carlos_emr.carlos.commn.model.Drug();
            drug.setId(77);
            drug.setDemographicId(DEMOGRAPHIC_NO);
            when(mockDrugDao.find(77)).thenReturn(drug);
            when(mockDrugDao.archiveIfActive(eq(77), eq(DEMOGRAPHIC_NO), eq(Drug.DELETED), any())).thenReturn(1);

            newController(RxDeleteRxController.class).Delete2(request, response);

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockDrugDao).archiveIfActive(eq(77), eq(DEMOGRAPHIC_NO), eq(Drug.DELETED), any());
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("should report failed delete persistence to the browser")
        void shouldReportFailure_whenDeletePersistenceFails(boolean bulk) throws Exception {
            namePatient();
            request.setParameter("deleteRxId", "del_77");
            io.github.carlos_emr.carlos.commn.model.Drug drug = new io.github.carlos_emr.carlos.commn.model.Drug();
            drug.setId(77);
            drug.setDemographicId(DEMOGRAPHIC_NO);
            when(mockDrugDao.find(77)).thenReturn(drug);
            doThrow(new IllegalStateException("Persistence unavailable"))
                    .when(mockDrugDao).archiveIfActive(eq(77), eq(DEMOGRAPHIC_NO), eq(Drug.DELETED), any());

            RxDeleteRxController action = newController(RxDeleteRxController.class);
            RxDeleteRxForm form = new RxDeleteRxForm();
            form.setDrugList("77");
            assertThat(bulk ? action.execute(request, response, form) : action.Delete2(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(500);
            logActionMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", " "})
        @DisplayName("should reject discontinuation without a reason before archiving")
        void shouldRejectDiscontinue_whenReasonMissing(String reason) throws Exception {
            namePatient();
            request.setParameter("drugId", "77");
            if (reason != null) {
                request.setParameter("reason", reason);
            }

            assertThat(newController(RxDeleteRxController.class).Discontinue(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockDrugDao);
            logActionMock.verifyNoInteractions();
        }

        @Test
        void shouldRefuseStaleDiscontinue_withoutWritingANoteOrReplacingTheReason() throws Exception {
            namePatient();
            request.setParameter("drugId", "77");
            request.setParameter("reason", "allergy");
            var drug = new io.github.carlos_emr.carlos.commn.model.Drug();
            drug.setId(77);
            drug.setDemographicId(DEMOGRAPHIC_NO);
            drug.setArchivedReason("doseChange");
            when(mockDrugDao.find(77)).thenReturn(drug);
            when(mockDrugDao.archiveIfActive(eq(77), eq(DEMOGRAPHIC_NO), anyString(), any())).thenReturn(0);
            assertThat(newController(RxDeleteRxController.class).Discontinue(request, response)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(drug.getArchivedReason()).isEqualTo("doseChange");
            assertThat(response.getContentAsString()).contains("STALE_RX_DISCONTINUE");
            verify(mockDrugDao, never()).merge(any());
            logActionMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(strings = {"note", "link", "missing-id", "zero-id"})
        @DisplayName("should roll the discontinuation back when its note or link cannot be saved")
        void shouldRollBackDiscontinuation_whenNotePersistenceFails(String failure) throws Exception {
            namePatient();
            request.setParameter("drugId", "77");
            request.setParameter("reason", "adverse reaction");
            request.getSession().setAttribute("user", PROVIDER_NO);
            var drug = new io.github.carlos_emr.carlos.commn.model.Drug();
            drug.setId(77);
            drug.setDemographicId(DEMOGRAPHIC_NO);
            when(mockDrugDao.find(77)).thenReturn(drug);
            when(mockDrugDao.archiveIfActive(eq(77), eq(DEMOGRAPHIC_NO), anyString(), any())).thenReturn(1);
            var roleDao = mock(io.github.carlos_emr.carlos.commn.dao.SecRoleDao.class);
            var role = mock(io.github.carlos_emr.carlos.commn.model.SecRole.class);
            when(role.getId()).thenReturn(1);
            when(roleDao.findByName("doctor")).thenReturn(role);
            registerMock(io.github.carlos_emr.carlos.commn.dao.SecRoleDao.class, roleDao);
            var manager = mock(io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager.class);
            if ("note".equals(failure)) {
                when(manager.saveNoteSimpleReturnID(any())).thenThrow(new IllegalStateException("Note unavailable"));
            } else if ("link".equals(failure)) {
                when(manager.saveNoteSimpleReturnID(any())).thenReturn(123L);
            } else {
                Long noteId = "missing-id".equals(failure) ? null : 0L;
                when(manager.saveNoteSimpleReturnID(any())).thenReturn(noteId);
            }
            try (var programs = org.mockito.Mockito.mockConstruction(
                         io.github.carlos_emr.carlos.encounter.data.EctProgram.class,
                         (mock, construction) -> when(mock.getProgram(PROVIDER_NO)).thenReturn("1"));
                 var documents = mockStatic(io.github.carlos_emr.carlos.documentManager.EDocUtil.class)) {
                if ("link".equals(failure)) {
                    documents.when(() -> io.github.carlos_emr.carlos.documentManager.EDocUtil
                            .addCaseMgmtNoteLink(any())).thenThrow(new IllegalStateException("Link unavailable"));
                }

                assertThat(newController(RxDeleteRxController.class, manager).Discontinue(request, response)).isEqualTo(PageSupport.NONE);

                verify(manager).saveNoteSimpleReturnID(any());
            }
            verify(mockDrugDao).archiveIfActive(eq(77), eq(DEMOGRAPHIC_NO), anyString(), any());
            verify(mockTransactionManager).rollback(any());
            verify(mockTransactionManager, never()).commit(any());
            logActionMock.verifyNoInteractions();
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getContentAsString()).contains("RX_DISCONTINUE_FAILED").doesNotContain("\"id\"");
        }

        @Test
        void shouldRefuseDiscontinuation_whenTheChartProgramIsNoLongerAvailable() {
            namePatient();
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
            ChartProgramContext.remember(request, "2");
            request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));
            request.setParameter("drugId", "77");
            request.setParameter("reason", "allergy");
            var drug = new io.github.carlos_emr.carlos.commn.model.Drug();
            drug.setId(77);
            drug.setDemographicId(DEMOGRAPHIC_NO);
            when(mockDrugDao.find(77)).thenReturn(drug);
            var programs = mock(EctProgramManager.class);
            when(programs.getProgramBeans(PROVIDER_NO, null)).thenReturn(java.util.List.of());
            var context = mock(org.springframework.web.context.WebApplicationContext.class);
            when(context.getBean("ectProgramManager")).thenReturn(programs);
            var config = mock(CarlosProperties.class);
            when(config.isProgramsEnabled()).thenReturn(true);
            try (var properties = mockStatic(CarlosProperties.class);
                 var contexts = mockStatic(org.springframework.web.context.support.WebApplicationContextUtils.class)) {
                properties.when(CarlosProperties::getInstance).thenReturn(config);
                contexts.when(() -> org.springframework.web.context.support.WebApplicationContextUtils
                        .getWebApplicationContext(any())).thenReturn(context);
                var action = newController(RxDeleteRxController.class);

                assertThatThrownBy(() -> action.Discontinue(request, response)).isInstanceOf(SecurityException.class)
                        .hasMessage("Unavailable program");
                verify(programs).getProgramBeans(PROVIDER_NO, null);
                verify(mockDrugDao, never()).archiveIfActive(anyInt(), anyInt(), anyString(), any());
                logActionMock.verifyNoInteractions();
            }
        }

        @Test
        void shouldRejectInvalidChartContext_beforeDiscontinuing() {
            namePatient();
            request.setParameter("drugId", "77");
            request.setParameter("reason", "adverse reaction");
            request.setParameter(ChartProgramContext.PARAMETER, "invalid");
            var drug = new io.github.carlos_emr.carlos.commn.model.Drug();
            drug.setId(77);
            drug.setDemographicId(DEMOGRAPHIC_NO);
            when(mockDrugDao.find(77)).thenReturn(drug);

            assertThatThrownBy(() -> newController(RxDeleteRxController.class).Discontinue(request, response)).isInstanceOf(SecurityException.class);
            verify(mockDrugDao, org.mockito.Mockito.never()).archiveIfActive(anyInt(), anyInt(), anyString(), any());
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("should bind the discontinuation note and link to the verified patient and chart program")
        void shouldUseVerifiedPatient_whenDiscontinueNoteRequestNamesAnotherChart(boolean fromChart) throws Exception {
            namePatient();
            if (fromChart) {
                ChartProgramContext.remember(request, "2");
                request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));
            }
            request.setParameter("drugId", "77");
            request.setParameter("demoNo", "2002");
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
            request.setParameter("drugSpecial", "Unverified browser directions");
            request.setParameter("reason", "adverse reaction");
            request.getSession().setAttribute("user", PROVIDER_NO);
            RxSessionBean otherPatient = new RxSessionBean();
            otherPatient.setDemographicNo(2002);
            otherPatient.setProviderNo(PROVIDER_NO);
            RxSessionBeanResolver.register(request.getSession(), otherPatient);
            var drug = new io.github.carlos_emr.carlos.commn.model.Drug();
            drug.setId(77);
            drug.setSpecial("Recorded directions");
            drug.setDemographicId(DEMOGRAPHIC_NO);
            when(mockDrugDao.find(77)).thenReturn(drug);
            when(mockDrugDao.archiveIfActive(eq(77), eq(DEMOGRAPHIC_NO), anyString(), any())).thenReturn(1);
            var roleDao = mock(io.github.carlos_emr.carlos.commn.dao.SecRoleDao.class);
            var role = mock(io.github.carlos_emr.carlos.commn.model.SecRole.class);
            when(role.getId()).thenReturn(1);
            when(roleDao.findByName("doctor")).thenReturn(role);
            registerMock(io.github.carlos_emr.carlos.commn.dao.SecRoleDao.class, roleDao);
            var manager = mock(io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager.class);
            when(manager.saveNoteSimpleReturnID(any())).thenReturn(123L);
            var note = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote.class);
            var link = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink.class);
            try (var programs = org.mockito.Mockito.mockConstruction(
                         io.github.carlos_emr.carlos.encounter.data.EctProgram.class,
                         (mock, construction) -> when(mock.getProgram(PROVIDER_NO)).thenReturn("1"));
                 var documents = mockStatic(io.github.carlos_emr.carlos.documentManager.EDocUtil.class)) {
                assertThat(newController(RxDeleteRxController.class, manager).Discontinue(request, response)).isEqualTo(PageSupport.NONE);

                if (fromChart) verify(programs.constructed().getFirst()).requireAvailableProgram(PROVIDER_NO, "2");
                verify(manager).saveNoteSimpleReturnID(note.capture());
                documents.verify(() -> io.github.carlos_emr.carlos.documentManager.EDocUtil.addCaseMgmtNoteLink(link.capture()));
            }
            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockDrugDao).archiveIfActive(eq(77), eq(DEMOGRAPHIC_NO), anyString(), any());
            assertThat(note.getValue().getNote()).contains("Recorded directions").doesNotContain("Unverified browser directions");
            assertThat(note.getValue().getProgram_no()).isEqualTo(fromChart ? "2" : "1");
            assertThat(note.getValue().getDemographic_no()).isEqualTo(String.valueOf(DEMOGRAPHIC_NO));
            assertThat(link.getValue().getTableId()).isEqualTo(77L);
            assertThat(link.getValue().getNoteId()).isEqualTo(123L);
            assertThat(link.getValue().getTableName()).isEqualTo(io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink.DRUGS);
        }

        @Test
        @DisplayName("should archive every drug in a well-formed bulk delete")
        void shouldArchiveEveryDrug_whenBulkDeleteWellFormed() throws Exception {
            namePatient();
            // Distinct ids: Drug#equals is field-based, so two blank drugs would be one to Mockito.
            io.github.carlos_emr.carlos.commn.model.Drug first = new io.github.carlos_emr.carlos.commn.model.Drug();
            first.setId(77);
            first.setDemographicId(DEMOGRAPHIC_NO);
            io.github.carlos_emr.carlos.commn.model.Drug second = new io.github.carlos_emr.carlos.commn.model.Drug();
            second.setId(78);
            second.setDemographicId(DEMOGRAPHIC_NO);
            when(mockDrugDao.find(77)).thenReturn(first);
            when(mockDrugDao.find(78)).thenReturn(second);
            when(mockDrugDao.archiveIfActive(eq(77), eq(DEMOGRAPHIC_NO), eq(Drug.DELETED), any())).thenReturn(1);
            when(mockDrugDao.archiveIfActive(eq(78), eq(DEMOGRAPHIC_NO), eq(Drug.DELETED), any())).thenReturn(1);
            RxDeleteRxController action = newController(RxDeleteRxController.class);
            RxDeleteRxForm form = new RxDeleteRxForm();
            form.setDrugList("77, 78");

            String result = action.execute(request, response, form);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            verify(mockDrugDao).archiveIfActive(eq(77), eq(DEMOGRAPHIC_NO), eq(Drug.DELETED), any());
            verify(mockDrugDao).archiveIfActive(eq(78), eq(DEMOGRAPHIC_NO), eq(Drug.DELETED), any());
        }

        @Test
        @DisplayName("should clear the named patient's re-prescribe list")
        void shouldClearReRxList_whenRequestNamesPatient() throws Exception {
            namePatient();
            request.setParameter("parameterValue", "clearReRxDrugList");

            newController(RxDeleteRxController.class).execute(request, response, new RxDeleteRxForm());

            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(bean.getReRxDrugIdList()).isEmpty();
        }
    }

    @Nested
    @DisplayName("RxAddFavoriteController")
    class AddFavorite {

        @BeforeEach
        void submitReviewedFavoriteCard() {
            when(stagedCard.getDraftRevision()).thenReturn("reviewed-card");
            when(stagedCard.AddToFavorites(anyString(), anyString())).thenReturn(true);
            request.setParameter("draftRevision", "reviewed-card");
            request.setParameter("calculationAck", "0");
        }

        @ParameterizedTest
        @ValueSource(strings = {"unchanged", "missing", "other patient", "voided", "corrected", "note"})
        void shouldRecheckRenewalSource_beforeSavingAStagedFavourite(String change) throws Exception {
            namePatient();
            request.setParameter("parameterValue", "addFav2");
            request.setParameter("randomId", "111111");
            request.setParameter("favoriteName", "My inhaler");
            request.setParameter("favoriteNoSubstitutions", "true");
            when(stagedCard.sourceDrugId()).thenReturn(77);
            when(stagedCard.getSourceRowVersion()).thenReturn(3L);
            var copy = mock(RxPrescriptionData.Prescription.class);
            when(stagedCard.copyForCalculation()).thenReturn(copy);
            when(copy.AddToFavorites(PROVIDER_NO, "My inhaler")).thenReturn(true);
            var drug = new Drug();
            drug.setId(77);
            drug.setDemographicId("other patient".equals(change) ? DEMOGRAPHIC_NO + 1 : DEMOGRAPHIC_NO);
            drug.setRowVersion("unchanged".equals(change) ? 3L : 4L);
            if ("voided".equals(change)) {
                drug.setArchived(true);
                drug.setArchivedReason(Drug.PRESCRIBING_ERROR);
            }
            if ("note".equals(change)) drug.setCustomNote(true);
            when(mockDrugDao.find(77)).thenReturn("missing".equals(change) ? null : drug);

            newController(RxAddFavoriteController.class).execute(request, response, new RxAddFavoriteForm());

            if ("unchanged".equals(change)) {
                assertThat(response.getStatus()).isEqualTo(200);
                verify(copy).AddToFavorites(PROVIDER_NO, "My inhaler");
            } else {
                assertThat(response.getStatus()).isEqualTo(409);
                if (!"note".equals(change)) {
                    assertThat(response.getHeader("X-Carlos-Rx-Review"))
                            .isEqualTo("voided".equals(change) ? "voided-order" : "stale");
                }
                verify(stagedCard, never()).copyForCalculation();
                verify(copy, never()).AddToFavorites(anyString(), anyString());
            }
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource({"true,50", "false,50", "true,51", "false,51"})
        void shouldEnforceTheFavouriteNameCapacity_whenEitherCardEndpointSavesUnicode(boolean ajax, int length) throws Exception {
            namePatient();
            String name = "💊".repeat(length);
            var action = newController(RxAddFavoriteController.class);
            RxAddFavoriteForm form = new RxAddFavoriteForm();
            request.setParameter("randomId", "111111");
            if (ajax) {
                request.setParameter("parameterValue", "addFav2");
                request.setParameter("favoriteName", name);
            } else {
                form.setFavoriteName(name);
            }

            action.execute(request, response, form);

            if (length == 50) {
                assertThat(response.getStatus()).isEqualTo(200);
                verify(stagedCard).AddToFavorites(PROVIDER_NO, name);
            } else {
                assertThat(response.getStatus()).isEqualTo(400);
                verify(stagedCard, never()).AddToFavorites(anyString(), anyString());
            }
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource({
                "pending,stale", "missingDraft,stale", "duplicateRevision,stale", "missingAck,stale",
                "unconfirmedUnit,dispensing"
        })
        void shouldKeepTheCardOutOfFavourites_whenItStillNeedsReview(String reason, String expectedReview)
                throws Exception {
            namePatient();
            request.setParameter("parameterValue", "addFav2");
            request.setParameter("randomId", "111111");
            request.setParameter("favoriteName", "My inhaler");
            switch (reason) {
                case "pending" -> when(stagedCard.getPendingSubmission()).thenReturn("in-progress");
                case "missingDraft" -> when(stagedCard.getDraftRevision()).thenReturn(null);
                case "duplicateRevision" -> request.addParameter("draftRevision", "another revision");
                case "missingAck" -> request.removeParameter("calculationAck");
                case "unconfirmedUnit" -> when(stagedCard.getUnconfirmedDispenseUnit()).thenReturn("puff");
                default -> throw new AssertionError(reason);
            }

            newController(RxAddFavoriteController.class).execute(request, response, new RxAddFavoriteForm());

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo(expectedReview);
            verify(stagedCard, never()).AddToFavorites(anyString(), anyString());
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.NullAndEmptySource
        @ValueSource(strings = {"  "})
        void shouldRefuseAnEmptyFavouriteName_beforeTheLegacyCardPersistsIt(String name) throws Exception {
            namePatient();
            request.setParameter("randomId", "111111");
            var action = newController(RxAddFavoriteController.class);
            RxAddFavoriteForm form = new RxAddFavoriteForm();
            form.setFavoriteName(name);

            action.execute(request, response, form);

            assertThat(response.getStatus()).isEqualTo(400);
            verify(stagedCard, never()).AddToFavorites(PROVIDER_NO, name);
        }

        @Test
        void shouldReportAFailedStagedFavouriteWrite_withoutRedirectingToSuccess() throws Exception {
            namePatient();
            request.setParameter("randomId", "111111");
            var action = newController(RxAddFavoriteController.class);
            RxAddFavoriteForm form = new RxAddFavoriteForm();
            form.setFavoriteName("My inhaler");
            when(stagedCard.AddToFavorites(PROVIDER_NO, "My inhaler")).thenReturn(false);

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getRedirectedUrl()).isNull();
        }

        @Test
        void shouldReportAFailedSavedFavouriteWrite_withoutRedirectingToSuccess() throws Exception {
            var drug = new Drug();
            drug.setId(77);
            drug.setDemographicId(DEMOGRAPHIC_NO);
            when(mockDrugDao.find(77)).thenReturn(drug);
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
            var action = newController(RxAddFavoriteController.class);
            RxAddFavoriteForm form = new RxAddFavoriteForm();
            form.setDrugId("77");
            form.setFavoriteName("My inhaler");
            try (var prescriptions = mockStatic(RxPrescriptionData.class)) {
                prescriptions.when(() -> RxPrescriptionData.addToFavorites(PROVIDER_NO, "My inhaler", drug))
                        .thenReturn(false);

                assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);

                prescriptions.verify(() -> RxPrescriptionData.addToFavorites(PROVIDER_NO, "My inhaler", drug));
                assertThat(response.getStatus()).isEqualTo(500);
                assertThat(response.getRedirectedUrl()).isNull();
            }
        }

        @Test
        @DisplayName("should not favourite a staged card when the request names no patient")
        void shouldNotFavouriteStagedCard_whenRequestNamesNoPatient() throws Exception {
            RxAddFavoriteController action = newController(RxAddFavoriteController.class);
            RxAddFavoriteForm form = new RxAddFavoriteForm();
            request.setParameter("randomId", "111111");
            form.setFavoriteName("fav");

            action.execute(request, response, form);

            assertThat(response.getRedirectedUrl()).isEqualTo("error.html");
            verify(stagedCard, never()).AddToFavorites(anyString(), anyString());
        }

        @Test
        @DisplayName("should favourite the named patient's staged card")
        void shouldFavouriteStagedCard_whenRequestNamesPatient() throws Exception {
            namePatient();
            RxAddFavoriteController action = newController(RxAddFavoriteController.class);
            RxAddFavoriteForm form = new RxAddFavoriteForm();
            request.setParameter("randomId", "111111");
            form.setFavoriteName("fav");

            String result = action.execute(request, response, form);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            verify(stagedCard).AddToFavorites(PROVIDER_NO, "fav");
        }

        @Test
        @DisplayName("should not favourite a staged card by random id when the request names no patient")
        void shouldNotFavouriteByRandomId_whenRequestNamesNoPatient() throws Exception {
            request.setParameter("parameterValue", "addFav2");
            request.setParameter("randomId", "111111");
            request.setParameter("favoriteName", "fav");

            newController(RxAddFavoriteController.class).execute(request, response, new RxAddFavoriteForm());

            // The AJAX caller gets 409, not a redirect it would follow to a 200 page (#3908).
            assertThat(response.getStatus()).isEqualTo(409);
            verify(stagedCard, never()).AddToFavorites(anyString(), anyString());
        }

        @Test
        @DisplayName("should favourite the named patient's staged card by random id")
        void shouldFavouriteByRandomId_whenRequestNamesPatient() throws Exception {
            namePatient();
            request.setParameter("parameterValue", "addFav2");
            request.setParameter("randomId", "111111");
            request.setParameter("favoriteName", "fav");

            newController(RxAddFavoriteController.class).execute(request, response, new RxAddFavoriteForm());

            assertThat(response.getRedirectedUrl()).isNull();
            verify(stagedCard).AddToFavorites(PROVIDER_NO, "fav");
        }
    }

    @Nested
    @DisplayName("stash cursor from a request")
    class StashCursor {

        @Test
        @DisplayName("should move only the named patient's cursor with two patients open")
        void shouldMoveOnlyNamedPatientsCursor_withTwoPatientsOpen() throws Exception {
            RxSessionBean other = new RxSessionBean();
            other.setDemographicNo(2002);
            other.setProviderNo(PROVIDER_NO);
            RxPrescriptionData.Prescription otherCard = new RxPrescriptionData.Prescription(0, PROVIDER_NO, 2002);
            otherCard.setRandomId(777777L);
            other.getStashList().add(otherCard);
            other.getStashList().add(new RxPrescriptionData.Prescription(0, PROVIDER_NO, 2002));
            other.setStashIndex(1);
            // Registering the second bean makes 2002 the active (fallback) patient.
            RxSessionBeanResolver.register(request.getSession(), other);
            namePatient();
            request.setParameter("parameterValue", "setStashIndex");
            request.setParameter("randomId", "111111");

            newController(RxStashController.class).execute(request, response, new RxStashForm());

            assertThat(bean.getStashIndex()).isZero();
            assertThat(other.getStashIndex()).isEqualTo(1);
        }

        @ParameterizedTest(name = "randomId={0}")
        @ValueSource(strings = {"999999", "abc", "-5", ""})
        @DisplayName("should leave the cursor alone for a stale or malformed card key")
        void shouldKeepCursor_whenCardKeyStaleOrMalformed(String randomId) throws Exception {
            namePatient();
            request.setParameter("parameterValue", "setStashIndex");
            request.setParameter("randomId", randomId);

            String result = newController(RxStashController.class).execute(request, response, new RxStashForm());

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(bean.getStashIndex()).isEqualTo(1);
            assertThat(bean.getStashSize()).isEqualTo(2);
        }

        @ParameterizedTest(name = "stashId={0}")
        @ValueSource(ints = {2, 99, -1, -7})
        @DisplayName("should leave the stash alone for an out-of-range legacy edit or delete")
        void shouldKeepStash_whenLegacyIndexOutOfRange(int stashId) throws Exception {
            namePatient();
            for (String legacyAction : new String[]{"edit", "delete"}) {
                RxStashController action = newController(RxStashController.class);
                RxStashForm form = new RxStashForm();
                form.setAction(legacyAction);
                form.setStashId(stashId);

                assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
                assertThat(response.getStatus()).isEqualTo(409);
                assertThat(bean.getStashIndex()).isEqualTo(1);
                assertThat(bean.getStashSize()).isEqualTo(2);
            }
        }

        @ParameterizedTest(name = "randomId={0}")
        @ValueSource(strings = {"2", "99", "-1", "abc"})
        @DisplayName("should favourite nothing for an unknown or malformed card key")
        void shouldRejectFavourite_whenCardKeyInvalid(String randomId) throws Exception {
            namePatient();
            RxAddFavoriteController action = newController(RxAddFavoriteController.class);
            RxAddFavoriteForm form = new RxAddFavoriteForm();
            request.setParameter("randomId", randomId);
            form.setFavoriteName("fav");

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            verify(stagedCard, never()).AddToFavorites(anyString(), anyString());
        }

        @ParameterizedTest(name = "randomId={0}")
        @ValueSource(strings = {"999999", "abc"})
        @DisplayName("should favourite nothing for a stale or malformed card key")
        void shouldRejectFavourite_whenCardKeyStaleOrMalformed(String randomId) throws Exception {
            namePatient();
            request.setParameter("parameterValue", "addFav2");
            request.setParameter("randomId", randomId);
            request.setParameter("favoriteName", "fav");

            newController(RxAddFavoriteController.class).execute(request, response, new RxAddFavoriteForm());

            assertThat(response.getStatus()).isEqualTo(400);
            verify(stagedCard, never()).AddToFavorites(anyString(), anyString());
        }
    }

    @Nested
    @DisplayName("RxStashController legacy action parameter")
    class StashLegacyAction {

        @Test
        @DisplayName("should keep the card when action=delete names no patient")
        void shouldKeepCard_whenLegacyDeleteNamesNoPatient() throws Exception {
            RxStashController action = newController(RxStashController.class);
            RxStashForm form = new RxStashForm();
            form.setAction("delete");
            form.setStashId(0);

            action.execute(request, response, form);

            assertThat(response.getRedirectedUrl()).isEqualTo("error.html");
            assertThat(bean.getStashSize()).isEqualTo(2);
        }

        @Test
        @DisplayName("should remove the card when action=delete names its patient")
        void shouldRemoveCard_whenLegacyDeleteNamesPatient() throws Exception {
            when(stagedCard.getDraftRevision()).thenReturn("rendered-revision");
            request.setParameter("randomId", "111111");
            request.setParameter("draftRevision", "rendered-revision");
            namePatient();
            RxStashController action = newController(RxStashController.class);
            RxStashForm form = new RxStashForm();
            form.setAction("delete");
            form.setStashId(0);

            String result = action.execute(request, response, form);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(bean.getStashSize()).isEqualTo(1);
        }

        @Test
        @DisplayName("should refuse action=edit when its request names no patient")
        void shouldRefuseCursorMove_whenLegacyEditNamesNoPatient() throws Exception {
            when(stagedCard.getDraftRevision()).thenReturn("rendered-revision");
            request.setParameter("randomId", "111111");
            request.setParameter("draftRevision", "rendered-revision");
            RxStashController action = newController(RxStashController.class);
            RxStashForm form = new RxStashForm();
            form.setAction("edit");
            form.setStashId(0);

            int originalIndex = bean.getStashIndex();
            String result = action.execute(request, response, form);

            assertThat(result).isNull();
            assertThat(response.getRedirectedUrl()).isEqualTo("error.html");
            assertThat(bean.getStashIndex()).isEqualTo(originalIndex);
        }
    }
}
