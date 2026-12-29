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

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PrescriptionSignatureStampService;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Prescribing-card input and correction handling in {@link RxWriteScriptController}:
 * <ul>
 *   <li>a non-numeric inline Min/Max or repeats is a 400 the card can explain, not an HTTP 500,
 *       and the staged card keeps its value (#5003);</li>
 *   <li>a full written or start date that is not a real day is refused before any card changes,
 *       instead of rolling 2026-02-31 over to 2026-03-03 (#5003);</li>
 *   <li>saving a card again after Save And Print archives the row its first save wrote, so the
 *       corrected medication is the only active one (#5005).</li>
 * </ul>
 *
 * @since 2026-10-18
 */
@DisplayName("RxWriteScriptController card input and correction")
@Tag("unit")
@Tag("prescript")
@ExtendWith(MockInvocationReleaseExtension.class)
class RxWriteScriptControllerCardCorrectionUnitTest extends CarlosUnitTestBase {

    private static final int DEMOGRAPHIC_NO = 1001;

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"1.00000001", "999999999", "123456789.1"})
    void shouldRefuseADoseThatChangesItsDisplayedValueAfterFloatStorage(String dose) {
        org.assertj.core.api.Assertions.assertThat(RxWriteScriptController.parseDoseAmount(dose)).isNull();
        org.assertj.core.api.Assertions.assertThat(RxWriteScriptController.parseDoseAmount("1.0000001")).isEqualTo(1.0000001f);
    }

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;
    @Mock
    private UserPropertyDAO mockUserPropertyDAO;
    @Mock
    private PartialDateDao mockPartialDateDao;
    @Mock
    private DemographicManager mockDemographicManager;
    @Mock
    private RxManager mockRxManager;
    @Mock
    private DrugDao mockDrugDao;
    @Mock
    private PrescriptionSignatureStampService mockSignatureStampService;
    @Mock
    private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private RxSessionBean bean;
    private RxPrescriptionData.Prescription card;
    private RxWriteScriptController action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        var receipts = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.class);
        org.mockito.Mockito.when(receipts.start(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
        registerMock(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.class, receipts);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(UserPropertyDAO.class, mockUserPropertyDAO);
        registerMock(PartialDateDao.class, mockPartialDateDao);
        registerMock(DemographicManager.class, mockDemographicManager);
        registerMock(RxManager.class, mockRxManager);
        registerMock(DrugDao.class, mockDrugDao);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("POST");
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        bean = new RxSessionBean();
        bean.setDemographicNo(DEMOGRAPHIC_NO);
        bean.setProviderNo("999998");
        card = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
        card.setRandomId(1);
        card.setBrandName("SYNTHETIC DRUG");
        card.setSpecial("1 tab PO OD");
        card.setQuantity("30");
        card.setTakeMin(1);
        card.setTakeMax(1);
        card.setRepeat(2);
        bean.getStashList().add(card);
        bean.setStashIndex(0);
        RxSessionBeanResolver.register(request.getSession(), bean);

        action = newController(RxWriteScriptController.class, mockSignatureStampService);
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", "0");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    private void stageFavoriteCourse(String duration, String unit) {
        var favorite = org.mockito.Mockito.mock(RxPrescriptionData.Favorite.class);
        when(favorite.getBN()).thenReturn("SYNTHETIC DRUG");
        when(favorite.getDuration()).thenReturn(duration);
        when(favorite.getDurationUnit()).thenReturn(unit);
        when(favorite.getQuantity()).thenReturn("20");
        when(favorite.getUnitName()).thenReturn("tablets");
        when(favorite.getSpecial()).thenReturn("Take as directed");
        card = new RxPrescriptionData().newPrescription("999998", DEMOGRAPHIC_NO, favorite);
        card.setRandomId(1);
        card.setRxDate(RxUtil.StringToDate("2026-03-15", "yyyy-MM-dd"));
        bean.getStashList().set(0, card);
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("drugName_1", "SYNTHETIC DRUG");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.5", "until reviewed", " until\r\nreviewed "})
    void shouldLeaveStoredFavoriteCourseUnchangedOnBlur(String duration) throws Exception {
        stageFavoriteCourse(duration, "W");
        request.setParameter("elementId", "duration_1");
        request.setParameter("propertyValue", duration.replace("\r\n", "\n"));

        assertThat(action.updateProperty()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(card.getDuration()).isEqualTo(duration);
        assertThat(card.getCalculationSequence()).isZero();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @ValueSource(strings = {"2026-03", "2026-02-31", "2026-03-14"})
    void shouldRefuseAnUnusableFavoriteEndAndAllowRetryOnTheSameDraft(String proposed) throws Exception {
        stageFavoriteCourse("until reviewed", null);
        if (proposed != null) request.setParameter("favoriteEndDate_1", proposed);
        String revision = card.getDraftRevision();
        action = spy(action);
        doReturn("9001").when(action).persistStash(mockLoggedInInfo, bean);

        assertThat(action.updateSaveAllDrugs()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("INVALID_FAVORITE_END_DATE");
        assertThat(card.getEndDate()).isNull();
        assertThat(card.getDraftRevision()).isEqualTo(revision);
        verify(action, never()).persistStash(any(), any());

        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("favoriteEndDate_1", "2026-03-15");
        assertThat(action.updateSaveAllDrugs()).isEqualTo("refresh");
        assertThat(card.getEndDate()).isEqualTo(RxUtil.StringToDate("2026-03-15", "yyyy-MM-dd"));
        assertThat(card.getDuration()).isEqualTo("until reviewed");
        verify(action).persistStash(mockLoggedInInfo, bean);
    }

    @Test
    void shouldRenderTheStoredDirectionsFlagPerCard_whenTheStashMixesNewAndRenewedPrescriptions() {
        var fresh = card;
        stageRecordedMedication("10", "mL");
        card.setRandomId(2);
        bean.getStashList().add(fresh);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);

        assertThat(action.iterateStash()).isEqualTo("newRx");

        assertThat(request.getAttribute("listRxDrugs")).isEqualTo(List.of(card, fresh));
        assertThat(card.hasCarriedDirections()).isTrue();
        assertThat(fresh.hasCarriedDirections()).isFalse();
        assertThat(request.getAttribute("rxCarriedDirections")).isNull();
    }

    @Test
    void shouldRejectSaveWhenAnotherWindowEditsTheCardDuringCarlosRxRendering() throws Exception {
        request.setAttribute(CarlosRxFilter.class.getName(), Boolean.TRUE);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);
        card.useIssuedText("SYNTHETIC DRUG\nTake one daily\nQty:30", "Take one daily");
        card.retainStructuredDirections();
        card.advanceCalculationSequence();
        assertThat(action.iterateStash()).isEqualTo("newRx");
        var rendered = (RxPrescriptionData.Prescription) ((List<?>) request.getAttribute("listRxDrugs")).getFirst();

        // The JSP reads the directions first, then the hidden acknowledgement later in the page.
        String directions = rendered.editableDirections();
        synchronized (bean) {
            card.setSpecial("Take two daily");
            card.setTakeMin(2);
            card.setTakeMax(2);
            card.advanceCalculationSequence();
        }
        assertThat(directions).isEqualTo("Take one daily");
        assertThat(rendered.getTakeMin()).isEqualTo(1f);
        assertThat(rendered.getCalculationSequence()).isEqualTo(1);
        assertThat(rendered.hasCarriedDirections()).isTrue();
        request.setParameter("drugName_1", rendered.getBrandName());
        request.setParameter("instructions_1", directions);
        request.setParameter("draftRevision_1", rendered.getDraftRevision());
        request.setParameter("calculationAck_1", Integer.toString(rendered.getCalculationSequence()));
        action = spy(action);

        assertThat(action.updateSaveAllDrugs()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("STALE_RX_STASH");
        verify(action, never()).persistStash(any(), any());
        assertThat(card.editableDirections()).isEqualTo("Take two daily");
    }

    @Test
    void shouldCopyEachCarlosRxRenewalUnderTheWorkspaceLockBeforeRendering() {
        request.setAttribute(CarlosRxFilter.class.getName(), Boolean.TRUE);
        var renewal = spy(card.copyForCalculation());
        renewal.setRandomId(2);
        renewal.setDrugReferenceId(42);
        bean.getStashList().add(renewal);
        doAnswer(call -> {
            assertThat(Thread.holdsLock(bean)).isTrue();
            return call.callRealMethod();
        }).when(renewal).copyForCalculation();
        String revision = renewal.getDraftRevision();

        RxWriteScriptController.setRenderedCards(request, bean, List.of(renewal));
        renewal.advanceDraftRevision();
        var cards = (List<?>) request.getAttribute("listRxDrugs");
        assertThat(cards).hasSize(1);
        var rendered = (RxPrescriptionData.Prescription) cards.getFirst();
        assertThat(rendered.getRandomId()).isEqualTo(2L);
        assertThat(rendered.getDrugReferenceId()).isEqualTo(42);
        assertThat(rendered.getDraftRevision()).isEqualTo(revision);
        assertThat(rendered.getDraftRevision()).isNotEqualTo(renewal.getDraftRevision());
        rendered.setSpecial("View-only change");
        assertThat(renewal.getSpecial()).isEqualTo("1 tab PO OD");
    }

    @Test
    void shouldPreserveRawInstructions_whenSaveFailsAfterComposition() throws Exception {
        registerMock(org.springframework.transaction.PlatformTransactionManager.class, new NoDatabaseTransactions());
        request.setParameter("drugName_1", "SYNTHETIC DRUG");
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("instructions_1", "1 tab PO OD");
        try (var _ = mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.saveScript(any(), any()))
                        .thenThrow(new IllegalStateException("Synthetic header failure")))) {
            action.updateSaveAllDrugs();
        }
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(card.getSpecial()).isEqualTo("1 tab PO OD");
        assertThat(card.getSpecial()).doesNotContain("Qty:", "Repeats:");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @ValueSource(strings = {"200.00"})
    void shouldReturnZeroCalQuantityAndPreserveStagedQuantity_whenInstructionHasOnlyConcentration(String quantity) throws Exception {
        stageRecordedMedication(quantity, "mL");
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("instruction", "20mg/ml");

        action.updateDrug();

        assertThat(response.getStatus()).isEqualTo(200);
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("calQuantity").asText()).isEqualTo("0");
        assertThat(card.getRecordedQuantity()).isEqualTo(quantity);
        assertThat(card.getRecordedUnitName()).isEqualTo("mL");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"1 drop OD x 7 days | ''",
            "Instill 1 drop OS in the right eye BID for 7 days | BID",
            "Instill 3 drops split evenly (1 drop in each eye) BID x 7 days | BID",
            "1 drop in each eye BID x 7 days then 1 drop daily x 3 days (3 drops total) | BID"})
    void shouldWithholdAnEarlierSuggestion_whenEyeDirectionsNeedClarification(String directions, String frequency)
            throws Exception {
        card.suggestQuantity("28");
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("instruction", directions);

        action.updateDrug();

        assertThat(response.getStatus()).isEqualTo(200);
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("calQuantity").asText()).isEmpty();
        assertThat(json.path("clearCalculatedQuantity").asBoolean()).isTrue();
        assertThat(json.path("policyViolations")).isNotEmpty();
        assertThat(card.getFrequencyCode()).isEqualTo(frequency);
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(card.getSpecial()).isEqualTo(directions);
    }

    @Test
    void shouldWithholdSuggestionWithoutBlockingSave_whenEyeDirectionsAreClearButUncountable() throws Exception {
        String directions = "Instill 1 drop in each eye every 2 hours from 8 AM to 8 PM for 7 days";
        card.suggestQuantity("28");
        var json = calculate("parseInstructions", "instruction", directions);

        assertThat(json.path("calQuantity").asText()).isEmpty();
        assertThat(json.path("clearCalculatedQuantity").asBoolean()).isTrue();
        assertThat(json.path("policyViolations")).isEmpty();
        assertThat(json.path("quantityNotice").asText()).isNotEmpty();
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(card.getSpecial()).isEqualTo(directions);
    }

    /** Sends one calculation of the staged card, as the page does. */
    private com.fasterxml.jackson.databind.JsonNode calculate(String operation, String field, String text) throws Exception {
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("action", operation);
        request.setParameter("randomId", "1");
        request.setParameter(field, text);
        request.setParameter("calculationSequence", Integer.toString(card.getCalculationSequence() + 1));
        request.setParameter("calculationAck", Integer.toString(card.getCalculationSequence()));

        newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug();

        assertThat(response.getStatus()).isEqualTo(200);
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    @Test
    void shouldSaveNoQuantityLine_whenDirectionsCannotBeCountedOnANewCard() throws Exception {
        card.suggestDefaultQuantity("30");
        String directions = "Take 1 tablet BID x 7 days. Do not take more than 1 tablet per day.";

        var parsed = calculate("parseInstructions", "instruction", directions);
        assertThat(parsed.path("calQuantity").asText("absent")).isEmpty();
        assertThat(parsed.path("clearCalculatedQuantity").asBoolean()).isTrue();
        assertThat(parsed.path("quantityNotice").asText())
                .isEqualTo("Quantity not calculated: doses exceed the written maximum.");
        assertThat(parsed.path("policyViolations")).isEmpty();
        // The page then posts the field it has just emptied.
        var acknowledged = calculate("updateQty", "quantity", "");
        assertThat(acknowledged.path("calQuantity").asText("absent")).isEmpty();
        assertThat(acknowledged.path("quantityNotice").asText()).isEqualTo(parsed.path("quantityNotice").asText());
        assertThat(card.getDuration()).isEqualTo("7");

        request.setParameter("calculationAck_1", Integer.toString(card.getCalculationSequence()));
        request.setParameter("instructions_1", directions);
        saveStagedQuantity("");

        assertThat(card.getRecordedQuantity()).isNull();
        assertThat(card.getSpecial()).contains(directions, "Repeats:2").doesNotContain("Qty");
    }

    @ParameterizedTest
    @CsvSource({"30,true", "45,true", "45,false"})
    void shouldKeepTheTypedQuantity_whenLaterDirectionsCannotBeCounted(String quantity, String typed) throws Exception {
        card.suggestDefaultQuantity("30");
        request.setParameter("quantityTyped", typed);

        assertThat(calculate("updateQty", "quantity", quantity).path("quantityNotice").asText()).isEmpty();
        var parsed = calculate("parseInstructions", "instruction", "Use as discussed");

        assertThat(parsed.path("calQuantity").asText()).isEqualTo("0");
        assertThat(parsed.path("clearCalculatedQuantity").asBoolean()).isFalse();
        assertThat(parsed.path("quantityNotice").asText()).isEqualTo("Check the quantity, not calculated: no clear dose.");
        assertThat(card.getQuantity()).isEqualTo(quantity);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPreserveTheCountWarning_whenThePageEchoesAnUnchangedQuantity(boolean typed) throws Exception {
        String directions = "Take 1 tablet BID x 7 days";
        card.setSpecial(directions);
        card.setQuantity("90");
        request.setParameter("quantityTyped", Boolean.toString(typed));

        var parsed = calculate("parseInstructions", "instruction", directions);
        assertThat(parsed.path("quantityNotice").asText()).contains("14");
        var echoed = calculate("updateQty", "quantity", "90");
        assertThat(echoed.path("quantityNotice").asText()).isEqualTo(parsed.path("quantityNotice").asText());
        assertThat(card.isQuantityTyped()).isEqualTo(typed);
        assertThat(card.getQuantity()).isEqualTo("90");

        request.setParameter("quantityTyped", "true");
        assertThat(calculate("updateQty", "quantity", "14").path("quantityNotice").asText()).isEmpty();
        assertThat(card.isQuantityTyped()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"30.0", "30 ", ".5"})
    void shouldKeepTheWarning_whenTheBrowserEchoesTheOriginalNumericSpelling(String entered) throws Exception {
        request.setParameter("quantityTyped", "true");
        calculate("updateQty", "quantity", entered);
        var parsed = calculate("parseInstructions", "instruction", "Take 1 tablet daily for 60 days");
        assertThat(parsed.path("quantityNotice").asText()).contains("60");

        var echoed = calculate("updateQty", "quantity", entered);
        assertThat(echoed.path("quantityNotice").asText()).isEqualTo(parsed.path("quantityNotice").asText());
        assertThat(card.isQuantityTyped()).isTrue();
    }

    @Test
    void shouldCompareWithTheLastCalculatedCount_whenTypingTheQuantityAfterTheDirections() throws Exception {
        var parsed = calculate("parseInstructions", "instruction", "Take 1 tablet daily for 60 days");
        assertThat(parsed.path("calQuantity").asText()).isEqualTo("60");
        request.setParameter("quantityTyped", "true");

        assertThat(calculate("updateQty", "quantity", "30").path("quantityNotice").asText()).contains("60");
        assertThat(card.getQuantity()).isEqualTo("30");
        assertThat(calculate("updateQty", "quantity", "60.0").path("quantityNotice").asText()).isEmpty();
        assertThat(calculate("updateQty", "quantity", "2 boxes").path("quantityNotice").asText()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "1 box"})
    void shouldCompareWithTheFixedCourse_whenReturningToABareQuantity(String interim) throws Exception {
        card.suggestDefaultQuantity("30");
        var parsed = calculate("parseInstructions", "instruction", "Take 1 tablet twice daily for 7 days");
        assertThat(parsed.path("calQuantity").asText()).isEqualTo("14");
        request.setParameter("quantityTyped", "true");
        assertThat(calculate("updateQty", "quantity", interim).path("quantityNotice").asText()).isEmpty();

        var edited = calculate("updateQty", "quantity", "7");
        assertThat(edited.path("quantityNotice").asText()).isEqualTo("Check the quantity: the directions come to 14.");
        assertThat(card.getQuantity()).isEqualTo("7");
        assertThat(calculate("updateQty", "quantity", "14").path("quantityNotice").asText()).isEmpty();
    }

    @Test
    void shouldCompareLaterEdits_whenTheTypedAmountInitiallyMatchedTheDirections() throws Exception {
        request.setParameter("quantityTyped", "true");
        calculate("updateQty", "quantity", "14");
        var parsed = calculate("parseInstructions", "instruction", "Take 1 tablet twice daily for 7 days");
        assertThat(parsed.path("quantityNotice").asText()).isEmpty();
        assertThat(card.isQuantityTyped()).isTrue();
        assertThat(calculate("updateQty", "quantity", "7").path("quantityNotice").asText()).contains("14");

        calculate("parseInstructions", "instruction", "Take 1 tablet daily");
        assertThat(calculate("updateQty", "quantity", "5").path("quantityNotice").asText()).isEmpty();
    }

    @Test
    void shouldRetainTheDiscrepancy_whenASecondBlurEchoesAnExplicitBlank() throws Exception {
        request.setParameter("quantityTyped", "true");
        calculate("updateQty", "quantity", "");
        var parsed = calculate("parseInstructions", "instruction", "Take 1 tablet BID x 7 days");
        assertThat(parsed.path("quantityNotice").asText()).contains("14");
        var echoed = calculate("updateQty", "quantity", "");
        assertThat(echoed.path("quantityNotice").asText()).isEqualTo(parsed.path("quantityNotice").asText());
        assertThat(card.isQuantityTyped()).isTrue();
        assertThat(card.getRecordedQuantity()).isNull();
    }

    @Test
    void shouldKeepAQuantityTypedOverASuggestion_whenItsOwnRequestIsStillOnTheWay() throws Exception {
        card.suggestDefaultQuantity("30");
        request.setParameter("quantityTyped", "true");

        var parsed = calculate("parseInstructions", "instruction", "Use as discussed");

        assertThat(parsed.path("calQuantity").asText()).isEqualTo("0");
        assertThat(parsed.path("clearCalculatedQuantity").asBoolean()).isFalse();
    }

    @Test
    void shouldFillInTheDefaultQuantityAgain_whenOnlyTheLengthIsMissing() throws Exception {
        card.suggestDefaultQuantity("30");
        assertThat(calculate("parseInstructions", "instruction", "Take 1 tablet BID x 7 days").path("calQuantity").asText())
                .isEqualTo("14");

        var parsed = calculate("parseInstructions", "instruction", "Take 1 tablet BID");

        assertThat(parsed.path("calQuantity").asText()).isEqualTo("30");
        assertThat(parsed.path("duration").asText()).isEqualTo("15");
        assertThat(parsed.path("quantityNotice").asText()).isEqualTo("Default quantity: no length of treatment.");
    }

    @Test
    void shouldReturnToBlankWithItsReason_whenTheTypedQuantityIsRemoved() throws Exception {
        card.suggestDefaultQuantity("30");
        calculate("parseInstructions", "instruction", "Use as discussed");
        calculate("updateQty", "quantity", "45");

        var emptied = calculate("updateQty", "quantity", "");

        assertThat(emptied.path("quantityNotice").asText()).isEqualTo("Quantity not calculated: no clear dose.");
        assertThat(card.getRecordedQuantity()).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Monitor glucose twice daily. Take 1 tablet for 7 days | 10 | ''",
            "'Take 1 tablet BID. BP\ntwice daily for 7 days' | 60 | BID",
            "'Take 1 tablet daily. Repeat INR\ndaily for 3 days' | 30 | OD",
            "Take 1 tablet daily for 7 days. If home BP readings exceed 150, increase to twice daily. | 14 | ''",
            "Take 1 tablet daily for 7 days. BP at home twice daily. Increase to twice daily after 3 days. | 11 | ''",
            "Take 1 tablet daily for 7 days. BP every morning. Skip on weekends. | 5 | ''",
            "Take 1 tablet daily for 7 days. BP permitting, increase to twice daily after 3 days. | 11 | ''",
            "Check BP, 3 times daily. Take 1 tablet for 7 days | 12 | ''",
            "Take 1 tablet daily for 7 days if BP 140-160, twice daily if BP above 160 | 12 | ''",
            "Take 1 tablet daily for 7 days (BP >160 take 2 tablets BID instead) | 10 | ''",
            "Take 1 tablet BID x 7 days. BP daily. Take 1 extra tablet QHS x 7 days. | 21 | ''",
            "7 tablets (1 daily) x 7 days | 7 | ''",
            "7 tablets (daily dose: 1 tablet) x 7 days | 7 | ''",
            "Take 1 tablet every 6 hours for 7 days. Do not take more than 2 tablets per day. | 14 | Q6H",
            "7 tablets (1 PO OD) x 7 days | 7 | ''",
            "Take 1 tablet PO 2-3 times daily as needed | 12 | TID",
            "Take 1 tablet every 6 hours for 7 days. Maximum 2 tablets per 24 hours. | 14 | Q6H",
            "Take 1 tablet every 6 hours for 7 days. Check blood pressure before each dose. Do not exceed 2 tablets per day. | 14 | Q6H",
            "Take 1 tablet every 6 hours from 8 AM to 8 PM for 7 days | 21 | ''",
            "Take 1 tablet every 6 hours for 7 days. Do not exceed 2 tablets per day. | 14 | Q6H",
            "Take 1 tablet daily for 7 days. BP at home >100, take 2 tablets. | 10 | ''"})
    void shouldKeepManualDispensing_whenAnOralScheduleCannotSupplyAQuantity(
            String directions, String quantity, String frequency) throws Exception {
        card.setQuantity(quantity);
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("instruction", directions);

        action.updateDrug();

        assertThat(response.getStatus()).isEqualTo(200);
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("clearCalculatedQuantity").asBoolean()).isFalse();
        assertThat(json.path("calQuantity").asText()).isEqualTo("0");
        assertThat(card.getQuantity()).isEqualTo(quantity);
        assertThat(card.getSpecial()).isEqualTo(directions);
        assertThat(card.getFrequencyCode()).isEqualTo(frequency);

        request.setParameter("calculationAck_1", json.path("calculationSequence").asText());
        request.setParameter("instructions_1", directions);
        saveStagedQuantity(quantity);
        assertThat(card.getQuantity()).isEqualTo(quantity);
        assertThat(card.getSpecial()).contains(directions);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Take 1 tablet daily for 7 days. Hold for two days. | 7",
            "Take 1 tablet BID x 7 days. Hold if HR < 60 | 14",
            "Take 1 tablet daily for 7 days. Do not take any extra doses. | 7",
            "Take 1 tablet two (2) times daily for 10 days | 20",
            "Take 1 tablet every 6 hours as needed for 7 days. Do not take more than 2 tablets per day. | 14",
            "Take 1 tablet every 6 hours as needed for 7 days. Maximum 2 tablets per 24 hours. | 14",
            "Take 1 tablet every 6 hours as needed for 7 days. Check blood pressure before each dose. Do not exceed 2 tablets per day. | 14",
            "Take 1 tablet every 6 hours as needed for 7 days. Do not exceed 2 tablets per day. | 14"})
    void shouldSaveTheCalculatedQuantity_whenAdviceOrAHoldFollowsTheCourse(String directions, String quantity) throws Exception {
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("instruction", directions);

        action.updateDrug();

        assertThat(response.getStatus()).isEqualTo(200);
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("calQuantity").asText()).isEqualTo(quantity);
        assertThat(card.getQuantity()).isEqualTo(quantity);
        assertThat(card.getSpecial()).isEqualTo(directions);
        assertThat(card.getFrequencyCode()).isNotEmpty();
    }

    /** Checks and blood tests are not doses, and a dose on some days only is counted on those days. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Take 1 tablet PO 2 or 3 times a week for 4 weeks | 12 | 3 times weekly",
            "Take 1 tablet twice daily on Mondays and Thursdays for 4 weeks | 16 | BID 2 days weekly",
            "Take 1 tablet daily for 7 days if HR >60 and BP >100, hold on weekends. | 5 | 5 days weekly",
            "Take 1 tablet PO every other day for 14 days and check blood pressure twice daily | 7 | every 2 days",
            "Take 1 tablet once only. Repeat INR OD for 3 days. | 1 | ''"})
    void shouldSaveTheCalculatedQuantity_whenDosesAreTakenOnSomeDaysOnly(
            String directions, String quantity, String frequency) throws Exception {
        var json = calculate("parseInstructions", "instruction", directions);

        assertThat(json.path("calQuantity").asText()).isEqualTo(quantity);
        assertThat(card.getQuantity()).isEqualTo(quantity);
        assertThat(card.getFrequencyCode()).isEqualTo(frequency);

        request.setParameter("calculationAck_1", json.path("calculationSequence").asText());
        request.setParameter("instructions_1", directions);
        saveStagedQuantity(quantity);
        assertThat(card.getSpecial()).contains(directions, "Qty:" + quantity);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Instill 1 drop in the right eye 2× daily for 7 days | 14",
            "Instill 1 drop in both eyes twice daily for 7 days | 28",
            "Instill 1 drop OU twice daily for 7 days | 28",
            "Instill 2 drops (split between both eyes) twice daily for 7 days | 28",
            "Instill 2 drops for both eyes in total twice daily for 7 days | 28",
            "Instill 1 drop in each eye twice daily, 5 days per week for 4 weeks | 80",
            "Instill 1 drop in each eye twice daily every other week for 4 weeks | 56",
            "Instill 1 drop OU twice daily for 5 days on, 2 days off for 4 weeks | 80",
            "Instill 1 drop OD twice daily x7 days (14 drops total) | 14",
            "Instill 1 drop in each eye twice daily for 7 days, then stop. Recheck in 2 weeks. | 28"})
    void shouldSaveTheCalculatedDropCount_whenAnEyeCourseIsComplete(String directions, String drops) throws Exception {
        card.setDrugForm("OPHTHALMIC SOLUTION");
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("instruction", directions);

        action.updateDrug();

        assertThat(response.getStatus()).isEqualTo(200);
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("calQuantity").asText()).isEqualTo(drops);
        assertThat(card.getQuantity()).isEqualTo(drops);
        request.setParameter("calculationAck_1", json.path("calculationSequence").asText());
        request.setParameter("instructions_1", directions);
        saveStagedQuantity(drops);
        assertThat(card.getQuantity()).isEqualTo(drops);
        assertThat(card.getSpecial()).contains(directions);
    }

    @Test
    void shouldSaveBothEyesDropCount_whenCustomDrugHasBlankDrugForm() throws Exception {
        // The shared fixture stages a catalogue product; a custom drug has a custom name and no brand.
        card.setCustomName("SYNTHETIC CUSTOM DROPS");
        card.setBrandName(null);
        card.setDrugForm("");
        assertThat(card.isCustom()).isTrue();
        String directions = "1 OU BID x 7 days";
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("instruction", directions);

        action.updateDrug();

        assertThat(response.getStatus()).isEqualTo(200);
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("calQuantity").asText()).isEqualTo("28");
        assertThat(card.getQuantity()).isEqualTo("28");
        request.setParameter("calculationAck_1", json.path("calculationSequence").asText());
        request.setParameter("instructions_1", directions);
        saveStagedQuantity("28");
        assertThat(card.getQuantity()).isEqualTo("28");
        assertThat(card.getSpecial()).contains(directions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1 drop OD x 7 days", "1 OS OD once daily x 7 days",
            "1 drop in the left eye PO OD once daily x 7 days"})
    void shouldRefuseUnclearOdDirections_beforeSavingAnyPrescription(String directions) throws Exception {
        assertDirectionsSaveRefused(directions, "7");
        assertThat(response.getContentAsString()).contains("site and frequency");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "TABLET               | Take 1 tablet PO OD BID x 7 days",
            "TABLET               | Take 1 tablet PO OD once daily BID x 7 days",
            "CAPSULE              | Take 1 cap BID TID x 7 days",
            "ORAL DROPS           | 1 drop OD BID x 7 days",
            "OPHTHALMIC SOLUTION  | 1 drop OD BID QID x 7 days"
    })
    void shouldRequireOneFrequency_withoutAskingAboutTheRightEye(String form, String directions) throws Exception {
        card.setDrugForm(form);
        assertDirectionsSaveRefused(directions, "14");
        assertThat(response.getContentAsString()).contains("one supported administration frequency")
                .doesNotContain("right eye", "site and frequency");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1 drop OS BID QID x 7 days", "1 drop OU BID QID x 7 days",
            "Instill 1 drop OU BID x7 days (14 drops total)",
            "1 drop OD x 7 days and check pressure twice daily",
            "1 drop OD x 7 days; recheck pressure daily",
            "1 drop OD x 7 days, follow up weekly", "1 drop OD x 7 days, test blood sugar twice daily",
            "3 drops (1 to each eye) BID x 7 days",
            "Instill 1 drop OS in the right eye BID for 7 days",
            "Instill a total of 3 drops (1 in each eye) BID x 7 days",
            "Instill 3 drops split evenly (1 drop in each eye) BID x 7 days",
            "Instill 2 drops divided as 2 drops in each eye BID x 7 days",
            "Instill 2 drops with 2 drops in each eye BID x 7 days",
            "Instill 2 drops allocated as follows (2 drops in each eye) BID x 7 days",
            "Instill 2 drops allocated as follows (2 in each eye) BID x 7 days",
            "Instill 1 drop in each eye twice daily for 7 days then 1 drop daily for 3 days (6 drops total)",
            "1 drop OD BID x 7 days then 1 drop daily x 3 days (3 drops total) then stop",
            "1 drop in each eye BID x 7 days then instill 1 drop daily x 3 days (6 drops total); review in 1 week",
            "Instill 1 drop in each eye twice daily for 7 days then 1 drop daily for 3 days (12 drops total)",
            "1 drop in each eye BID x 7 days then 1 drop daily x 3 days (3 drops total)",
            "1 drop OD x 7 days then check pressure daily",
            "1 drop right eye and 1 drop left eye BID x 7 days. Do not use in the left eye.",
            "1 drop OD BID x 7 days (28 drops total); follow up in 3 days",
            "1 drop OD BID x 7 days (28 drops total) do not use in left eye",
            "1 drop OS x 7 days (14 drops total)",
            "1 drop OD BID x 7 days (28 drops total) then stop",
            "1 drop OD BID x 7 days (28 drops total)",
            "1 drop in each eye BID x 7 days (14 drops total)",
            "1 drop right eye BID x 7 days. Do not use in the right eye.",
            "1 drop OD BID x 7 days (2 drops per dose)",
            "Instill 2 drops left and 1 drop right eye BID x 7 days",
            "Instill 1 drop right and 2 drops left BID x 7 days",
            "Instill 1 drop OS and 2 OD x 7 days",
            "1 drop OS and 1 drop OD x 7 days",
            "Instill 3 drops in total (1 in each eye) BID x 7 days",
            "Instill 1 drop in each eye (3 drops total per dose) BID x 7 days",
            "Instill 3 drops: 1 in each eye BID x 7 days",
            "Instill 2 drops - 2 in each eye BID x 7 days"})
    void shouldRefuseUnsupportedOphthalmicSchedulesOnSave(String directions) throws Exception {
        // A quantity carried over from an earlier calculation must not override clarification.
        assertDirectionsSaveRefused(directions, "14");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Instill 1 drop in each eye every 2 hours from 8 AM to 8 PM for 7 days",
            "Instill 1 drop in each eye every 2 hours during the day for 7 days",
            "1 drop OU BID on Mondays and Tuesdays for 10 days"})
    void shouldSaveClearUncountableEyeSchedule_whenAManualQuantityIsProvided(String directions) throws Exception {
        request.setParameter("instructions_1", directions);
        saveStagedQuantity("16");
        assertThat(card.getQuantity()).isEqualTo("16");
        assertThat(card.getSpecial()).contains(directions);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "0.5 | Take 1/2 tablet once. Dispense 1/2 tablet",
            "3.5 | Take 1/2 tablet daily x 7 days. Dispense 3.5 tablets",
            "3.5 | Take 1/2 tablet daily x 7 days. Dispense 3.5"})
    void shouldAcceptTheSuggestedQuantity_whenTheDispenseOrderIsFractional(String quantity, String directions)
            throws Exception {
        card.setDrugForm("TABLET");
        card.setRepeat(0);
        var parsed = calculate("parseInstructions", "instruction", directions);
        assertThat(parsed.path("calQuantity").asText()).isEqualTo(quantity);
        request.setParameter("calculationAck_1", parsed.path("calculationSequence").asText());
        request.setParameter("instructions_1", directions);

        saveStagedQuantity(quantity);

        assertThat(card.getQuantity()).isEqualTo(quantity);
        assertThat(card.getSpecial()).contains(directions).contains("Qty:" + quantity);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "TABLET  | Take 1/2 tablet daily x 7 days. Dispense 3.5",
            "TABLET  | Take 1 tablet daily for 60 days. Dispense 60",
            "TABLET  | Take 1 tablet daily for 60 days. #60",
            "TABLET  | Take 1 tablet daily for 60 days. #60 x 0",
            "TABLET  | Take 1 tablet daily for 60 days. Dispense 60 only.",
            "TABLET (ENTERIC-COATED) | Take 1 tablet daily for 60 days. Dispense 60",
            "TABLET (EXTENDED-RELEASE) | Take 2 tabs daily x 30 days. #60",
            "CAPSULE (EXTENDED-RELEASE) | Take 2 capsules daily x 30 days. Dispense 60",
            "CAPSULE | Take 1 capsule twice daily for 30 days. Mitte 60",
            "CAPSULE | Take 1 capsule twice daily for 30 days. Dispense #60"})
    void shouldRefuseConflictingSingleFill_whenProductAndCourseConfirmWrittenCount(String form, String directions)
            throws Exception {
        card.setDrugForm(form);
        card.setRepeat(0);
        card.claimQuantity();
        StagedSigCalculator.applyDirectionsEdit(card.copyForCalculation(), card, directions, false);
        assertThat(card.getQuantity()).isEqualTo("30");

        assertDirectionsSaveRefused(directions, "30");
        assertThat(response.getContentAsString()).contains("written dispensing quantity");
    }

    @ParameterizedTest
    @ValueSource(strings = {"60 tablets only", "60 tablets in total.", "60 tabs and no refills",
            "60 tablets, no substitutions", "60 tabs, no subs."})
    void shouldReportADispensingConflict_whenAQualifiedCountNamesTheUnit(String order) throws Exception {
        String directions = "Take 1 tablet daily for 60 days. Dispense " + order;
        card.setDrugForm("TABLET");
        card.setRepeat(0);
        card.claimQuantity();
        StagedSigCalculator.applyDirectionsEdit(card.copyForCalculation(), card, directions, false);
        assertThat(card.getQuantity()).isEqualTo("30");

        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("drugName_1", "SYNTHETIC DRUG");
        request.setParameter("instructions_1", directions);
        request.setParameter("quantity_1", "30");
        action = spy(action);

        assertThat(action.updateSaveAllDrugs()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("dispensing");
        verify(action, never()).persistStash(any(), any());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "TABLET | 0 | 60.0     | Take 1 tablet daily for 60 days. Dispense 60",
            "TABLET | 0 | 30 boxes | Take 1 tablet daily for 60 days. Dispense 60",
            "TABLET | 1 | 30       | Take 1 tablet daily for 60 days. Dispense 60",
            "''     | 0 | 30       | Take 1 tablet daily for 60 days. Dispense 60",
            "TABLET | 0 | 30       | Take 1 tablet daily for 60 days",
            "TABLET | 0 | 30       | Take 1 tablet daily as needed for 60 days",
            "TABLET | 0 | 30       | Take 1 tablet daily for 60 days. Mitte 60 days",
            "TABLET | 0 | 30       | Take 1 tablet daily. Dispense 60",
            "TABLET | 0 | 30       | Take 1 tablet daily for 60 days. Dispense 7 weekly",
            "TABLET | 0 | 2        | Tylenol #3 Take 1 tablet daily for 3 days"})
    void shouldAllowManualQuantity_whenNoConfirmedSingleFillConflicts(String form, int repeats, String quantity,
            String directions) throws Exception {
        card.setDrugForm(form);
        card.setRepeat(repeats);
        request.setParameter("instructions_1", directions);

        saveStagedQuantity(quantity);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "TABLET  | Take 1 tablet daily for 90 days. Dispense 30 tablets with 2 refills.",
            "CAPSULE | Take 1 capsule twice daily for 45 days. Dispense 30 capsules, 2 repeats."})
    void shouldCheckTheCombinedSupply_whenTheWrittenAndRecordedFillsAgree(String form, String directions)
            throws Exception {
        card.setDrugForm(form);
        card.claimQuantity();
        card.setRepeat(0);
        StagedSigCalculator.applyDirectionsEdit(card.copyForCalculation(), card, directions, false);
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(card, request)).isNotEmpty();

        card.setRepeat(2);
        assertThat(card.getPolicyViolations()).isEmpty();
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(card, request)).isEmpty();
        assertThat(StagedSigNoticeFormatter.notice(card, request)).isEmpty();
        assertThat(RxUtil.coversAllFills(card)).isTrue();
        card.setRepeat(1);
        assertThat(card.getPolicyViolations()).isNotEmpty();
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(card, request)).isNotEmpty();
        assertThat(StagedSigNoticeFormatter.notice(card, request)).isNotEmpty();
        assertThat(StagedSigNoticeFormatter.saveBlockerMessage(directions, card, request)).isNotNull();
        card.setRepeat(2);
        card.setQuantity("45");
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(card, request)).isNotEmpty();
        card.setQuantity("30");

        request.setParameter("instructions_1", directions);
        request.setParameter("repeats_1", "2");
        saveStagedQuantity("30");
        assertThat(card.getSpecial()).contains(directions, "Qty:30 Repeats:2");
        assertThat(RxUtil.coversAllFills(card)).isTrue();
    }

    @Test
    void shouldCountTheWholeCourseOnce_whenRenewingAnIssuedPerFillOrder() {
        card.setDrugForm("TABLET");
        card.setQuantity("30");
        card.setRepeat(2);
        card.setDuration("90");
        card.setDurationUnit("D");
        card.setTakeMin(1);
        card.setTakeMax(1);
        card.setFrequencyCode("OD");
        card.setSpecial("Take 1 tablet daily for 90 days. Dispense 30 tablets with 2 refills.\nQty:30 Repeats:2");
        var renewed = new RxPrescriptionData().newPrescription("999998", 1001, card);
        RxUtil.normalizeCarriedQuantity(renewed, "30", null);
        renewed.setSpecial(RxUtil.trimSpecial(renewed));

        assertThat(renewed.isDirectionsParsed()).isFalse();
        assertThat(RxUtil.coversAllFills(renewed)).isTrue();
        renewed.setDuration("30");
        assertThat(RxUtil.coversAllFills(renewed)).isFalse();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "90 | 30 tablets with 1 refill.",
            "90 | 30 tablets, no refills.",
            "90 | 30 tablets with 2 refills. No refills.",
            "60 | 30 tablets with 2 refills.",
            "90 | 30 tablets in total."})
    void shouldBlockContradictoryRefills_evenWithAMatchingPerFillQuantity(int days, String order)
            throws Exception {
        card.setDrugForm("TABLET");
        card.setRepeat(2);
        String directions = "Take 1 tablet daily for " + days + " days. Dispense " + order;
        assertDirectionsSaveRefused(directions, "30");
        assertThat(response.getContentAsString()).contains("written dispensing quantity");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Take 1 tablet daily.",
            "Take 1 tablet daily as needed for 90 days.",
            "Take 1 tablet OD BID for 90 days.",
            "Instill 1 drop OD for 90 days.",
            "Take 1 tablet daily for 90 days. Dispense 60 tablets.",
            "Take 1 tablet daily for 90 days. Refill 2."})
    void shouldRequireAnUnambiguousFixedCourse_beforeAcceptingARefillOrder(String text) {
        card.setDrugForm("TABLET");
        card.setRepeat(2);
        assertThat(RxUtil.confirmsRefillOrder(text + " Dispense 30 tablets with 2 refills.", card)).isFalse();
    }

    @Test
    void shouldKeepUnchangedRenewalExempt_whenCarryingAnUnlabelledUnitCount() throws Exception {
        stageRecordedMedication("30", null);
        card.setDrugForm("TABLET");
        card.setRepeat(0);
        card.setSpecial("Take 1 tablet daily for 60 days. Dispense 60");
        request.setParameter("instructions_1", card.getSpecial());

        saveStagedQuantity("30");
        assertThat(card.getRecordedQuantity()).isEqualTo("30");
    }

    private void assertDirectionsSaveRefused(String directions, String quantity) throws Exception {
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("drugName_1", "SYNTHETIC DRUG");
        request.setParameter("instructions_1", directions);
        request.setParameter("quantity_1", quantity);
        action = spy(action);

        assertThat(action.updateSaveAllDrugs()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("AMBIGUOUS_RX_DIRECTIONS");
        verify(action, never()).persistStash(any(), any());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"Take 1 tablet PO OD once daily x 7 days | 7",
            "Instill 2 drops split evenly (1 drop in each eye) BID x 7 days | 28",
            "Instill 2 drops split between eyes (1 in each eye) BID x 7 days | 28",
            "Instill 2 drops split into (1 drop in each eye) BID x 7 days | 28",
            "Instill 2 drops divided as 1 drop in each eye BID x 7 days | 28",
            "Instill 4 drops, giving 2 in each eye BID x 7 days | 56",
            "1 drop in the right eye BID x 7 days then review in 2 weeks | 14",
            "1 drop OS BID x 7 days (14 drops total) then follow up in 2 weeks | 14",
            "1 drop OD twice weekly x 4 weeks followed by recheck in 7 days | 8",
            "Instill 1 drop in each eye twice daily for 7 days then 1 drop daily for 3 days (34 drops total) | 34",
            "1 drop OD BID x 7 days then 1 drop daily x 3 days (17 drops total) then stop | 17",
            "1 drop in each eye BID x 7 days then instill 1 drop daily x 3 days (34 drops total); review in 1 week | 34",
            "Take 1 tablet PO 3 times a week for 4 weeks | 12",
            "7 tablets (1 daily) x 7 days | 7",
            "7 tablets (1 PO OD) x 7 days | 7",
            "Take 1 tablet every 6 hours as needed for 7 days. Maximum 2 tablets per 24 hours. | 14",
            "Take 1 tablet PO every Monday for 4 weeks. Monitor blood pressure twice weekly | 4",
            "Take 1 tablet PO daily for 7 days. Check blood pressure 2-3 times daily | 7",
            "Take 1 tablet PO 2-3 times daily as needed | 12",
            "1 drop into the right eye BID x 7 days, do not use in left eye | 14",
            "1 drop in the left eye BID x 7 days. Do not instill in the right eye. | 14",
            "1 drop OD BID x 7 days (14 drops total), then stop | 14",
            "1 drop OD BID x 7 days (14 drops total) | 14",
            "1 drop OS BID for 7 days (14 drops) | 14",
            "1 drop in the right eye and 1 in the left BID x 7 days (28 drops total) | 28",
            "1 drop in the left eye BID x 7 days. Wash hands right away. | 14",
            "1 drop in the left eye BID x 7 days. Lie on the right side. | 14",
            "1 drop OD BID x 7 days. Do not use in the left eye. | 14",
            "1 drop BID x 7 days. Do not use in the left eye. | 14",
            "1 drop OS BID x 7 days. Do not use in the right eye. | 14",
            "Instill 1 drop in the right eye and 1 in the left twice daily for 7 days | 28",
            "Instill 1 drop in the right and 1 drop in the left eye twice daily for 7 days | 28",
            "Instill one drop left eye and one drop right BID x 7 days | 28",
            "Instill 1 drop in the right eye and 1 drop in the left eye twice daily for 7 days | 28",
            "Instill 2 drops (1 drop into each eye) BID x 7 days | 28",
            "Instill 1 drop in each eye twice daily for 1 week. Discard bottle 28 days after opening. | 28",
            "Instill 1 drop in each eye twice daily for 7 days then 1 drop in R eye daily for 7 days. | 35",
            "Instill 1 drop OD twice weekly x 4 weeks | 8",
            "Instill 1 drop OD twice weekly x 4 weeks; follow up in 7 days | 8",
            "Instill 1 drop OD twice weekly x 4 weeks; return in 7 days | 8",
            "Instill 2 drops: 1 in each eye BID x 7 days | 28",
            "Instill 2 drops - 1 in each eye BID x 7 days | 28",
            "Instill a total of 2 drops (1 in each eye) BID x 7 days | 28",
            "Instill 1 drop OS BID x 7 days. Monitor glucose OD | 14",
            "Instill 1 drop in the right eye twice a day on Mondays and Thursdays for 4 weeks | 16",
            "1 drop OD 5 times daily x 7 days | 35",
            "1 drop OD 2-3 times daily x 7 days | 21",
            "Instill 1 drop in each eye BID for 7 days then 1 drop in one eye daily for 7 days | 35",
            "Instill 1 drop OD 2 or 3 times a day for 7 days | 21",
            "1 drop OS once or twice daily x 7 days | 14",
            "1 drop per eye two or three times daily x 7 days | 42",
            "1 drop OD BID x 7 days then 1 drop once or twice daily x 3 days | 20",
            "Instill 1 drop in each eye twice daily every other day for 14 days | 28",
            "Instill 1 drop twice daily in the right and left eyes for 7 days | 28",
            "Instill 1 drop twice daily in the left and right eyes for 7 days | 28",
            "1 drop in the right and left eyes BID x 7 days | 28",
            "1 drop right eye BID x 7 days and 2 drops left eye BID x 7 days | 42",
            "Instill 1 drop in the right eye and 2 drops in the left twice daily for 7 days | 42",
            "Instill 1 drop in the right and 2 drops in the left eye twice daily for 7 days | 42",
            "Instill 2 drops in the left eye and 1 in the right BID x 7 days | 42",
            "Instill 1 drop in the right eye and 2 drops in the left eye twice daily for 7 days | 42",
            "Instill 2 drops left eye and 1 drop right eye BID x 7 days | 42",
            "1 drop OD BID x 7 days then 1 drop every other day x 4 days | 16",
            "Instill 1 drop in each eye twice daily every other week for 3 weeks | 56",
            "Instill 1 drop OU twice daily for 5 days on, 2 days off for 10 days | 32"})
    void shouldSaveUnambiguousDirections_whenTheCardHasNotYetParsedThem(String directions, String quantity) throws Exception {
        request.setParameter("instructions_1", directions);
        saveStagedQuantity(quantity);
        assertThat(card.getSpecial()).contains(directions);
    }

    @Nested
    @DisplayName("discarded-card calculation callbacks (#5036)")
    class DiscardedCalculation {

        @ParameterizedTest
        @ValueSource(strings = {"updateQty", "parseInstructions"})
        @DisplayName("should refuse a delayed calculation after another window deletes its card")
        void shouldRejectCallback_afterConcurrentCardDeletion(String calculation) throws Exception {
            request.setParameter("action", calculation);
            request.setParameter("randomId", "1");
            request.setParameter("quantity", "42");
            request.setParameter("instruction", "Synthetic confidential directions");
            var control = new RxPrescriptionData.Prescription(88, "999998", DEMOGRAPHIC_NO);
            control.setRandomId(2);
            control.setSpecial("Untouched synthetic instructions");
            control.setQuantity("17");
            String revision = control.getDraftRevision();
            bean.getStashList().add(control);
            var callbackEntered = new CountDownLatch(1);
            var deletionCompleted = new CountDownLatch(1);
            doAnswer(invocation -> {
                callbackEntered.countDown();
                assertThat(deletionCompleted.await(5, TimeUnit.SECONDS)).isTrue();
                return true;
            }).when(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), isNull());

            try (var worker = Executors.newSingleThreadExecutor();
                    LogCapture capture = LogCapture.forLogger(RxWriteScriptController.class)) {
                var deletion = worker.submit(() -> {
                    assertThat(callbackEntered.await(5, TimeUnit.SECONDS)).isTrue();
                    // The second window removes the same draft while this callback is delayed.
                    synchronized (bean) {
                        bean.removeStashItem(bean.getIndexFromRx(1));
                    }
                    deletionCompleted.countDown();
                    return null;
                });
                String result = action.updateDrug();
                deletion.get(5, TimeUnit.SECONDS);

                assertThat(response.getStatus()).isEqualTo(409);
                assertThat(result).isEqualTo(RxWriteScriptController.NONE);
                assertThat(response.getContentAsString()).doesNotContain("Synthetic confidential directions");
                assertThat(capture.events()).isEmpty();
                assertThat(bean.getStash()).containsExactly(control);
                assertThat(control.getDrugId()).isEqualTo(88);
                assertThat(control.getSpecial()).isEqualTo("Untouched synthetic instructions");
                assertThat(control.getQuantity()).isEqualTo("17");
                assertThat(control.getDraftRevision()).isEqualTo(revision);
                verifyNoInteractions(mockRxManager, mockDrugDao, mockPartialDateDao, mockSignatureStampService);
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"updateQty", "parseInstructions"})
        @DisplayName("should refuse unknown and malformed calculation keys without a server error")
        void shouldRefuseCalculation_whenCardKeyIsUnknownOrMalformed(String calculation) throws Exception {
            request.setParameter("action", calculation);
            request.setParameter("quantity", "42");
            request.setParameter("instruction", "Synthetic confidential directions");
            for (String key : Arrays.asList(null, "", "bad", "-1", "9999999999", "0", "99")) {
                response = new MockHttpServletResponse();
                servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
                action = newController(RxWriteScriptController.class, mockSignatureStampService);
                if (key == null) request.removeParameter("randomId");
                else request.setParameter("randomId", key);
                try (LogCapture capture = LogCapture.forLogger(RxWriteScriptController.class)) {
                    String result = action.updateDrug();
                    assertThat(response.getStatus()).as(key).isEqualTo(409);
                    assertThat(result).isEqualTo(RxWriteScriptController.NONE);
                    assertThat(capture.events()).isEmpty();
                }
                assertThat(bean.getStash()).containsExactly(card);
                assertThat(card.getSpecial()).isEqualTo("1 tab PO OD");
                assertThat(card.getQuantity()).isEqualTo("30");
            }
        }

        /**
         * A typed quantity is a number the prescription prints after "Qty:". With a unit it was
         * split at its first run of digits ("2.5 mL" became 2 with the unit ".5 mL"); without one
         * it was stored as typed, trailing zero and missing leading zero included (#6185).
         */
        @ParameterizedTest(name = "typed \"{0}\" -> quantity {1}, unit {2}")
        @CsvSource(nullValues = "NULL", value = {
            "42, 42, NULL", "30.0, 30, NULL", ".5, 0.5, NULL", "2.50, 2.5, NULL",
            "2.5 mL, 2.5, mL", "30.0 mL, 30, mL", ".5 mL, 0.5, mL", "1/2 bottle, 1/2, bottle"})
        @DisplayName("should stage a typed quantity as a plain decimal, with or without a unit")
        void shouldStagePlainDecimalQuantity_whenQuantityIsTyped(String typed, String quantity, String unit) throws Exception {
            card.setFrequencyCode("OD");
            card.setDuration("30");
            card.setDurationUnit("D");
            request.setParameter("action", "updateQty");
            request.setParameter("randomId", "1");
            request.setParameter("quantity", typed);

            assertThat(action.updateDrug()).isNull();

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(card.getQuantity()).isEqualTo(quantity);
            assertThat(card.getUnitName()).isEqualTo(unit);
            assertThat(card.hasCarriedDirections()).isTrue();
            var redrawn = card.copyForCalculation();
            assertThat(redrawn.hasCarriedDirections()).isTrue();
            assertThat(redrawn.getRecordedQuantity()).isEqualTo(quantity);
        }

        @ParameterizedTest
        @ValueSource(strings = {"updateQty", "parseInstructions"})
        @DisplayName("should calculate a current card normally")
        void shouldCalculate_whenCardStillExists(String calculation) throws Exception {
            card.setFrequencyCode("OD");
            card.setDuration("30");
            card.setDurationUnit("D");
            request.setParameter("action", calculation);
            request.setParameter("randomId", "1");
            request.setParameter("quantity", "42");
            request.setParameter("instruction", "1 tab PO BID x 14 days");

            assertThat(action.updateDrug()).isNull();
            assertThat(response.getStatus()).isEqualTo(200);
            String expectedQuantity = "updateQty".equals(calculation) ? "42" : "28";
            assertThat(card.getQuantity()).isEqualTo(expectedQuantity);
            var json = new ObjectMapper().readTree(response.getContentAsString());
            assertThat(json.path("calQuantity").asText()).isEqualTo(expectedQuantity);
            assertThat(json.path("priceQuantity").asText()).isEqualTo(expectedQuantity);
            if ("parseInstructions".equals(calculation)) {
                assertThat(card.getSpecial()).isEqualTo("1 tab PO BID x 14 days");
                assertThat(card.getFrequencyCode()).isEqualTo("BID");
            }
            verifyNoInteractions(mockRxManager, mockDrugDao, mockPartialDateDao, mockSignatureStampService);
        }
    }

    @ParameterizedTest
    @CsvSource({
        "'30 tabs', 30, 30, 30",
        "'30.0 tabs', 30, 30, 30",
        "'30 days', 30, 30,",
        "'12.5 tabs', 12.5, 12.5, 12.5",
        "'.5 tabs', 0.5, 0.5, 0.5",
        "'30 30 tabs', '30 30 tabs', '30 30 tabs',",
        "'1/2 bottle', '1/2', '1/2',",
        "'one bottle', 'one bottle', 'one bottle',",
        "30.0, 30, 30, 30",
        ".5, 0.5, 0.5, 0.5",
        "12.5, 12.5, 12.5, 12.5",
        "0, 0, 0,",
        "'', 0, '',",
        // #6424 preserves authored quantity text on the draft without quoting a price.
        "'qs', 'qs', 'qs',",
        "'as directed', 'as directed', 'as directed',"
    })
    void shouldQuoteTotal_whenDraftAcknowledgesDispenseCount(
            String entered, String acknowledged, String calQuantity, String priceQuantity)
            throws Exception {
        card.setDrugForm("Tablet");
        card.setQuantity("30");
        request.setParameter("action", "updateQty");
        request.setParameter("randomId", "1");
        request.setParameter("quantity", entered);

        assertThat(action.updateDrug()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(card.getQuantity()).isEqualTo(acknowledged);
        assertThat(json.path("calQuantity").asText()).isEqualTo(calQuantity);
        assertThat(json.get("priceQuantity").asText(null)).isEqualTo(priceQuantity);
        verifyNoInteractions(mockRxManager, mockDrugDao, mockPartialDateDao, mockSignatureStampService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"updateQty", "parseInstructions"})
    void shouldKeepStagedCard_whenCalculationFailsAfterChangingItsCopy(String operation) throws Exception {
        request.setParameter("action", operation);
        request.setParameter("randomId", "1");
        request.setParameter("instruction", "new directions");
        request.setParameter("quantity", "7.5");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationSequence", "2");
        RxWriteScriptController failing = org.mockito.Mockito.spy(action);
        var calculation = org.mockito.Mockito.doAnswer(input -> {
            var copy = input.getArgument(0, RxPrescriptionData.Prescription.class);
            copy.setQuantity("7.5");
            copy.setSpecial("new directions");
            throw new IllegalStateException("fixture failure");
        }).when(failing);
        if ("updateQty".equals(operation)) {
            calculation.calculateStagedQuantity(any(), any());
        } else {
            calculation.calculateStagedInstructions(any(), any());
        }

        assertThat(failing.updateDrug()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(card.getQuantity()).isEqualTo("30");
        assertThat(card.getSpecial()).isEqualTo("1 tab PO OD");
        assertThat(card.getCalculationSequence()).isZero();

        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        RxWriteScriptController retryAction = newController(RxWriteScriptController.class, mockSignatureStampService);
        assertThat(retryAction.updateDrug()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        var retryJson = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(retryJson.path("calculationSequence").asInt()).isEqualTo(2);
        assertThat(card.getCalculationSequence()).isEqualTo(2);
    }

    @Test
    void shouldKeepReviewedDoseAndPartialDispense_whenAppendingLimitedUseCodes() throws Exception {
        String directions = "1 tab PO BID x 14 days";
        card.setSpecial(directions);
        card.setQuantity("14");
        card.setFrequencyCode("BID");
        card.setDuration("14");
        card.setDurationUnit("D");
        request.setParameter("elementId", "instructions_1");
        request.setParameter("propertyValue", directions + " LU Code: 123 LU Code: 321");

        assertThat(action.updateProperty()).isNull();

        assertThat(card.getSpecial()).isEqualTo(directions + " LU Code: 123 LU Code: 321");
        assertThat(card.getQuantity()).isEqualTo("14");
        assertThat(card.getRepeat()).isEqualTo(2);
        assertThat(card.getTakeMin()).isEqualTo(1f);
        assertThat(card.getTakeMax()).isEqualTo(1f);
        assertThat(card.getFrequencyCode()).isEqualTo("BID");
        assertThat(card.getDuration()).isEqualTo("14");
        assertThat(card.getDurationUnit()).isEqualTo("D");
        assertThat(card.getCalculationSequence()).isEqualTo(1);
        assertThat(response.getContentAsString()).contains("\"calculationSequence\":1");
    }

    @Test
    void shouldRefuseLimitedUseAnnotation_whenTheStagedDirectionsDiffer() throws Exception {
        request.setParameter("elementId", "instructions_1");
        request.setParameter("propertyValue", "2 tab PO BID LU Code: 123");
        assertThat(action.updateProperty()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(card.getSpecial()).isEqualTo("1 tab PO OD");
        assertThat(card.getQuantity()).isEqualTo("30");
        assertThat(card.getCalculationSequence()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"minimum,-1,2,200", "maximum,2,-1,200", "minimum,-1,0,400", "maximum,0,-1,400",
            "minimum,1,2,400", "maximum,1,2,400"})
    void shouldAcceptOnlyAnUnchangedOneSidedLegacyDoseOnBlur(String field, float min, float max, int status)
            throws Exception {
        card.setTakeMin(min);
        card.setTakeMax(max);
        request.setParameter("elementId", field + "_1");
        request.setParameter("propertyValue", "-1");
        action.updateProperty();
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(card.getTakeMin()).isEqualTo(min);
        assertThat(card.getTakeMax()).isEqualTo(max);
        assertThat(card.getCalculationSequence()).isZero();
    }

    @Test
    void shouldPreserveTheUnknownUpperDose_whenTabbingAcrossAnUnchangedMinimum() throws Exception {
        card.setTakeMin(2);
        card.setTakeMax(0);
        request.setParameter("elementId", "minimum_1");
        request.setParameter("propertyValue", "2.0");
        action.updateProperty();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(card.getTakeMax()).isZero();
        assertThat(card.getCalculationSequence()).isZero();
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, -1f})
    void shouldKeepAnUnknownUpperDose_whenOnlyTheRecordedMinimumIsChanged(float unknownMax) throws Exception {
        card.setDrugReferenceId(55);
        card.setTakeMin(2f);
        card.setTakeMax(unknownMax);
        request.setParameter("elementId", "minimum_1");
        request.setParameter("propertyValue", "3");
        action.updateProperty();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(card.getTakeMin()).isEqualTo(3f);
        assertThat(card.getTakeMax()).isEqualTo(unknownMax);
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).has("takeMax")).isFalse();
    }

    @Test
    void shouldKeepTheRecordedCourse_whenAnInlineFrequencyChangesWithMeasuredDispensing() throws Exception {
        stageRecordedMedication("100", "mL");
        card.setDuration("7");
        card.setDurationUnit("D");
        card.setDurationSpecifiedByUser(false);
        card.setFrequencyCode("OD");
        request.setParameter("elementId", "frequency_1");
        request.setParameter("propertyValue", "BID");
        action.updateProperty();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(card.getDuration()).isEqualTo("7");
        assertThat(card.getDurationUnit()).isEqualTo("D");
        assertThat(card.isDurationSpecifiedByUser()).isTrue();
    }

    @Test
    void shouldUseTheRecordedName_whenStagingCustomAndGenericMedications() {
        card.setDrugPrescribed(null);
        card.setBrandName(null);
        card.setCustomName(null);
        card.setGenericName("Recorded generic");
        assertThat(card.usesCustomNameEditor()).isFalse();
        assertThat(card.getPrescribingName()).isEqualTo("Recorded generic");
        card.setBrandName(" Null ");
        assertThat(card.getPrescribingName()).isEqualTo("Recorded generic");
        card.setBrandName(null);
        assertThat(card.getDrugName()).isEqualTo("Recorded generic ");
        assertThat(card.getRxDisplay()).startsWith("Recorded generic ");
        card.setGenericName(null);
        assertThat(card.usesCustomNameEditor()).isTrue();
        assertThat(card.getPrescribingName()).isEmpty();
        assertThat(card.getDrugName()).isEqualTo("Unknown ");
        card.setCustomNote(true);
        card.setCustomName("Personal note title");
        assertThat(card.getPrescribingName()).isEqualTo("Personal note title");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldClearTheStagedTitle_whenACustomDrugOrNoteIsStillBeingEdited(boolean note) throws Exception {
        card.setCustomName("Title");
        card.setBrandName(null);
        card.setGenericName(null);
        card.setCustomNote(note);
        request.setParameter("randomId", "1");
        request.setParameter("customName", " ");
        request.setParameter("calculationAck", "0");
        action.saveCustomName();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(card.getCustomName()).isNull();
        assertThat(card.getCalculationSequence()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"' NuLL ',400", "ｎｕｌｌ,200", "Préparation composée,200"})
    void shouldRecognizeTheAsciiPlaceholder_whenRenamingACustomMedication(String name, int status) throws Exception {
        card.setCustomName("Original");
        card.setBrandName(null);
        card.setGenericName(null);
        request.setParameter("randomId", "1");
        request.setParameter("customName", name);
        request.setParameter("calculationAck", "0");

        action.saveCustomName();

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(card.getCustomName()).isEqualTo(status == 200 ? name : "Original");
    }

    private static final String MASS_DIRECTIONS = "Take 1000 mg BID x 7 days";

    private void calculateCustomStrength() throws Exception {
        card.setBrandName(null);
        card.setCustomName("Metformin 500 mg");
        calculate("parseInstructions", "instruction", MASS_DIRECTIONS);
        assertThat(card.getTakeMax()).isEqualTo(2f);
        assertThat(card.getQuantity()).isEqualTo("28");
    }

    private com.fasterxml.jackson.databind.JsonNode renameCustom(String name) throws Exception {
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("randomId", "1");
        request.setParameter("customName", name);
        request.setParameter("calculationAck", Integer.toString(card.getCalculationSequence()));
        newController(RxWriteScriptController.class, mockSignatureStampService).saveCustomName();
        assertThat(response.getStatus()).isEqualTo(200);
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Metformin Take 1 tablet BID x 7 days", "Metformin\nTake 1 tablet BID x 7 days"})
    void shouldSaveTheAuthoredProductPrefix_whenRenamingACustomCard(String directions) throws Exception {
        assertRenamedDirectionsSaved(directions);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepTheAuthoredProductPrefix_whenEditingAndRenamingACarriedCard(boolean favorite) throws Exception {
        if (favorite) {
            card.markFavoriteTemplate();
        } else {
            stageRecordedMedication("14", null);
        }
        assertRenamedDirectionsSaved("Metformin Take 1 tablet BID x 7 days");
    }

    private void assertRenamedDirectionsSaved(String directions) throws Exception {
        card.setBrandName(null);
        card.setCustomName("Metformin");
        calculate("parseInstructions", "instruction", directions);

        renameCustom("Metformin 500 mg");

        assertThat(card.getSpecial()).isEqualTo(directions);
        request.setParameter("calculationAck_1", Integer.toString(card.getCalculationSequence()));
        request.setParameter("instructions_1", directions);
        saveStagedQuantity(card.getDispenseQuantityText());
        assertThat(card.getSpecial()).contains(directions);
    }

    @Test
    void shouldRecalculateFromTheVisibleDirections_whenRenamingAfterSaveAndQuantityEdit() throws Exception {
        calculateCustomStrength();
        request.setParameter("calculationAck_1", Integer.toString(card.getCalculationSequence()));
        request.setParameter("instructions_1", MASS_DIRECTIONS);
        saveStagedQuantity("28");
        assertThat(card.getSpecial()).contains("Qty:28");

        request.setParameter("quantityTyped", "true");
        calculate("updateQty", "quantity", "21");
        renameCustom("Metformin 1000 mg");

        assertThat(card.getSpecial()).isEqualTo(MASS_DIRECTIONS);
        assertThat(card.getTakeMax()).isEqualTo(1f);
        assertThat(card.getFrequencyCode()).isEqualTo("BID");
        assertThat(card.getDispenseQuantityText()).isEqualTo("21");
        action = newController(RxWriteScriptController.class, mockSignatureStampService);
        request.setParameter("calculationAck_1", Integer.toString(card.getCalculationSequence()));
        saveStagedQuantity("21");
        assertThat(card.getSpecial()).containsOnlyOnce(MASS_DIRECTIONS).contains("Qty:21").doesNotContain("Qty:28");
    }

    @Test
    void shouldExtractDirectionsAgainstTheOldHeading_whenChangingAFormattedProduct() throws Exception {
        calculateCustomStrength();
        card.setSpecial("Metformin 500 mg\n" + MASS_DIRECTIONS + "\nQty:28 Repeats:2");

        var renamed = renameCustom("Metformin 1000 mg");

        assertThat(renamed.path("calQuantity").asText()).isEqualTo("14");
        assertThat(card.getSpecial()).isEqualTo(MASS_DIRECTIONS);
    }

    @Test
    void shouldKeepCatalogueDetails_whenCustomNameIsUnchanged() throws Exception {
        calculateCustomStrength();
        card.setDrugPrescribed("Metformin tablet 500 mg");
        card.setMedicationComponents("[]");
        var unchanged = renameCustom("Metformin 500 mg");

        assertThat(unchanged.path("calculationSequence").asInt()).isEqualTo(1);
        assertThat(unchanged.path("calQuantity").asText()).isEqualTo("28");
        assertThat(card.getDrugPrescribed()).isEqualTo("Metformin tablet 500 mg");
        assertThat(card.getMedicationComponents()).isEqualTo("[]");
    }

    @ParameterizedTest
    @CsvSource({"2,28,409", "2,14,409", "1,28,409", "1,14,200", "3,42,200"})
    void shouldRequireReviewOfStaleGeneratedValues_whenLegacyEditorChangesProduct(String dose, String quantity,
                                                                                int status) throws Exception {
        calculateCustomStrength();
        // The calculation and the subsequent edit are separate requests. Carry the session
        // and card version forward, without replaying the AJAX parseInstructions selector.
        var session = request.getSession();
        request = new MockHttpServletRequest("POST", "/rx/WriteScript");
        request.setSession(session);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("calculationAck_1", "1");
        action = newController(RxWriteScriptController.class, mockSignatureStampService);
        action.setAction("update");
        action.setGCN_SEQNO("0");
        action.setCustomName("Metformin 1000 mg");
        action.setRxDate("2026-11-01");
        action.setWrittenDate("2026-11-01");
        action.setTakeMin(dose);
        action.setTakeMax(dose);
        action.setRepeat(2);
        action.setDuration("7");
        action.setDurationUnit("D");
        action.setFrequencyCode("BID");
        action.setQuantity(quantity);
        action.setUnit("tab");
        action.setDosage("");
        action.setSpecial("Metformin 1000 mg\n" + MASS_DIRECTIONS + "\nQty:" + quantity + " Repeats:2");

        String result = action.execute();
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(status);
        assertThat(result).isEqualTo(status == 200 ? "refresh" : PageSupport.NONE);
        assertThat(card.getCustomName()).isEqualTo(status == 200 ? "Metformin 1000 mg" : "Metformin 500 mg");
        assertThat(card.getQuantity()).isEqualTo(status == 200 ? quantity : "28");
        assertThat(card.getTakeMax()).isEqualTo(status == 200 ? Float.parseFloat(dose) : 2f);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Metformin 750 mg", "Metformin", ""})
    void shouldClearCalculatedFields_whenReplacementStrengthCannotBeUsed(String name) throws Exception {
        calculateCustomStrength();

        var renamed = renameCustom(name);

        assertThat(renamed.path("clearCalculatedQuantity").asBoolean()).isTrue();
        assertThat(renamed.path("quantityNotice").asText()).isNotBlank();
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(card.getTakeMax()).isZero();
        assertThat(card.getTakeMin()).isZero();
        assertThat(card.getDuration()).isEqualTo("7");
        if (!name.contains("750")) {
            calculate("parseInstructions", "instruction", MASS_DIRECTIONS);
            assertThat(card.getDispenseQuantityText()).isEmpty();
        }
        assertThat(renameCustom("Metformin 500 mg").path("calQuantity").asText()).isEqualTo("28");
    }

    @ParameterizedTest
    @ValueSource(strings = {"28", "45", "2 boxes"})
    void shouldKeepManualQuantity_whenOnlyProductNameChanges(String quantity) throws Exception {
        calculateCustomStrength();
        request.setParameter("quantityTyped", "true");
        calculate("updateQty", "quantity", quantity);

        var renamed = renameCustom("Metformin 1000 mg");

        assertThat(renamed.path("calQuantity").asText()).isEqualTo("0");
        assertThat(renamed.path("quantityNotice").asText()).isNotBlank();
        assertThat(card.getDispenseQuantityText()).isEqualTo(quantity);
        assertThat(card.getTakeMax()).isEqualTo(1f);
        assertThat(card.isQuantitySuggested()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"minimum,1,1,1", "maximum,3,1,3", "minimum,1.5,1.5,0"})
    void shouldRefreshOnlyTheGeneratedBound_whenOneDoseBoundWasEdited(String field, String typed, float minimum,
                                                                    float maximum) throws Exception {
        calculateCustomStrength();
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("elementId", field + "_1");
        request.setParameter("propertyValue", typed);
        request.setParameter("calculationAck", "1");
        newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty();
        assertThat(response.getStatus()).isEqualTo(200);

        var renamed = renameCustom("Metformin 1000 mg");

        assertThat(renamed.path("takeMin").floatValue()).isEqualTo(minimum);
        assertThat(renamed.path("takeMax").floatValue()).isEqualTo(maximum);
        assertThat(renamed.path("clearCalculatedQuantity").asBoolean()).isTrue();
        assertThat(renamed.path("quantityNotice").asText()).isNotBlank();
        if (maximum == 0) {
            assertThatThrownBy(card::requireOrderedDose).isInstanceOf(Drug.InvalidDoseRangeException.class);
            renameCustom("Metformin 500 mg");
            assertThat(card.getTakeMax()).isEqualTo(2f);
            card.requireOrderedDose();
        }
    }

    @Test
    void shouldKeepEditedDoseAndWithdrawGeneratedQuantity_whenChangingTheProduct() throws Exception {
        calculateCustomStrength();
        card.setTakeMin(3);
        card.setTakeMax(3);

        var renamed = renameCustom("Metformin 1000 mg");

        assertThat(renamed.path("takeMin").asDouble()).isEqualTo(3);
        assertThat(renamed.path("takeMax").asDouble()).isEqualTo(3);
        assertThat(renamed.path("clearCalculatedQuantity").asBoolean()).isTrue();
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(renamed.path("quantityNotice").asText()).isNotBlank();
    }

    @Test
    void shouldRejectADirectProductChange_whenTheDoseWasCarriedFromAFavourite() throws Exception {
        stageFavoriteCourse("10", "D");
        request.setParameter("drugName_1", "Other product");
        request.setParameter("quantity_1", "20 tablets");
        action = spy(action);

        assertThat(action.updateSaveAllDrugs()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        verify(action, never()).persistStash(any(), any());
        assertThat(card.getBrandName()).isEqualTo("SYNTHETIC DRUG");
    }

    @Test
    void shouldKeepRecordedQuantity_whenConvertingAFavouriteToCustom() throws Exception {
        stageFavoriteCourse("10", "D");
        request.setParameter("randomId", "1");
        request.setParameter("customDrugName", "Other product");
        assertThat(action.normalDrugSetCustom()).isEqualTo("newRx");
        assertThat(card.getQuantity()).isEqualTo("20");
        assertThat(card.getUnitName()).isEqualTo("tablets");
        assertThat(card.getDuration()).isEqualTo("10");
    }

    @Test
    void shouldKeepUnreadText_whenAcknowledgingAndRedrawingTheQuantity() throws Exception {
        card.suggestDefaultQuantity("30");
        var parsed = calculate("parseInstructions", "instruction", "Take 1 tab BID xyzzy x 7 days");
        assertThat(parsed.path("quantityNotice").asText()).contains("xyzzy");
        var acknowledged = calculate("updateQty", "quantity", "");
        assertThat(acknowledged.path("quantityNotice").asText()).contains("xyzzy");
        assertThat(StagedSigNoticeFormatter.notice(card.copyForCalculation(), request)).contains("xyzzy");
        calculate("parseInstructions", "instruction", "Take 1 tab BID x 7 days");
        assertThat(card.getUnreadDirections()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "false | 28 | Take 1000 mg BID x 7 days",
            "true  | 28 | Take 1000 mg BID x 7 days",
            "true  | 14 | Take 2000 mg BID x 7 days"})
    void shouldRefuseStaleInputsAtIssue_withOrWithoutAnAcknowledgedRename(boolean acknowledged, String quantity,
                                                                         String directions) throws Exception {
        calculateCustomStrength();
        if (acknowledged) renameCustom("Metformin 1000 mg");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("drugName_1", "Metformin 1000 mg");
        request.setParameter("quantity_1", quantity);
        request.setParameter("instructions_1", directions);
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("calculationAck_1", Integer.toString(card.getCalculationSequence()));
        action = spy(newController(RxWriteScriptController.class, mockSignatureStampService));

        assertThat(action.updateSaveAllDrugs()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        verify(action, never()).persistStash(any(), any());
        assertThat(card.getQuantity()).isEqualTo(acknowledged ? "14" : "28");
    }

    @Test
    void shouldRefuseARenameReplay_whenTheFirstRenameAdvancedTheCalculationSequence() throws Exception {
        card.setCustomName("Original name");
        card.setBrandName(null);
        card.setGenericName(null);
        request.setParameter("randomId", "1");
        request.setParameter("customName", "New name");
        request.setParameter("calculationAck", "0");
        assertThat(action.saveCustomName()).isEqualTo("none");
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).get("calculationSequence").intValue()).isEqualTo(1);
        assertThat(card.getCustomName()).isEqualTo("New name");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("customName", "Stale name");
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).saveCustomName()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(card.getCustomName()).isEqualTo("New name");
        assertThat(card.getCalculationSequence()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"not-an-id,400", "1,409"})
    void shouldPreserveACatalogueMedication_whenTheCustomNameEndpointIsCalled(String requestedId, int status)
            throws Exception {
        card.setCustomName(null);
        card.setBrandName("Recorded catalogue product");
        card.setGenericName("Recorded ingredient");
        card.setGCN_SEQNO("123");
        card.setMedicationComponents("[]");
        request.setParameter("randomId", requestedId);
        request.setParameter("customName", "Replacement");
        request.setParameter("calculationAck", "0");

        assertThat(action.saveCustomName()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(card.getBrandName()).isEqualTo("Recorded catalogue product");
        assertThat(card.getGenericName()).isEqualTo("Recorded ingredient");
        assertThat(card.getCustomName()).isNull();
        assertThat(card.getGCN_SEQNO()).isEqualTo("123");
        assertThat(card.getMedicationComponents()).isEqualTo("[]");
        assertThat(card.getCalculationSequence()).isZero();
    }

    @Test
    void shouldKeepTheOriginalCard_whenTheRequestedCustomNameAlreadyExists() throws Exception {
        var other = card.copyForCalculation();
        other.setRandomId(2);
        other.setCustomName("Existing custom medication");
        bean.getStashList().add(other);
        card.setBrandName("Original catalogue medication");
        request.setParameter("randomId", "1");
        request.setParameter("customDrugName", other.getCustomName());
        request.setParameter("calculationAck", "0");
        assertThat(action.normalDrugSetCustom()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(card.getBrandName()).isEqualTo("Original catalogue medication");
        assertThat(card.getCustomName()).isNull();
        assertThat(card.getCalculationSequence()).isZero();
    }

    @Test
    void shouldAcceptCustomName_whenOnlyARenewalOfAnotherDrugHasIt() throws Exception {
        // A renewal copy and a new card of one name are two cards, as when they are staged.
        var renewal = card.copyForCalculation();
        renewal.setRandomId(2);
        renewal.setDrugReferenceId(card.getDrugReferenceId() + 77);
        renewal.setCustomName("Existing custom medication");
        bean.getStashList().add(renewal);
        request.setParameter("randomId", "1");
        request.setParameter("customDrugName", "Existing custom medication");
        request.setParameter("calculationAck", "0");

        assertThat(action.normalDrugSetCustom()).isEqualTo("newRx");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(card.getCustomName()).isEqualTo("Existing custom medication");
        assertThat(bean.getStashSize()).isEqualTo(2);
    }

    @Test
    void shouldClearMedicationComponents_whenConvertingCatalogueDrugToCustom() throws Exception {
        card.setDrugForm("Tablet");
        card.setDrugFormList("Tablet,Capsule");
        card.setMedicationComponents("[{\"name\":\"Amoxicillin\",\"strength\":\"500\",\"unit\":\"mg\"}]");
        request.setParameter("randomId", "1");
        request.setParameter("customDrugName", "Compounded suspension");
        request.setParameter("calculationAck", "0");

        String result = action.normalDrugSetCustom();

        assertThat(result).isEqualTo("newRx");
        assertThat(card.getCustomName()).isEqualTo("Compounded suspension");
        assertThat(card.getCalculationSequence()).isEqualTo(1);
        assertThat(card.getMedicationComponents()).isNull();
        assertThat(card.getDrugForm()).isEmpty();
        assertThat(card.getDrugFormList()).isEmpty();
        request.setParameter("customName", "Different window");
        assertThat(action.saveCustomName()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(card.getCustomName()).isEqualTo("Compounded suspension");
    }

    @Test
    void shouldReturnStaleStashErrorBody_whenCalculationDraftRevisionOrSequenceIsStale() throws Exception {
        request.setParameter("action", "updateQty");
        request.setParameter("randomId", "1");
        request.setParameter("quantity", "30");
        request.setParameter("draftRevision", "stale-revision");
        request.setParameter("calculationSequence", "1");

        assertThat(action.updateDrug()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("error").asText()).isEqualTo("STALE_RX_STASH");

        // Window 1 applies quantity 60 at sequence 1 on the current revision.
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("quantity", "60");
        request.setParameter("calculationSequence", "1");
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isNull();
        assertThat(card.getQuantity()).isEqualTo("60");
        assertThat(card.getCalculationSequence()).isEqualTo(1);

        // Window 2 sends quantity 30 at sequence 1 -> must receive structured STALE_RX_STASH so Reopen is offered instead of Retry.
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("quantity", "30");
        request.setParameter("calculationAck", "1");
        request.setParameter("calculationSequence", "1");
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        var conflictJson = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(conflictJson.path("error").asText()).isEqualTo("STALE_RX_STASH");
        assertThat(card.getQuantity()).isEqualTo("60");

        // 0.1 dose once daily with quantity 9 must derive 90 days (not 89 from float-to-double widening).
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        card.setTakeMin(0.1f);
        card.setTakeMax(0.1f);
        card.setFrequencyCode("OD");
        card.setDurationUnit("D");
        card.setDurationSpecifiedByUser(false);
        request.setParameter("quantity", "9");
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        request.setParameter("calculationSequence", "2");
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isNull();
        var boundaryJson = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(boundaryJson.path("duration").asText()).isEqualTo("90");
    }

    @Test
    void shouldRefuseTheOldCalculationWindowAfterPublishingAFullPageEdit() throws Exception {
        String window = "a".repeat(32);
        request.setParameter("action", "updateQty");
        request.setParameter("randomId", "1");
        request.setParameter("calculationSequence", "1");
        request.setParameter("calculationWindow", window);
        request.setParameter("quantity", "10");
        assertThat(action.updateDrug()).isNull();

        var edited = card.copyForCalculation();
        edited.setQuantity("20");
        edited.advanceCalculationSequence();
        edited.copyDraftFieldsTo(card);
        assertThat(card.getCalculationSequence()).isEqualTo(2);
        request.setParameter("calculationAck", "1");
        request.setParameter("calculationSequence", "3");
        request.setParameter("quantity", "5");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("STALE_RX_STASH");
        assertThat(card.getQuantity()).isEqualTo("20");
        assertThat(card.getCalculationSequence()).isEqualTo(2);
    }

    @Test
    void shouldRejectAnUnacknowledgedLegacyRetryAfterAQuantityCalculation() throws Exception {
        request.setParameter("action", "updateQty");
        request.setParameter("randomId", "1");
        request.setParameter("quantity", "60");
        card.setPolicyViolations(null);
        assertThat(action.updateDrug()).isNull();
        assertThat(card.getQuantity()).isEqualTo("60");
        assertThat(card.getCalculationSequence()).isOne();
        assertThat(card.getPolicyViolations()).isEmpty();

        request.setParameter("quantity", "90");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("STALE_RX_STASH");
        assertThat(card.getQuantity()).isEqualTo("60");
        assertThat(card.getCalculationSequence()).isOne();
    }

    @Test
    void shouldAllowOverlappingCalculationsFromOneWindowButRefuseAnotherWindowAndStaleRetry() throws Exception {
        String firstWindow = "a".repeat(32);
        String secondWindow = "b".repeat(32);
        request.setParameter("action", "updateQty");
        request.setParameter("randomId", "1");
        request.setParameter("quantity", "60");
        request.setParameter("calculationSequence", "1");
        request.setParameter("calculationWindow", firstWindow);
        assertThat(action.updateDrug()).isNull();

        request.setParameter("quantity", "90");
        request.setParameter("calculationSequence", "2");
        request.setParameter("calculationWindow", secondWindow);
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(card.getQuantity()).isEqualTo("60");

        request.setParameter("calculationWindow", firstWindow);
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isNull();
        assertThat(card.getQuantity()).isEqualTo("90");
        assertThat(card.getCalculationSequence()).isEqualTo(2);

        request.setParameter("elementId", "repeats_1");
        request.setParameter("propertyValue", "0");
        request.setParameter("calculationAck", "2");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty()).isNull();
        assertThat(card.getCalculationSequence()).isEqualTo(3);

        request.setParameter("calculationSequence", "4");
        request.setParameter("quantity", "120");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("STALE_RX_STASH");
        assertThat(card.getQuantity()).isEqualTo("90");
        assertThat(card.getRepeat()).isZero();

        request.setParameter("calculationAck", "3");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isNull();
        assertThat(card.getQuantity()).isEqualTo("120");
        assertThat(card.getRepeat()).isZero();

        request.setParameter("calculationAck", "2");
        request.setParameter("calculationSequence", "5");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(card.getCalculationSequence()).isEqualTo(4);

        request.setParameter("calculationAck", "5");
        request.setParameter("calculationSequence", "6");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(card.getCalculationSequence()).isEqualTo(4);
    }

    @ParameterizedTest
    @CsvSource({"draftRevision,,400", "draftRevision,'',409", "calculationSequence,invalid,400",
            "calculationAck,,400", "calculationAck,'',400", "calculationAck,invalid,400", "calculationWindow,invalid,400"})
    void shouldRejectMalformedCalculationVersion_whenRequestNamesSequence(String parameter, String value, int status) throws Exception {
        request.setParameter("action", "updateQty");
        request.setParameter("randomId", "1");
        request.setParameter("quantity", "90");
        request.setParameter("calculationSequence", "1");
        if (value == null) request.removeParameter(parameter);
        else request.setParameter(parameter, value);

        assertThat(action.updateDrug()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(card.getQuantity()).isEqualTo("30");
        assertThat(card.getCalculationSequence()).isZero();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @ValueSource(strings = {"0", "1,1"})
    void shouldRefuseLegacySaveAndPrint_whenRefillsChangedSinceRendering(String acknowledged) throws Exception {
        request.setParameter("elementId", "repeats_1");
        request.setParameter("propertyValue", "0");
        assertThat(action.updateProperty()).isNull();
        assertThat(card.getCalculationSequence()).isEqualTo(1);

        request.setParameter("randomId", "1");
        request.setParameter("draftRevision_1", card.getDraftRevision());
        if (acknowledged != null) request.setParameter("calculationAck_1", acknowledged.split(","));
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        action = spy(newController(RxWriteScriptController.class, mockSignatureStampService));
        action.setAction("updateAndPrint");
        action.setRepeat(2);

        assertThat(action.execute()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(card.getRepeat()).isZero();
        verify(action, never()).persistStash(any(), any());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void shouldValidateOnlyDirectionsOnEveryCard_whenLegacySaveAndPrintIncludesProductHeadings(int ambiguousCard)
            throws Exception {
        String paired = "SYNTHETIC DRUG\nInstill 1 drop in the right eye and 1 in the left twice weekly x 4 weeks";
        String alternative = "VISION TEST DROPS\nInstill 1 drop OD for 7 days";
        String footer = "\nQty:16 Repeats:0";
        var other = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
        other.setRandomId(2);
        other.setBrandName(ambiguousCard == 2 ? "VISION TEST DROPS" : "SYNTHETIC DRUG");
        other.setSpecial((ambiguousCard == 2 ? alternative : paired) + footer);
        other.setQuantity("16");
        other.setRepeat(0);
        other.setTakeMin(1);
        other.setTakeMax(1);
        bean.getStashList().add(other);
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("draftRevision_2", other.getDraftRevision());
        request.setParameter("calculationAck_1", "0");
        request.setParameter("calculationAck_2", "0");
        action = spy(action);
        doReturn("9001").when(action).persistStash(mockLoggedInInfo, bean);
        action.setAction("updateAndPrint");
        action.setGCN_SEQNO("123");
        action.setBrandName(ambiguousCard == 1 ? "VISION TEST DROPS" : "SYNTHETIC DRUG");
        action.setRxDate("2026-11-01");
        action.setWrittenDate("2026-11-01");
        action.setQuantity("16");
        action.setRepeat(0);
        action.setSpecial((ambiguousCard == 1 ? alternative : paired) + footer);

        if (ambiguousCard == 0) {
            assertThat(action.execute()).isEqualTo("viewScript");
            verify(action).persistStash(mockLoggedInInfo, bean);
            assertThat(card.getQuantity()).isEqualTo("16");
            assertThat(card.getSpecial()).isEqualTo(paired + footer);
        } else {
            assertThat(action.execute()).isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentType()).startsWith("text/html");
            assertThat(response.getContentAsString()).contains("role=\"alert\"").doesNotContain("AMBIGUOUS_RX_DIRECTIONS");
            verify(action, never()).persistStash(any(), any());
            assertThat(card.getQuantity()).isEqualTo("30");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"echo", "rename", "quantity", "unit", "repeats", "substitution", "package"})
    void shouldExemptOnlyTheOriginalPrescription_whenLegacyRenewalKeepsAmbiguousEyeDirections(String edit)
            throws Exception {
        stageRecordedMedication("1", "bottle");
        String originalName = "ORIGINAL DROPS";
        String original = originalName + "\n1 drop OD x 7 days\nQty:1 bottle (10 mL) Repeats:0";
        card.setBrandName(null);
        card.setCustomName(originalName);
        card.setGCN_SEQNO("0");
        card.setRepeat(0);
        card.setSpecial(original);
        assertThat(card.isUnchangedIssuedRenewal()).isTrue();

        request.setParameter("randomId", "1");
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("calculationAck_1", "0");
        action = spy(action);
        doReturn("9001").when(action).persistStash(mockLoggedInInfo, bean);
        action.setAction("updateAndPrint");
        action.setGCN_SEQNO("0");
        action.setCustomName("rename".equals(edit) ? "REPLACEMENT DROPS" : originalName);
        action.setRxDate("2026-11-01");
        action.setWrittenDate("2026-11-01");
        action.setQuantity("quantity".equals(edit) ? "2" : "1");
        action.setUnitName("unit".equals(edit) ? "tube" : "bottle");
        action.setRepeat("repeats".equals(edit) ? 1 : 0);
        action.setNosubs("substitution".equals(edit));
        action.setSpecial(action.getCustomName() + "\r\n1 drop OD x 7 days\r\nQty:" + action.getQuantity()
                + " " + action.getUnitName() + ("package".equals(edit) ? " (30 mL)" : " (10 mL)")
                + " Repeats:" + action.getRepeat() + (action.getNosubs() ? " No Subs" : ""));

        if (!"echo".equals(edit)) {
            assertThat(action.execute()).isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("OD can mean right eye or once daily");
            verify(action, never()).persistStash(any(), any());
            assertThat(card.getCustomName()).isEqualTo(originalName);
            assertThat(card.getSpecial()).isEqualTo(original);
        } else {
            assertThat(action.execute()).isEqualTo("viewScript");
            verify(action).persistStash(mockLoggedInInfo, bean);
        }
    }

    @ParameterizedTest
    @CsvSource({"quantity_1, 2 bottle", "quantity_1, 1 tube", "repeats_1, 1",
            "nosubs_1, on", "specialInstruction_1, Deliver on Monday"})
    void shouldCheckAmbiguousEyeRenewal_whenCardSubmitsDispensingEditBeforeBlur(String field, String value)
            throws Exception {
        stageRecordedMedication("1", "bottle");
        card.setRepeat(0);
        card.setSpecial("1 drop OD x 7 days");
        request.setParameter("drugName_1", card.getPrescribingName());
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("calculationAck_1", "0");
        request.setParameter("instructions_1", card.getSpecial());
        request.setParameter(field, value);
        action = spy(action);

        assertThat(action.updateSaveAllDrugs()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("AMBIGUOUS_RX_DIRECTIONS");
        verify(action, never()).persistStash(any(), any());
        assertThat(card.getRecordedQuantity()).isEqualTo("1");
        assertThat(card.getRecordedUnitName()).isEqualTo("bottle");
        assertThat(card.getRecordedRepeat()).isZero();
        assertThat(card.getNosubs()).isFalse();
        assertThat(card.getSpecialInstruction()).isNull();
    }

    @Test
    void shouldKeepRenewalExempt_whenCardEchoesNormalizedDispensingFields() throws Exception {
        stageRecordedMedication("1.00", "bottle");
        RxUtil.normalizeCarriedQuantity(card, "1.00", "bottle");
        card.setSpecial("1 drop OD x 7 days");
        card.setSpecialInstruction("Deliver on Monday\nCall first");
        card.setNosubs(true);
        card.setRepeat(2);
        request.setParameter("instructions_1", card.getSpecial());
        request.setParameter("specialInstruction_1", "Deliver on Monday\r\nCall first");
        request.setParameter("repeats_1", "2");
        request.setParameter("nosubs_1", "on");

        saveStagedQuantity("1 bottle");

        assertThat(card.getRecordedQuantity()).isEqualTo("1.00");
        assertThat(card.getRecordedUnitName()).isEqualTo("bottle");
        assertThat(card.getRecordedRepeat()).isEqualTo(2);
        assertThat(card.getNosubs()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            ",,,true",
            "1,7,7 days,true",
            "01,07,' 7 days ',true",
            "3,,,false",
            ",21,,false",
            ",,14 days,false",
            "'',,,false",
            ",'',,false",
            ",,'',false"
    })
    void shouldExemptAmbiguousRenewalOnlyForUnchangedRefillTerms_whenSavingCard(
            String quantity, String duration, String interval, boolean unchanged) throws Exception {
        stageRecordedMedication("1", "bottle");
        card.setSpecial("1 drop OD x 7 days");
        card.setRepeat(2);
        card.setRefillQuantity(1);
        card.setRefillDuration(7);
        card.setDispenseInterval("7 days");
        request.setParameter("parameterValue", "updateSaveAllDrugs");
        request.setParameter("drugName_1", card.getPrescribingName());
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("calculationAck_1", "0");
        request.setParameter("instructions_1", card.getSpecial());
        request.setParameter("quantity_1", "1 bottle");
        request.setParameter("repeats_1", "2");
        if (quantity != null) request.setParameter("refillQuantity_1", quantity);
        if (duration != null) request.setParameter("refillDuration_1", duration);
        if (interval != null) request.setParameter("dispenseInterval_1", interval);
        action = spy(action);
        doReturn("9001").when(action).persistStash(mockLoggedInInfo, bean);

        if (unchanged) {
            assertThat(action.execute()).isEqualTo("refresh");
            verify(action).persistStash(mockLoggedInInfo, bean);
        } else {
            assertThat(action.execute()).isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("AMBIGUOUS_RX_DIRECTIONS");
            verify(action, never()).persistStash(any(), any());
            assertThat(card.getSpecial()).isEqualTo("1 drop OD x 7 days");
        }
        assertThat(card.getRefillQuantity()).isEqualTo(1);
        assertThat(card.getRefillDuration()).isEqualTo(7);
        assertThat(card.getDispenseInterval()).isEqualTo("7 days");
    }

    @Test
    void shouldRequireProductReview_whenLegacyFullPageRenamesProductWithStaleHeadingOrCalculatedQuantity() throws Exception {
        card.setBrandName("FAKE AMOXICILLIN 500MG");
        card.setGCN_SEQNO("123");
        card.setDosage("500mg");
        card.setDrugForm("CAPSULE");
        card.setSpecial("FAKE AMOXICILLIN 500MG\nTake 500 mg BID x 7 days\nQty:14 Repeats:0");
        card.setTakeMin(1f);
        card.setTakeMax(1f);
        card.suggestQuantity("14");
        card.setRepeat(0);

        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck_1", "0");
        action = spy(action);
        action.setAction("update");
        action.setBrandName("");
        action.setGCN_SEQNO("0");
        action.setCustomName("FAKE CUSTOM DRUG");
        action.setRxDate("2026-11-01");
        action.setWrittenDate("2026-11-01");
        action.setTakeMin("1");
        action.setTakeMax("1");
        action.setFrequencyCode("BID");
        action.setQuantity("14");
        action.setRepeat(0);
        action.setSpecial("FAKE AMOXICILLIN 500MG\nTake 500 mg BID x 7 days\nQty:14 Repeats:0");

        assertThat(action.execute()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(card.getBrandName()).isEqualTo("FAKE AMOXICILLIN 500MG");
        verify(action, never()).persistStash(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"2,0,true", "2,4,false", "0,0,false"})
    void shouldCarryOnlyAnExistingUnknownMaximum_whenTheFullPageEditsTheMinimum(
            float previousMinimum, float previousMaximum, boolean accepted) throws Exception {
        card.setTakeMin(previousMinimum);
        card.setTakeMax(previousMaximum);
        request.setParameter("randomId", "1");
        action.setAction("update");
        action.setGCN_SEQNO("0");
        action.setCustomName("SYNTHETIC DRUG");
        action.setRxDate("2026-11-01");
        action.setWrittenDate("2026-11-01");
        action.setTakeMin("3");
        action.setTakeMax("0");
        action.setQuantity("30");
        action.setSpecial("Take as directed. Recorded minimum 3. Maximum unconfirmed.");

        assertThat(action.execute()).isEqualTo(accepted ? "refresh" : RxWriteScriptController.NONE);
        assertThat(card.getTakeMin()).isEqualTo(accepted ? 3f : previousMinimum);
        assertThat(card.getTakeMax()).isEqualTo(previousMaximum);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldClearOnlyAnEstimatedCourse_whenANewOrderChangesToAsNeeded(boolean enteredCourse) throws Exception {
        card.setTakeMin(1);
        card.setTakeMax(1);
        card.setFrequencyCode("OD");
        action.calculateStagedQuantity(card, "30");
        assertThat(card.getDuration()).isEqualTo("30");
        if (enteredCourse) {
            card.setDuration("12");
            card.setDurationSpecifiedByUser(true);
        }
        request.setParameter("elementId", "prnVal_1");
        request.setParameter("propertyValue", "true");
        action.updateProperty();
        assertThat(card.getPrn()).isTrue();
        assertThat(card.getDuration()).isEqualTo(enteredCourse ? "12" : null);
    }

    @ParameterizedTest
    @CsvSource({"0.6666667,45", "0.5,60"})
    void shouldKeepExactFraction_whenLegacyEditorLeavesMaximumUnchanged(String maximum, String days) throws Exception {
        card.setTakeMin(0.5f);
        card.setTakeMax(java.math.BigDecimal.valueOf(2), java.math.BigDecimal.valueOf(3));
        request.setParameter("randomId", "1");

        action.setAction("update");
        action.setGCN_SEQNO("0");
        action.setCustomName("SYNTHETIC DRUG");
        action.setRxDate("2026-11-01");
        action.setWrittenDate("2026-11-01");
        action.setTakeMin("0.5");
        action.setTakeMax(maximum);
        action.setUnit("tab");
        action.setFrequencyCode("OD");
        action.setMethod("Take");
        action.setRoute("PO");
        action.setDosage("10 mg");
        action.setDurationUnit("D");
        action.setQuantity("30");
        action.setSpecial("SYNTHETIC DRUG\nTake 1/2-2/3 Tabs PO OD\nQty:30\nRepeats:0");

        assertThat(action.execute()).isEqualTo("refresh");
        action.calculateStagedQuantity(card, "30");
        assertThat(card.getDuration()).isEqualTo(days);
        if ("0.6666667".equals(maximum)) {
            assertThat(card.getTakeMaxNumerator()).isEqualByComparingTo("2");
            assertThat(card.getTakeMaxDenominator()).isEqualByComparingTo("3");
        } else {
            assertThat(card.getTakeMaxNumerator()).isNull();
        }
    }

    @Test
    void shouldClearUnconfirmedDurationWhenNewDispensingHasAUnitAndKeepARecordedCourse() {
        card.setFrequencyCode("OD");
        card.setTakeMin(1f);
        card.setTakeMax(1f);
        action.calculateStagedQuantity(card, "30");
        assertThat(card.getDuration()).isEqualTo("30");
        action.calculateStagedQuantity(card, "one bottle");
        assertThat(card.getDuration()).isNull();
        assertThat(card.getDurationUnit()).isNull();

        card.setDuration("30");
        card.setDurationUnit("D");
        action.calculateStagedQuantity(card, "45 mL");
        assertThat(card.getDuration()).isNull();
        assertThat(card.getDurationUnit()).isNull();

        card.setDuration("10");
        card.setDurationUnit("D");
        card.setDurationSpecifiedByUser(true);
        action.calculateStagedQuantity(card, "60 mL");
        assertThat(card.getDuration()).isEqualTo("10");

        stageRecordedMedication("45", "mL");
        card.setDuration("14");
        card.setDurationUnit("D");
        action.calculateStagedQuantity(card, "60 mL");
        action.calculateStagedQuantity(card, "75 mL");
        assertThat(card.getDuration()).isEqualTo("14");
        assertThat(card.getDurationUnit()).isEqualTo("D");
    }

    private void stageRecordedMedication(String quantity, String dispenseUnit) {
        Drug source = new Drug();
        source.setId(12);
        source.setProviderNo("999998");
        source.setDemographicId(DEMOGRAPHIC_NO);
        source.setBrandName("SYNTHETIC DRUG");
        source.setGcnSeqNo("123");
        source.setSpecial("Take 1 tab PO OD");
        source.setExactMedicationDetails(quantity, dispenseUnit, null, null);
        card = new RxPrescriptionData().toPrescription(source, DEMOGRAPHIC_NO);
        card.setRandomId(1);
        bean.setStashItem(0, card);
        request.setParameter("draftRevision", card.getDraftRevision());
    }

    @ParameterizedTest
    @CsvSource({"7.50,mL,7.50 mL,7.50,mL", "'1,000',mL,'1,000 mL','1,000',mL", ",,'',,", ",,0,0,", ",,0.0,0,",
            "7.50,mL,8.50 mL,8.5,mL", "7.50,mL,'',,",
            "7.50,'',7.50,7.50,''", "7.50,null,7.50,7.50,null"})
    void shouldRetainRecordedDispenseFields_whenTheStagedFormEchoesTheDisplayedQuantity(
            String quantity, String unit, String submitted, String expectedQuantity, String expectedUnit) throws Exception {
        stageRecordedMedication(quantity, unit);
        saveStagedQuantity(submitted);

        assertThat(card.getRecordedQuantity()).isEqualTo(expectedQuantity);
        assertThat(card.getRecordedUnitName()).isEqualTo(expectedUnit);
    }

    @ParameterizedTest
    @CsvSource({"'',", "Enter Special Instruction,", "Take with food & water,Take with food & water"})
    void shouldSavePostedSpecialInstructionAndKeepClinicDispensing_whenFlagIsOmitted(String entered, String expected) throws Exception {
        card.setDispenseInternal(true);
        card.setSpecialInstruction("Previous wording");
        request.setParameter("specialInstruction_1", entered);
        saveStagedQuantity("30");
        assertThat(card.getDispenseInternal()).isTrue();
        assertThat(card.getSpecialInstruction()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"method,Take", "frequency,OD", "duration,30", "durationUnit,D"})
    void shouldReturnRetainedDisplayText_whenAnInlineFieldIsCleared(String field, String retained) throws Exception {
        card.setMethod("Take");
        card.setRoute("PO");
        card.setFrequencyCode("OD");
        card.setDuration("30");
        card.setDurationUnit("D");
        request.setParameter("elementId", field + "_1");
        request.setParameter("propertyValue", "");
        action.updateProperty();
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).get("restoredValue").asText()).isEqualTo(retained);
        assertThat(card.getCalculationSequence()).isZero();
    }

    @Test
    void shouldAcknowledgeAndSaveClearedRoute_whenTheStagedRouteWasPopulated() throws Exception {
        card.setRoute("PO");
        assertThat(card.hasCarriedDirections()).isFalse();
        request.setParameter("elementId", "route_1");
        request.setParameter("propertyValue", "");
        action.updateProperty();
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("calculationSequence").asInt()).isOne();
        assertThat(card.getRoute()).isNull();
        assertThat(card.copyForCalculation().hasCarriedDirections()).isTrue();
        request.setParameter("calculationAck_1", "1");
        saveStagedQuantity("30");
        assertThat(card.getRoute()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"false,15", "true,30"})
    void shouldRecalculateOnlyDerivedDuration_whenSettledCardFrequencyChanges(boolean prescribed, String expected) throws Exception {
        card.setDuration("30");
        card.setDurationUnit("D");
        card.setDurationSpecifiedByUser(prescribed);
        request.setParameter("elementId", "frequency_1");
        request.setParameter("propertyValue", "BID");
        action.updateProperty();
        assertThat(card.getDuration()).isEqualTo(expected);
        var payload = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(payload.has("duration")).isEqualTo(!prescribed);
        if (!prescribed) assertThat(payload.get("duration").asText()).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2/3", "1,5", "abc", "NaN", "Infinity"})
    void shouldRefuseInvalidLegacyDoseBeforeMutatingTheCard(String dose) throws Exception {
        request.setParameter("randomId", "1");
        action.setAction("update");
        action.setRxDate("2026-11-01");
        action.setWrittenDate("2026-11-01");
        action.setTakeMin(dose);
        action.setTakeMax(dose);
        assertThat(action.execute()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(card.getTakeMax()).isEqualTo(1f);
    }

    @Test
    void shouldRejectSpecialInstructionEdit_whenTheStagedRevisionHasChanged() throws Exception {
        request.setParameter("randomId", "1");
        request.setParameter("specialInstruction", "Changed");
        request.setParameter("draftRevision", "stale");
        assertThat(action.updateSpecialInstruction()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(card.getSpecialInstruction()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"'',0", "4,4"})
    void shouldSaveThePostedRefillCount_whenAStagedPrescriptionAlreadyHasRefills(
            String submitted, int expected) throws Exception {
        card.setRepeat(2);
        request.setParameter("repeats_1", submitted);
        saveStagedQuantity("30");
        assertThat(card.getRecordedRepeat()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"'',,0,7", ",'',14,0", "'','',0,0", ",,14,7", "0,0,0,0", "6,3,6,3"})
    void shouldClearOnlySubmittedEmptyRefillLimits_whenSavingRenewedCard(
            String quantity, String duration, int expectedQuantity, int expectedDuration) throws Exception {
        card.setRefillQuantity(14);
        card.setRefillDuration(7);
        if (quantity != null) request.setParameter("refillQuantity_1", quantity);
        if (duration != null) request.setParameter("refillDuration_1", duration);

        saveStagedQuantity("30");

        assertThat(card.getRefillQuantity()).isEqualTo(expectedQuantity);
        assertThat(card.getRefillDuration()).isEqualTo(expectedDuration);
        assertThat(card.getRepeat()).isEqualTo(2);
        if (expectedQuantity == 0 && expectedDuration == 0) {
            assertThat(card.getFullOutLine()).doesNotContain("Refill:");
        } else {
            assertThat(card.getFullOutLine()).contains("Refill: Qty:" + expectedQuantity + " Duration:" + expectedDuration + " Days");
        }
    }

    @Test
    void shouldStageAndSaveTheFullCourse_whenAMonitoringNoteContainsTheNextDose() throws Exception {
        String directions = "Take 1 tablet daily for 7 days (check BP, then take 2 tablets daily for 7 days)";
        card.setQuantity("7");
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("instruction", directions);

        action.updateDrug();

        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("calQuantity").asText()).isEqualTo("21");
        assertThat(json.path("duration").asText()).isEqualTo("14");
        assertThat(card.getQuantity()).isEqualTo("21");
        request.setParameter("calculationAck_1", json.path("calculationSequence").asText());
        request.setParameter("instructions_1", directions);
        saveStagedQuantity("21");
        assertThat(card.getQuantity()).isEqualTo("21");
        assertThat(card.getSpecial()).contains(directions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"14", "14 tablets", "14 tabs"})
    void shouldRequireReviewBeforeSavingAQuantityThatConflictsWithTheWrittenCount(String amount) throws Exception {
        String directions = "Take 1 tablet BID (dispense 7 tablets for 7 days)";
        card.setQuantity("14");
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("instruction", directions);

        action.updateDrug();

        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("calQuantity").asText()).isEqualTo("0");
        assertThat(json.path("policyViolations").toString()).contains("dispensing quantity");
        assertThat(card.getSpecial()).isEqualTo(directions);
        request.setParameter("calculationAck_1", json.path("calculationSequence").asText());
        request.setParameter("instructions_1", directions);
        request.setParameter("drugName_1", "SYNTHETIC DRUG");
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("quantity_1", amount);
        action = spy(action);

        assertThat(action.updateSaveAllDrugs()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("dispensing");
        verify(action, never()).persistStash(mockLoggedInInfo, bean);
        assertThat(card.getSpecial()).isEqualTo(directions);
    }

    @Test
    void shouldKeepThePolicyWarningOnReopenAndAcceptCorrectedDirectionsWithoutRecalculatingTheOrder() throws Exception {
        try (var settings = mockStatic(CarlosProperties.class)) {
            var properties = mock(CarlosProperties.class);
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("prescript.policy")).thenReturn("stjoes");
            String directions = "Take 1 tablet q.d. for 7 days";
            request.setParameter("action", "parseInstructions");
            request.setParameter("randomId", "1");
            request.setParameter("instruction", directions);
            action.updateDrug();
            assertThat(card.getPolicyViolations()).anyMatch(warning -> warning.contains("daily"));
            assertThat(card.hasCarriedDirections()).isTrue();
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull()))
                    .thenReturn(true);
            assertThat(action.iterateStash()).isEqualTo("newRx");
            assertThat(request.getAttribute("listRxDrugs")).isEqualTo(List.of(card));

            request.removeParameter("action");
            request.setParameter("drugName_1", "SYNTHETIC DRUG");
            request.setParameter("draftRevision_1", card.getDraftRevision());
            request.setParameter("calculationAck_1", Integer.toString(card.getCalculationSequence()));
            request.setParameter("instructions_1", directions);
            request.setParameter("quantity_1", "21");
            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            action = spy(newController(RxWriteScriptController.class, mockSignatureStampService));

            assertThat(action.updateSaveAllDrugs()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("AMBIGUOUS_RX_DIRECTIONS", "daily");
            verify(action, never()).persistStash(any(), any());
            assertThat(card.getSpecial()).isEqualTo(directions);
            assertThat(card.getPolicyViolations()).isNotEmpty();

            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            action = newController(RxWriteScriptController.class, mockSignatureStampService);
            request.setParameter("instructions_1", "Take 1 tablet daily for 7 days");
            saveStagedQuantity("21");
            assertThat(card.getSpecial()).contains("Take 1 tablet daily for 7 days");
            assertThat(card.getPolicyViolations()).isEmpty();
            assertThat(card.getQuantity()).isEqualTo("21");
        }
    }

    @Test
    void shouldCheckTheConfiguredInstructionPolicyEvenBeforeTheFirstCalculation() throws Exception {
        try (var settings = mockStatic(CarlosProperties.class)) {
            var properties = mock(CarlosProperties.class);
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("rx.policy")).thenReturn("stjoes");
            request.setParameter("drugName_1", "SYNTHETIC DRUG");
            request.setParameter("draftRevision_1", card.getDraftRevision());
            request.setParameter("instructions_1", "Inject 10 U daily");
            action = spy(action);

            assertThat(action.updateSaveAllDrugs()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("AMBIGUOUS_RX_DIRECTIONS", "Unit");
            verify(action, never()).persistStash(any(), any());
            assertThat(card.getSpecial()).isEqualTo("1 tab PO OD");
        }
    }

    @Test
    void shouldAllowThePrescriberToReconcileTheWrittenAndStructuredCounts() throws Exception {
        String directions = "Take 1 tablet BID (dispense 7 tablets for 7 days)";
        card.setQuantity("14");
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("instruction", directions);
        action.updateDrug();

        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("calQuantity").asText()).isEqualTo("0");
        assertThat(json.path("policyViolations").toString()).contains("dispensing quantity");
        request.setParameter("calculationAck_1", json.path("calculationSequence").asText());
        request.setParameter("instructions_1", "Take 1 tablet BID (dispense 14 tablets for 7 days)");
        saveStagedQuantity("14");
        assertThat(card.getSpecial()).contains("dispense 14 tablets for 7 days");
        assertThat(card.getQuantity()).isEqualTo("14");
    }

    private void saveStagedQuantity(String submitted) throws Exception {
        request.setParameter("drugName_1", card.isCustom() ? card.getCustomName() : "SYNTHETIC DRUG");
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("quantity_1", submitted);
        action = spy(action);
        doReturn("9001").when(action).persistStash(mockLoggedInInfo, bean);

        assertThat(action.updateSaveAllDrugs()).isEqualTo("refresh");
        verify(action).persistStash(mockLoggedInInfo, bean);
    }

    @ParameterizedTest
    @CsvSource({"7.50,mL,7.50 mL,7.50,mL", "'1,000',mL,'1,000 mL','1,000',mL", ",,'',,", ",,0,0,", ",,0.0,0,",
            "7.50,mL,8.50 mL,8.5,mL"})
    void shouldPreserveAnAbsentAmountOrSaveAnExplicitZero_whenTheQuantityCalculatorReceivesTheEditedAmount(
            String quantity, String unit, String submitted, String expectedQuantity, String expectedUnit) {
        stageRecordedMedication(quantity, unit);

        action.calculateStagedQuantity(card, submitted);

        assertThat(card.getRecordedQuantity()).isEqualTo(expectedQuantity);
        assertThat(card.getRecordedUnitName()).isEqualTo(expectedUnit);
    }

    @Test
    void shouldDefaultQuantityToZero_whenAnUnsavedBlankCardIsCalculated() {
        var blank = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);

        action.calculateStagedQuantity(blank, "");

        assertThat(blank.getQuantity()).isEqualTo("0");
    }

    @Test
    void shouldDefaultQuantityToZero_whenAnUnsavedBlankCardIsSaved() throws Exception {
        card = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
        card.setRandomId(1);
        card.setGCN_SEQNO("123");
        card.setSpecial("Take 1 tab PO OD");
        bean.setStashItem(0, card);

        saveStagedQuantity("");

        assertThat(card.getQuantity()).isEqualTo("0");
    }

    @ParameterizedTest
    @CsvSource({"'','','',,,", "0,'','',0,,", "7.50,mL,10 mg,7.5,mL,10 mg"})
    void shouldPreserveMissingMedicationFieldsAndApplyEdits_whenTheLegacyFormIsSubmitted(
            String quantity, String unit, String dosage, String expectedQuantity, String expectedUnit, String expectedDosage)
            throws Exception {
        stageRecordedMedication(null, null);
        request.setParameter("randomId", "1");
        action.setAction("update");
        action.setGCN_SEQNO("123");
        action.setBrandName("SYNTHETIC DRUG");
        action.setRxDate("2026-11-01");
        action.setWrittenDate("2026-11-01");
        action.setUnit("tab");
        action.setQuantity(quantity);
        action.setUnitName(unit);
        action.setDosage(dosage);
        action.setSpecial("SYNTHETIC DRUG\nNÃO SUBSTITUIR");

        assertThat(action.execute()).isEqualTo("refresh");
        assertThat(card.getRecordedQuantity()).isEqualTo(expectedQuantity);
        assertThat(card.getRecordedUnitName()).isEqualTo(expectedUnit);
        assertThat(card.getRecordedDosage()).isEqualTo(expectedDosage);
        assertThat(card.getSpecial()).isEqualTo("SYNTHETIC DRUG\nNÃO SUBSTITUIR");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"method, ' Take'", "route, ' PO'", "frequency, ' BID'",
            "durationUnit, ' D'", "prnVal, true", "frequency, '   '", "durationUnit, '   '",
            "minimum, ' 1'", "maximum, ' 1.0'"})
    void shouldPreserveRenewedPackageDurationWhenVisibleFieldIsUnchanged(String field, String posted) throws Exception {
        card.setMethod("Take");
        card.setRoute("PO");
        card.setFrequencyCode("BID");
        card.setDurationUnit("D");
        card.setDuration("14");
        card.setPrn(true);
        card.setUnitName("inhaler");
        request.setParameter("elementId", field + "_1");
        request.setParameter("propertyValue", posted);
        assertThat(action.updateProperty()).isNull();
        assertThat(card.getCalculationSequence()).isZero();
        assertThat(card.getDuration()).isEqualTo("14");
        assertThat(card.getDurationUnit()).isEqualTo("D");
        assertThat(card.getFrequencyCode()).isEqualTo("BID");
    }

    @Test
    void shouldKeepDatabaseBrandWhenImportedPrescriptionHasZeroGcn() throws Exception {
        stageRecordedMedication(null, null);
        request.setParameter("randomId", "1");
        action.setAction("update");
        action.setGCN_SEQNO("0");
        action.setBrandName("SYNTHETIC DRUG");
        action.setRxDate("2026-11-01");
        card.setRegionalIdentifier("01234567");
        action.setRegionalIdentifier("01234567");
        action.setUnit("tab");
        action.setSpecial("SYNTHETIC DRUG");
        assertThat(action.execute()).isEqualTo("refresh");
        assertThat(card.getBrandName()).isEqualTo("SYNTHETIC DRUG");
        assertThat(card.getRegionalIdentifier()).isEqualTo("01234567");
    }

    @Test
    void shouldRejectMaximumBelowMinimumAndAcceptCorrectedDose() throws Exception {
        card.setTakeMin(2);
        card.setTakeMax(4);
        request.setParameter("elementId", "maximum_1");
        request.setParameter("propertyValue", "1");

        assertThat(action.updateProperty()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("INVALID_RX_DOSE_RANGE");
        assertThat(card.getTakeMax()).isEqualTo(4);
        assertThat(card.getCalculationSequence()).isZero();

        request.setParameter("propertyValue", "2");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty()).isNull();
        assertThat(card.getTakeMax()).isEqualTo(2);
        assertThat(card.getCalculationSequence()).isEqualTo(1);
    }

    @Test
    void shouldRefuseInlineEdit_whenAnotherWindowHasAdvancedTheCard() throws Exception {
        var newer = card.copyForCalculation();
        newer.setQuantity("60");
        card.applyCalculation(newer, 1);
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", "0");
        request.setParameter("elementId", "route_1");
        request.setParameter("propertyValue", "SL");
        String originalRoute = card.getRoute();

        assertThat(action.updateProperty()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("STALE_RX_STASH");
        assertThat(card.getQuantity()).isEqualTo("60");
        assertThat(card.getRoute()).isEqualTo(originalRoute);
        assertThat(card.getCalculationSequence()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing-revision", "wrong-revision", "missing-ack", "invalid-ack", "ahead-ack", "pending-save"})
    void shouldKeepInlineDraft_whenItsObservedStateCannotBeVerified(String condition) throws Exception {
        request.setParameter("elementId", "route_1");
        request.setParameter("propertyValue", "SL");
        switch (condition) {
            case "missing-revision" -> request.removeParameter("draftRevision");
            case "wrong-revision" -> request.setParameter("draftRevision", "other-draft");
            case "missing-ack" -> request.removeParameter("calculationAck");
            case "invalid-ack" -> request.setParameter("calculationAck", "2147483648");
            case "ahead-ack" -> request.setParameter("calculationAck", "1");
            case "pending-save" -> card.setPendingSubmission("saved-request");
            default -> throw new AssertionError(condition);
        }
        String route = card.getRoute();
        assertThat(action.updateProperty()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("STALE_RX_STASH");
        assertThat(card.getRoute()).isEqualTo(route);
        assertThat(card.getCalculationSequence()).isZero();
    }

    @Test
    void shouldKeepInlineDraft_whenAcknowledgementCannotBeWritten() throws Exception {
        request.setParameter("elementId", "maximum_1");
        request.setParameter("propertyValue", "2");
        var failingResponse = spy(response);
        doThrow(new java.io.IOException("Synthetic response failure")).when(failingResponse).getOutputStream();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(failingResponse);
        var failingAction = newController(RxWriteScriptController.class, mockSignatureStampService);
        assertThatThrownBy(failingAction::updateProperty).isInstanceOf(java.io.IOException.class);
        assertThat(card.getTakeMax()).isEqualTo(1f);
        assertThat(card.getCalculationSequence()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"1/3,90", "2/3,45", "5/6,36"})
    void shouldKeepExactFraction_whenInstructionsAndQuantityAreCalculated(String dose, String days) throws Exception {
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("instruction", dose + " tab PO OD");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationSequence", "1");
        assertThat(action.updateDrug()).isNull();
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("duration").asText()).isEqualTo(days);
        assertThat(card.getDuration()).isEqualTo(days);

        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("action", "updateQty");
        request.setParameter("quantity", "30");
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        request.setParameter("calculationSequence", "2");
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isNull();
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("duration").asText()).isEqualTo(days);
        assertThat(card.getDuration()).isEqualTo(days);

        card.setTakeMin(Math.min(card.getTakeMin(), 0.5f));
        card.setTakeMax(0.5f);
        action.calculateStagedQuantity(card, "30");
        assertThat(card.getDuration()).isEqualTo("60");
    }

    @Test
    void shouldPreserveExactFraction_whenUnchangedMaxIsBlurredAndReplaceWhenChanged() throws Exception {
        var session = request.getSession();
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("instruction", "1/3 tab PO OD");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationSequence", "1");
        assertThat(action.updateDrug()).isNull();
        assertThat(card.getDuration()).isEqualTo("90");

        // Blurring maximum_ with the unchanged displayed float preserves the exact 1/3 fraction.
        request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setSession(session);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("elementId", "maximum_1");
        request.setParameter("propertyValue", "0.33333334");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty()).isNull();
        assertThat(card.getTakeMaxNumerator()).isNotNull();

        request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setSession(session);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("action", "updateQty");
        request.setParameter("randomId", "1");
        request.setParameter("quantity", "30");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        request.setParameter("calculationSequence", String.valueOf(card.getCalculationSequence() + 1));
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isNull();
        assertThat(card.getDuration()).isEqualTo("90");

        // Changing maximum_ to 0.5 replaces the stored fraction and updates duration to 60 days.
        request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setSession(session);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("elementId", "maximum_1");
        request.setParameter("propertyValue", "0.5");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty()).isNull();
        assertThat(card.getTakeMaxNumerator()).isNull();

        request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setSession(session);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("action", "updateQty");
        request.setParameter("randomId", "1");
        request.setParameter("quantity", "30");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        request.setParameter("calculationSequence", String.valueOf(card.getCalculationSequence() + 1));
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isNull();
        assertThat(card.getDuration()).isEqualTo("60");
    }

    @Test
    void shouldMarkDurationSpecifiedByUser_whenDurationUpdatedInline() throws Exception {
        card.setDurationSpecifiedByUser(false);
        card.setDuration("30");
        card.setDurationUnit("D");
        card.setTakeMax(1f);
        card.setFrequencyCode("OD");
        request.setParameter("elementId", "duration_1");
        request.setParameter("propertyValue", "14");

        assertThat(action.updateProperty()).isNull();
        assertThat(card.getDuration()).isEqualTo("14");
        assertThat(card.isDurationSpecifiedByUser()).isTrue();

        action.calculateStagedQuantity(card, "30");
        assertThat(card.getDuration()).isEqualTo("14");
    }

    @Test
    void shouldClearMitteDurationOverride_whenCountReplacesMitteAndIgnoreDecimalDays() {
        card.setDurationSpecifiedByUser(false);
        card.setTakeMax(1f);
        card.setFrequencyCode("OD");

        action.calculateStagedQuantity(card, "7 days");
        assertThat(card.getDuration()).isEqualTo("7");
        assertThat(card.getDurationUnit()).isEqualTo("D");
        assertThat(card.isDurationSpecifiedByUser()).isTrue();

        action.calculateStagedQuantity(card, "30");
        assertThat(card.getDuration()).isEqualTo("30");
        assertThat(card.getDurationUnit()).isEqualTo("D");
        assertThat(card.isDurationSpecifiedByUser()).isFalse();

        action.calculateStagedQuantity(card, "1.5 days");
        assertThat(card.getDuration()).isNull();
        assertThat(card.getDurationUnit()).isNull();
    }

    @Test
    void shouldInvalidateOlderWindowSaveAcknowledgement_whenAnotherWindowUpdatesDurationInline() throws Exception {
        var calculated = card.copyForCalculation();
        calculated.setDuration("7");
        calculated.setDurationUnit("D");
        card.applyCalculation(calculated, 1);
        request.setParameter("calculationAck", "1");

        request.setParameter("elementId", "duration_1");
        request.setParameter("propertyValue", "14");
        assertThat(action.updateProperty()).isNull();
        var inlineJson = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(inlineJson.path("calculationSequence").asInt()).isEqualTo(2);
        assertThat(card.getCalculationSequence()).isEqualTo(2);

        // Window A posts its stale calculationAck=1 and must be refused with 409 STALE_RX_STASH.
        request = new MockHttpServletRequest("POST", "/rx/WriteScript");
        response = new MockHttpServletResponse();
        RxSessionBeanResolver.register(request.getSession(), bean);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("calculationAck_1", "1");
        request.setParameter("drugName_1", card.getBrandName());
        request.setParameter("instructions_1", "1 tab PO OD");

        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateSaveAllDrugs()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("STALE_RX_STASH");

        // Window B posts the updated calculationAck=2 returned by updateProperty and passes stash validation.
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("calculationAck_1", "2");
        assertThat(newController(RxStashSaveService.class).validateRenderedStash(request, response, bean, false)).isTrue();
    }

    @Test
    void shouldRestoreCalculationSequence_whenSavedIdentityIsRestoredAfterRollback() {
        String originalRevision = card.getDraftRevision();
        var calculated = card.copyForCalculation();
        card.applyCalculation(calculated, 4);
        assertThat(card.getCalculationSequence()).isEqualTo(4);

        card.advanceDraftRevision();
        assertThat(card.getCalculationSequence()).isZero();

        card.restoreSavedIdentity(0, null, originalRevision, 4);
        assertThat(card.getDraftRevision()).isEqualTo(originalRevision);
        assertThat(card.getCalculationSequence()).isEqualTo(4);
    }

    @Test
    void shouldDeriveDurationFromRetainedQuantity_whenInstructionsOmitDuration() throws Exception {
        card.setQuantity("7.5");
        card.setUnitName(null);
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("instruction", "Take 0.5 tab po tid");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationSequence", "1");

        assertThat(action.updateDrug()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("calQuantity").asText()).isEqualTo("0");
        assertThat(json.path("duration").asText()).isEqualTo("5");
        assertThat(json.path("durationUnit").asText()).isEqualTo("D");
        assertThat(card.getQuantity()).isEqualTo("7.5");
        assertThat(card.getDuration()).isEqualTo("5");

        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        card.setQuantity("7.5");
        card.setUnitName("mL");
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        request.setParameter("calculationSequence", "2");
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isNull();
        var unitJson = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(unitJson.path("duration").isNull()).isTrue();
        assertThat(card.getDuration()).isNull();

        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        card.setQuantity("2");
        card.setUnitName("weeks");
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        request.setParameter("calculationSequence", "3");
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isNull();
        var mitteJson = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(mitteJson.path("duration").asText()).isEqualTo("2");
        assertThat(mitteJson.path("durationUnit").asText()).isEqualTo("W");
    }

    @Test
    @DisplayName("should normalize a legacy trailing-zero quantity on blur even when text matches staged value")
    void shouldNormalizeLegacyQuantityOnBlur_whenStagedQuantityHadTrailingZero() throws Exception {
        card.setQuantity("30.0");
        card.setUnitName(null);
        request.setParameter("action", "updateQty");
        request.setParameter("randomId", "1");
        request.setParameter("quantity", "30.0");

        assertThat(action.updateDrug()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(card.getQuantity()).isEqualTo("30");
        assertThat(json.path("calQuantity").asText()).isEqualTo("30");
    }

    @ParameterizedTest
    @CsvSource({"0, 1, OD", "1, 0, OD", "1, 1,", "1, 1, ''", "1, 1, PRN"})
    void shouldQuoteQuantityWithoutDerivingDuration_whenDoseOrFrequencyIsMissing(
            float takeMin, float takeMax, String frequency) throws Exception {
        card.setTakeMin(takeMin);
        card.setTakeMax(takeMax);
        card.setFrequencyCode(frequency);
        card.setDuration("17");
        request.setParameter("action", "updateQty");
        request.setParameter("randomId", "1");
        request.setParameter("quantity", "12.50");

        assertThat(action.updateDrug()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("duration").asText()).isEqualTo("17");
        assertThat(json.path("priceQuantity").asText()).isEqualTo("12.5");
    }

    @Nested
    @DisplayName("inline Min/Max and repeats (#5003)")
    class InlineProperty {

        @ParameterizedTest
        @ValueSource(strings = {"minimum_1", "maximum_1"})
        @DisplayName("should refuse a non-numeric dose with 400 and keep the staged dose")
        void shouldRefuseDose_whenValueIsNotANumber(String field) throws Exception {
            for (String value : List.of("one", "1 tab", "-1", "1e3", "NaN", "Infinity", "1/2")) {
                response = new MockHttpServletResponse();
                servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
                action = newController(RxWriteScriptController.class, mockSignatureStampService);
                request.setParameter("elementId", field);
                request.setParameter("propertyValue", value);

                assertThat(action.updateProperty()).as(value).isEqualTo(RxWriteScriptController.NONE);

                assertThat(response.getStatus()).as(value).isEqualTo(400);
                assertThat(response.getContentAsString()).as(value).contains("INVALID_RX_DOSE");
                assertThat(card.getTakeMin()).isEqualTo(1f);
                assertThat(card.getTakeMax()).isEqualTo(1f);
            }
        }

        @Test
        @DisplayName("should store a fractional dose")
        void shouldStoreDose_whenValueIsFractional() throws Exception {
            request.setParameter("elementId", "maximum_1");
            request.setParameter("propertyValue", " 1.5 ");

            assertThat(action.updateProperty()).isNull();

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(card.getTakeMax()).isEqualTo(1.5f);
        }

        @Test
        @DisplayName("should advance calculationSequence for each inline clinical field but not repeats")
        void shouldAdvanceCalculationSequence_whenServerOwnedInlineFieldsAreUpdated() throws Exception {
            int expectedSequence = 0;
            for (String[] edit : new String[][] {
                {"method_1", "Take"},
                {"route_1", "PO"},
                {"frequency_1", "BID"},
                {"minimum_1", "0.5"},
                {"durationUnit_1", "W"},
                {"prnVal_1", "true"}
            }) {
                response = new MockHttpServletResponse();
                servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
                action = newController(RxWriteScriptController.class, mockSignatureStampService);
                request.setParameter("elementId", edit[0]);
                request.setParameter("propertyValue", edit[1]);
                request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));

                assertThat(action.updateProperty()).as(edit[0]).isNull();
                expectedSequence++;
                assertThat(card.getCalculationSequence()).as(edit[0]).isEqualTo(expectedSequence);
                var json = new ObjectMapper().readTree(response.getContentAsString());
                assertThat(json.path("calculationSequence").asInt()).as(edit[0]).isEqualTo(expectedSequence);
                if ("durationUnit_1".equals(edit[0])) assertThat(card.getDurationUnit()).isEqualTo("W");
            }
            assertThat(card.getMethod()).isEqualTo("Take");
            assertThat(card.getRoute()).isEqualTo("PO");
            assertThat(card.getFrequencyCode()).isEqualTo("BID");
            assertThat(card.getTakeMin()).isEqualTo(0.5f);
            // Changing the unit explicitly set the length of the course before PRN was selected.
            assertThat(card.isDurationSpecifiedByUser()).isTrue();
            assertThat(card.getDuration()).isEqualTo("15");
            assertThat(card.getDurationUnit()).isEqualTo("W");
            assertThat(card.getPrn()).isTrue();

            // Refill changes advance calculationSequence and return the new sequence JSON to the editing window.
            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            action = newController(RxWriteScriptController.class, mockSignatureStampService);
            request.setParameter("elementId", "repeats_1");
            request.setParameter("propertyValue", "3");
            request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
            assertThat(action.updateProperty()).isNull();
            expectedSequence++;
            assertThat(card.getRepeat()).isEqualTo(3);
            assertThat(card.getCalculationSequence()).isEqualTo(expectedSequence);
            assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("calculationSequence").asInt())
                    .isEqualTo(expectedSequence);

            // Unchanged repeats_ blur preserves calculationSequence without an extra sequence bump.
            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            action = newController(RxWriteScriptController.class, mockSignatureStampService);
            request.setParameter("elementId", "repeats_1");
            request.setParameter("propertyValue", "3");
            request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
            assertThat(action.updateProperty()).isNull();
            assertThat(card.getRepeat()).isEqualTo(3);
            assertThat(card.getCalculationSequence()).isEqualTo(expectedSequence);
            assertThat(response.getContentAsString()).isEmpty();
        }

        @Test
        @DisplayName("should reject stale Save when another window removed refills on the shared card")
        void shouldRejectStaleSave_whenAnotherWindowRemovesRepeats() throws Exception {
            var session = request.getSession();
            assertThat(card.getRepeat()).isEqualTo(2);
            assertThat(card.getCalculationSequence()).isZero();

            // Window A removes both refills and receives the advanced sequence.
            request.setParameter("elementId", "repeats_1");
            request.setParameter("propertyValue", "0");
            request.setParameter("draftRevision", card.getDraftRevision());
            request.setParameter("calculationAck", "0");
            assertThat(action.updateProperty()).isNull();
            assertThat(card.getRepeat()).isZero();
            assertThat(card.getCalculationSequence()).isEqualTo(1);
            assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("calculationSequence").asInt())
                    .isEqualTo(1);

            // Window B still holds calculationAck=0 and tries to save two refills: server refuses with 409 STALE_RX_STASH.
            MockHttpServletRequest staleSaveRequest = new MockHttpServletRequest("POST", "/rx/WriteScript");
            staleSaveRequest.setSession(session);
            staleSaveRequest.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            staleSaveRequest.setParameter("drugName_1", card.getBrandName());
            staleSaveRequest.setParameter("draftRevision_1", card.getDraftRevision());
            staleSaveRequest.setParameter("calculationAck_1", "0");
            staleSaveRequest.setParameter("repeats_1", "2");
            MockHttpServletResponse staleSaveResponse = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(staleSaveRequest);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(staleSaveResponse);

            assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateSaveAllDrugs())
                    .isEqualTo(RxWriteScriptController.NONE);
            assertThat(staleSaveResponse.getStatus()).isEqualTo(409);
            assertThat(staleSaveResponse.getContentAsString()).contains("STALE_RX_STASH");
            assertThat(card.getRepeat()).isZero();
        }

        @Test
        @DisplayName("should refuse repeats that are not a whole number")
        void shouldRefuseRepeats_whenValueIsNotWholeNumber() throws Exception {
            request.setParameter("elementId", "repeats_1");
            request.setParameter("propertyValue", "two");

            assertThat(action.updateProperty()).isEqualTo(RxWriteScriptController.NONE);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("INVALID_RX_REPEATS");
            assertThat(card.getRepeat()).isEqualTo(2);
        }

        @ParameterizedTest
        @ValueSource(floats = {0.0000000001f, Float.MIN_VALUE, Float.MAX_VALUE})
        void shouldAcceptExactStoredBound_whenRenderedTextExceedsNewEntryLimits(float stored) {
            String rendered = io.github.carlos_emr.carlos.utility.DoseText.of(stored);
            assertThat(RxWriteScriptController.parseDoseAmount(rendered, stored)).isEqualTo(stored);
            assertThat(RxWriteScriptController.parseDoseAmount(rendered, 1f)).isNull();
        }

        @Test
        @DisplayName("should read only plain non-negative decimals as doses")
        void shouldParseDose_forPlainDecimals() {
            assertThat(RxWriteScriptController.parseDoseAmount("1")).isEqualTo(1f);
            assertThat(RxWriteScriptController.parseDoseAmount("0.5")).isEqualTo(0.5f);
            assertThat(RxWriteScriptController.parseDoseAmount(".25")).isEqualTo(0.25f);
            assertThat(RxWriteScriptController.parseDoseAmount("0")).isNull();
            assertThat(RxWriteScriptController.parseDoseAmount("5.")).isNull();
            assertThat(RxWriteScriptController.parseDoseAmount("0.33333334")).isEqualTo(0.33333334f);
            assertThat(RxWriteScriptController.parseDoseAmount("1", 0f)).isEqualTo(1f);
            assertThat(RxWriteScriptController.parseDoseAmount("0.5", 0f)).isEqualTo(0.5f);
            assertThat(RxWriteScriptController.parseDoseAmount(".25", 0f)).isEqualTo(0.25f);
            assertThat(RxWriteScriptController.parseDoseAmount("0.33333334", 0f)).isEqualTo(0.33333334f);
            for (String value : new String[]{null, "", "abc", "-1", "+1", "1e3", "NaN", "Infinity", "1,5", "0x10"}) {
                assertThat(RxWriteScriptController.parseDoseAmount(value, 0f)).as(String.valueOf(value)).isNull();
            }
        }

        @Test
        @DisplayName("should restore staged dose and repeats on blank edits, and validate duration")
        void shouldRestoreBlankDoseAndRepeatsAndValidateDuration_whenEditedInline() throws Exception {
            var session = request.getSession();
            // Blank minimum_ returns restoredValue of staged takeMin without bumping calculationSequence.
            card.setTakeMin(1.5f);
            card.setTakeMax(2f);
            request.setParameter("elementId", "minimum_1");
            request.setParameter("propertyValue", "   ");
            assertThat(action.updateProperty()).isNull();
            assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("restoredValue").asText())
                    .isEqualTo("1.5");
            assertThat(card.getCalculationSequence()).isZero();

            // Blank maximum_ returns empty restoredValue when takeMax is 0.
            card.setTakeMax(0f);
            request = new MockHttpServletRequest("POST", "/rx/WriteScript");
            request.setSession(session);
            request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            request.setParameter("elementId", "maximum_1");
            request.setParameter("propertyValue", "");
            request.setParameter("draftRevision", card.getDraftRevision());
            request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty()).isNull();
            assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("restoredValue").asText())
                    .isEmpty();

            // An empty blur restores the recorded refill count and leaves the draft revision intact.
            card.setRepeat(3);
            String revisionBeforeBlankRepeat = card.getDraftRevision();
            request = new MockHttpServletRequest("POST", "/rx/WriteScript");
            request.setSession(session);
            request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            request.setParameter("elementId", "repeats_1");
            request.setParameter("propertyValue", "");
            request.setParameter("draftRevision", card.getDraftRevision());
            request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty()).isNull();
            assertThat(card.getRecordedRepeat()).isEqualTo(3);
            assertThat(card.getDraftRevision()).isEqualTo(revisionBeforeBlankRepeat);
            int sequenceAfterBlankRepeat = card.getCalculationSequence();
            assertThat(sequenceAfterBlankRepeat).isZero();
            assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("restoredValue").asText())
                    .isEqualTo("3");

            // Unchanged duration_ blur does NOT freeze durationSpecifiedByUser; non-digit duration_ returns 400.
            card.setDuration("30");
            card.setDurationSpecifiedByUser(false);
            request = new MockHttpServletRequest("POST", "/rx/WriteScript");
            request.setSession(session);
            request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            request.setParameter("elementId", "duration_1");
            request.setParameter("propertyValue", "30");
            request.setParameter("draftRevision", card.getDraftRevision());
            request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty()).isNull();
            assertThat(card.isDurationSpecifiedByUser()).isFalse();
            assertThat(card.getCalculationSequence()).isEqualTo(sequenceAfterBlankRepeat);

            request = new MockHttpServletRequest("POST", "/rx/WriteScript");
            request.setSession(session);
            request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            request.setParameter("elementId", "duration_1");
            request.setParameter("propertyValue", "2 weeks");
            request.setParameter("draftRevision", card.getDraftRevision());
            request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty())
                    .isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("INVALID_RX_DURATION");
            assertThat(card.getDuration()).isEqualTo("30");

            // Raising minimum_ above fractional takeMax (1/3) clamps takeMax and clears stale fraction.
            card.setTakeMax(java.math.BigDecimal.ONE, java.math.BigDecimal.valueOf(3));
            card.setFrequencyCode("OD");
            card.setDurationUnit("D");
            card.setDurationSpecifiedByUser(false);
            request = new MockHttpServletRequest("POST", "/rx/WriteScript");
            request.setSession(session);
            request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            request.setParameter("elementId", "minimum_1");
            request.setParameter("propertyValue", "2");
            request.setParameter("draftRevision", card.getDraftRevision());
            request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty()).isNull();
            assertThat(card.getTakeMin()).isEqualTo(2f);
            assertThat(card.getTakeMax()).isEqualTo(2f);
            assertThat(card.getTakeMaxNumerator()).isNull();
            var clampedJson = new ObjectMapper().readTree(response.getContentAsString());
            assertThat(clampedJson.path("calculationSequence").asInt()).isEqualTo(card.getCalculationSequence());
            assertThat(clampedJson.path("takeMin").asText()).isEqualTo("2");
            assertThat(clampedJson.path("takeMax").asText()).isEqualTo("2");
            action.calculateStagedQuantity(card, "30");
            assertThat(card.getDuration()).isEqualTo("15");

            // Editing minimum_ within existing takeMax leaves takeMax unchanged and omits takeMin/takeMax from response.
            card.setTakeMin(1f);
            card.setTakeMax(3f);
            request = new MockHttpServletRequest("POST", "/rx/WriteScript");
            request.setSession(session);
            request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            request.setParameter("elementId", "minimum_1");
            request.setParameter("propertyValue", "2");
            request.setParameter("draftRevision", card.getDraftRevision());
            request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty()).isNull();
            assertThat(card.getTakeMin()).isEqualTo(2f);
            assertThat(card.getTakeMax()).isEqualTo(3f);
            var unclampedJson = new ObjectMapper().readTree(response.getContentAsString());
            assertThat(unclampedJson.path("calculationSequence").asInt()).isEqualTo(card.getCalculationSequence());
            assertThat(unclampedJson.path("takeMin").asText()).isEqualTo("2");
            assertThat(unclampedJson.has("takeMax")).isFalse();

            // Multi-segment taper preserves segment 1's exact fractional takeMax.
            var taperRx = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
            taperRx.setSpecial("Take 1/3 tab po daily x 3 days then 1/6 tab po daily x 6 days");
            io.github.carlos_emr.carlos.prescript.util.RxUtil.instrucParser(taperRx);
            assertThat(taperRx.getTakeMaxNumerator()).isEqualByComparingTo("1");
            assertThat(taperRx.getTakeMaxDenominator()).isEqualByComparingTo("3");
        }
    }

    @Nested
    @DisplayName("written and start dates (#5003)")
    class CalendarDates {

        @ParameterizedTest
        @ValueSource(strings = {"writtenDate_1", "rxDate_1"})
        @DisplayName("should refuse a full date the calendar does not have before changing the card")
        void shouldRefuseSave_whenDateIsNotOnCalendar(String field) throws Exception {
            request.setParameter("drugName_1", "CHANGED NAME");
            request.setParameter(field, "2026-02-31");
            request.setParameter("draftRevision_1", card.getDraftRevision());
            action = spy(action);

            assertThat(action.updateSaveAllDrugs()).isEqualTo(RxWriteScriptController.NONE);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("INVALID_RX_DATE");
            assertThat(card.getBrandName()).isEqualTo("SYNTHETIC DRUG");
            verify(action, never()).persistStash(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"2026-02-28", "2028-02-29", "2026-02", "2026", ""})
        @DisplayName("should save a real or partial written date")
        void shouldSave_whenWrittenDateIsRealOrPartial(String value) throws Exception {
            request.setParameter("drugName_1", "SYNTHETIC DRUG");
            request.setParameter("writtenDate_1", value);
            request.setParameter("draftRevision_1", card.getDraftRevision());
            action = spy(action);
            doReturn("9001").when(action).persistStash(mockLoggedInInfo, bean);

            assertThat(action.updateSaveAllDrugs()).isEqualTo("refresh");

            verify(action).persistStash(mockLoggedInInfo, bean);
        }

        @Test
        @DisplayName("should judge only full dates against the calendar")
        void shouldCheckCalendar_forFullDatesOnly() {
            assertThat(RxWriteScriptController.isCalendarDateOrPartial("2026-02-31")).isFalse();
            assertThat(RxWriteScriptController.isCalendarDateOrPartial("2026/04/31")).isFalse();
            assertThat(RxWriteScriptController.isCalendarDateOrPartial("2026-13-01")).isFalse();
            assertThat(RxWriteScriptController.isCalendarDateOrPartial(" 2028-02-29 ")).isTrue();
            assertThat(RxWriteScriptController.isCalendarDateOrPartial(null)).isTrue();
            assertThat(RxWriteScriptController.isCalendarDateOrPartial("2026-02")).isTrue();
            assertThat(RxWriteScriptController.isCalendarDateOrPartial("unknown")).isTrue();
        }
    }

    @Nested
    @DisplayName("pick-up fields")
    class PickupFields {

        @ParameterizedTest
        @CsvSource({"pickupDate_1, 2026-02-30, DATE", "pickupDate_1, tomorrow, DATE",
                "pickupTime_1, 24:00, TIME", "pickupTime_1, 12:60, TIME", "pickupTime_1, noon, TIME"})
        void shouldRefuseInvalidPickup_beforeChangingAnyCard(String field, String value, String error) throws Exception {
            request.setParameter("drugName_1", "CHANGED NAME");
            request.setParameter(field, value);
            request.setParameter("draftRevision_1", card.getDraftRevision());
            action = spy(action);

            assertThat(action.updateSaveAllDrugs()).isEqualTo(RxWriteScriptController.NONE);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("INVALID_RX_PICKUP_" + error);
            assertThat(card.getBrandName()).isEqualTo("SYNTHETIC DRUG");
            verify(action, never()).persistStash(any(), any());
        }

        @ParameterizedTest(name = "typed \"{0}\" -> {1}")
        @CsvSource(delimiter = '|', value = {
            "30.0 | Qty:30 Repeats:2", ".5 | Qty:0.5 Repeats:2", "2.5 mL | Qty:2.5 mL Repeats:2",
            "30.0 mL | Qty:30 mL Repeats:2", "30 | Qty:30 Repeats:2",
            "1/2 bottle | Qty:1/2 bottle Repeats:2", "one bottle | Qty:one bottle Repeats:2",
            "'' | Repeats:2"})
        void shouldWritePlainDecimalQuantityLine_whenSaving(String typed, String quantityLine) throws Exception {
            card.setUnitName("staleUnit");
            request.setParameter("drugName_1", "SYNTHETIC DRUG");
            request.setParameter("quantity_1", typed);
            request.setParameter("draftRevision_1", card.getDraftRevision());
            action = spy(action);
            doReturn("9001").when(action).persistStash(mockLoggedInInfo, bean);

            assertThat(action.updateSaveAllDrugs()).isEqualTo("refresh");

            assertThat(card.getSpecial()).endsWith(quantityLine);
            if (typed.isEmpty()) {
                assertThat(card.getSpecial()).doesNotContain("Qty:0");
            }
        }

        @Test
        void shouldNormalizeLegacyExecuteQuantity_whenUpdatingSingleDrugForm() throws Exception {
            bean.setStashIndex(0);
            request.setParameter("randomId", "1");
            request.setParameter("draftRevision", card.getDraftRevision());
            action.setAction("update");
            action.setCustomName("SYNTHETIC DRUG");
            action.setRxDate("2026-11-28");
            action.setWrittenDate("2026-11-28");
            action.setQuantity("30.0");
            action.setSpecial("Take 1 tablet daily");
            action.setUnit("");
            action.setDosage("");

            assertThat(action.execute()).isEqualTo("refresh");
            assertThat(bean.getStashItem(0).getQuantity()).isEqualTo("30");
        }

        @Test
        void shouldClearStaleUnitName_whenUpdateQtyReceivesMatchingBareNumber() throws Exception {
            card.setQuantity("30");
            card.setUnitName("mL");
            request.setParameter("action", "updateQty");
            request.setParameter("randomId", "1");
            request.setParameter("quantity", "30.0");

            assertThat(action.updateDrug()).isNull();
            assertThat(card.getQuantity()).isEqualTo("30");
            assertThat(card.getUnitName()).isNull();
        }

        @Test
        void shouldSavePickup_whenValidOrCleared() throws Exception {
            request.setParameter("drugName_1", "SYNTHETIC DRUG");
            request.setParameter("pickupDate_1", "2028-02-29");
            request.setParameter("pickupTime_1", "12:30");
            request.setParameter("draftRevision_1", card.getDraftRevision());
            action = spy(action);
            doReturn("9001").when(action).persistStash(mockLoggedInInfo, bean);

            assertThat(action.updateSaveAllDrugs()).isEqualTo("refresh");
            assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.DateToString(card.getPickupDate(), "yyyy-MM-dd HH:mm"))
                    .isEqualTo("2028-02-29 12:30");

            request.setParameter("pickupDate_1", "");
            request.setParameter("pickupTime_1", "");
            assertThat(action.updateSaveAllDrugs()).isEqualTo("refresh");
            assertThat(card.getPickupDate()).isNull();
        }
    }

    @Nested
    @DisplayName("atomic stash saves and acknowledged-card corrections (#5627, #5005)")
    class CorrectedSave {

        private final Deque<Integer> nextDrugIds = new ArrayDeque<>(List.of(501, 502, 503, 504, 505));

        @BeforeEach
        void persistAssignsIds() {
            registerMock(org.springframework.transaction.PlatformTransactionManager.class, new NoDatabaseTransactions());
            doAnswer(invocation -> {
                assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                Drug saved = invocation.getArgument(0);
                saved.setId(nextDrugIds.removeFirst());
                return null;
            }).when(mockDrugDao).persist(any(Drug.class));
        }

        private String save() {
            try (var _ = mockConstruction(RxPrescriptionData.class,
                    (mock, context) -> when(mock.saveScript(any(), any())).thenAnswer(invocation -> {
                        assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                        return "77";
                    }))) {
                return action.persistStash(mockLoggedInInfo, bean);
            }
        }

        private Drug row(int id, boolean archived) {
            Drug drug = new Drug();
            drug.setId(id);
            drug.setDemographicId(DEMOGRAPHIC_NO);
            drug.setArchived(archived);
            return drug;
        }

        @Test
        @DisplayName("should preserve fractional quantity and unit from selection through Save and REST readback")
        void shouldPreserveFractionalQuantityAndUnit_fromSelectionThroughSaveAndRestReadback() throws Exception {
            io.github.carlos_emr.carlos.prescript.util.RxUtil.normalizeCarriedQuantity(card, "1/2", "bottle");
            assertThat(card.getQuantity()).isEqualTo("1/2");
            assertThat(card.getUnitName()).isEqualTo("bottle");

            // prescribe.jsp submits quantity + unit together as "1/2 bottle".
            request.setParameter("drugName_1", "SYNTHETIC DRUG");
            request.setParameter("quantity_1", card.getQuantity() + " " + card.getUnitName());
            request.setParameter("draftRevision_1", card.getDraftRevision());

            java.util.List<Drug> persisted = new java.util.ArrayList<>();
            doAnswer(invocation -> {
                Drug saved = invocation.getArgument(0);
                saved.setId(nextDrugIds.removeFirst());
                persisted.add(saved);
                return null;
            }).when(mockDrugDao).persist(any(Drug.class));

            try (var _ = mockConstruction(RxPrescriptionData.class,
                    (mock, context) -> when(mock.saveScript(any(), any())).thenReturn("77"))) {
                assertThat(action.updateSaveAllDrugs()).isEqualTo("refresh");
            }

            assertThat(persisted).hasSize(1);
            Drug saved = persisted.getFirst();
            assertThat(saved.getQuantity()).isEqualTo("1/2");
            assertThat(saved.getUnitName()).isEqualTo("bottle");
            assertThat(saved.getSpecial()).endsWith("Qty:1/2 bottle Repeats:2");

            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var dto = converter.getAsTransferObject(mockLoggedInInfo, saved);
            assertThat(dto.getQuantity()).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {"Qty:2 bottles Repeats:2", "Qty:one bottle", "Mitte: TWO bottles"})
        void shouldPreserveBothStagedCards_whenOneDispensingEditConflicts(String written) throws Exception {
            String previousDirections = card.getSpecial();
            String previousQuantity = card.getRecordedQuantity();
            String firstRevision = card.getDraftRevision();
            var second = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
            second.setRandomId(2L);
            second.setBrandName("Second medicine");
            second.setSpecial("Take with meals");
            second.setQuantity("10");
            String secondRevision = second.getDraftRevision();
            bean.getStashList().add(second);
            request.setParameter("drugName_2", "Second medicine");
            request.setParameter("instructions_2", "Take at breakfast");
            request.setParameter("quantity_2", "20");
            request.setParameter("draftRevision_2", second.getDraftRevision());
            request.setParameter("calculationAck_2", "0");
            String directions = "Take as directed\n" + written;
            request.setParameter("drugName_1", "SYNTHETIC DRUG");
            request.setParameter("instructions_1", directions);
            request.setParameter("quantity_1", "3 bottles");
            request.setParameter("draftRevision_1", card.getDraftRevision());

            try (var _ = mockConstruction(RxPrescriptionData.class,
                    (mock, context) -> when(mock.saveScript(any(), any())).thenReturn("77"))) {
                assertThat(action.updateSaveAllDrugs()).isEqualTo(PageSupport.NONE);
            }
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("dispensing");
            assertThat(card.getSpecial()).isEqualTo(previousDirections);
            assertThat(card.getRecordedQuantity()).isEqualTo(previousQuantity);
            assertThat(card.getCalculationSequence()).isZero();
            assertThat(second.getSpecial()).isEqualTo("Take with meals");
            assertThat(second.getRecordedQuantity()).isEqualTo("10");
            assertThat(second.getCalculationSequence()).isZero();
            assertThat(card.getDraftRevision()).isEqualTo(firstRevision);
            assertThat(second.getDraftRevision()).isEqualTo(secondRevision);
            verify(mockDrugDao, never()).persist(any(Drug.class));
        }

        @ParameterizedTest
        @ValueSource(strings = {"Qty:1 bottle (120 mL) Repeats:2", "Qty:1 bottle (120 mL)"})
        void shouldIssueTheWrittenPackageSize_whenOnlyTheNumberOfBottlesIsStructured(String footer) throws Exception {
            card.setSpecial("SYNTHETIC DRUG\nTake as directed\n" + footer);
            io.github.carlos_emr.carlos.prescript.util.RxUtil.normalizeCarriedQuantity(card, "1", "bottle");
            card.setSpecial(io.github.carlos_emr.carlos.prescript.util.RxUtil.trimSpecial(card));
            Drug saved = saveWithQuantity("1 bottle");
            assertThat(saved.getSpecial()).isEqualTo("SYNTHETIC DRUG\nTake as directed\nQty:1 bottle (120 mL) Repeats:2");
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
            "1 bottle | 0 | 1 bottle (120 mL)", "2 bottles | 3 | 2 bottles (120 mL)",
            "1/2 bottle | 1 | 1/2 bottle (120 mL)", "2 tubes | 0 | 2 tubes",
            "2 bottles (60 mL) | 1 | 2 bottles (60 mL)", "20 mL | 0 | 20 mL", "2 | 1 | 2"
        })
        void shouldIssueEditedDispensingFromACarriedPackage(String quantity, int repeats, String expected) throws Exception {
            card.setSpecial("SYNTHETIC DRUG\nTake as directed\nQty:1 bottle (120 mL) Repeats:2\nCall before refill");
            io.github.carlos_emr.carlos.prescript.util.RxUtil.normalizeCarriedQuantity(card, "1", "bottle");
            card.setSpecial(io.github.carlos_emr.carlos.prescript.util.RxUtil.trimSpecial(card));
            assertThat(card.getSpecial()).isEqualTo("Take as directed\nCall before refill");

            Drug saved = saveWithQuantity(quantity, Integer.toString(repeats), "SYNTHETIC DRUG");
            assertThat(saved.getSpecial()).isEqualTo("SYNTHETIC DRUG\nTake as directed\nCall before refill\nQty:" + expected + " Repeats:" + repeats);
            assertThat(saved.getRepeat()).isEqualTo(repeats);
        }

        @Test
        void shouldDiscardTheOldPackageSizeWhenTheProductChanges() throws Exception {
            card.setSpecial("SYNTHETIC DRUG\nUse as directed\nQty:1 bottle (120 mL) Repeats:2");
            io.github.carlos_emr.carlos.prescript.util.RxUtil.normalizeCarriedQuantity(card, "1", "bottle");
            card.setSpecial(io.github.carlos_emr.carlos.prescript.util.RxUtil.trimSpecial(card));
            Drug saved = saveWithQuantity("2 bottles", "0", "Other synthetic product");
            assertThat(saved.getSpecial()).isEqualTo("Other synthetic product\nUse as directed\nQty:2 bottles Repeats:0");
        }

        @Test
        void shouldKeepTheNoteAfterTheOldFooterAndIssueTheRenewalWithOneNewQuantity() throws Exception {
            card.setSpecial("SYNTHETIC DRUG\nTake as directed\nQty:1/2 bottle Repeats:2\nCall before refill");
            io.github.carlos_emr.carlos.prescript.util.RxUtil.normalizeCarriedQuantity(card, "1/2", "bottle");
            card.setSpecial(io.github.carlos_emr.carlos.prescript.util.RxUtil.trimSpecial(card));
            Drug saved = saveWithQuantity("1 bottle");
            assertThat(saved.getSpecial()).isEqualTo("SYNTHETIC DRUG\nTake as directed\nCall before refill\nQty:1 bottle Repeats:2");
        }

        @ParameterizedTest
        @ValueSource(strings = {" ", "\n", "\r\n"})
        @DisplayName("should replace a fractional dispensing footer when a renewed prescription's quantity changes")
        void shouldReplaceLegacyFractionalFooter_whenRenewedQuantityChanges(String separator) throws Exception {
            String directions = "Take as directed. Qty:1/2 tablet with food";
            card.setSpecial(directions + "\nQty:1/2 bottle" + separator + "Repeats:2");
            // Apply the normalization and trimming used when ReRx stages the source prescription.
            io.github.carlos_emr.carlos.prescript.util.RxUtil.normalizeCarriedQuantity(card, "1/2", "bottle");
            card.setSpecial(io.github.carlos_emr.carlos.prescript.util.RxUtil.trimSpecial(card));

            request.setParameter("drugName_1", "SYNTHETIC DRUG");
            request.setParameter("quantity_1", "1 bottle");
            request.setParameter("draftRevision_1", card.getDraftRevision());
            try (var _ = mockConstruction(RxPrescriptionData.class,
                    (mock, context) -> when(mock.saveScript(any(), any())).thenReturn("77"))) {
                assertThat(action.updateSaveAllDrugs()).isEqualTo("refresh");
            }

            var captured = org.mockito.ArgumentCaptor.forClass(Drug.class);
            verify(mockDrugDao).persist(captured.capture());
            Drug saved = captured.getValue();
            assertThat(saved.getQuantity()).isEqualTo("1");
            assertThat(saved.getUnitName()).isEqualTo("bottle");
            assertThat(saved.getSpecial()).contains(directions)
                    .doesNotContain("Qty:1/2 bottle")
                    .endsWith("Qty:1 bottle Repeats:2");
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', nullValues = "NULL", value = {
            "Qty | one bottle | NULL | Repeats",
            "Qty | 1 to 2 bottles | NULL | Repeats",
            "Mitte | 2.5 | weeks | Repeats",
            "Qty/Mitte | 1/2 | bottle | Repeats",
            "Qté/Mitte | 1/2 | flacon | Répétitions"
        })
        void shouldPersistOnlyNewDispenseAmount_whenRenewing(String label, String quantity, String unit, String repeats)
                throws Exception {
            card.setNosubs(true);
            String directions = "Take as directed. Qty:1/2 tablet with food";
            String amount = unit == null ? quantity : quantity + " " + unit;
            card.setSpecial("SYNTHETIC DRUG\n" + directions + "\r\n" + label + ":" + amount + "\r\n" + repeats + ":2 No Subs");
            io.github.carlos_emr.carlos.prescript.util.RxUtil.normalizeCarriedQuantity(card, quantity, unit);
            card.setSpecial(io.github.carlos_emr.carlos.prescript.util.RxUtil.trimSpecial(card));

            Drug saved = saveWithQuantity("2 bottles");

            assertThat(saved.getQuantity()).isEqualTo("2");
            assertThat(saved.getUnitName()).isEqualTo("bottles");
            assertThat(saved.getSpecial()).isEqualTo("SYNTHETIC DRUG\n" + directions + "\nQty:2 bottles Repeats:2");
        }

        @ParameterizedTest
        @CsvSource(nullValues = "NULL", value = {
            "7 days, 7, 7, D, true, 0, 2026-11-08",
            "7.0 days, 7, 7, D, false, 0, 2026-11-08",
            "0.5 months, 0.5, 15, D, true, 0, 2026-11-16",
            "1/2 month, 1/2, 15, D, false, 0, 2026-11-16",
            "1/2 month, 1/2, 15, D, false, 1, 2026-12-01",
            "0.5 days, 0.5, NULL, NULL, false, 0, 2026-11-02",
            "1.5 weeks, 1.5, NULL, NULL, true, 0, 2026-11-12",
            "1.5 weeks, 1.5, NULL, NULL, false, 1, 2026-11-22",
            "1/0 weeks, 1/0, NULL, NULL, false, 0, 2026-11-01",
            "1 month, 1, 1, M, false, 0, 2026-12-01"
        })
        void shouldSaveStructuredDurationFromMitteQuantity_whenUpdatingAnExistingCard(String typed, String quantity,
                String duration, String durationUnit, boolean calculateBeforeSave, int repeats, String endDate)
                throws Exception {
            card.setRxDate(java.sql.Date.valueOf("2026-11-01"));
            card.setRepeat(repeats);
            card.setDuration("30");
            card.setDurationUnit("D");
            card.setFrequencyCode("OD");
            card.setSpecial("Take as directed. Qty:1/2 tablet with food");
            if (calculateBeforeSave) {
                request.setParameter("action", "updateQty");
                request.setParameter("randomId", "1");
                request.setParameter("quantity", typed);
                assertThat(action.updateDrug()).isNull();
                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(card.getDuration()).isEqualTo(duration);
                assertThat(card.getDurationUnit()).isEqualTo(durationUnit);
            }

            Drug saved = saveWithQuantity(typed);

            assertThat(saved.getDuration()).isEqualTo(duration);
            assertThat(saved.getDurUnit()).isEqualTo(durationUnit);
            assertThat(saved.getEndDate()).isEqualTo(java.sql.Date.valueOf(endDate));
            assertThat(saved.getQuantity()).isEqualTo(quantity);
            assertThat(saved.getSpecial()).contains("Qty:1/2 tablet with food")
                    .endsWith("Mitte:" + quantity + " " + saved.getUnitName() + " Repeats:" + repeats);
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
            "Take 2/3 tab po daily | OD | D | 0.6666667 | 8 | 12 | true",
            "Take 2/3 tab po daily | OD | D | 0.6666667 | 10 | 15 | true",
            "Take 2/3 tab po daily | OD | D | 0.6666667 | 10 | 15 | false",
            "Take 2/3 tab po weekly | Q1Week | W | 0.6666667 | 10 | 15 | true",
            "Take 0.1 tab po daily | OD | D | 0.1 | 7.5 | 75 | true",
            "Take 0.1 tab po daily | OD | D | 0.1 | 7.49999999 | 74 | true",
            "Take 0.6666667 tab po daily | OD | D | 0.6666667 | 10 | 14 | true",
            "Take 2/3 tab po daily | OD | D | 1 | 10 | 10 | true",
            "Take as directed | OD | D | 0.6666667 | 2 | 3 | true"
        })
        void shouldSaveDurationFromWrittenDose_whenChangingQuantity(String directions, String frequency, String unit,
                float dose, String quantity, String duration, boolean calculateBeforeSave) throws Exception {
            card.setSpecial(directions);
            card.setFrequencyCode(frequency);
            if ("W".equals(unit)) {
                card.setDurationUnit(unit);
            }
            card.setDuration("30");
            card.setTakeMin(dose);
            card.setTakeMax(dose);
            if (calculateBeforeSave) {
                request.setParameter("action", "updateQty");
                request.setParameter("randomId", "1");
                request.setParameter("quantity", quantity);

                assertThat(action.updateDrug()).isNull();
                assertThat(response.getStatus()).isEqualTo(200);
                var json = new ObjectMapper().readTree(response.getContentAsString());
                assertThat(json.path("duration").asText()).isEqualTo(duration);
                assertThat(card.getSpecial()).isEqualTo(directions);
            }

            Drug saved = saveWithQuantity(quantity);

            assertThat(saved.getDuration()).isEqualTo(duration);
            assertThat(saved.getDurUnit()).isEqualTo(unit);
            assertThat(saved.getTakeMax()).isEqualTo(dose);
            assertThat(saved.getSpecial()).contains(directions);
        }

        @Test
        void shouldKeepPharmacyNoteBeforeDispenseFooter_whenSavingCustomPrescription() throws Exception {
            card.setGCN_SEQNO("0");
            card.setCustomName("SYNTHETIC DRUG");
            card.setSpecial("Take one tablet daily");
            card.setSpecialInstruction("Supply blister pack");

            Drug saved = saveWithQuantity("7.0 days");

            assertThat(saved.getCustomName()).isEqualTo("SYNTHETIC DRUG");
            assertThat(saved.getSpecial()).isEqualTo(
                    "SYNTHETIC DRUG\nTake one tablet daily\nSupply blister pack\nMitte:7 days Repeats:2");
        }

        @ParameterizedTest
        @CsvSource(nullValues = "absent", value = {
            "true, absent, false", "true, nUlL, false", "true, whitespace, false", "true, Supply blister pack, true",
            "false, absent, false", "false, nUlL, false", "false, whitespace, false", "false, Supply blister pack, true"
        })
        void shouldAppendOnlyRecordedPharmacyInstructions_whenSavingNotesAndDrugs(boolean note, String instruction,
                                                                                  boolean append) throws Exception {
            card.setGCN_SEQNO("0");
            card.setCustomName("SYNTHETIC DRUG");
            card.setCustomNote(note);
            card.setSpecial("Take daily");
            card.setSpecialInstruction("whitespace".equals(instruction) ? "\u2003" : instruction);
            String expected = "SYNTHETIC DRUG\nTake daily";
            if (append) expected += "\n" + instruction;
            if (!note) expected += "\nMitte:7 days Repeats:2";

            assertThat(saveWithQuantity("7 days").getSpecial()).isEqualTo(expected);
        }

        @ParameterizedTest
        @CsvSource({"2.5, true, 7", "one bottle, true, 7", "one bottle, false,"})
        void shouldKeepOnlyAnApplicableDuration_whenQuantityCannotDeriveIt(String quantity, boolean explicitDuration, String expected) throws Exception {
            card.setDuration("7");
            card.setDurationUnit("D");
            card.setDurationSpecifiedByUser(explicitDuration);
            card.setFrequencyCode("OD");
            request.setParameter("action", "updateQty");
            request.setParameter("randomId", "1");
            request.setParameter("quantity", quantity);

            assertThat(action.updateDrug()).isNull();

            assertThat(card.getQuantity()).isEqualTo(quantity);
            assertThat(card.getDuration()).isEqualTo(expected);
        }

        @ParameterizedTest
        @CsvSource({
            "W, 10, 10, 1, W, 2026-01-08",
            "W, 10, 20, 1, W, 2026-01-08",
            "M, 45, 45, 1, M, 2026-01-31",
            "M, 45, 60, 1, M, 2026-01-31",
            "W, 7, 14, 14, D, 2026-01-15",
            "M, 30, 60, 60, D, 2026-03-02"
        })
        void shouldKeepRecordedCourseUnlessOriginalSupplyExactlyCoveredIt_whenSavingRenewal(
                String unit, String original, String submitted, String duration, String savedUnit, String endDate)
                throws Exception {
            stageRecordedMedication(original, null);
            card.setDrugForm("TABLET");
            card.setTakeMin(1);
            card.setTakeMax(1);
            card.setFrequencyCode("OD");
            card.setDuration("1");
            card.setDurationUnit(unit);
            card.setRepeat(0);
            card.setSpecial("SYNTHETIC DRUG\nTake one tablet daily\nQty:" + original + " Repeats:0");
            card = new RxPrescriptionData().newPrescription("999998", DEMOGRAPHIC_NO, card);
            card.setRandomId(1);
            card.setRxDate(java.sql.Date.valueOf("2026-01-01"));
            RxUtil.normalizeCarriedQuantity(card, card.getQuantity(), card.getUnitName());
            card.setSpecial(RxUtil.trimSpecial(card));
            bean.setStashItem(0, card);

            Drug saved = saveWithQuantity(submitted);

            assertThat(saved.getQuantity()).isEqualTo(submitted);
            assertThat(saved.getDuration()).isEqualTo(duration);
            assertThat(saved.getDurUnit()).isEqualTo(savedUnit);
            assertThat(saved.getEndDate()).isEqualTo(java.sql.Date.valueOf(endDate));
        }

        @ParameterizedTest
        @CsvSource({"0, 2026-11-08", "1, 2026-11-15"})
        void shouldSaveWrittenCourse_whenDispenseSupplyIsLonger(int repeats, String endDate) throws Exception {
            card.setRepeat(repeats);
            card.setRxDate(java.sql.Date.valueOf("2026-11-01"));
            request.setParameter("randomId", "1");
            request.setParameter("action", "updateQty");
            request.setParameter("quantity", "30 days");
            assertThat(action.updateDrug()).isNull();
            var session = request.getSession();
            request = new MockHttpServletRequest("POST", "/rx/WriteScript");
            request.setSession(session);
            request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            request.setParameter("randomId", "1");
            request.setParameter("draftRevision", card.getDraftRevision());
            request.setParameter("calculationSequence", "2");
            request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
            request.setParameter("action", "parseInstructions");
            request.setParameter("instruction", "Take 1 tablet daily for 7 days");
            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            action = newController(RxWriteScriptController.class, mockSignatureStampService);
            assertThat(action.updateDrug()).isNull();
            assertThat(card.getDuration()).isEqualTo("7");
            assertThat(card.isDurationSpecifiedByUser()).isTrue();
            // The server retains the edited dispensing amount when the instructions supply only the course.
            assertThat(card.getDispenseQuantityText()).isEqualTo("30 days");

            Drug saved = saveWithQuantity("30 days");

            assertThat(saved.getDuration()).isEqualTo("7");
            assertThat(saved.getDurUnit()).isEqualTo("D");
            assertThat(saved.getEndDate()).isEqualTo(java.sql.Date.valueOf(endDate));
            assertThat(saved.getSpecial()).contains("for 7 days", "Mitte:30 days");
        }

        @ParameterizedTest
        @CsvSource({"duration_1, 3, 3, D", "durationUnit_1, W, 7, W", "duration_1, 7, 30, D",
                "durationUnit_1, D, 30, D", "duration_1, '', 30, D", "durationUnit_1, '', 30, D",
                "duration_1, null, 30, D", "durationUnit_1, null, 30, D"})
        void shouldRespectManualCourse_whenAnInlineFieldChanges(String field, String value, String duration, String unit)
                throws Exception {
            card.setDuration("7");
            card.setDurationUnit("D");
            request.setParameter("elementId", field);
            request.setParameter("propertyValue", value);
            action.updateProperty();

            Drug saved = saveWithQuantity("30 days");
            assertThat(saved.getDuration()).isEqualTo(duration);
            assertThat(saved.getDurUnit()).isEqualTo(unit);
        }

        @ParameterizedTest
        @ValueSource(strings = {"current", "old revision", "old calculation", "issued prefix", "edited prefix"})
        void shouldAcceptOnlyAnAcknowledgedLimitedUseAppend_afterSaveAndPrint(String edit) throws Exception {
            String directions = "1 tab PO OD";
            String oldRevision = card.getDraftRevision();
            Drug issued = saveWithQuantity("30", "2", "SYNTHETIC DRUG", directions);
            String issuedText = issued.getSpecial();
            assertThat(issuedText).contains("SYNTHETIC DRUG", directions, "Qty:30", "Repeats:2");
            assertThat(card.getSpecial()).isEqualTo(issuedText);
            assertThat(card.editableDirections()).isEqualTo(directions);
            var revisions = (java.util.Map<?, ?>) request.getAttribute("draftRevisions");
            String acknowledged = (String) revisions.get("1");
            assertThat(acknowledged).isEqualTo(card.getDraftRevision()).isNotEqualTo(oldRevision);
            assertThat(card.getCalculationSequence()).isZero();

            String prefix = switch (edit) {
                case "issued prefix" -> issuedText;
                case "edited prefix" -> "2 tab PO OD";
                default -> directions;
            };
            request.setParameter("draftRevision", "old revision".equals(edit) ? oldRevision : acknowledged);
            request.setParameter("calculationAck", "old calculation".equals(edit) ? "1" : "0");
            request.setParameter("elementId", "instructions_1");
            request.setParameter("propertyValue", prefix + " LU Code: 123");

            if ("current".equals(edit)) {
                assertThat(action.updateProperty()).isNull();
                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(card.getSpecial()).isEqualTo(directions + " LU Code: 123");
                assertThat(card.editableDirections()).isEqualTo(card.getSpecial());
                assertThat(card.getCalculationSequence()).isEqualTo(1);
            } else {
                assertThat(action.updateProperty()).isEqualTo(RxWriteScriptController.NONE);
                assertThat(response.getStatus()).isEqualTo(409);
                assertThat(card.getSpecial()).isEqualTo(issuedText);
                assertThat(card.getCalculationSequence()).isZero();
            }
            assertThat(issued.getSpecial()).isEqualTo(issuedText);
            assertThat(card.getQuantity()).isEqualTo("30");
            assertThat(card.getRepeat()).isEqualTo(2);
        }

        @ParameterizedTest
        @ValueSource(strings = {"\nLU Code: 123", "\r\nLU Code: 123LU Code: 456", " LU Code: 123"})
        void shouldCarryLimitedUseCodeOnce_whenChangingQuantityOnRenewal(String codes) throws Exception {
            card.setNosubs(true);
            String directions = "Take one tablet daily";
            card.setSpecial("SYNTHETIC DRUG\n" + directions + "\r\nQty/Mitte:30 tablets\r\nRepeats:2 No Subs" + codes);
            card.setQuantity("30");
            card.setUnitName("tablets");
            card.setSpecial(io.github.carlos_emr.carlos.prescript.util.RxUtil.trimSpecial(card));

            Drug saved = saveWithQuantity("10 tablets");
            assertThat(saved.getSpecial()).isEqualTo("SYNTHETIC DRUG\n" + directions + "\n" + codes.strip()
                    + "\nQty:10 tablets Repeats:" + saved.getRepeat());
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "Take 1 tablet QHS for 7 days. BP checks 4 times daily. | 7 | QHS | 7 | D | 2026-04-08",
                "Take 1 tablet QHS for 7 days. Take your blood pressure twice daily. | 7 | QHS | 7 | D | 2026-04-08",
                "Take 1 tablet BID x 7 days. Blood pressure checks twice weekly. | 14 | BID | 7 | D | 2026-04-08",
                "Take 1 tablet BID x 7 days. INR twice weekly. | 14 | BID | 7 | D | 2026-04-08",
                "Take 1 tablet BID x 7 days with BP monitoring twice weekly | 14 | BID | 7 | D | 2026-04-08",
                "Take 1 tablet BID x 7 days with glucose checks 4 times daily | 14 | BID | 7 | D | 2026-04-08",
                "1 test strip, check glucose BID x 7 days | 14 | BID | 7 | D | 2026-04-08",
                "1 strip to test blood sugar twice daily x 30 days | 60 | BID | 30 | D | 2026-05-01",
                "1 strip to check glucose BID for 30 days | 60 | BID | 30 | D | 2026-05-01",
                "Use 1 test strip to check fasting blood glucose daily for 30 days | 30 | OD | 30 | D | 2026-05-01",
                "Use 1 test strip to check your blood glucose twice daily x 7 days | 14 | BID | 7 | D | 2026-04-08",
                "Take 1 tablet for high blood pressure twice daily for 7 days | 14 | BID | 7 | D | 2026-04-08",
                "Take 1 tablet to control high blood pressure twice daily for 7 days | 14 | BID | 7 | D | 2026-04-08",
                "Take 1 tablet to lower your blood pressure twice daily for 7 days | 14 | BID | 7 | D | 2026-04-08",
                "Take 1 tablet twice daily for 7 days. Check glucose daily. Do not skip meals. | 14 | BID | 7 | D | 2026-04-08",
                "Take 1 tablet daily for 7 days. Call if bleeding. PT and INR 2.0-3.0 twice weekly. | 7 | OD | 7 | D | 2026-04-08",
                "Use 1 test strip to check postprandial blood glucose twice daily for 7 days | 14 | BID | 7 | D | 2026-04-08",
                "Use 1 test strip to check your fasting capillary blood glucose daily for 30 days | 30 | OD | 30 | D | 2026-05-01",
                "Take 1 tablet twice  daily for 30 days | 60 | BID | 30 | D | 2026-05-01",
                "Take 1 tablet twice daily for 1.5 weeks | 21 | BID | 1.5 | W | 2026-04-12",
                "Take 1 tablet twice weekly for 4 weeks | 8 | twice weekly | 4 | W | 2026-04-29",
                "Take 1 tablet PO 3 times a week for 4 weeks | 12 | 3 times weekly | 4 | W | 2026-04-29",
                "Take 1 tablet 5 times daily for 10 days | 50 | 5 times daily | 10 | D | 2026-04-11"
        })
        void shouldCarryTheWholeWrittenScheduleThroughCalculationAndIssue(String directions, String units,
                String frequency, String duration, String period, String end) throws Exception {
            card.setRxDate(java.sql.Date.valueOf("2026-04-01"));
            card.setRepeat(0);
            request.setParameter("randomId", "1");
            request.setParameter("action", "parseInstructions");
            request.setParameter("instruction", directions);
            request.setParameter("calculationSequence", "1");
            assertThat(action.updateDrug()).isNull();
            var result = new ObjectMapper().readTree(response.getContentAsString());
            assertThat(result.path("calQuantity").asText()).isEqualTo(units);
            assertThat(result.path("frequency").asText()).isEqualTo(frequency);
            assertThat(result.path("duration").asText()).isEqualTo(duration);
            assertThat(result.path("durationUnit").asText()).isEqualTo(period);
            assertThat(card.getSpecial()).isEqualTo(directions);
            assertThat(card.getQuantity()).isEqualTo(units);
            assertThat(card.getFrequencyCode()).isEqualTo(frequency);

            Drug saved = saveWithQuantity(card.getQuantity());

            assertThat(saved.getQuantity()).isEqualTo(units);
            assertThat(saved.getFreqCode()).isEqualTo(frequency);
            assertThat(saved.getDuration()).isEqualTo(duration);
            assertThat(saved.getDurUnit()).isEqualTo(period);
            assertThat(saved.getEndDate()).isEqualTo(java.sql.Date.valueOf(end));
            assertThat(saved.getSpecial()).contains(directions, "Qty:" + units + " Repeats:0");
        }

        @Test
        void shouldKeepCatalogueIdentity_whenSubmittingItsSelectedDisplayName() throws Exception {
            card.setDrugPrescribed("Metformin 500 mg");
            card.setDosage("500 mg");
            card.setDrugForm("TABLET");
            calculate("parseInstructions", "instruction", MASS_DIRECTIONS);

            Drug saved = saveWithQuantity("28", "0", "Metformin 500 mg");

            assertThat(saved.getBrandName()).isEqualTo("Metformin 500 mg");
            assertThat(saved.getQuantity()).isEqualTo("28");
            assertThat(saved.getTakeMax()).isEqualTo(2f);
        }

        @Test
        void shouldDeriveDurationFromMitteAndMultiStepQuantity_onParseAndUpdateQty() throws Exception {
            var mitte = calculate("parseInstructions", "instruction", "Take 1 tablet BID. Mitte 60.");
            assertThat(mitte.path("calQuantity").asText()).isEqualTo("60");
            assertThat(mitte.path("duration").asText()).isEqualTo("30");
            assertThat(mitte.path("durationUnit").asText()).isEqualTo("D");

            var openTail = calculate("parseInstructions", "instruction", "Take 1 tablet daily x 7 days then 1 tablet BID");
            assertThat(openTail.path("calQuantity").asText()).isEmpty();
            var derived = calculate("updateQty", "quantity", "21");
            assertThat(derived.path("duration").asText()).isEqualTo("14");
            assertThat(derived.path("durationUnit").asText()).isEqualTo("D");
        }

        @Test
        void shouldMatchBrandNameWithNewlineAndClearProductChangedFlagAfterSave() throws Exception {
            card.setBrandName("Metformin\n500 mg");
            card.setDosage("500 mg");
            card.setDrugForm("TABLET");
            calculate("parseInstructions", "instruction", MASS_DIRECTIONS);

            // An HTML text input strips line breaks when echoing the stored brand name.
            Drug saved = saveWithQuantity("28", "0", "Metformin500 mg");

            assertThat(saved.getBrandName()).isEqualTo("Metformin\n500 mg");
            assertThat(card.hasChangedProduct()).isFalse();
        }

        @Test
        void shouldWithholdQuantityWithoutThrowing_whenProductStrengthIsZero() throws Exception {
            card.suggestDefaultQuantity("30");
            card.setBrandName("SYNTHETIC SUSPENSION");
            card.setDosage("0 mg/5 mL");
            card.setDrugForm("ORAL SUSPENSION");

            var parsed = calculate("parseInstructions", "instruction", "Take 250 mg BID x 5 days");

            assertThat(parsed.path("calQuantity").asText()).isEmpty();
            assertThat(parsed.path("clearCalculatedQuantity").asBoolean()).isTrue();
            assertThat(parsed.path("quantityNotice").asText()).isNotEmpty();
        }

        @Test
        void shouldDefaultBlankDurationUnitToDaysAndReturnQuantityNotice_whenInlineDurationChanges() throws Exception {
            card.setDuration("");
            card.setDurationUnit("");
            request.setParameter("elementId", "duration_1");
            request.setParameter("propertyValue", "14");
            request.setParameter("durationUnit", "");

            assertThat(action.updateProperty()).isNull();
            assertThat(response.getStatus()).isEqualTo(200);
            var json = new ObjectMapper().readTree(response.getContentAsString());
            assertThat(card.getDuration()).isEqualTo("14");
            assertThat(json.path("durationUnit").asText()).isEqualTo("D");
            assertThat(json.path("quantityNotice").asText()).isNotEmpty();
            assertThat(card.getDurationUnit()).isEqualTo("D");
        }

        @Test
        void shouldNotMultiplyEndDateByRefills_whenCourseLengthAlreadyCoversAllFills() throws Exception {
            card.setRxDate(java.sql.Date.valueOf("2026-11-01"));
            card.setRepeat(2);
            calculate("parseInstructions", "instruction", "Take 1 tablet daily for 90 days");

            Drug saved = saveWithQuantity("30", "2", "SYNTHETIC DRUG");

            assertThat(saved.getDuration()).isEqualTo("90");
            assertThat(saved.getEndDate()).isEqualTo(java.sql.Date.valueOf("2027-01-30"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"echo", "directions", "package", "quantity", "repeats", "pharmacy"})
        void shouldExemptOnlyUnchangedRenewal_whenSavingAgainAfterSaveAndPrint(String edit) throws Exception {
            String directions = "1 drop OD x 7 days";
            card.markIssuedRenewal();
            card.setSpecial(directions);
            card.setSpecialInstruction("Deliver on Monday");
            card.setQuantity("1");
            card.setUnitName("bottle");
            card.setRepeat(0);
            request.setParameter("drugName_1", card.getPrescribingName());
            request.setParameter("instructions_1", directions);
            request.setParameter("quantity_1", "1 bottle");
            request.setParameter("repeats_1", "0");
            request.setParameter("draftRevision_1", card.getDraftRevision());
            request.setParameter("calculationAck_1", "0");

            try (var _ = mockConstruction(RxPrescriptionData.class,
                    (mock, context) -> when(mock.saveScript(any(), any())).thenReturn("77"))) {
                assertThat(action.updateSaveAllDrugs()).isEqualTo("refresh");
                String issued = card.getSpecial();
                assertThat(issued).isEqualTo("SYNTHETIC DRUG\n" + directions + "\nDeliver on Monday\nQty:1 bottle Repeats:0");

                // Edit Rx updates the revision and acknowledgement, leaving the raw directions in the textarea.
                request.setParameter("draftRevision_1", card.getDraftRevision());
                when(mockDrugDao.find(501)).thenReturn(row(501, false));
                when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(501), eq(DEMOGRAPHIC_NO),
                        eq(Drug.REPRESCRIBED), any())).thenReturn(true);
                switch (edit) {
                    case "directions" -> request.setParameter("instructions_1", "1 drop OD x 14 days");
                    case "package" -> request.setParameter("instructions_1", directions + "\nQty:1 bottle (30 mL) Repeats:0");
                    case "quantity" -> request.setParameter("quantity_1", "2 bottles");
                    case "repeats" -> request.setParameter("repeats_1", "1");
                    case "pharmacy" -> request.setParameter("specialInstruction_1", "Deliver on Tuesday");
                }

                if ("echo".equals(edit)) {
                    assertThat(action.updateSaveAllDrugs()).isEqualTo("refresh");
                    assertThat(card.getDrugId()).isEqualTo(502);
                } else {
                    assertThat(action.updateSaveAllDrugs()).isEqualTo(RxWriteScriptController.NONE);
                    assertThat(response.getStatus()).isEqualTo(400);
                    assertThat(response.getContentAsString()).contains("AMBIGUOUS_RX_DIRECTIONS");
                    assertThat(card.getDrugId()).isEqualTo(501);
                }
                assertThat(card.getSpecial()).isEqualTo(issued);
            }
        }

        @Test
        void shouldAllowUnchangedCarriedEyeRenewal_whileEnforcingInstitutionPolicyOnEditedCards() throws Exception {
            // S19: an unchanged renewal carrying historical "OD" eye wording must still save without 400.
            stageRecordedMedication("14", null);
            card.setSpecial("1 drop OD x 7 days");
            assertThat(card.hasCarriedDirections()).isTrue();
            assertThat(card.getCalculationSequence()).isZero();
            request.setParameter("instructions_1", "1 drop OD x 7 days");
            saveStagedQuantity("14");
            assertThat(card.getSpecial()).contains("1 drop OD x 7 days");

            // D9a: server-side save enforces configured institutional instruction policy on edited cards.
            var props = io.github.carlos_emr.CarlosProperties.getInstance();
            String previous = props.getProperty("prescript.policy");
            props.setProperty("prescript.policy", "stjoes");
            try {
                card.setSpecial("Take 1 tab QD x 7 days");
                calculate("parseInstructions", "instruction", "Take 1 tab QD x 7 days");
                response = new MockHttpServletResponse();
                servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
                request.setParameter("draftRevision_1", card.getDraftRevision());
                request.setParameter("drugName_1", "SYNTHETIC DRUG");
                request.setParameter("instructions_1", "Take 1 tab QD x 7 days");
                request.setParameter("quantity_1", "7");
                request.setParameter("calculationAck_1", String.valueOf(card.getCalculationSequence()));
                action = spy(newController(RxWriteScriptController.class, mockSignatureStampService));

                assertThat(action.updateSaveAllDrugs()).isEqualTo(RxWriteScriptController.NONE);
                assertThat(response.getStatus()).isEqualTo(400);
                assertThat(response.getContentAsString()).contains("AMBIGUOUS_RX_DIRECTIONS");
            } finally {
                if (previous == null) props.remove("prescript.policy");
                else props.setProperty("prescript.policy", previous);
            }
        }

        @Test
        void shouldLeaveQuantityBlank_whenCustomNoteContainsDispenseWording() throws Exception {
            card.setCustomNote(true);
            card.setCustomName("Patient note");
            card.setBrandName(null);
            card.setSpecial("Take 1 tab BID x 15 days. Dispense 30 tabs");

            Drug saved = saveWithQuantity("", "0", "Patient note");

            assertThat(saved.getQuantity()).isNull();
            assertThat(saved.getSpecial()).contains("Dispense 30 tabs").doesNotContain("Qty:0");
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldIssueTheNewDoseAndQuantity_whenChangingProductWithoutRetypingDirections(boolean catalogue)
                throws Exception {
            String next = "Metformin 1000 mg";
            if (catalogue) {
                card.setDrugPrescribed("Metformin 500 mg");
                card.setDosage("500 mg");
                card.setDrugForm("TABLET");
                calculate("parseInstructions", "instruction", MASS_DIRECTIONS);
                assertThat(card.getQuantity()).isEqualTo("28");
                request.setParameter("calculationAck", "1");
                request.setParameter("customDrugName", next);
                assertThat(action.normalDrugSetCustom()).isEqualTo("newRx");
                assertThat(card.getDrugPrescribed()).isNull();
            } else {
                calculateCustomStrength();
                var renamed = renameCustom(next);
                assertThat(renamed.path("takeMin").asDouble()).isEqualTo(1);
                assertThat(renamed.path("takeMax").asDouble()).isEqualTo(1);
                assertThat(renamed.path("calQuantity").asText()).isEqualTo("14");
                assertThat(renamed.path("calculationSequence").asInt()).isEqualTo(2);
                assertThat(renameCustom(next).path("calculationSequence").asInt()).isEqualTo(2);
            }
            assertThat(card.getSpecial()).isEqualTo(MASS_DIRECTIONS);
            assertThat(card.getCalculationSequence()).isEqualTo(2);
            assertThat(card.getTakeMax()).isEqualTo(1f);
            assertThat(card.getQuantity()).isEqualTo("14");

            Drug saved = saveWithQuantity("14", "0", next);

            assertThat(saved.getTakeMin()).isEqualTo(1f);
            assertThat(saved.getTakeMax()).isEqualTo(1f);
            assertThat(saved.getQuantity()).isEqualTo("14");
            assertThat(saved.getSpecial()).isEqualTo(next + "\n" + MASS_DIRECTIONS + "\nQty:14 Repeats:0");
        }

        private Drug saveWithQuantity(String quantity) throws Exception {
            return saveWithQuantity(quantity, null, "SYNTHETIC DRUG");
        }

        private Drug saveWithQuantity(String quantity, String repeats, String product) throws Exception {
            return saveWithQuantity(quantity, repeats, product, null);
        }

        private Drug saveWithQuantity(String quantity, String repeats, String product, String directions) throws Exception {
            var session = request.getSession();
            request = new MockHttpServletRequest("POST", "/rx/WriteScript");
            request.setSession(session);
            request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            request.setParameter("calculationAck_1", String.valueOf(card.getCalculationSequence()));
            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            action = newController(RxWriteScriptController.class, mockSignatureStampService);
            request.setParameter("drugName_1", product);
            if (directions != null) request.setParameter("instructions_1", directions);
            request.setParameter("quantity_1", quantity);
            if (repeats != null) request.setParameter("repeats_1", repeats);
            request.setParameter("draftRevision_1", card.getDraftRevision());
            try (var _ = mockConstruction(RxPrescriptionData.class,
                    (mock, context) -> when(mock.saveScript(any(), any())).thenReturn("77"))) {
                assertThat(action.updateSaveAllDrugs()).isEqualTo("refresh");
            }
            var captured = org.mockito.ArgumentCaptor.forClass(Drug.class);
            verify(mockDrugDao).persist(captured.capture());
            return captured.getValue();
        }

        @ParameterizedTest
        @CsvSource({"drug,false", "drug,true", "date,false", "date,true", "reason,false", "reason,true", "archive,true"})
        @DisplayName("should restore every new card and renewal source after a confirmed rollback")
        void shouldRestoreUnsavedBatch_whenLaterWriteFails(String failure, boolean renewal) {
            RxPrescriptionData.Prescription second = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
            second.setRandomId(2);
            second.setBrandName("SECOND SYNTHETIC DRUG");
            second.setSpecial("1 tab PO OD");
            bean.getStashList().add(second);
            if (renewal) {
                card.setDrugReferenceId(55);
                bean.addReRxDrugIdList("55");
                when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(55), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), any())).thenReturn(true);
            }
            bean.addRandomIdDrugIdPair(99, 999);
            String firstRevision = card.getDraftRevision();
            String secondRevision = second.getDraftRevision();
            if ("drug".equals(failure)) {
                doAnswer(invocation -> {
                    Drug saved = invocation.getArgument(0);
                    if ("SECOND SYNTHETIC DRUG".equals(saved.getBrandName())) {
                        throw new IllegalStateException("Synthetic second medication failure");
                    }
                    saved.setId(nextDrugIds.removeFirst());
                    return null;
                }).when(mockDrugDao).persist(any(Drug.class));
            } else if ("date".equals(failure)) {
                second.setWrittenDateFormat("yyyy");
                doThrow(new IllegalStateException("Synthetic date failure"))
                        .when(mockPartialDateDao).setPartialDate(anyInt(), anyInt(), anyInt(), anyString());
            } else if ("reason".equals(failure)) {
                second.setDrugReasonCodeSystem("icd9");
                second.setDrugReasonCode("401");
                registerMock(io.github.carlos_emr.carlos.commn.dao.DrugReasonDao.class,
                        mock(io.github.carlos_emr.carlos.commn.dao.DrugReasonDao.class));
            } else {
                when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(55), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), any())).thenReturn(false);
            }

            try (var _ = mockConstruction(io.github.carlos_emr.carlos.managers.CodingSystemManager.class,
                    (mock, context) -> when(mock.isCodeAvailable(anyString(), anyString())).thenReturn(true))) {
                assertThatThrownBy(this::save).isInstanceOf(RxStashSaveService.PrescriptionSaveException.class);
            }

            assertThat(card.getDrugId()).isZero();
            assertThat(second.getDrugId()).isZero();
            assertThat(card.getScript_no()).isNull();
            assertThat(second.getScript_no()).isNull();
            assertThat(card.getDraftRevision()).isEqualTo(firstRevision);
            assertThat(second.getDraftRevision()).isEqualTo(secondRevision);
            assertThat(bean.getRandomIdDrugIdPair()).containsOnly(org.assertj.core.api.Assertions.entry(99L, 999));
            assertThat(bean.getReRxDrugIdList()).containsExactlyElementsOf(renewal ? List.of("55") : List.of());
            assertThat(request.getAttribute("scriptId")).isNull();
            logActionMock.verifyNoInteractions();

            // Once the fault is removed, these same unsaved cards can commit once.
            reset(mockDrugDao, mockPartialDateDao);
            persistAssignsIds();
            if (renewal) {
                when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(55), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), any())).thenReturn(true);
            }
            if ("reason".equals(failure)) {
                var reasons = mock(io.github.carlos_emr.carlos.commn.dao.DrugReasonDao.class);
                when(reasons.addNewDrugReason(any())).thenReturn(true);
                registerMock(io.github.carlos_emr.carlos.commn.dao.DrugReasonDao.class, reasons);
            }
            try (var _ = mockConstruction(io.github.carlos_emr.carlos.managers.CodingSystemManager.class,
                    (mock, context) -> when(mock.isCodeAvailable(anyString(), anyString())).thenReturn(true))) {
                assertThat(save()).isEqualTo("77");
            }
            assertThat(card.getDrugId()).isPositive();
            assertThat(second.getDrugId()).isPositive().isNotEqualTo(card.getDrugId());
            assertThat(bean.getReRxDrugIdList()).isEmpty();
            assertThat(card.getDraftRevision()).isNotEqualTo(firstRevision);
            assertThat(second.getDraftRevision()).isNotEqualTo(secondRevision);
        }

        @Test
        void shouldWriteAuthoritativeAuditsBeforeCommit_whenNewRenewalBatchSaved() {
            card.setDrugReferenceId(55);
            bean.addReRxDrugIdList("55");
            when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(55), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), any())).thenReturn(true);
            card.setDrugReasonCodeSystem("icd9");
            card.setDrugReasonCode("401");
            var reasons = mock(io.github.carlos_emr.carlos.commn.dao.DrugReasonDao.class);
            when(reasons.addNewDrugReason(any())).thenReturn(true);
            registerMock(io.github.carlos_emr.carlos.commn.dao.DrugReasonDao.class, reasons);
            var committed = new java.util.concurrent.atomic.AtomicBoolean();
            registerMock(org.springframework.transaction.PlatformTransactionManager.class, new NoDatabaseTransactions() {
                @Override
                protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) {
                    committed.set(true);
                    logActionMock.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.ADD), eq(LogConst.CON_PRESCRIPTION),
                            eq("77"), any(), any(), any()));
                }
            });

            try (var _ = mockConstruction(io.github.carlos_emr.carlos.managers.CodingSystemManager.class,
                    (mock, context) -> when(mock.isCodeAvailable(anyString(), anyString())).thenReturn(true))) {
                assertThat(save()).isEqualTo("77");
            }

            assertThat(committed).isTrue();
            var written = org.mockito.Mockito.inOrder(mockDrugDao, reasons);
            written.verify(mockDrugDao).copyVersionDetails(55, card.getDrugId(), false, false);
            written.verify(reasons).addNewDrugReason(org.mockito.ArgumentMatchers.argThat(reason ->
                    reason.getDrugId().equals(card.getDrugId()) && "401".equals(reason.getCode())));
            logActionMock.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.ADD), eq(LogConst.CON_PRESCRIPTION),
                    eq("77"), any(), any(), any()));
            logActionMock.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.ADD), eq(LogConst.CON_DRUGREASON),
                    any(), any(), any(), any()));
            logActionMock.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.REPRESCRIBE), eq(LogConst.CON_MEDICATION),
                    eq("drugid=55"), any(), any(), any()));
            logActionMock.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.DISCONTINUE), eq(LogConst.CON_MEDICATION),
                    eq("drugid=55"), any(), any(), any()));
        }

        @Test
        @DisplayName("should audit a saved script by its ids, never by the drug or instruction text")
        void shouldAuditScriptByIdsWithoutClinicalText_whenRenewalBatchSaved() {
            card.setDrugReferenceId(55);
            bean.addReRxDrugIdList("55");
            when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(55), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), any())).thenReturn(true);
            card.setDrugReasonCodeSystem("icd9");
            card.setDrugReasonCode("401");
            var reasons = mock(io.github.carlos_emr.carlos.commn.dao.DrugReasonDao.class);
            when(reasons.addNewDrugReason(any())).thenReturn(true);
            registerMock(io.github.carlos_emr.carlos.commn.dao.DrugReasonDao.class, reasons);

            try (var _ = mockConstruction(io.github.carlos_emr.carlos.managers.CodingSystemManager.class,
                    (mock, context) -> when(mock.isCodeAvailable(anyString(), anyString())).thenReturn(true))) {
                assertThat(save()).isEqualTo("77");
            }

            String patient = String.valueOf(DEMOGRAPHIC_NO);
            // The script row lists the medication rows it wrote; each companion row names the script.
            logActionMock.verify(() -> LogAction.addLogStrict(eq("999998"), eq(LogConst.ADD), eq(LogConst.CON_PRESCRIPTION),
                    eq("77"), any(), eq(patient), eq("drugIds=501")));
            logActionMock.verify(() -> LogAction.addLogStrict(eq("999998"), eq(LogConst.REPRESCRIBE), eq(LogConst.CON_MEDICATION),
                    eq("drugid=55"), any(), eq(patient), eq("scriptNo=77")));
            logActionMock.verify(() -> LogAction.addLogStrict(eq("-1"), eq(LogConst.DISCONTINUE), eq(LogConst.CON_MEDICATION),
                    eq("drugid=55"), any(), eq(patient), eq("scriptNo=77")));
            // The reason row names the medication row; its diagnostic code and comment are clinical.
            logActionMock.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.ADD), eq(LogConst.CON_DRUGREASON),
                    any(), any(), eq(patient), eq("drugId=501")));
            logActionMock.verify(() -> LogAction.addLogStrict(any(String.class), any(), any(), any(), any(), any(),
                    org.mockito.ArgumentMatchers.argThat((String data) -> data != null
                            && (data.contains("SYNTHETIC") || data.contains("tab PO") || data.contains("401")))), never());
        }

        @Test
        @DisplayName("should name the script, not the drug text, on the row of a superseded earlier save")
        void shouldAuditSupersededRowByScript_whenCardIsSavedAgain() {
            save();
            when(mockDrugDao.find(501)).thenReturn(row(501, false));
            when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(501), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), any())).thenReturn(true);
            card.setSpecial("1 tab PO BID x 14 days");

            save();

            verify(mockDrugDao).copyVersionDetails(501, 502, false, false);
            logActionMock.verify(() -> LogAction.addLogStrict(eq("999998"), eq(LogConst.REPRESCRIBE), eq(LogConst.CON_MEDICATION),
                    eq("drugid=501"), any(), eq(String.valueOf(DEMOGRAPHIC_NO)), eq("scriptNo=77")));
            logActionMock.verify(() -> LogAction.addLogStrict(eq("999998"), eq(LogConst.ADD), eq(LogConst.CON_PRESCRIPTION),
                    eq("77"), any(), eq(String.valueOf(DEMOGRAPHIC_NO)), eq("drugIds=502")));
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        void shouldKeepNewBatchConsumed_whenCommitOutcomeIsUnknown(boolean translatedJdbcFailure) {
            String revision = card.getDraftRevision();
            registerMock(org.springframework.transaction.PlatformTransactionManager.class, new NoDatabaseTransactions() {
                @Override
                protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) {
                    if (translatedJdbcFailure) {
                        throw new org.springframework.dao.DataAccessResourceFailureException("Synthetic lost commit acknowledgement");
                    }
                    throw new org.springframework.transaction.TransactionSystemException("Synthetic uncertain commit");
                }
            });

            assertThatThrownBy(this::save).isInstanceOf(RxStashSaveService.PrescriptionSaveException.class);

            assertThat(card.getDrugId()).isEqualTo(501);
            assertThat(card.getDraftRevision()).isNotEqualTo(revision);
            assertThat(bean.getRandomIdDrugIdPair()).containsEntry(card.getRandomId(), 501);
            assertThat(request.getAttribute("scriptId")).isNull();
            assertThat(request.getAttribute("RX_SAVE_OUTCOME_UNKNOWN")).isEqualTo(Boolean.TRUE);
            logActionMock.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.ADD), eq(LogConst.CON_PRESCRIPTION),
                    eq("77"), any(), any(), any()));
        }

        @Test
        @DisplayName("should archive the first save's row when the corrected card is saved again")
        void shouldArchiveEarlierRow_whenCardIsSavedAgain() {
            assertThat(save()).isEqualTo("77");
            assertThat(card.getDrugId()).isEqualTo(501);
            verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), anyString(), any());

            when(mockDrugDao.find(501)).thenReturn(row(501, false));
            when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(501), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), any())).thenReturn(true);
            card.setSpecial("1 tab PO BID x 14 days");

            assertThat(save()).isEqualTo("77");

            assertThat(card.getDrugId()).isEqualTo(502);
            // The replaced row is archived at the replacement row's create_date (#6480).
            var archivedAt = org.mockito.ArgumentCaptor.forClass(java.util.Date.class);
            verify(mockRxManager).archiveDrug(eq(mockLoggedInInfo), eq(501), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), archivedAt.capture());
            assertThat(archivedAt.getValue()).isNotNull().isEqualTo(card.getSavedCreateDate());
            verify(mockRxManager, never()).archiveDrug(any(), eq(502), anyInt(), anyString(), any());
            logActionMock.verify(() -> LogAction.addLogStrict(eq("999998"), eq(LogConst.REPRESCRIBE), eq(LogConst.CON_MEDICATION),
                    eq("drugid=501"), any(), eq(String.valueOf(DEMOGRAPHIC_NO)), any()));
        }

        @Test
        @DisplayName("should leave a separately staged new prescription and its earlier rows alone")
        void shouldNotArchive_whenNewCardWasNeverSaved() {
            RxPrescriptionData.Prescription another = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
            another.setRandomId(2);
            another.setBrandName("SECOND SYNTHETIC DRUG");
            another.setSpecial("1 tab PO OD");
            bean.getStashList().add(another);

            assertThat(save()).isEqualTo("77");

            assertThat(card.getDrugId()).isEqualTo(501);
            assertThat(another.getDrugId()).isEqualTo(502);
            verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), anyString(), any());
        }

        @Test
        @DisplayName("should keep the earlier row's own reason when it was already archived")
        void shouldNotRearchive_whenEarlierRowAlreadyArchived() {
            save();
            when(mockDrugDao.find(501)).thenReturn(row(501, true));

            assertThat(save()).isEqualTo("77");

            verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), anyString(), any());
        }

        @Test
        void shouldRefuseCorrection_whenReasonWriteIsRefused() {
            save();
            logActionMock.reset();
            var reasons = mock(io.github.carlos_emr.carlos.commn.dao.DrugReasonDao.class);
            registerMock(io.github.carlos_emr.carlos.commn.dao.DrugReasonDao.class, reasons);
            card.setDrugReasonCodeSystem("icd9");
            card.setDrugReasonCode("401");
            try (var _ = mockConstruction(io.github.carlos_emr.carlos.managers.CodingSystemManager.class,
                    (mock, context) -> when(mock.isCodeAvailable(anyString(), anyString())).thenReturn(true))) {
                assertThatThrownBy(this::save).isInstanceOf(RxStashSaveService.PrescriptionSaveException.class);
            }
            assertThat(card.getDrugId()).isEqualTo(501);
            assertThat(card.getScript_no()).isEqualTo("77");
            logActionMock.verifyNoInteractions();
        }

        @Test
        void shouldKeepConsumedDraft_whenCommitOutcomeIsUnknown() {
            save();
            String revision = card.getDraftRevision();
            logActionMock.reset();
            when(mockDrugDao.find(501)).thenReturn(row(501, false));
            when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(501), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), any())).thenReturn(true);
            registerMock(org.springframework.transaction.PlatformTransactionManager.class, new NoDatabaseTransactions() {
                @Override
                protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) {
                    throw new org.springframework.transaction.TransactionSystemException("Synthetic uncertain commit");
                }
            });

            assertThatThrownBy(this::save).isInstanceOf(RxStashSaveService.PrescriptionSaveException.class);

            assertThat(card.getDrugId()).isEqualTo(502);
            assertThat(card.getDraftRevision()).isNotEqualTo(revision);
            assertThat(request.getAttribute("scriptId")).isNull();
            logActionMock.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.ADD), eq(LogConst.CON_PRESCRIPTION),
                    eq("77"), any(), any(), any()));
        }

        @Test
        @DisplayName("should report an incomplete save when the earlier row cannot be archived")
        void shouldReportIncompleteSave_whenEarlierRowCannotBeArchived() {
            save();
            String revision = card.getDraftRevision();
            when(mockDrugDao.find(501)).thenReturn(row(501, false));
            when(mockRxManager.archiveDrug(any(), eq(501), anyInt(), anyString(), any())).thenReturn(false);

            assertThatThrownBy(this::save).isInstanceOf(RxStashSaveService.PrescriptionSaveException.class);
            assertThat(card.getDrugId()).isEqualTo(501);
            assertThat(card.getScript_no()).isEqualTo("77");
            assertThat(card.getDraftRevision()).isEqualTo(revision);
            assertThat(bean.getRandomIdDrugIdPair()).containsEntry(card.getRandomId(), 501);

            // The retry must still replace 501, not the rolled-back 502.
            when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(501), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), any())).thenReturn(true);
            assertThat(save()).isEqualTo("77");
            assertThat(card.getDrugId()).isEqualTo(503);
            verify(mockRxManager, never()).archiveDrug(any(), eq(502), anyInt(), anyString(), any());
        }

        @Test
        @DisplayName("should allow ReRx renewal when source is already archived for the patient and refuse missing, active, or foreign sources")
        void shouldAllowAlreadyArchivedReRxSource_andRefuseMissingActiveOrForeignSource() {
            // Same-patient already-archived source keeps its original archive reason/date and logs REPRESCRIBE only.
            Drug archivedOwn = row(701, true);
            archivedOwn.setDemographicId(DEMOGRAPHIC_NO);
            when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(701), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), any())).thenReturn(false);
            when(mockDrugDao.find(701)).thenReturn(archivedOwn);

            RxStashSaveService saves = newController(RxStashSaveService.class);
            RxSessionBean reRxBean = new RxSessionBean();
            reRxBean.setDemographicNo(DEMOGRAPHIC_NO);
            reRxBean.addReRxDrugIdList("701");
            logActionMock.reset();
            assertThat(saves.archiveReRxDrugs(mockLoggedInInfo, reRxBean, java.util.Set.of(701), java.util.Map.of(), "127.0.0.1", "audit"))
                    .isTrue();
            logActionMock.verify(() -> LogAction.addLogStrict(eq("999998"), eq(LogConst.REPRESCRIBE),
                    eq(LogConst.CON_MEDICATION), eq("drugid=701"), eq("127.0.0.1"),
                    eq(String.valueOf(DEMOGRAPHIC_NO)), eq("audit")));
            logActionMock.verify(() -> LogAction.addLogStrict(eq("-1"), eq(LogConst.DISCONTINUE),
                    any(), any(), any(), any(), any()), never());

            // Cross-patient already-archived source must still be refused.
            Drug archivedForeign = row(702, true);
            archivedForeign.setDemographicId(DEMOGRAPHIC_NO + 1);
            when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(702), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), any())).thenReturn(false);
            when(mockDrugDao.find(702)).thenReturn(archivedForeign);
            reRxBean = new RxSessionBean();
            reRxBean.setDemographicNo(DEMOGRAPHIC_NO);
            reRxBean.addReRxDrugIdList("702");
            assertThat(saves.archiveReRxDrugs(mockLoggedInInfo, reRxBean, java.util.Set.of(702), java.util.Map.of(), "127.0.0.1", "audit"))
                    .isFalse();

            // Active source whose archival returned false must still be refused.
            Drug activeOwn = row(703, false);
            activeOwn.setDemographicId(DEMOGRAPHIC_NO);
            when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(703), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), any())).thenReturn(false);
            when(mockDrugDao.find(703)).thenReturn(activeOwn);
            reRxBean = new RxSessionBean();
            reRxBean.setDemographicNo(DEMOGRAPHIC_NO);
            reRxBean.addReRxDrugIdList("703");
            assertThat(saves.archiveReRxDrugs(mockLoggedInInfo, reRxBean, java.util.Set.of(703), java.util.Map.of(), "127.0.0.1", "audit"))
                    .isFalse();

            // Missing source must still be refused.
            when(mockRxManager.archiveDrug(eq(mockLoggedInInfo), eq(704), eq(DEMOGRAPHIC_NO), eq(Drug.REPRESCRIBED), any())).thenReturn(false);
            when(mockDrugDao.find(704)).thenReturn(null);
            reRxBean = new RxSessionBean();
            reRxBean.setDemographicNo(DEMOGRAPHIC_NO);
            reRxBean.addReRxDrugIdList("704");
            assertThat(saves.archiveReRxDrugs(mockLoggedInInfo, reRxBean, java.util.Set.of(704), java.util.Map.of(), "127.0.0.1", "audit"))
                    .isFalse();
        }
    }

    @Test
    void shouldPreviewLegacyQuantityWithoutMutatingStagedCard_andRefuseStaleDraftRevision() throws Exception {
        card.setDrugForm("TABLET");
        card.setSpecial("Take 1/3 tab PO OD x 90 days");
        RxUtil.instrucParser(card);
        card.setQuantity("15");
        String recordedThird = card.getTakeMinString();
        int initialSeq = card.getCalculationSequence();

        request.setMethod("POST");
        request.setParameter("parameterValue", "previewLegacyQuantity");
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("takeMin", recordedThird);
        request.setParameter("takeMax", recordedThird);
        request.setParameter("useExactMin", "true");
        request.setParameter("useExactMax", "true");
        request.setParameter("frequencyCode", "OD");
        request.setParameter("dailyMin", "1");
        request.setParameter("dailyMax", "1");
        request.setParameter("duration", "90");
        request.setParameter("durationUnit", "D");
        request.setParameter("doseUnit", "Tabs");
        request.setParameter("unitName", "");
        request.setParameter("quantity", "15");
        request.setParameter("sites", "1");
        request.setParameter("calendarDependent", "false");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("available").asBoolean()).isTrue();
        assertThat(json.path("suggestedMin").asLong()).isEqualTo(30L);
        assertThat(json.path("suggestedMax").asLong()).isEqualTo(30L);
        assertThat(json.path("administrationUnit").asText()).isEqualTo("Tabs");
        assertThat(json.path("canRedrawFromFields").asBoolean()).isTrue();
        // Must never mutate the staged card or advance its calculation sequence.
        assertThat(card.getQuantity()).isEqualTo("15");
        assertThat(card.getCalculationSequence()).isEqualTo(initialSeq);

        // Bilateral drops card counts both eyes via server-derived sites=2.
        card.setDrugForm("OPHTHALMIC SOLUTION");
        card.setSpecial("Instill 1 drop in each eye twice weekly x 4 weeks");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("takeMin", "1");
        request.setParameter("takeMax", "1");
        request.setParameter("useExactMin", "false");
        request.setParameter("useExactMax", "false");
        request.setParameter("frequencyCode", "twice weekly");
        request.setParameter("dailyMin", "");
        request.setParameter("dailyMax", "");
        request.setParameter("duration", "4");
        request.setParameter("durationUnit", "W");
        request.setParameter("doseUnit", "Drops");
        request.setParameter("sites", "2");
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).execute()).isEqualTo(PageSupport.NONE);
        var dropsJson = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(dropsJson.path("available").asBoolean()).isTrue();
        assertThat(dropsJson.path("suggestedMin").asLong()).isEqualTo(16L);
        assertThat(dropsJson.path("suggestedMax").asLong()).isEqualTo(16L);
        assertThat(dropsJson.path("administrationUnit").asText()).isEqualTo("Drops");

        // Taper card refuses suggestions even if client attempts sites=2.
        card.setDrugForm("TABLET");
        card.setSpecial("Take 2 tabs TID x 3 days then 1 tab BID x 7 days");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("sites", "2");
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).execute()).isEqualTo(PageSupport.NONE);
        var taperJson = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(taperJson.path("available").asBoolean()).isFalse();
        assertThat(taperJson.path("canRedrawFromFields").asBoolean()).isFalse();
    }

    @Test
    void shouldHandlePreviewSiteOverridesNoticesAndStaleRevisions_whenPreviewingLegacyQuantity() throws Exception {
        request.setMethod("POST");
        request.setParameter("parameterValue", "previewLegacyQuantity");
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());

        // sites=0 and malformed sites override safely downgrade to unavailable.
        card.setDrugForm("TABLET");
        card.setSpecial("Take 1 tab PO OD x 7 days");
        for (String siteValue : new String[] {"0", "9", ""}) {
            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            request.setParameter("takeMin", "1");
            request.setParameter("takeMax", "1");
            request.setParameter("frequencyCode", "OD");
            request.setParameter("dailyMin", "1");
            request.setParameter("dailyMax", "1");
            request.setParameter("duration", "7");
            request.setParameter("durationUnit", "D");
            request.setParameter("doseUnit", "Tabs");
            request.setParameter("sites", siteValue);
            request.setParameter("calendarDependent", siteValue.isEmpty() ? "" : "false");
            assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).execute()).isEqualTo(PageSupport.NONE);
            var siteJson = new ObjectMapper().readTree(response.getContentAsString());
            assertThat(siteJson.path("available").asBoolean()).isEqualTo(siteValue.isEmpty());
        }

        // Edited fields emit live mismatch notice when autoQty=false and clear it when autoQty=true.
        card.setSpecial("Take 1 tab PO OD x 7 days");
        RxUtil.instrucParser(card);
        request.setParameter("takeMin", "1");
        request.setParameter("takeMax", "1");
        request.setParameter("frequencyCode", "BID");
        request.setParameter("dailyMin", "2");
        request.setParameter("dailyMax", "2");
        request.setParameter("duration", "10");
        request.setParameter("durationUnit", "D");
        request.setParameter("doseUnit", "Tabs");
        request.setParameter("quantity", "7");
        request.setParameter("sites", "1");
        request.setParameter("calendarDependent", "false");
        request.setParameter("autoQty", "false");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).execute()).isEqualTo(PageSupport.NONE);
        var mismatchJson = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(mismatchJson.path("suggestedMax").asLong()).isEqualTo(20L);
        assertThat(mismatchJson.path("quantityNotice").asText()).contains("20");

        request.setParameter("autoQty", "true");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).execute()).isEqualTo(PageSupport.NONE);
        var autoJson = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(autoJson.path("suggestedMax").asLong()).isEqualTo(20L);
        assertThat(autoJson.path("quantityNotice").asText()).isEmpty();

        // Stale draftRevision and missing card are refused with HTTP 409.
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("draftRevision", "stale-revision");
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);

        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("randomId", "999999");
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
    }

    @Test
    void shouldRefuseMissingOrBlankDraftRevision_whenPreviewingLegacyQuantity() throws Exception {
        card.setDrugForm("TABLET");
        card.setSpecial("Take 1 tab PO OD x 7 days");
        RxUtil.instrucParser(card);

        request.setMethod("POST");
        request.setParameter("parameterValue", "previewLegacyQuantity");
        request.setParameter("randomId", "1");
        request.setParameter("takeMin", "1");
        request.setParameter("takeMax", "1");
        request.setParameter("frequencyCode", "OD");
        request.setParameter("duration", "7");
        request.setParameter("durationUnit", "D");
        request.setParameter("doseUnit", "Tabs");

        // Omitted draftRevision must fail closed with HTTP 409.
        request.removeParameter("draftRevision");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);

        // Whitespace-only draftRevision must likewise fail closed with HTTP 409.
        request.setParameter("draftRevision", "   ");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
    }

    @Test
    void shouldEnforceDispensingConflictBeforeSaveBlocker_whenValidatingDirectPersistStash() throws Exception {
        // Dispensing footer conflict must return 409 even when ParsedSig.saveBlocker() is DISPENSING (D1).
        card.setDrugForm("TABLET");
        card.setSpecial("SYNTHETIC DRUG\nTake 1 tab daily x 30 days. Dispense 15 tablets.\nQty:30 Repeats:0");
        card.setQuantity("30");
        card.setTakeMin(1f);
        card.setTakeMax(1f);
        request.setMethod("POST");
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("calculationAck_1", "0");

        assertThat(
                newController(RxStashSaveService.class).validateStashForDirectPersist(request, response, bean, false, false)).isFalse();
        assertThat(response.getStatus()).isEqualTo(409);

        // Structured reversed dose range must return 400 InvalidDoseRange before saveBlockerMessage.
        card.setSpecial("SYNTHETIC DRUG\nTake 2-1 tabs BID x 7 days\nQty:14 Repeats:0");
        card.setQuantity("14");
        card.setTakeMin(2f);
        card.setTakeMax(1f);
        request.setParameter("draftRevision_1", card.getDraftRevision());
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        assertThat(
                newController(RxStashSaveService.class).validateStashForDirectPersist(request, response, bean, false, false)).isFalse();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).doesNotContain("AMBIGUOUS_RX_DIRECTIONS");

        // Unconflicted directions with contradictory written dispense count triggers D1 DISPENSING saveBlocker (400).
        card.setSpecial("SYNTHETIC DRUG\nTake 1 tab daily x 30 days. Dispense 15 tablets.");
        card.setQuantity("15");
        card.setTakeMin(1f);
        card.setTakeMax(1f);
        request.setParameter("draftRevision_1", card.getDraftRevision());
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        assertThat(
                newController(RxStashSaveService.class).validateStashForDirectPersist(request, response, bean, false, false)).isFalse();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("AMBIGUOUS_RX_DIRECTIONS");

        // Valid structured min/max with reversed free-text bounds triggers D1 REVERSED_BOUNDS saveBlocker (400).
        card.setSpecial("SYNTHETIC DRUG\nTake 2-1 tabs BID x 7 days");
        card.setQuantity("14");
        card.setTakeMin(1f);
        card.setTakeMax(2f);
        request.setParameter("draftRevision_1", card.getDraftRevision());
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        assertThat(
                newController(RxStashSaveService.class).validateStashForDirectPersist(request, response, bean, false, false)).isFalse();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("AMBIGUOUS_RX_DIRECTIONS");
    }

    @Test
    void shouldApplyPendingQuantityBeforeParsingDirections_whenUpdateDrugCarriesPendingQuantity() throws Exception {
        // Non-empty pendingQuantity is applied before parsing directions lacking a length so the typed value survives.
        card.setDrugForm("TABLET");
        card.setQuantity("30");
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("instruction", "Take 1 tab PO BID");
        request.setParameter("pendingQuantity", "45");

        assertThat(action.updateDrug()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(card.getQuantity()).isEqualTo("45");
        assertThat(card.isQuantityTyped()).isTrue();

        // Cleared pendingQuantity ("") clears the prior quantity before parsing directions lacking a length.
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationSequence", "2");
        request.setParameter("calculationAck", "1");
        request.setParameter("instruction", "Take 1 tab PO TID");
        request.setParameter("pendingQuantity", "");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(card.isQuantityBlank()).isTrue();
    }

    @Test
    void shouldEmitPolicyViolationsOnFirstRenewalEditAndHideWhenUnchanged_whenCalculatingDraft() throws Exception {
        card.setBrandName("TIMOLOL");
        card.setCustomName("Timolol Renewal");
        card.setDrugForm("OPHTHALMIC SOLUTION");
        card.setSpecial("1 drop OD x 30 days");
        card.markIssuedRenewal();
        assertThat(card.isUnchangedIssuedRenewal()).isTrue();

        // Unchanged saveCustomName keeps seq == 0 so policyViolations remain suppressed for unchanged issued renewal.
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", "0");
        request.setParameter("customName", "Timolol Renewal");
        assertThat(action.saveCustomName()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        var unchangedBody = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(unchangedBody.path("policyViolations")).isEmpty();

        // First edit via updateDrug advances sequence to 1: policyViolations MUST be emitted immediately.
        request.setParameter("action", "parseInstructions");
        request.setParameter("instruction", "1 drop OD x 14 days");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationSequence", "1");
        request.setParameter("calculationAck", "0");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        var editedBody = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(editedBody.path("policyViolations")).isNotEmpty();
    }

    @Test
    void shouldEmitMeasuredDecimalFields_whenPreviewingLegacyQuantity() throws Exception {
        card.setBrandName("AMOXICILLIN SUSP");
        card.setDrugForm("SUSPENSION");
        card.setDosage("250.0mg/5.0ml");
        card.setSpecial("Take 7.5 mL PO TID x 7 days");
        request.setParameter("parameterValue", "previewLegacyQuantity");
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("takeMin", "7.5");
        request.setParameter("takeMax", "7.5");
        request.setParameter("frequencyCode", "TID");
        request.setParameter("dailyMin", "3");
        request.setParameter("dailyMax", "3");
        request.setParameter("duration", "7");
        request.setParameter("durationUnit", "D");
        request.setParameter("doseUnit", "mL");
        request.setParameter("unitName", "");
        request.setParameter("quantity", "");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        var body = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(body.path("available").asBoolean()).isTrue();
        assertThat(body.path("suggestedMin").decimalValue()).isEqualByComparingTo("157.5");
        assertThat(body.path("suggestedMax").decimalValue()).isEqualByComparingTo("157.5");
        assertThat(body.path("suggestedMinText").asText()).isEqualTo("157.5");
        assertThat(body.path("suggestedMaxText").asText()).isEqualTo("157.5");
        assertThat(body.path("quantityUnit").asText()).isEqualTo("mL");
    }

    @Test
    void shouldClearStaleFeedbackAndCatalogRouteAndRejectMalformedCourse_inLegacyFullPageUpdate() throws Exception {
        // Stale notice & catalogRoute are cleared when structured update or product rename occurs.
        card.setBrandName("TIMOLOL");
        card.setGCN_SEQNO("123");
        card.setDrugForm("OPHTHALMIC SOLUTION");
        card.recordCatalogRouteIfOrgan("OPHTHALMIC");
        card.setNoQuantityReason(io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason.NO_LENGTH, "leftover");
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck_1", "0");
        action.setAction("update");
        action.setGCN_SEQNO("123");
        action.setBrandName("TIMOLOL");
        action.setRxDate("2026-11-01");
        action.setWrittenDate("2026-11-01");
        action.setTakeMin("1");
        action.setTakeMax("1");
        action.setFrequencyCode("BID");
        action.setDuration("10");
        action.setDurationUnit("D");
        action.setQuantity("20");
        action.setRepeat(0);
        action.setSpecial("TIMOLOL\n1 drop left eye BID x 10 days\nQty:20 Repeats:0");

        assertThat(action.execute()).isEqualTo("refresh");
        assertThat(card.getNoQuantityReason()).isNull();
        assertThat(card.getStagedSig().quantityFeedback().unreadDirections()).isEmpty();

        // Reject scientific notation and oversized duration (>32 chars) in submittedLegacyCourse.
        for (String badDuration : new String[] {"1e9", "1".repeat(33)}) {
            request.setParameter("draftRevision", card.getDraftRevision());
            request.setParameter("calculationAck_1", String.valueOf(card.getCalculationSequence()));
            response = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            RxWriteScriptController badAction = newController(RxWriteScriptController.class, mockSignatureStampService);
            badAction.setAction("update");
            badAction.setGCN_SEQNO("123");
            badAction.setBrandName("TIMOLOL");
            badAction.setRxDate("2026-11-01");
            badAction.setWrittenDate("2026-11-01");
            badAction.setTakeMin("1");
            badAction.setTakeMax("1");
            badAction.setFrequencyCode("BID");
            badAction.setDuration(badDuration);
            badAction.setDurationUnit("D");
            badAction.setQuantity("20");
            badAction.setRepeat(0);
            badAction.setSpecial("TIMOLOL\n1 drop left eye BID\nQty:20 Repeats:0");

            assertThat(badAction.execute()).isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
        }

        // Changing product in legacy update clears stale catalogRoute.
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck_1", String.valueOf(card.getCalculationSequence()));
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        RxWriteScriptController renameAction = newController(RxWriteScriptController.class, mockSignatureStampService);
        renameAction.setAction("update");
        renameAction.setGCN_SEQNO("0");
        renameAction.setBrandName("");
        renameAction.setCustomName("CUSTOM METFORMIN");
        renameAction.setRxDate("2026-11-01");
        renameAction.setWrittenDate("2026-11-01");
        renameAction.setTakeMin("1");
        renameAction.setTakeMax("1");
        renameAction.setFrequencyCode("BID");
        renameAction.setDuration("10");
        renameAction.setDurationUnit("D");
        renameAction.setQuantity("20");
        renameAction.setRepeat(0);
        renameAction.setSpecial("CUSTOM METFORMIN\nTake 1 tab BID x 10 days\nQty:20 Repeats:0");
        assertThat(renameAction.execute()).isEqualTo("refresh");
        assertThat(card.getCatalogRoute()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"d", "w", "m", "D", "Y"})
    void shouldKeepUnchangedRenewalExempt_whenTabbingPastRecordedDurationUnit(String unit) throws Exception {
        stageRecordedMedication("1", "bottle");
        card.setSpecial("1 drop OD");
        card.setDuration("1");
        card.setDurationUnit(unit);
        request.setParameter("parameterValue", "updateProperty");
        request.setParameter("elementId", "durationUnit_1");
        request.setParameter("propertyValue", card.getDurationUnit());

        assertThat(action.execute()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEmpty();
        assertThat(card.isUnchangedIssuedRenewal()).isTrue();
        assertThat(card.getDurationUnit()).isEqualTo(unit);
    }

    @Test
    void shouldValidateDurationUnitAndEmitPolicyViolations_inUpdateProperty() throws Exception {
        card.setBrandName("TIMOLOL");
        card.setDrugForm("OPHTHALMIC SOLUTION");
        card.setSpecial("1 drop OD x 30 days");
        card.setDuration("30");
        card.setDurationUnit("D");

        // Invalid durationUnit on duration_ update returns 400.
        request.setParameter("elementId", "duration_1");
        request.setParameter("propertyValue", "14");
        request.setParameter("durationUnit", "INVALID");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", "0");
        assertThat(action.updateProperty()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        // Invalid durationUnit on durationUnit_ update returns 400.
        request.setParameter("elementId", "durationUnit_1");
        request.setParameter("propertyValue", "YEARS");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        // Valid lowercase durationUnit normalizes to uppercase ("w" -> "W") on both duration_ and durationUnit_.
        request.setParameter("elementId", "duration_1");
        request.setParameter("propertyValue", "2");
        request.setParameter("durationUnit", "w");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(card.getDuration()).isEqualTo("2");
        assertThat(card.getDurationUnit()).isEqualTo("W");

        request.setParameter("elementId", "durationUnit_1");
        request.setParameter("propertyValue", "m");
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(card.getDurationUnit()).isEqualTo("M");
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(payload.path("policyViolations")).isNotEmpty();

        // Setting duration_="0" clears durationSpecifiedByUser so subsequent frequency edits can derive duration.
        request.setParameter("elementId", "duration_1");
        request.setParameter("propertyValue", "0");
        request.removeParameter("durationUnit");
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateProperty()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(card.isDurationSpecifiedByUser()).isFalse();
    }

    @Test
    void shouldEnforceDraftRevisionOrderAndTierBHardening_acrossCardMutators() throws Exception {
        // Tier C #11: missing draftRevision with NO calculationSequence returns 400 (no seq==0 bypass).
        request.setParameter("action", "parseInstructions");
        request.setParameter("randomId", "1");
        request.setParameter("instruction", "Take 1 tab OD x 7 days");
        request.removeParameter("draftRevision");
        request.removeParameter("calculationSequence");
        assertThat(action.updateDrug()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        // Mismatched draftRevision returns 409.
        request.setParameter("draftRevision", "wrong-revision");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);

        // Missing card returns 409 even when draftRevision is omitted.
        request.setParameter("randomId", "999");
        request.removeParameter("draftRevision");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateDrug()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);

        // Tier B #10: saveCustomNameLocked refuses duplicate custom name already in stash with 409.
        card.setBrandName(null);
        card.setGCN_SEQNO("0");
        card.setCustomName("Initial Compound");
        RxPrescriptionData.Prescription existingCustom = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
        existingCustom.setRandomId(2);
        existingCustom.setBrandName(null);
        existingCustom.setGCN_SEQNO("0");
        existingCustom.setCustomName("Duplicate Compound");
        bean.getStashList().add(existingCustom);
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        request.setParameter("customName", "Duplicate Compound");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).saveCustomName()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(card.getCustomName()).isEqualTo("Initial Compound");

        // Tier B #8: normalDrugSetCustomLocked refuses stashIndex < 0 with 409 without mutating normalRx.
        card.setBrandName("SYNTHETIC DRUG");
        card.setCustomName(null);
        RxSessionBean spyBean = spy(bean);
        doReturn(-1).when(spyBean).getIndexFromRx(1);
        RxSessionBeanResolver.register(request.getSession(), spyBean);
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        request.setParameter("customDrugName", "Unique Custom Name");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).normalDrugSetCustom()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(card.getBrandName()).isEqualTo("SYNTHETIC DRUG");

        // Tier B #9: the userPropertyDAO field of RxWriteScriptController is neither static nor mutable.
        assertThat(RxWriteScriptController.class.getDeclaredField("userPropertyDAO").getModifiers())
                .isEqualTo(java.lang.reflect.Modifier.PRIVATE | java.lang.reflect.Modifier.FINAL);
    }

    @Test
    void shouldEncodeUtf8ClarificationJsonAndAvoidJsonContentTypeOnCreateNewRx_whenServingResponses() throws Exception {
        // Tier A #4: reportEyeDirectionClarification emits UTF-8 JSON preserving French/Polish diacritics.
        card.setBrandName("TIMOLOL");
        card.setDrugForm("OPHTHALMIC SOLUTION");
        card.setSpecial("1 drop OD x 30 days");
        request.addPreferredLocale(java.util.Locale.FRENCH);
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("calculationAck_1", "0");
        assertThat(
                newController(RxStashSaveService.class).validateStashForDirectPersist(request, response, bean, false, false)).isFalse();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).isEqualTo("application/json; charset=UTF-8");
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("message").asText()).contains("\u0153il droit");

        // previewLegacyQuantity fails closed with available=false on unexpected RuntimeException.
        request.setParameter("parameterValue", "previewLegacyQuantity");
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        try (var previewMock = org.mockito.Mockito.mockStatic(LegacySigPreviewService.class)) {
            previewMock.when(() -> LegacySigPreviewService.previewLegacyQuantity(any(), any(), any(jakarta.servlet.ServletRequest.class)))
                    .thenThrow(new IllegalStateException("simulated"));
            assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).execute()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString())
                    .path("available").asBoolean()).isFalse();
        }

        // updateSaveAllDrugs catches InvalidDoseRangeException and returns 400.
        card.setSpecial("1 tab BID x 7 days");
        card.setTakeMin(2f);
        card.setTakeMax(1f);
        request.setParameter("parameterValue", "updateSaveAllDrugs");
        request.setParameter("drugName_1", "TIMOLOL");
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("calculationAck_1", String.valueOf(card.getCalculationSequence()));
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).updateSaveAllDrugs()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        // Shared OBJECT_MAPPER endpoints (getInstructionsAutocomplete & checkNoStashItem) emit valid JSON.
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        when(mockRxManager.getStoredInstructionsMatching("take")).thenReturn(java.util.Set.of("Take 1 tab daily"));
        request.setParameter("query", "take");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).getInstructionsAutocomplete()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getContentAsString()).contains("\"results\":");

        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).checkNoStashItem()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getContentAsString()).contains("\"NoStashItem\":1");

        // Tier C #14: createNewRx does not pre-set application/json content type.
        request.setParameter("demographicNo", "9999");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        assertThat(newController(RxWriteScriptController.class, mockSignatureStampService).createNewRx()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentType()).isNull();
    }

    @Test
    void shouldRenderLocalizedHtmlAlert_whenDirectPersistPageViewHitsReversedDoseRange() throws Exception {
        card.setDrugForm("TABLET");
        card.setSpecial("SYNTHETIC DRUG\nTake 1-2 tabs BID x 7 days\nQty:14 Repeats:0");
        card.setQuantity("14");
        card.setTakeMin(2f);
        card.setTakeMax(1f);
        request.setMethod("POST");
        request.addPreferredLocale(java.util.Locale.FRENCH);
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("calculationAck_1", "0");

        assertThat(
                newController(RxStashSaveService.class).validateStashForDirectPersist(request, response, bean, false, true)).isFalse();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).isEqualTo("text/html;charset=UTF-8");
        assertThat(response.getContentAsString())
                .contains("<p role=\"alert\">")
                .contains("La dose maximale doit \u00eatre sup\u00e9rieure ou \u00e9gale \u00e0 la dose minimale.")
                .doesNotContain("INVALID_RX_DOSE_RANGE");
    }

    @Test
    void shouldKeepDefaultQuantityAndPriceAcrossInitialStageMount_whenNewCardHasBlankDirections() throws Exception {
        card.setDrugForm("TABLET");
        card.setSpecial("");
        card.suggestDefaultQuantity("30");

        var initialParse = calculate("parseInstructions", "instruction", "");
        assertThat(initialParse.path("calQuantity").asText()).isEqualTo("30");
        assertThat(initialParse.path("clearCalculatedQuantity").asBoolean()).isFalse();
        assertThat(initialParse.path("priceQuantity").asText()).isEqualTo("30");
        assertThat(initialParse.path("quantityNotice").asText()).isEmpty();
        assertThat(card.getDispenseQuantityText()).isEqualTo("30");
        assertThat(card.getStagedSig().quantityOrigin())
                .isEqualTo(io.github.carlos_emr.carlos.prescript.data.StagedSig.QuantityOrigin.DEFAULT);

        var initialQty = calculate("updateQty", "quantity", "30");
        assertThat(initialQty.path("calQuantity").asText()).isEqualTo("30");
        assertThat(initialQty.path("priceQuantity").asText()).isEqualTo("30");
        assertThat(card.getStagedSig().quantityOrigin())
                .isEqualTo(io.github.carlos_emr.carlos.prescript.data.StagedSig.QuantityOrigin.DEFAULT);

        var uncountable = calculate("parseInstructions", "instruction", "Use as discussed");
        assertThat(uncountable.path("calQuantity").asText()).isEmpty();
        assertThat(uncountable.path("clearCalculatedQuantity").asBoolean()).isTrue();
        assertThat(card.getDispenseQuantityText()).isEmpty();
    }

    @Test
    void shouldRenderLocalizedHtmlAlert_whenLegacyUpdateAndPrintHitsReversedDoseRangeOnAnotherCard() throws Exception {
        var other = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
        other.setRandomId(2);
        other.setBrandName("OTHER DRUG");
        other.setSpecial("OTHER DRUG\nTake 1-2 tabs BID x 7 days\nQty:14 Repeats:0");
        other.setQuantity("14");
        other.setRepeat(0);
        other.setTakeMin(2f);
        other.setTakeMax(1f);
        bean.getStashList().add(other);

        request.setMethod("POST");
        request.addPreferredLocale(java.util.Locale.FRENCH);
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision_1", card.getDraftRevision());
        request.setParameter("draftRevision_2", other.getDraftRevision());
        request.setParameter("calculationAck_1", "0");
        request.setParameter("calculationAck_2", "0");
        action = spy(action);
        action.setAction("updateAndPrint");
        action.setGCN_SEQNO("123");
        action.setBrandName("SYNTHETIC DRUG");
        action.setRxDate("2026-11-01");
        action.setWrittenDate("2026-11-01");
        action.setQuantity("14");
        action.setRepeat(0);
        action.setSpecial("SYNTHETIC DRUG\nTake 1 tab BID x 7 days\nQty:14 Repeats:0");

        assertThat(action.execute()).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).isEqualTo("text/html;charset=UTF-8");
        assertThat(response.getContentAsString())
                .contains("<p role=\"alert\">")
                .contains("La dose maximale doit \u00eatre sup\u00e9rieure ou \u00e9gale \u00e0 la dose minimale.")
                .doesNotContain("INVALID_RX_DOSE_RANGE");
        verify(action, never()).persistStash(any(), any());
    }

    /** Exercises Spring synchronization/rollback callbacks without database writes in the unit fixture. */
    private static class NoDatabaseTransactions extends org.springframework.transaction.support.AbstractPlatformTransactionManager {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override
        protected void doBegin(Object transaction, org.springframework.transaction.TransactionDefinition definition) {
            // No database: Spring manages synchronization for this fixture.
        }
        @Override
        protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) {
            // Spring dispatches successful commit callbacks.
        }
        @Override
        protected void doRollback(org.springframework.transaction.support.DefaultTransactionStatus status) {
            // Spring reports confirmed rollback to synchronization listeners.
        }
    }
}
