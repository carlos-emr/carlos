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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Focused GET-rejection and stash-key coverage for {@link RxStashController} (issue #3871). This is
 * the conditional-mutator test the GET-rejection contract manifest requires: removing a staged
 * card is POST-only, while the stash-cursor dispatches stay verb-open.
 *
 * @since 2026-09-24
 */
@DisplayName("RxStashController stash removal")
@Tag("unit")
@Tag("prescript")
@Tag("security")
class RxStashControllerUnitTest extends CarlosUnitTestBase {

    private static final int DEMOGRAPHIC_NO = 1001;

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;
    @Mock
    private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private RxSessionBean bean;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("w"), isNull())).thenReturn(true);
        // Patient-level Rx access (the shared Rx write check, #3908) is granted unless a test denies it.
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("POST");
        // The staging page names its patient on every Rx request; removal refuses one that does not (#3875).
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        bean = new RxSessionBean();
        bean.setDemographicNo(DEMOGRAPHIC_NO);
        bean.setProviderNo("999998");
        bean.getStashList().add(staged(111111L, 55));
        bean.getStashList().add(staged(222222L, 0));
        bean.setStashIndex(1);
        putBeanInSession(bean);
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

    /** Puts the bean where the action looks it up. */
    private void putBeanInSession(RxSessionBean rxBean) {
        RxSessionBeanResolver.register(request.getSession(), rxBean);
    }

    private static RxPrescriptionData.Prescription staged(long randomId, int drugReferenceId) {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
        rx.setRandomId(randomId);
        rx.setDrugReferenceId(drugReferenceId);
        return rx;
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should reject a non-POST deletePrescribe without touching the stash")
    void shouldRejectDeletePrescribe_whenMethodIsNotPost(String httpMethod) throws Exception {
        request.setMethod(httpMethod);
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "111111");

        String result = newController(RxStashController.class).execute(request, response, new RxStashForm());

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(bean.getStashSize()).isEqualTo(2);
    }

    @Test
    @DisplayName("should reject a GET legacy action=delete without touching the stash")
    void shouldRejectLegacyDelete_whenMethodIsGet() throws Exception {
        request.setMethod("GET");
        request.setParameter("action", "delete");
        request.setParameter("stashId", "0");

        String result = newController(RxStashController.class).execute(request, response, new RxStashForm());

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(bean.getStashSize()).isEqualTo(2);
    }

    @ParameterizedTest(name = "parameterValue=\"{0}\"")
    @ValueSource(strings = {"", "unrelated", "iterateStash"})
    @DisplayName("should reject a GET legacy action=delete whatever non-dispatch parameterValue it carries")
    void shouldRejectLegacyDelete_whenGetCarriesOtherParameterValue(String parameterValue) throws Exception {
        request.setMethod("GET");
        request.setParameter("parameterValue", parameterValue);
        request.setParameter("action", "delete");
        request.setParameter("stashId", "0");
        RxStashController action = newController(RxStashController.class);
        RxStashForm form = new RxStashForm();
        form.setAction("delete");
        form.setStashId(0);

        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(bean.getStashSize()).isEqualTo(2);
    }

    @Test
    @DisplayName("should still allow GET for the legacy action=edit cursor move")
    void shouldAllowGet_forLegacyEdit() throws Exception {
        request.setMethod("GET");
        request.setParameter("action", "edit");
        request.setParameter("randomId", "111111");
        request.setParameter("draftRevision", bean.getStashItem(0).getDraftRevision());
        RxStashController action = newController(RxStashController.class);
        RxStashForm form = new RxStashForm();
        form.setAction("edit");
        form.setStashId(0);

        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(bean.getStashIndex()).isZero();
        assertThat(bean.getStashSize()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "1"})
    void shouldRequireCurrentCalculation_onWorkspaceClose(String acknowledgement) throws Exception {
        request.setAttribute(io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter.class.getName(), Boolean.TRUE);
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "111111");
        request.setParameter("draftRevision", bean.getStashItem(0).getDraftRevision());
        request.setParameter("calculationAck", acknowledgement);
        bean.getStashItem(0).advanceCalculationSequence();

        String result = newController(RxStashController.class).execute(request, response, new RxStashForm());
        boolean current = "1".equals(acknowledgement);
        assertThat(result).isEqualTo(current ? PageSupport.SUCCESS : PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(current ? 200 : 409);
        assertThat(bean.getStashSize()).isEqualTo(current ? 1 : 2);
    }

    @Test
    @DisplayName("should remove exactly the card whose random id was posted")
    void shouldRemoveCard_byStashRandomId() throws Exception {
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "111111");
        request.setParameter("draftRevision", bean.getStashItem(0).getDraftRevision());

        assertThat(newController(RxStashController.class).execute(request, response, new RxStashForm())).isEqualTo(PageSupport.SUCCESS);
        assertThat(response.getStatus()).isEqualTo(200);

        assertThat(bean.getStashSize()).isEqualTo(1);
        assertThat(bean.getStashItem(0).getRandomId()).isEqualTo(222222L);
    }

    @Test
    @DisplayName("concurrent closes remove their own cards without shifting onto a third medication")
    void shouldRemoveRequestedCards_whenAnotherWindowClosesPrecedingCard() throws Exception {
        try (ConcurrentRxStashClose concurrentBean = new ConcurrentRxStashClose(111111)) {
            concurrentBean.setDemographicNo(DEMOGRAPHIC_NO);
            concurrentBean.setProviderNo("999998");
            concurrentBean.getStashList().add(staged(111111L, 0));
            concurrentBean.getStashList().add(staged(222222L, 55));
            concurrentBean.getStashList().add(staged(333333L, 0));
            concurrentBean.addReRxDrugIdList("55");
            putBeanInSession(concurrentBean);
            request.setParameter("parameterValue", "deletePrescribe");
            request.setParameter("randomId", "222222");
            request.setParameter("draftRevision", concurrentBean.getStashItem(1).getDraftRevision());

            newController(RxStashController.class).execute(request, response, new RxStashForm());
            concurrentBean.awaitCompletion();

            assertThat(concurrentBean.getStash()).extracting(RxPrescriptionData.Prescription::getRandomId)
                    .containsExactly(333333L);
            assertThat(concurrentBean.getReRxDrugIdList()).isEmpty();
        }
    }

    @Test
    @DisplayName("should un-tick the ReRx source when its re-prescribed card is closed")
    void shouldDropReRxSource_whenReprescribedCardRemoved() throws Exception {
        // The card X button's only server call (#3908): removing the re-prescribed card also takes
        // its source off the ReRx list, so no second removeFromReRxDrugIdList request is needed.
        bean.addReRxDrugIdList("55");
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "111111");
        request.setParameter("draftRevision", bean.getStashItem(0).getDraftRevision());

        newController(RxStashController.class).execute(request, response, new RxStashForm());

        assertThat(bean.getStashSize()).isEqualTo(1);
        assertThat(bean.getStashItem(0).getRandomId()).isEqualTo(222222L);
        assertThat(bean.getReRxDrugIdList()).doesNotContain("55");
    }

    @Test
    @DisplayName("should keep the ReRx source listed while another staged card still re-prescribes it")
    void shouldKeepReRxSource_whenAnotherCardStillStagesIt() throws Exception {
        bean.getStashList().add(staged(333333L, 55));
        bean.addReRxDrugIdList("55");
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "111111");
        request.setParameter("draftRevision", bean.getStashItem(0).getDraftRevision());

        newController(RxStashController.class).execute(request, response, new RxStashForm());

        assertThat(bean.getStashSize()).isEqualTo(2);
        assertThat(bean.getReRxDrugIdList()).containsExactly("55");
    }

    @Test
    @DisplayName("should leave the stash alone when a drug id is posted instead of a random id")
    void shouldKeepStash_whenDrugIdPostedInsteadOfRandomId() throws Exception {
        // The pre-#3871 X button sent the ReRx source drug id (55) here. It never matches a stash
        // key, which is why the "closed" card was still saved; the fix sends the random id.
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "55");
        request.setParameter("draftRevision", bean.getStashItem(0).getDraftRevision());

        assertThat(newController(RxStashController.class).execute(request, response, new RxStashForm())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(bean.getStashSize()).isEqualTo(2);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"unknown-revision"})
    @DisplayName("should preserve every draft and ReRx selection when a modern close has no valid revision")
    void shouldRejectModernClose_whenRevisionIsMissingOrStale(String revision) throws Exception {
        bean.addReRxDrugIdList("55");
        RxPrescriptionData.Prescription[] cards = bean.getStash();
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "111111");
        if (revision != null) request.setParameter("draftRevision", revision);

        assertThat(newController(RxStashController.class).execute(request, response, new RxStashForm())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("STALE_RX_STASH");
        assertThat(bean.getStash()).containsExactly(cards);
        assertThat(bean.getStashIndex()).isEqualTo(1);
        assertThat(bean.getReRxDrugIdList()).containsExactly("55");
    }

    @ParameterizedTest
    @ValueSource(strings = {"randomId", "draftRevision"})
    @DisplayName("should reject repeated card identity values without removing a draft")
    void shouldRejectModernClose_whenIdentityParameterIsRepeated(String repeatedParameter) throws Exception {
        bean.addReRxDrugIdList("55");
        RxPrescriptionData.Prescription[] cards = bean.getStash();
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "111111");
        request.setParameter("draftRevision", cards[0].getDraftRevision());
        String value = request.getParameter(repeatedParameter);
        request.setParameter(repeatedParameter, new String[]{value, value});

        assertThat(newController(RxStashController.class).execute(request, response, new RxStashForm())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(bean.getStash()).containsExactly(cards);
        assertThat(bean.getStashIndex()).isEqualTo(1);
        assertThat(bean.getReRxDrugIdList()).containsExactly("55");
    }

    @Test
    @DisplayName("should refuse a modern close that combines one card's key with another card's revision")
    void shouldRejectModernClose_whenRevisionBelongsToAnotherCard() throws Exception {
        bean.addReRxDrugIdList("55");
        RxPrescriptionData.Prescription[] cards = bean.getStash();
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "111111");
        request.setParameter("draftRevision", cards[1].getDraftRevision());

        assertThat(newController(RxStashController.class).execute(request, response, new RxStashForm())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(bean.getStash()).containsExactly(cards);
        assertThat(bean.getReRxDrugIdList()).containsExactly("55");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should refuse a delayed duplicate modern close even after its numeric key is reused")
    void shouldPreserveNewDrafts_whenModernCloseIsReplayed(boolean reuseKey) throws Exception {
        bean.addReRxDrugIdList("55");
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "111111");
        request.setParameter("draftRevision", bean.getStashItem(0).getDraftRevision());
        assertThat(newController(RxStashController.class).execute(request, response, new RxStashForm())).isEqualTo(PageSupport.SUCCESS);
        assertThat(bean.getReRxDrugIdList()).isEmpty();
        RxPrescriptionData.Prescription remaining = bean.getStashItem(0);
        RxPrescriptionData.Prescription replacement = staged(reuseKey ? 111111L : 333333L, 77);
        bean.getStashList().add(replacement);
        bean.addReRxDrugIdList("77");
        int cursor = bean.getStashIndex();

        assertThat(newController(RxStashController.class).execute(request, response, new RxStashForm())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("STALE_RX_STASH");
        assertThat(bean.getStash()).containsExactly(remaining, replacement);
        assertThat(bean.getStashIndex()).isEqualTo(cursor);
        assertThat(bean.getReRxDrugIdList()).containsExactly("77");
    }

    @Test
    @DisplayName("should reject an old close after the same draft revision was consumed for persistence")
    void shouldPreserveConsumedDraft_whenModernCloseUsesRenderedOldRevision() throws Exception {
        bean.addReRxDrugIdList("55");
        RxPrescriptionData.Prescription[] cards = bean.getStash();
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "111111");
        request.setParameter("draftRevision", cards[0].getDraftRevision());
        cards[0].advanceDraftRevision();

        assertThat(newController(RxStashController.class).execute(request, response, new RxStashForm())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(bean.getStash()).containsExactly(cards);
        assertThat(bean.getReRxDrugIdList()).containsExactly("55");
    }

    @Test
    @DisplayName("should not remove a card through the fallback patient when the request names none")
    void shouldKeepStash_whenRequestNamesNoPatient() throws Exception {
        request.removeParameter("demographicNo");
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "111111");

        assertThat(newController(RxStashController.class).execute(request, response, new RxStashForm())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(bean.getStashSize()).isEqualTo(2);
    }

    @Test
    @DisplayName("should answer conflict when the named patient's workspace has expired")
    void shouldRejectDelete_whenNamedPatientWorkspaceMissing() throws Exception {
        request.getSession().removeAttribute(RxSessionBeanResolver.BEANS_ATTRIBUTE);
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "111111");

        assertThat(newController(RxStashController.class).execute(request, response, new RxStashForm())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(bean.getStashSize()).isEqualTo(2);
    }

    @Test
    @DisplayName("should answer 400 when randomId is not a number")
    void shouldRejectRequest_whenRandomIdMalformed() throws Exception {
        request.setParameter("parameterValue", "deletePrescribe");
        request.setParameter("randomId", "not-a-number");

        String result = newController(RxStashController.class).execute(request, response, new RxStashForm());

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(bean.getStashSize()).isEqualTo(2);
    }

    @Test
    @DisplayName("should still allow GET for the setStashIndex cursor move")
    void shouldAllowGet_forSetStashIndex() throws Exception {
        request.setMethod("GET");
        request.setParameter("parameterValue", "setStashIndex");
        request.setParameter("randomId", "111111");

        String result = newController(RxStashController.class).execute(request, response, new RxStashForm());

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(bean.getStashIndex()).isZero();
    }
    @ParameterizedTest
    @ValueSource(strings = {"edit", "delete"})
    @DisplayName("should target the rendered legacy card after another window removes a preceding card")
    void shouldUseStableCardIdentity_whenLegacyIndexShifts(String operation) throws Exception {
        RxPrescriptionData.Prescription selected = bean.getStashItem(1);
        RxPrescriptionData.Prescription third = staged(333333L, 0);
        bean.getStashList().add(third);
        request.setParameter("randomId", "222222");
        request.setParameter("draftRevision", selected.getDraftRevision());
        bean.removeStashItem(0);
        RxStashController action = newController(RxStashController.class);
        RxStashForm form = new RxStashForm();
        form.setAction(operation);
        form.setStashId(1); // Stale position now points at the third card and must be ignored.

        assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);
        if ("edit".equals(operation)) {
            assertThat(bean.getCurrentStashItem()).isSameAs(selected);
            assertThat(bean.getStash()).containsExactly(selected, third);
        } else {
            assertThat(bean.getStash()).containsExactly(third);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"edit", "delete"})
    @DisplayName("should refuse a legacy card identity after its numeric key is reused")
    void shouldRefuseReusedKey_whenLegacyCardWasRemoved(String operation) throws Exception {
        String previousRevision = bean.getStashItem(0).getDraftRevision();
        bean.removeStashItem(0);
        RxPrescriptionData.Prescription replacement = staged(111111L, 0);
        bean.getStashList().add(replacement);
        request.setParameter("randomId", "111111");
        request.setParameter("draftRevision", previousRevision);
        RxStashController action = newController(RxStashController.class);
        RxStashForm form = new RxStashForm();
        form.setAction(operation);
        form.setStashId(1);
        int cursor = bean.getStashIndex();

        assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("STALE_RX_STASH");
        assertThat(bean.getStashIndex()).isEqualTo(cursor);
        assertThat(bean.getStash()).contains(replacement).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"edit", "delete"})
    @DisplayName("should refuse positional-only legacy forms instead of acting on an unknown card")
    void shouldRefuseUnidentifiedCard_whenLegacyFormOnlySuppliesIndex(String operation) throws Exception {
        RxStashController action = newController(RxStashController.class);
        RxStashForm form = new RxStashForm();
        form.setAction(operation);
        form.setStashId(0);

        assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(bean.getStashIndex()).isEqualTo(1);
        assertThat(bean.getStashSize()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should clear the legacy deleted card's ReRx source only when no remaining card uses it")
    void shouldSettleReRxSelection_whenLegacyCardIsDeleted(boolean anotherSourceCard) throws Exception {
        bean.addReRxDrugIdList("55");
        if (anotherSourceCard) bean.getStashList().add(staged(333333L, 55));
        request.setParameter("randomId", "111111");
        request.setParameter("draftRevision", bean.getStashItem(0).getDraftRevision());
        RxStashController action = newController(RxStashController.class);
        RxStashForm form = new RxStashForm();
        form.setAction("delete");

        assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);
        assertThat(bean.getStash()).extracting(RxPrescriptionData.Prescription::getRandomId)
                .doesNotContain(111111L);
        assertThat(bean.getReRxDrugIdList().contains("55")).isEqualTo(anotherSourceCard);
    }

}
