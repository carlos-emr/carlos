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

import org.springframework.web.server.ResponseStatusException;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Per-patient write isolation for the Rx actions that change a patient's staged prescriptions or
 * chart (#3875): {@link RxStashController} and
 * {@link RxAddFavoriteController} (staged-card path). A request that names no patient must not fall back to the session's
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
    @DisplayName("RxStashController clears the cards")
    class ClearPending {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"GET", "HEAD"})
        @DisplayName("should refuse a non-POST clear before resolving or clearing anything")
        void shouldRejectClear_whenMethodIsNotPost(String httpMethod) throws Exception {
            // CSRFGuard does not check GET, so a link or image tag must not clear the stash (#3908).
            request.setMethod(httpMethod);
            namePatient();
            RxReprintWorkspace.Entry reprint = RxReprintWorkspace.store(request.getSession(), bean, "previous");

            assertThat(new PrescribingPage().clearCards(request, response)).isNull();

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
            assertThat(new PrescribingPage().clearCards(request, response)).isNull();

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(bean.getStashSize()).isEqualTo(2);
            assertThat(bean.getReRxDrugIdList()).containsExactly("55");
        }

        @Test
        @DisplayName("should discard only the named patient's pending work without writing chart drugs")
        void shouldClearPendingState_whenRequestNamesPatient() throws Exception {
            namePatient();
            RxSessionBean other = new RxSessionBean();
            other.setDemographicNo(DEMOGRAPHIC_NO + 1);
            other.getStashList().add(new RxPrescriptionData.Prescription(0, PROVIDER_NO, DEMOGRAPHIC_NO + 1));
            other.addReRxDrugIdList("88");
            RxSessionBeanResolver.register(request.getSession(), other);
            RxReprintWorkspace.store(request.getSession(), bean, "discarded reprint");
            RxReprintWorkspace.Entry otherReprint = RxReprintWorkspace.store(request.getSession(), other, "other reprint");

            assertThat(new PrescribingPage().clearCards(request, response)).isEqualTo("forward:/rx/close.html");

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

            assertThat(new PrescribingPage().clearCards(request, response)).isEqualTo("forward:/rx/close.html");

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
                assertThat(new PrescribingPage().clearCards(request, response)).isEqualTo("forward:/rx/close.html");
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
    @DisplayName("Reset of the prescribing page")
    class ClearShownCards {

        private String clear() throws Exception {
            return PageRequests.answer(newController(RxStashController.class), "clearShownCards", mockSecurityInfoManager,
                    request, response);
        }

        private void expectTheCardsAsBefore(RxPrescriptionData.Prescription second) {
            assertThat(bean.getStashList()).containsExactly(stagedCard, second);
            assertThat(bean.getReRxDrugIdList()).containsExactly("55");
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldClearNothing_withoutAnOpenPatient(boolean open) {
            if (!open) {
                namePatient();
                request.getSession().removeAttribute(RxSessionBeanResolver.BEANS_ATTRIBUTE);
            }

            assertThatThrownBy(this::clear).isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
            expectTheCardsAsBefore(bean.getStashItem(1));
        }

        @Test
        void shouldClearTheCards_ofTheNamedPatient() throws Exception {
            namePatient();

            assertThat(clear()).isNull();

            assertThat(bean.getStashSize()).isZero();
            assertThat(bean.getReRxDrugIdList()).isEmpty();
            verifyNoInteractions(mockDrugDao, stagedCard);
            logActionMock.verifyNoInteractions();
        }

        /** The window of CARLOS Rx says which cards the user sees. */
        @ParameterizedTest
        @ValueSource(strings = {"missing", "added", "replaced", "changed", "calculated", "matching"})
        void shouldClearOnlyTheCards_thatTheWindowShows(String scenario) throws Exception {
            namePatient();
            request.setAttribute(CarlosRxFilter.class.getName(), Boolean.TRUE);
            when(stagedCard.getDraftRevision()).thenReturn("current");
            RxPrescriptionData.Prescription second = bean.getStashItem(1);
            second.setRandomId(222222L);
            if (!"missing".equals(scenario)) {
                request.setParameter("draftCount", "added".equals(scenario) ? "1" : "2");
                request.setParameter("draftRevision_111111", "current");
                request.setParameter("calculationAck_111111", "0");
                request.setParameter("calculationAck_222222", "0");
                if ("calculated".equals(scenario)) {
                    second.advanceCalculationSequence();
                }
                if (!"added".equals(scenario)) {
                    String key = "replaced".equals(scenario) ? "333333" : "222222";
                    request.setParameter("draftRevision_" + key, "changed".equals(scenario) ? "old" : second.getDraftRevision());
                }
            }

            if ("matching".equals(scenario)) {
                assertThat(clear()).isNull();
                assertThat(bean.getStashSize()).isZero();
                assertThat(bean.getReRxDrugIdList()).isEmpty();
            } else {
                assertThatThrownBy(this::clear).isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
                expectTheCardsAsBefore(second);
            }
        }

        @Test
        void shouldClearNothing_withoutTheRightToUpdate() {
            namePatient();
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("u"), isNull())).thenReturn(false);

            assertThatThrownBy(this::clear).isInstanceOf(SecurityException.class)
                    .hasMessageContaining("missing required sec object (_rx)");
            assertThat(bean.getStashSize()).isEqualTo(2);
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

            newController(RxAddFavoriteController.class).execute(request, response, Forms.of(RxAddFavoriteForm.class, Map.of()));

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
            Map<String, Object> form = new HashMap<>();
            request.setParameter("randomId", "111111");
            if (ajax) {
                request.setParameter("parameterValue", "addFav2");
                request.setParameter("favoriteName", name);
            } else {
                form.put("favoriteName", name);
            }

            action.execute(request, response, Forms.of(RxAddFavoriteForm.class, form));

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

            newController(RxAddFavoriteController.class).execute(request, response, Forms.of(RxAddFavoriteForm.class, Map.of()));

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
            Map<String, Object> form = new HashMap<>();
            form.put("favoriteName", name);

            action.execute(request, response, Forms.of(RxAddFavoriteForm.class, form));

            assertThat(response.getStatus()).isEqualTo(400);
            verify(stagedCard, never()).AddToFavorites(PROVIDER_NO, name);
        }

        @Test
        void shouldReportAFailedStagedFavouriteWrite_withoutRedirectingToSuccess() throws Exception {
            namePatient();
            request.setParameter("randomId", "111111");
            var action = newController(RxAddFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("favoriteName", "My inhaler");
            when(stagedCard.AddToFavorites(PROVIDER_NO, "My inhaler")).thenReturn(false);

            assertThat(action.execute(request, response, Forms.of(RxAddFavoriteForm.class, form))).isEqualTo(PageSupport.NONE);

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
            Map<String, Object> form = new HashMap<>();
            form.put("drugId", "77");
            form.put("favoriteName", "My inhaler");
            try (var prescriptions = mockStatic(RxPrescriptionData.class)) {
                prescriptions.when(() -> RxPrescriptionData.addToFavorites(PROVIDER_NO, "My inhaler", drug))
                        .thenReturn(false);

                assertThat(action.execute(request, response, Forms.of(RxAddFavoriteForm.class, form))).isEqualTo(PageSupport.NONE);

                prescriptions.verify(() -> RxPrescriptionData.addToFavorites(PROVIDER_NO, "My inhaler", drug));
                assertThat(response.getStatus()).isEqualTo(500);
                assertThat(response.getRedirectedUrl()).isNull();
            }
        }

        @Test
        @DisplayName("should not favourite a staged card when the request names no patient")
        void shouldNotFavouriteStagedCard_whenRequestNamesNoPatient() throws Exception {
            RxAddFavoriteController action = newController(RxAddFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            request.setParameter("randomId", "111111");
            form.put("favoriteName", "fav");

            action.execute(request, response, Forms.of(RxAddFavoriteForm.class, form));

            assertThat(response.getRedirectedUrl()).isEqualTo("error.html");
            verify(stagedCard, never()).AddToFavorites(anyString(), anyString());
        }

        @Test
        @DisplayName("should favourite the named patient's staged card")
        void shouldFavouriteStagedCard_whenRequestNamesPatient() throws Exception {
            namePatient();
            RxAddFavoriteController action = newController(RxAddFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            request.setParameter("randomId", "111111");
            form.put("favoriteName", "fav");

            String result = action.execute(request, response, Forms.of(RxAddFavoriteForm.class, form));

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            verify(stagedCard).AddToFavorites(PROVIDER_NO, "fav");
        }

        @Test
        @DisplayName("should not favourite a staged card by random id when the request names no patient")
        void shouldNotFavouriteByRandomId_whenRequestNamesNoPatient() throws Exception {
            request.setParameter("parameterValue", "addFav2");
            request.setParameter("randomId", "111111");
            request.setParameter("favoriteName", "fav");

            newController(RxAddFavoriteController.class).execute(request, response, Forms.of(RxAddFavoriteForm.class, Map.of()));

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

            newController(RxAddFavoriteController.class).execute(request, response, Forms.of(RxAddFavoriteForm.class, Map.of()));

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
            when(stagedCard.getDraftRevision()).thenReturn("rendered-revision");
            namePatient();
            request.setParameter("randomId", "111111");
            request.setParameter("draftRevision", "rendered-revision");

            new PrescribingPage().editCard(request, response);

            assertThat(bean.getStashIndex()).isZero();
            assertThat(other.getStashIndex()).isEqualTo(1);
        }

        @ParameterizedTest(name = "randomId={0}")
        @ValueSource(strings = {"999999", "abc", "-5", ""})
        @DisplayName("should leave the cursor and the cards alone for a stale or malformed card key")
        void shouldKeepCursorAndCards_whenCardKeyStaleOrMalformed(String randomId) throws Exception {
            namePatient();
            request.setParameter("randomId", randomId);

            for (String operation : List.of("editCard", "deleteCard")) {
                response = new MockHttpServletResponse();

                assertThat(new PrescribingPage().send(operation, request, response)).isNull();

                assertThat(response.getStatus()).isIn(400, 409);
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
            Map<String, Object> form = new HashMap<>();
            request.setParameter("randomId", randomId);
            form.put("favoriteName", "fav");

            assertThat(action.execute(request, response, Forms.of(RxAddFavoriteForm.class, form))).isEqualTo(PageSupport.NONE);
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

            newController(RxAddFavoriteController.class).execute(request, response, Forms.of(RxAddFavoriteForm.class, Map.of()));

            assertThat(response.getStatus()).isEqualTo(400);
            verify(stagedCard, never()).AddToFavorites(anyString(), anyString());
        }
    }

    @Nested
    @DisplayName("One card of the page")
    class OneCard {

        @BeforeEach
        void nameTheCard() {
            when(stagedCard.getDraftRevision()).thenReturn("rendered-revision");
            request.setParameter("randomId", "111111");
            request.setParameter("draftRevision", "rendered-revision");
        }

        @Test
        @DisplayName("should keep the card when a deletion names no patient")
        void shouldKeepCard_whenDeletionNamesNoPatient() throws Exception {
            assertThat(new PrescribingPage().deleteCard(request, response)).isNull();

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(bean.getStashSize()).isEqualTo(2);
        }

        @Test
        @DisplayName("should remove the card when the deletion names its patient")
        void shouldRemoveCard_whenDeletionNamesPatient() throws Exception {
            namePatient();

            assertThat(new PrescribingPage().deleteCard(request, response)).isEqualTo("rx/SearchDrug3");

            assertThat(bean.getStashSize()).isEqualTo(1);
        }

        @Test
        @DisplayName("should refuse to move the cursor when the request names no patient")
        void shouldRefuseCursorMove_whenRequestNamesNoPatient() throws Exception {
            int originalIndex = bean.getStashIndex();

            assertThat(new PrescribingPage().editCard(request, response)).isEqualTo("redirect:/rx/error.html");

            assertThat(bean.getStashIndex()).isEqualTo(originalIndex);
        }
    }
}
