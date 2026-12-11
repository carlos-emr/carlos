/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;

import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.springframework.test.context.transaction.TestTransaction;

import java.util.Set;

import static org.mockito.ArgumentMatchers.anyString;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link RxWriteScript2Action}.
 *
 * @since 2026-05-31
 */
@DisplayName("RxWriteScript2Action Tests")
@Tag("integration")
@Tag("prescription")
class RxWriteScript2ActionIntegrationTest extends CarlosWebTestBase {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private DrugDao mockDrugDao;

    @Mock
    private RxManager mockRxManager;

    private RxWriteScript2Action action;

    @BeforeEach
    void setUp() {
        var receipts = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.class);
        when(receipts.start(any(), anyInt(), any(), any(), any())).thenReturn(true);
        replaceSpringUtilsBean(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.class, receipts);
        replaceSpringUtilsBean(DrugDao.class, mockDrugDao);
        replaceSpringUtilsBean(RxManager.class, mockRxManager);
        var versions = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.class);
        replaceSpringUtilsBean(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.class, versions);
        // Patient-level Rx access (the shared Rx write check, #3908) is granted unless a test denies it.
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        // MockHttpServletRequest defaults to no method; the mutating entry points require POST.
        mockRequest.setMethod("POST");
        action = new RxWriteScript2Action();
    }

    /** The parser AJAX response and staged prescription must agree on the dose, quantity and original instructions. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1000 mg po tid x 7 days | 1 | 21",
        "Take 5mg po tid x 7 days | 1 | 21",
        "Take 5mL po tid x 7 days | 5 | 105",
        "Apply 2 g BID x 7 days | 2 | 28",
        "Rub well in 2g BID x 7 days | 2 | 28",
        "2g TOP. BID x 7 days | 2 | 28",
        "20 IU SC BID x 7 days | 20 | 280",
        "20 mEq IV daily x 3 days | 20 | 60",
        "20IU IM BID x 7 days | 20 | 280",
        "20 IU qhs x 30 days | 20 | 600",
        "20IU IV qhs x 30 days | 20 | 600",
        "20IU sl qhs x 7 days | 1 | 7",
        "20 IU per dose PO BID x 7 days | 20 | 280",
        "20IU/dose SL BID x 7 days | 20 | 280",
        "Take 17 g per dose PO daily x 7 days | 17 | 119",
        "Take 17g/dose PO daily x 7 days | 17 | 119",
        "500 mg per dose PO BID x 7 days | 1 | 14",
        "100IU/mL SC tid x 7 days | 0 | 0",
        "100IU/5mL IM tid x 7 days | 0 | 0",
        "100units/mL SC tid x 7 days | 0 | 0",
        "250mg/5mL PO TID x 7 days | 0 | 0",
        "Take 250 mg per 5 mL TID x 7 days | 0 | 0",
        "Mix medication in 100 mL BID x 7 days | 0 | 0",
        "100 mg/5mL PO 10mL TID x 7 days | 10 | 210",
        "250mg/5mL PO 10 mL TID x 7 days | 10 | 210",
        "100units/mL SC 0.5mL BID x 7 days | 0.5 | 7",
        "1000 mg po 10mL tid x 7 days | 10 | 210",
        "1000 mg PO 2 tablets TID x 7 days | 2 | 42",
        "Take 1 sachet in 125 mL BID x 7 days | 1 | 14",
        "Take 0.5mL po OD x 7 days | 0.5 | 4",
        "0.5IU SC OD x 7 days | 0.5 | 4",
        "1000 mg po 2 tid x 7 days | 2 | 42",
        "1000 mg (2 tabs) po tid x 7 days | 2 | 42",
        "Take 1 1/2 TID x 10 days | 1.5 | 45",
        "1 g IV in 100 mL Q8H x 7 days | 1 | 21",
        "Take 1000 mg PO, max 8 tabs daily x 7 days | 1 | 7",
        "Take 1000 IU by mouth daily x 30 days | 1 | 30",
        "2 g topically BID x 14 days | 2 | 56",
        "Take 10 mg/kg po tid x 7 days | 0 | 0"
    })
    void shouldReturnCorrectQuantity_whenParsingStrengthInstructions(String instruction,
            double dose, String quantity) throws Exception {
        RxSessionBean bean = stageReRxSession(1001);
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
        rx.setRandomId(123);
        bean.getStashList().add(rx);
        addRequestParameter("demographicNo", "1001");
        addRequestParameter("action", "parseInstructions");
        addRequestParameter("randomId", "123");
        addRequestParameter("instruction", instruction);

        executeActionMethod(action, "updateDrug");

        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        JsonNode body = OBJECT_MAPPER.readTree(getMockResponse().getContentAsString());
        assertThat(body.path("takeMin").asDouble()).isEqualTo(dose);
        assertThat(body.path("takeMax").asDouble()).isEqualTo(dose);
        assertThat(body.path("calQuantity").asText()).isEqualTo(quantity);
        assertThat(bean.getStashItem2(123).getQuantity()).isEqualTo(quantity);
        assertThat(bean.getStashItem2(123).getSpecial()).contains(instruction);
    }

    /**
     * A drug chosen from the drug reference carries its strength in {@code dosage} ("500.0mg" as
     * the Rx page stages it, "500.0 mg" from the legacy drug-choice page) and its form in
     * {@code drugForm}. A typed strength is divided by that strength, so the response and the staged
     * card agree on the number of units per dose and the quantity; a strength that is not a whole
     * number of units of the product calculates nothing, and a combination product in either
     * format keeps the one-unit default.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1000 mg po tid x 7 days | 500.0mg | TABLET | 2 | 42",
        "1000 mg po tid x 7 days | 500.0 mg | TABLET | 2 | 42",
        "Take 325 mg po q4h x 5 days | 325.0mg 30.0mg | TABLET | 1 | 30",
        "Take 5 mg po q4h x 5 days | 5.0 mg / 325.0 mg | TABLET | 1 | 30",
        "Take 100 mcg INH BID x 30 days | 50.0mcg/act | METERED-DOSE AEROSOL | 2 | 120",
        "Take 0.5 mg po qhs x 30 days | 1.0mg | TABLET | 0.5 | 15",
        "Take 3 mg po daily x 30 days | 1.0mg | TABLET | 3 | 90",
        "Take 1 g po tid x 7 days | 500.0mg | CAPSULE | 2 | 42",
        "Take 300 mg po daily x 30 days | 500.0mg | TABLET | 0 | 0",
        "Take 250 mg po tid x 10 days | 250.0mg/5.0ml | SUSPENSION | 0 | 0"
    })
    void shouldDivideByProductStrength_whenStagedDrugHasKnownStrength(String instruction, String dosage,
            String drugForm, double dose, String quantity) throws Exception {
        RxSessionBean bean = stageReRxSession(1001);
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
        rx.setRandomId(123);
        rx.setDosage(dosage);
        rx.setDrugForm(drugForm);
        rx.setUnit("MG");
        bean.getStashList().add(rx);
        addRequestParameter("demographicNo", "1001");
        addRequestParameter("action", "parseInstructions");
        addRequestParameter("randomId", "123");
        addRequestParameter("instruction", instruction);

        executeActionMethod(action, "updateDrug");

        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        JsonNode body = OBJECT_MAPPER.readTree(getMockResponse().getContentAsString());
        assertThat(body.path("takeMin").asDouble()).isEqualTo(dose);
        assertThat(body.path("takeMax").asDouble()).isEqualTo(dose);
        assertThat(body.path("calQuantity").asText()).isEqualTo(quantity);
        RxPrescriptionData.Prescription staged = bean.getStashItem2(123);
        assertThat(staged.getTakeMin()).isEqualTo((float) dose);
        assertThat(staged.getQuantity()).isEqualTo(quantity);
        assertThat(staged.getDosage()).isEqualTo(dosage);
        assertThat(staged.getSpecial()).isEqualTo(instruction);
    }

    /**
     * A concentration-only instruction supplies no administered amount, so the response
     * carries no dose and a zero calculated quantity: the Rx page replaces the card's
     * quantity only for a nonzero result, and Save reads the quantity still displayed.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "100units/mL SC BID x 7 days | BID",
        "250mg/5mL PO TID x 7 days | TID",
        "100 IU per mL SC OD x 7 days | OD"
    })
    void shouldReturnZeroQuantity_whenInstructionGivesOnlyAConcentration(String instruction,
            String frequency) throws Exception {
        RxSessionBean bean = stageReRxSession(1001);
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
        rx.setRandomId(123);
        rx.setQuantity("200");
        bean.getStashList().add(rx);
        addRequestParameter("demographicNo", "1001");
        addRequestParameter("action", "parseInstructions");
        addRequestParameter("randomId", "123");
        addRequestParameter("instruction", instruction);

        executeActionMethod(action, "updateDrug");

        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        JsonNode body = OBJECT_MAPPER.readTree(getMockResponse().getContentAsString());
        assertThat(body.path("takeMin").asDouble()).isZero();
        assertThat(body.path("takeMax").asDouble()).isZero();
        assertThat(body.path("frequency").asText()).isEqualToIgnoringCase(frequency);
        assertThat(body.path("duration").asText()).isEqualTo("7");
        assertThat(body.path("calQuantity").asText()).isEqualTo("0");
        assertThat(bean.getStashItem2(123).getSpecial()).isEqualTo(instruction);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"2", "bad"})
    void shouldRejectAnUnverifiedVersion_whenTogglingAnImportedPrescription(String version) throws Exception {
        int patient = 1001, id = 3003;
        stageReRxSession(patient);
        addRequestParameter("demographicNo", Integer.toString(patient));
        addRequestParameter("ltDrugId", Integer.toString(id));
        addRequestParameter("isLongTerm", "true");
        if (version != null) addRequestParameter("originalVersion", version);
        var drug = new Drug();
        drug.setId(id);
        drug.setDemographicId(patient);
        drug.setCdsCurrentness("CURRENT");
        drug.setRowVersion(4L);
        when(mockDrugDao.find(id)).thenReturn(drug);
        assertThat(executeActionMethod(action, "updateLongTermStatus")).isEqualTo(ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo("bad".equals(version) ? 400 : 409);
        verify(mockDrugDao, never()).persist(any(Drug.class));
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class), any());
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class));
    }

    @Test
    void shouldRetainTheImportReceipt_whenTogglingLongTermOnAnImportedRow() throws Exception {
        int patient = 1001, id = 3003;
        var session = new RxSessionBean();
        session.setDemographicNo(patient);
        RxSessionBeanResolver.register(getMockSession(), session);
        addRequestParameter("demographicNo", Integer.toString(patient));
        addRequestParameter("ltDrugId", Integer.toString(id));
        addRequestParameter("originalVersion", "4");
        addRequestParameter("isLongTerm", "true");
        var drug = new Drug();
        drug.setId(id);
        drug.setDemographicId(patient);
        drug.setProviderNo("999998");
        drug.setCdsCurrentness("CURRENT");
        drug.setRowVersion(4L);
        when(mockDrugDao.find(id)).thenReturn(drug);
        var versions = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.class);
        replaceSpringUtilsBean(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.class, versions);
        assertThat(executeActionMethod(action, "updateLongTermStatus")).isEqualTo(ActionSupport.NONE);
        assertThat(OBJECT_MAPPER.readTree(getMockResponse().getContentAsString()).get("success").asBoolean()).isTrue();
        verify(versions).updateImportedLongTerm(any(), eq(patient), eq(id), eq(4L), eq(true));
        verify(mockDrugDao, never()).persist(any(Drug.class));
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class), any());
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class));
    }

    /**
     * The quantity callback derives the duration from the typed quantity and the structured dose.
     * A 1000-unit dose used to be rendered as "1,000" and the division threw, so the callback
     * answered nothing and the card kept no duration.
     */
    @Test
    void shouldDeriveDuration_whenUpdateQtyFollowsAThousandUnitDose() throws Exception {
        RxSessionBean bean = stageReRxSession(1001);
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
        rx.setRandomId(123);
        rx.setSpecial("Take 1000 units po daily");
        RxUtil.instrucParser(rx);
        bean.getStashList().add(rx);
        addRequestParameter("demographicNo", "1001");
        addRequestParameter("action", "updateQty");
        addRequestParameter("randomId", "123");
        addRequestParameter("quantity", "30000");

        executeActionMethod(action, "updateDrug");

        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(getMockResponse().getContentAsString()).isNotEmpty();
        JsonNode body = OBJECT_MAPPER.readTree(getMockResponse().getContentAsString());
        assertThat(body.path("takeMax").asDouble()).isEqualTo(1000d);
        assertThat(body.path("duration").asText()).isEqualTo("30");
        assertThat(body.path("durationUnit").asText()).isEqualTo("D");
        assertThat(body.path("calQuantity").asText()).isEqualTo("30000");
    }

    /** The quantity callback divides by the exact interval of a periodic frequency: one dose every three months lasts three months. */
    @Test
    void shouldDeriveWholeMonths_whenUpdateQtyFollowsAQuarterlyDose() throws Exception {
        RxSessionBean bean = stageReRxSession(1001);
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
        rx.setRandomId(123);
        rx.setSpecial("Take 1 tab po q3month");
        RxUtil.instrucParser(rx);
        bean.getStashList().add(rx);
        addRequestParameter("demographicNo", "1001");
        addRequestParameter("action", "updateQty");
        addRequestParameter("randomId", "123");
        addRequestParameter("quantity", "1");

        executeActionMethod(action, "updateDrug");

        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        JsonNode body = OBJECT_MAPPER.readTree(getMockResponse().getContentAsString());
        assertThat(body.path("duration").asText()).isEqualTo("3");
        assertThat(body.path("durationUnit").asText()).isEqualTo("M");
        assertThat(body.path("calQuantity").asText()).isEqualTo("1");
    }

    @ParameterizedTest
    @CsvSource({"7.5, 75", "12.5, 125", "7.49, 74"})
    void shouldDeriveWholeDays_whenUpdateQtyFollowsADecimalDose(String quantity, String days) throws Exception {
        RxSessionBean bean = stageReRxSession(1001);
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
        rx.setRandomId(123);
        rx.setSpecial("Take 0.1 tab po od");
        RxUtil.instrucParser(rx);
        bean.getStashList().add(rx);
        addRequestParameter("demographicNo", "1001");
        addRequestParameter("action", "updateQty");
        addRequestParameter("randomId", "123");
        addRequestParameter("quantity", quantity);

        executeActionMethod(action, "updateDrug");

        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        JsonNode body = OBJECT_MAPPER.readTree(getMockResponse().getContentAsString());
        assertThat(body.path("duration").asText()).isEqualTo(days);
        assertThat(body.path("durationUnit").asText()).isEqualTo("D");
        assertThat(body.path("calQuantity").asText()).isEqualTo(quantity);
    }

    /** The quantity callback divides by the stored numeric dose, not its three-decimal text: two tablets at two thirds a day last three days. */
    @Test
    void shouldDeriveWholeDays_whenUpdateQtyFollowsAThirdsDose() throws Exception {
        RxSessionBean bean = stageReRxSession(1001);
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
        rx.setRandomId(123);
        rx.setSpecial("Take 2/3 tab po daily");
        RxUtil.instrucParser(rx);
        bean.getStashList().add(rx);
        addRequestParameter("demographicNo", "1001");
        addRequestParameter("action", "updateQty");
        addRequestParameter("randomId", "123");
        addRequestParameter("quantity", "2");

        executeActionMethod(action, "updateDrug");

        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        JsonNode body = OBJECT_MAPPER.readTree(getMockResponse().getContentAsString());
        assertThat(body.path("takeMax").asDouble()).isCloseTo(2d / 3, within(1e-6));
        assertThat(body.path("duration").asText()).isEqualTo("3");
        assertThat(body.path("durationUnit").asText()).isEqualTo("D");
    }

    /**
     * A staged prescription that carries its own administered unit keeps the amount typed
     * with per-dose syntax, so the structured dose the export reads agrees with the directions.
     */
    @Test
    void shouldPreserveStoredDoseUnit_whenExplicitGramDoseIsParsed() throws Exception {
        RxSessionBean bean = stageReRxSession(1001);
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
        rx.setRandomId(123);
        rx.setUnit("gm");
        rx.setDosage("");
        rx.setCustomName("Polyethylene glycol powder");
        bean.getStashList().add(rx);
        addRequestParameter("demographicNo", "1001");
        addRequestParameter("action", "parseInstructions");
        addRequestParameter("randomId", "123");
        addRequestParameter("instruction", "Take 17 g per dose PO daily x 7 days");

        executeActionMethod(action, "updateDrug");

        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        JsonNode body = OBJECT_MAPPER.readTree(getMockResponse().getContentAsString());
        assertThat(body.path("takeMin").asDouble()).isEqualTo(17d);
        assertThat(body.path("takeMax").asDouble()).isEqualTo(17d);
        assertThat(body.path("calQuantity").asText()).isEqualTo("119");
        RxPrescriptionData.Prescription staged = bean.getStashItem2(123);
        assertThat(staged.getTakeMin()).isEqualTo(17f);
        assertThat(staged.getUnit()).isEqualTo("gm");
        assertThat(staged.getDosage()).isEmpty();
        assertThat(staged.getSpecial()).isEqualTo("Take 17 g per dose PO daily x 7 days");
    }

    /** A fraction is carried exactly to the final rounding, so an exact course total is not inflated. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "5/6 tab PO daily x 6 days | 5 | 6 | 5",
        "5/3 tab PO TID x 1 days | 5 | 3 | 5",
        "1/2 tab PO daily x 7 days | 1 | 2 | 4"
    })
    void shouldRoundFractionDoses_atTheFinalDivision(String instruction, int numerator, int denominator,
            String quantity) throws Exception {
        RxSessionBean bean = stageReRxSession(1001);
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
        rx.setRandomId(123);
        bean.getStashList().add(rx);
        addRequestParameter("demographicNo", "1001");
        addRequestParameter("action", "parseInstructions");
        addRequestParameter("randomId", "123");
        addRequestParameter("instruction", instruction);

        executeActionMethod(action, "updateDrug");

        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        JsonNode body = OBJECT_MAPPER.readTree(getMockResponse().getContentAsString());
        double dose = (double) numerator / denominator;
        assertThat(body.path("takeMin").asDouble()).isCloseTo(dose, within(1e-6));
        assertThat(body.path("takeMax").asDouble()).isCloseTo(dose, within(1e-6));
        assertThat(body.path("calQuantity").asText()).isEqualTo(quantity);
        assertThat(bean.getStashItem2(123).getQuantity()).isEqualTo(quantity);
    }

    @Test
    @DisplayName("should reject long term status update when drug belongs to another demographic")
    void shouldRejectLongTermStatusUpdate_whenDrugBelongsToAnotherDemographic() throws Exception {
        int requestedDemographicNo = 1001;
        int drugOwnerDemographicNo = 2002;
        int drugId = 3003;

        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(requestedDemographicNo);
        RxSessionBeanResolver.register(getMockSession(), bean);
        // Name the bean's own patient: the long-term toggle requires it (#3875), so the drug
        // ownership check below is what refuses this request.
        addRequestParameter("demographicNo", String.valueOf(requestedDemographicNo));
        addRequestParameter("ltDrugId", String.valueOf(drugId));
        addRequestParameter("isLongTerm", "true");

        Drug drug = new Drug();
        drug.setId(drugId);
        drug.setProviderNo("999998");
        drug.setDemographicId(drugOwnerDemographicNo);
        drug.setSpecial("Take one tablet daily");
        drug.setScriptNo(4004);
        when(mockDrugDao.find(drugId)).thenReturn(drug);

        String result = executeActionMethod(action, "updateLongTermStatus");

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        verify(mockDrugDao, never()).persist(any(Drug.class));
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class), any());
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class));
    }

    @Test
    @DisplayName("should update long term status when drug belongs to current demographic")
    void shouldUpdateLongTermStatus_whenDrugBelongsToCurrentDemographic() throws Exception {
        int demographicNo = 1001;
        int drugId = 3003;
        int scriptNo = 4004;

        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        RxSessionBeanResolver.register(getMockSession(), bean);
        // The long-term toggle only acts for the patient the request names (#3875).
        addRequestParameter("demographicNo", String.valueOf(demographicNo));
        addRequestParameter("ltDrugId", String.valueOf(drugId));
        addRequestParameter("isLongTerm", "true");

        Drug drug = new Drug();
        drug.setId(drugId);
        drug.setProviderNo("999998");
        drug.setDemographicId(demographicNo);
        drug.setSpecial("Take one tablet daily");
        drug.setScriptNo(scriptNo);
        drug.setTakeMin(2f);
        drug.setTakeMax(0f);
        drug.setRxDate(new java.util.Date());
        drug.setDuration("28");
        drug.setDurUnit("D");
        drug.setEndDate(null);
        when(mockDrugDao.find(drugId)).thenReturn(drug);
        when(mockDrugDao.getMaxPosition(demographicNo)).thenReturn(0);
        doAnswer(invocation -> {
            Drug savedDrug = invocation.getArgument(0);
            savedDrug.setId(5005);
            return null;
        }).when(mockDrugDao).persist(any(Drug.class));
        when(mockRxManager.archiveDrug(
                any(),
                eq(drugId),
                eq(demographicNo),
                eq(Drug.ARCHIVED_REASON_LT_ENABLED), any())).thenReturn(true);

        String result = executeActionMethod(action, "updateLongTermStatus");

        // JSON is written directly, so Struts processing ends with NONE rather than a bare null.
        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        JsonNode responseBody = OBJECT_MAPPER.readTree(getMockResponse().getContentAsString());
        assertThat(responseBody.get("success").asBoolean()).isTrue();

        ArgumentCaptor<Drug> savedDrug = ArgumentCaptor.forClass(Drug.class);
        verify(mockDrugDao).persist(savedDrug.capture());
        assertThat(savedDrug.getValue().getDemographicId()).isEqualTo(demographicNo);
        assertThat(savedDrug.getValue().isLongTerm()).isTrue();
        assertThat(savedDrug.getValue().getEndDate()).isNull();
        assertThat(savedDrug.getValue().getTakeMax()).isZero();
        verify(mockDrugDao).copyVersionDetails(drugId, 5005, true, true);
        assertThat(savedDrug.getValue().getShortTerm()).isFalse();
        // The toggled source is archived at its long-term copy's create_date (#6480).
        assertThat(savedDrug.getValue().getCreateDate()).isNotNull();
        verify(mockRxManager).archiveDrug(
                any(),
                eq(drugId),
                eq(demographicNo),
                eq(Drug.ARCHIVED_REASON_LT_ENABLED), eq(savedDrug.getValue().getCreateDate()));
    }

    @Test
    @DisplayName("should refuse already-archived drug and report failure when archival fails in updateLongTermStatus")
    void shouldRefuseArchivedDrugAndRollbackOnArchivalFailure_inUpdateLongTermStatus() throws Exception {
        int demographicNo = 1001;
        int drugId = 3004;

        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        RxSessionBeanResolver.register(getMockSession(), bean);
        addRequestParameter("demographicNo", String.valueOf(demographicNo));
        addRequestParameter("ltDrugId", String.valueOf(drugId));
        addRequestParameter("isLongTerm", "true");

        Drug archivedDrug = new Drug();
        archivedDrug.setId(drugId);
        archivedDrug.setProviderNo("999998");
        archivedDrug.setDemographicId(demographicNo);
        archivedDrug.setSpecial("Take one tablet daily");
        archivedDrug.archive("allergy", new java.util.Date());
        when(mockDrugDao.find(drugId)).thenReturn(archivedDrug);

        String result = executeActionMethod(action, "updateLongTermStatus");
        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(OBJECT_MAPPER.readTree(getMockResponse().getContentAsString()).get("success").asBoolean()).isFalse();
        verify(mockDrugDao, never()).persist(any(Drug.class));
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class), any());
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class));

        // Active drug whose archival fails must roll back and report success=false.
        int activeDrugId = 3005;
        getMockResponse().reset();
        addRequestParameter("demographicNo", String.valueOf(demographicNo));
        addRequestParameter("ltDrugId", String.valueOf(activeDrugId));
        addRequestParameter("isLongTerm", "false");
        Drug activeDrug = new Drug();
        activeDrug.setId(activeDrugId);
        activeDrug.setProviderNo("999998");
        activeDrug.setDemographicId(demographicNo);
        activeDrug.setSpecial("Take one tablet daily");
        activeDrug.setScriptNo(4005);
        when(mockDrugDao.find(activeDrugId)).thenReturn(activeDrug);
        when(mockDrugDao.getMaxPosition(demographicNo)).thenReturn(0);
        doAnswer(invocation -> {
            Drug savedDrug = invocation.getArgument(0);
            savedDrug.setId(5006);
            return null;
        }).when(mockDrugDao).persist(any(Drug.class));
        when(mockRxManager.archiveDrug(
                any(),
                eq(activeDrugId),
                eq(demographicNo),
                eq(Drug.ARCHIVED_REASON_LT_DISABLED), any())).thenReturn(false);

        var txManager = org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class);
        var status = new org.springframework.transaction.support.SimpleTransactionStatus();
        when(txManager.getTransaction(any())).thenReturn(status);
        replaceSpringUtilsBean(org.springframework.transaction.PlatformTransactionManager.class, txManager);
        var versions = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.class);
        replaceSpringUtilsBean(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.class, versions);
        String rollbackResult = executeActionMethod(action, "updateLongTermStatus");
        assertThat(rollbackResult).isEqualTo(ActionSupport.NONE);
        assertThat(OBJECT_MAPPER.readTree(getMockResponse().getContentAsString()).get("success").asBoolean()).isFalse();
        var writes = org.mockito.Mockito.inOrder(mockDrugDao, mockRxManager);
        writes.verify(mockDrugDao).persist(any(Drug.class));
        writes.verify(mockRxManager).archiveDrug(any(), eq(activeDrugId), eq(demographicNo), eq(Drug.ARCHIVED_REASON_LT_DISABLED), any());
        assertThat(status.isRollbackOnly()).isTrue();
        verify(txManager).commit(status);

        getMockResponse().reset();
        var racingTransaction = new org.springframework.transaction.support.SimpleTransactionStatus();
        when(txManager.getTransaction(any())).thenReturn(racingTransaction);
        when(mockRxManager.archiveDrug(any(), eq(activeDrugId), eq(demographicNo), any(String.class), any()))
                .thenThrow(new io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict());
        assertThat(executeActionMethod(action, "updateLongTermStatus")).isEqualTo(ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(409);
        assertThat(OBJECT_MAPPER.readTree(getMockResponse().getContentAsString()).get("error").asText()).isEqualTo("RX_SOURCE_CHANGED");
        verify(txManager).rollback(racingTransaction);

        getMockResponse().reset();
        var concurrentCorrection = new org.springframework.transaction.support.SimpleTransactionStatus();
        when(txManager.getTransaction(any())).thenReturn(concurrentCorrection);
        org.mockito.Mockito.clearInvocations(mockDrugDao, mockRxManager);
        org.mockito.Mockito.doThrow(new io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict())
                .when(versions).checkSources(eq(demographicNo), any());
        assertThat(executeActionMethod(action, "updateLongTermStatus")).isEqualTo(ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(409);
        verify(mockDrugDao, never()).persist(any(Drug.class));
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class), any());
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class));
        verify(txManager).rollback(concurrentCorrection);
    }

    // Re-prescribe staging and archival (cross-patient guards)
    @Test
    @DisplayName("should reject re-Rx staging when drug belongs to another demographic")
    void shouldRejectReRxStaging_whenDrugBelongsToAnotherDemographic() throws Exception {
        int sessionDemographicNo = 1001;
        int drugOwnerDemographicNo = 2002;
        int drugId = 3003;

        RxSessionBean bean = stageReRxRequest(sessionDemographicNo, "addToReRxDrugIdList", String.valueOf(drugId));
        when(mockDrugDao.find(drugId)).thenReturn(drugOwnedBy(drugId, drugOwnerDemographicNo));

        String result = executeActionMethod(action, "updateReRxDrug");

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(bean.getReRxDrugIdList()).isEmpty();
    }

    @Test
    @DisplayName("should stage re-Rx drug when drug belongs to current demographic")
    void shouldStageReRxDrug_whenDrugBelongsToCurrentDemographic() throws Exception {
        int demographicNo = 1001;
        int drugId = 3003;

        RxSessionBean bean = stageReRxRequest(demographicNo, "addToReRxDrugIdList", String.valueOf(drugId));
        when(mockDrugDao.find(drugId)).thenReturn(drugOwnedBy(drugId, demographicNo));

        String result = executeActionMethod(action, "updateReRxDrug");

        assertThat(result).isNull();
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(bean.getReRxDrugIdList()).containsExactly(String.valueOf(drugId));
    }

    @Test
    @DisplayName("should keep the cursor on the same card when a ReRx card before it is removed")
    void shouldKeepCursorOnSameCard_whenReRxCardBeforeCursorRemoved() throws Exception {
        // removeFromReRxDrugIdList removed the card with an iterator, bypassing removeStashItem's
        // cursor adjustment, so the cursor then pointed one card too far (#3908).
        RxSessionBean bean = stageReRxRequest(1001, "removeFromReRxDrugIdList", "3003");
        bean.addReRxDrugIdList("3003");
        RxPrescriptionData.Prescription reRxCard = new RxPrescriptionData.Prescription(0, "999998", 1001);
        reRxCard.setDrugReferenceId(3003);
        RxPrescriptionData.Prescription second = new RxPrescriptionData.Prescription(0, "999998", 1001);
        RxPrescriptionData.Prescription edited = new RxPrescriptionData.Prescription(0, "999998", 1001);
        bean.getStashList().add(reRxCard);
        bean.getStashList().add(second);
        bean.getStashList().add(edited);
        bean.setStashIndex(2);

        executeActionMethod(action, "updateReRxDrug");

        assertThat(bean.getStashList()).containsExactly(second, edited);
        assertThat(bean.getStashIndex()).isEqualTo(1);
        assertThat(bean.getCurrentStashItem()).isSameAs(edited);
        assertThat(bean.getReRxDrugIdList()).isEmpty();
    }

    @Test
    @DisplayName("should reject re-Rx staging when drug id is malformed")
    void shouldRejectReRxStaging_whenDrugIdMalformed() throws Exception {
        RxSessionBean bean = stageReRxRequest(1001, "addToReRxDrugIdList", "not-a-number");

        String result = executeActionMethod(action, "updateReRxDrug");

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(bean.getReRxDrugIdList()).isEmpty();
        verify(mockDrugDao, never()).find(anyInt());
    }

    @Test
    @DisplayName("should reject re-Rx staging when drug does not exist")
    void shouldRejectReRxStaging_whenDrugNotFound() throws Exception {
        int drugId = 3003;

        RxSessionBean bean = stageReRxRequest(1001, "addToReRxDrugIdList", String.valueOf(drugId));
        when(mockDrugDao.find(drugId)).thenReturn(null);

        String result = executeActionMethod(action, "updateReRxDrug");

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(bean.getReRxDrugIdList()).isEmpty();
    }

    @Test
    @DisplayName("should not archive drug when staged drug belongs to another demographic")
    void shouldNotArchiveDrug_whenStagedDrugBelongsToAnotherDemographic() {
        int demographicNo = 1001;
        int ownedDrugId = 3003;
        int foreignDrugId = 4004;

        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        bean.getReRxDrugIdList().add(String.valueOf(foreignDrugId));
        bean.getReRxDrugIdList().add(String.valueOf(ownedDrugId));

        // archiveDrug() rejects the drug owned by another patient and accepts the current one.
        when(mockRxManager.archiveDrug(any(), eq(foreignDrugId), eq(demographicNo), eq(Drug.REPRESCRIBED), any()))
                .thenReturn(false);
        when(mockRxManager.archiveDrug(any(), eq(ownedDrugId), eq(demographicNo), eq(Drug.REPRESCRIBED), any()))
                .thenReturn(true);

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            action.archiveReRxDrugs(mockLoggedInInfo, bean, Set.of(foreignDrugId, ownedDrugId), java.util.Map.of(),
                    "127.0.0.1", "audit");

            commitAuditTransaction(logAction);
            verifyNotAudited(logAction, foreignDrugId);
            verifyAudited(logAction, ownedDrugId);
        }

        // A cross-patient rejection must not stop the remaining staged drugs being archived.
        verify(mockRxManager).archiveDrug(any(), eq(ownedDrugId), eq(demographicNo), eq(Drug.REPRESCRIBED), any());
        verify(mockDrugDao, never()).merge(any(Drug.class));
    }

    private Drug drugRow(int id, int demographicNo, boolean archived, String reason) {
        Drug drug = new Drug();
        drug.setId(id);
        drug.setDemographicId(demographicNo);
        drug.setArchived(archived);
        drug.setArchivedReason(reason);
        return drug;
    }

    @Test
    @DisplayName("should keep the archive reason when the re-Rx source was discontinued in another window (#5987)")
    void shouldKeepArchiveReason_whenReRxSourceAlreadyArchived() {
        int demographicNo = 1001;
        int discontinuedId = 3003;
        int activeId = 4004;

        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        bean.getReRxDrugIdList().add(String.valueOf(discontinuedId));
        bean.getReRxDrugIdList().add(String.valueOf(activeId));
        when(mockDrugDao.find(discontinuedId)).thenReturn(drugRow(discontinuedId, demographicNo, true, "discontinued"));
        when(mockDrugDao.find(activeId)).thenReturn(drugRow(activeId, demographicNo, false, null));
        when(mockRxManager.archiveDrug(any(), eq(activeId), eq(demographicNo), eq(Drug.REPRESCRIBED), eq(null)))
                .thenReturn(true);

        boolean complete;
        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            complete = action.archiveReRxDrugs(mockLoggedInInfo, bean, Set.of(discontinuedId, activeId), java.util.Map.of(),
                    "127.0.0.1", "audit");

            commitAuditTransaction(logAction);
            // Renewal is audited, but the existing discontinuation is left as it was.
            logAction.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.REPRESCRIBE),
                    any(), eq("drugid=" + discontinuedId), any(), any(), any()));
            logAction.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.DISCONTINUE),
                    any(), eq("drugid=" + discontinuedId), any(), any(), any()), never());
            verifyAudited(logAction, activeId);
        }

        // Already settled is not a failure, and it must not stop the other source being archived.
        assertThat(complete).isTrue();
        verify(mockRxManager).archiveDrug(any(), eq(discontinuedId), eq(demographicNo), eq(Drug.REPRESCRIBED), eq(null));
        verify(mockRxManager).archiveDrug(any(), eq(activeId), eq(demographicNo), eq(Drug.REPRESCRIBED), eq(null));
        verify(mockDrugDao, never()).merge(any(Drug.class));
    }

    @Test
    @DisplayName("should still archive an active re-Rx source with the represcribed reason")
    void shouldArchiveReRxSource_whenSourceStillActive() {
        int demographicNo = 1001;
        int sourceId = 3003;
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        bean.getReRxDrugIdList().add(String.valueOf(sourceId));
        when(mockDrugDao.find(sourceId)).thenReturn(drugRow(sourceId, demographicNo, false, null));
        when(mockRxManager.archiveDrug(any(), eq(sourceId), eq(demographicNo), eq(Drug.REPRESCRIBED), eq(null)))
                .thenReturn(true);

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            assertThat(action.archiveReRxDrugs(mockLoggedInInfo, bean, Set.of(sourceId), java.util.Map.of(), "127.0.0.1", "audit"))
                    .isTrue();
            commitAuditTransaction(logAction);
            verifyAudited(logAction, sourceId);
        }
        verify(mockRxManager).archiveDrug(any(), eq(sourceId), eq(demographicNo), eq(Drug.REPRESCRIBED), eq(null));
    }

    @Test
    @DisplayName("should leave an archived row of another patient to archiveDrug's refusal")
    void shouldReportRefusal_whenArchivedSourceBelongsToAnotherPatient() {
        int demographicNo = 1001;
        int foreignId = 4004;
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        bean.getReRxDrugIdList().add(String.valueOf(foreignId));
        // Archived, but owned by patient 2002: not this patient's settled row, so the manager decides.
        when(mockDrugDao.find(foreignId)).thenReturn(drugRow(foreignId, 2002, true, "discontinued"));
        when(mockRxManager.archiveDrug(any(), eq(foreignId), eq(demographicNo), eq(Drug.REPRESCRIBED), eq(null)))
                .thenReturn(false);

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            assertThat(action.archiveReRxDrugs(mockLoggedInInfo, bean, Set.of(foreignId), java.util.Map.of(), "127.0.0.1", "audit"))
                    .isFalse();
            commitAuditTransaction(logAction);
            verifyNotAudited(logAction, foreignId);
        }
        verify(mockRxManager).archiveDrug(any(), eq(foreignId), eq(demographicNo), eq(Drug.REPRESCRIBED), eq(null));
    }

    @Test
    @DisplayName("should report failure and keep going when the re-Rx source lookup throws")
    void shouldContinueArchival_whenSourceLookupThrows() {
        int demographicNo = 1001;
        int brokenId = 3003;
        int activeId = 4004;
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        bean.getReRxDrugIdList().add(String.valueOf(brokenId));
        bean.getReRxDrugIdList().add(String.valueOf(activeId));
        when(mockDrugDao.find(brokenId)).thenThrow(new RuntimeException("lookup failed"));
        when(mockDrugDao.find(activeId)).thenReturn(drugRow(activeId, demographicNo, false, null));
        when(mockRxManager.archiveDrug(any(), eq(activeId), eq(demographicNo), eq(Drug.REPRESCRIBED), eq(null)))
                .thenReturn(true);

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            assertThat(action.archiveReRxDrugs(mockLoggedInInfo, bean, Set.of(brokenId, activeId), java.util.Map.of(),
                    "127.0.0.1", "audit")).isFalse();
            commitAuditTransaction(logAction);
            verifyNotAudited(logAction, brokenId);
            verifyAudited(logAction, activeId);
        }
        verify(mockRxManager).archiveDrug(any(), eq(brokenId), eq(demographicNo), eq(Drug.REPRESCRIBED), eq(null));
    }

    @Test
    @DisplayName("should archive staged drugs when all belong to current demographic")
    void shouldArchiveStagedDrugs_whenAllBelongToCurrentDemographic() {
        int demographicNo = 1001;
        int firstDrugId = 3003;
        int secondDrugId = 4004;

        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        bean.getReRxDrugIdList().add(String.valueOf(firstDrugId));
        bean.getReRxDrugIdList().add(String.valueOf(secondDrugId));

        when(mockRxManager.archiveDrug(any(), anyInt(), eq(demographicNo), eq(Drug.REPRESCRIBED), any()))
                .thenReturn(true);

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            action.archiveReRxDrugs(mockLoggedInInfo, bean, Set.of(firstDrugId, secondDrugId), java.util.Map.of(),
                    "127.0.0.1", "audit");

            commitAuditTransaction(logAction);
            verifyAudited(logAction, firstDrugId);
            verifyAudited(logAction, secondDrugId);
        }

        verify(mockRxManager).archiveDrug(any(), eq(firstDrugId), eq(demographicNo), eq(Drug.REPRESCRIBED), any());
        verify(mockRxManager).archiveDrug(any(), eq(secondDrugId), eq(demographicNo), eq(Drug.REPRESCRIBED), any());
        // Archival goes through the manager, never a direct row mutation.
        verify(mockDrugDao, never()).merge(any(Drug.class));
    }

    @Test
    @DisplayName("should skip archival when staged drug id is malformed")
    void shouldSkipArchival_whenStagedDrugIdMalformed() {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(1001);
        bean.getReRxDrugIdList().add("not-a-number");

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            action.archiveReRxDrugs(mockLoggedInInfo, bean, Set.of(), java.util.Map.of(), "127.0.0.1", "audit");

            // A skipped drug is never archived, so it must not appear in the audit trail either.
            logAction.verifyNoInteractions();
        }

        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class), any());
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class));
        verify(mockDrugDao, never()).merge(any(Drug.class));
    }

    @Test
    @DisplayName("should reject re-Rx update when action parameter is missing")
    void shouldRejectReRxUpdate_whenActionMissing() throws Exception {
        RxSessionBean bean = stageReRxSession(1001);
        addRequestParameter("demographicNo", "1001");
        addRequestParameter("reRxDrugId", "3003");

        String result = executeActionMethod(action, "updateReRxDrug");

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(bean.getReRxDrugIdList()).isEmpty();
        // Rejection happens before any lookup, so the drug is never read.
        verify(mockDrugDao, never()).find(anyInt());
    }

    @Test
    @DisplayName("should reject re-Rx update when action is unrecognized")
    void shouldRejectReRxUpdate_whenActionUnrecognized() throws Exception {
        RxSessionBean bean = stageReRxRequest(1001, "bogusAction", "3003");

        String result = executeActionMethod(action, "updateReRxDrug");

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(bean.getReRxDrugIdList()).isEmpty();
        verify(mockDrugDao, never()).find(anyInt());
    }

    @Test
    @DisplayName("should reject re-Rx update when request method is GET")
    void shouldRejectReRxUpdate_whenMethodIsGet() throws Exception {
        RxSessionBean bean = stageReRxSession(1001);
        addRequestParameter("action", "addToReRxDrugIdList");
        addRequestParameter("reRxDrugId", "3003");
        mockRequest.setMethod("GET");

        String result = executeActionMethod(action, "updateReRxDrug");

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        // CSRFGuard does not cover GET, so the rejection has to land before anything is staged.
        assertThat(bean.getReRxDrugIdList()).isEmpty();
        verify(mockDrugDao, never()).find(anyInt());
    }

    @Test
    @DisplayName("should reject re-Rx update when request method is HEAD")
    void shouldRejectReRxUpdate_whenMethodIsHead() throws Exception {
        RxSessionBean bean = stageReRxSession(1001);
        addRequestParameter("action", "addToReRxDrugIdList");
        addRequestParameter("reRxDrugId", "3003");
        mockRequest.setMethod("HEAD");

        String result = executeActionMethod(action, "updateReRxDrug");

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(bean.getReRxDrugIdList()).isEmpty();
        verify(mockDrugDao, never()).find(anyInt());
    }

    @Test
    @DisplayName("should not stage a re-Rx drug on the fallback patient when the request names none")
    void shouldRefuseReRxStaging_whenRequestNamesNoPatient() throws Exception {
        int drugId = 3003;
        RxSessionBean beanA = stageReRxSession(1001);
        // Patient B's Rx page was opened last, so B is the no-patient fallback.
        RxSessionBean beanB = stageReRxSession(2002);
        addRequestParameter("action", "addToReRxDrugIdList");
        addRequestParameter("reRxDrugId", String.valueOf(drugId));
        when(mockDrugDao.find(drugId)).thenReturn(drugOwnedBy(drugId, 2002));

        executeActionMethod(action, "updateReRxDrug");

        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(getMockResponse().getRedirectedUrl()).isNull();
        assertThat(beanA.getReRxDrugIdList()).isEmpty();
        assertThat(beanB.getReRxDrugIdList()).isEmpty();
    }

    @Test
    @DisplayName("should not restage drug when it is already staged")
    void shouldNotRestage_whenDrugAlreadyStaged() throws Exception {
        int demographicNo = 1001;
        int drugId = 3003;

        RxSessionBean bean = stageReRxRequest(demographicNo, "addToReRxDrugIdList", String.valueOf(drugId));
        bean.getReRxDrugIdList().add(String.valueOf(drugId));

        String result = executeActionMethod(action, "updateReRxDrug");

        // A double-click must not 403: the name is valid, only the list state makes it a no-op.
        assertThat(result).isNull();
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(bean.getReRxDrugIdList()).containsExactly(String.valueOf(drugId));
    }

    @Test
    @DisplayName("should skip archival when staged drug id is null")
    void shouldSkipArchival_whenStagedDrugIdNull() {
        int demographicNo = 1001;
        int ownedDrugId = 3003;

        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        bean.getReRxDrugIdList().add(null);
        bean.getReRxDrugIdList().add(String.valueOf(ownedDrugId));

        when(mockRxManager.archiveDrug(any(), eq(ownedDrugId), eq(demographicNo), eq(Drug.REPRESCRIBED), any()))
                .thenReturn(true);

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            action.archiveReRxDrugs(mockLoggedInInfo, bean, Set.of(ownedDrugId), java.util.Map.of(), "127.0.0.1", "audit");

            commitAuditTransaction(logAction);
            verifyAudited(logAction, ownedDrugId);
        }

        // The null entry must be stepped over: throwing here would strand every later drug.
        verify(mockRxManager).archiveDrug(any(), eq(ownedDrugId), eq(demographicNo), eq(Drug.REPRESCRIBED), any());
        verify(mockDrugDao, never()).merge(any(Drug.class));
    }

    // #3869: an empty save, or a ticked-but-unstaged ReRx, must never archive the source drug.
    @Test
    @DisplayName("should not archive a staged re-Rx drug that was not re-prescribed in this save")
    void shouldNotArchiveReRxDrug_whenNotRePrescribedInThisSave() {
        int demographicNo = 1001;
        int tickedOnlyDrugId = 3003;
        int savedDrugId = 4004;

        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        bean.getReRxDrugIdList().add(String.valueOf(tickedOnlyDrugId));
        bean.getReRxDrugIdList().add(String.valueOf(savedDrugId));

        when(mockRxManager.archiveDrug(any(), anyInt(), eq(demographicNo), eq(Drug.REPRESCRIBED), any()))
                .thenReturn(true);

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            action.archiveReRxDrugs(mockLoggedInInfo, bean, Set.of(savedDrugId), java.util.Map.of(), "127.0.0.1", "audit");

            commitAuditTransaction(logAction);
            verifyNotAudited(logAction, tickedOnlyDrugId);
            verifyAudited(logAction, savedDrugId);
        }

        verify(mockRxManager, never()).archiveDrug(any(), eq(tickedOnlyDrugId), anyInt(), any(String.class), any());
        verify(mockRxManager, never()).archiveDrug(any(), eq(tickedOnlyDrugId), anyInt(), any(String.class));
        verify(mockRxManager).archiveDrug(any(), eq(savedDrugId), eq(demographicNo), eq(Drug.REPRESCRIBED), any());
    }

    @Test
    @DisplayName("should keep archiving later drugs when archiveDrug throws for one of them")
    void shouldContinueArchival_whenArchiveDrugThrows() {
        int demographicNo = 1001;
        int deniedDrugId = 3003;
        int ownedDrugId = 4004;

        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        bean.getReRxDrugIdList().add(String.valueOf(deniedDrugId));
        bean.getReRxDrugIdList().add(String.valueOf(ownedDrugId));

        when(mockRxManager.archiveDrug(any(), eq(deniedDrugId), eq(demographicNo), eq(Drug.REPRESCRIBED), any()))
                .thenThrow(new RuntimeException("denied"));
        when(mockRxManager.archiveDrug(any(), eq(ownedDrugId), eq(demographicNo), eq(Drug.REPRESCRIBED), any()))
                .thenReturn(true);

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            action.archiveReRxDrugs(mockLoggedInInfo, bean, Set.of(deniedDrugId, ownedDrugId), java.util.Map.of(),
                    "127.0.0.1", "audit");

            commitAuditTransaction(logAction);
            verifyNotAudited(logAction, deniedDrugId);
            verifyAudited(logAction, ownedDrugId);
        }
    }

    @Test
    @DisplayName("should keep the pending reprint when the submission names no staged card")
    void shouldKeepReprint_whenSaveIsEmpty() throws Exception {
        // An empty or stale save is refused as a no-op; it must not end the reprint the prescriber
        // still has open for this patient (Copilot review on #3908).
        RxSessionBean bean = stageReRxSession(1001);
        RxSessionBean reprint = new RxSessionBean();
        reprint.setDemographicNo(1001);
        RxReprintWorkspace.store(getMockSession(), reprint, "reprint comment");
        addRequestParameter("demographicNo", "1001");

        String result = executeActionMethod(action, "updateSaveAllDrugs");

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(RxReprintWorkspace.find(getMockSession(), 1001)).isNotNull();
        assertThat(bean.getStashSize()).isZero();
    }

    @Test
    @DisplayName("should neither save nor archive when the stash is empty")
    void shouldSkipSaveAndArchival_whenStashEmpty() {
        RxSessionBean bean = stageReRxSession(1001);
        bean.getReRxDrugIdList().add("3003");
        addRequestParameter("demographicNo", "1001");

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            action.saveDrug(getMockRequest());

            logAction.verifyNoInteractions();
        }

        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class), any());
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class));
        verify(mockDrugDao, never()).merge(any(Drug.class));
        assertThat(getMockRequest().getAttribute("scriptId")).isNull();
        // The ReRx selection survives so the prescriber can still stage it.
        assertThat(bean.getReRxDrugIdList()).containsExactly("3003");
    }

    @Test
    @DisplayName("should archive the re-prescribed sources once and clear the ReRx list when the stash is persisted")
    void shouldArchiveSourcesAndClearReRxList_whenStashPersisted() {
        // persistStash is the one persistence every save path uses (updateSaveAllDrugs,
        // updateAndPrint, the write-script fallback), so the ReRx invariant holds on all of them,
        // and a second save from the same window cannot archive the sources again (#3908).
        RxSessionBean bean = stageReRxSession(1001);
        bean.setProviderNo("999998");
        bean.getReRxDrugIdList().add("3003");
        bean.getReRxDrugIdList().add("4004"); // ticked but never staged: stays active
        RxPrescriptionData.Prescription replacement = new RxPrescriptionData.Prescription(0, "999998", 1001);
        replacement.setDrugReferenceId(3003);
        replacement.setBrandName("SOURCE DRUG");
        bean.getStashList().add(replacement);
        doAnswer(invocation -> {
            Drug savedDrug = invocation.getArgument(0);
            savedDrug.setId(5005);
            return null;
        }).when(mockDrugDao).persist(any(Drug.class));
        when(mockRxManager.archiveDrug(any(), eq(3003), eq(1001), eq(Drug.REPRESCRIBED), any())).thenReturn(true);

        String scriptId;
        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class);
             var _ =
                     org.mockito.Mockito.mockConstruction(io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.class,
                             (mock, context) -> when(mock.saveScript(any(), any())).thenReturn("77"))) {
            scriptId = action.persistStash(mockLoggedInInfo, bean);
            // Every stash save now commits its own REQUIRES_NEW transaction before returning.
            // Its audit must already be queued, independently of the enclosing test transaction.
            verifyAudited(logAction, 3003);
        }

        assertThat(scriptId).isEqualTo("77");
        assertThat(replacement.getScript_no()).isEqualTo("77");
        verify(mockDrugDao).copyVersionDetails(3003, replacement.getDrugId(), false, false);
        verify(mockRxManager).archiveDrug(any(), eq(3003), eq(1001), eq(Drug.REPRESCRIBED), any());
        verify(mockRxManager, never()).archiveDrug(any(), eq(4004), anyInt(), any(String.class), any());
        verify(mockRxManager, never()).archiveDrug(any(), eq(4004), anyInt(), any(String.class));
        assertThat(bean.getReRxDrugIdList()).isEmpty();
    }

    // #3875: a save must name the prescribing window's patient; the no-patient fallback is read-only.
    @Test
    @DisplayName("should refuse a save that names no patient even though a fallback bean exists")
    void shouldRefuseSave_whenRequestNamesNoPatient() throws Exception {
        RxSessionBean beanA = stageReRxSession(1001);
        beanA.getReRxDrugIdList().add("3003");
        RxSessionBean beanB = stageReRxSession(2002);
        beanB.getReRxDrugIdList().add("4004");

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            String result = executeActionMethod(action, "updateSaveAllDrugs");

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
            logAction.verifyNoInteractions();
        }
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class), any());
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class));
        assertThat(beanB.getReRxDrugIdList()).containsExactly("4004");
    }

    @Test
    @DisplayName("should refuse a save for a patient whose Rx window is not open in this session")
    void shouldRefuseSave_whenNamedPatientHasNoRxBean() throws Exception {
        stageReRxSession(1001).getReRxDrugIdList().add("3003");
        addRequestParameter("demographicNo", "2002");

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            String result = executeActionMethod(action, "updateSaveAllDrugs");

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
            logAction.verifyNoInteractions();
        }
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class), any());
        verify(mockRxManager, never()).archiveDrug(any(), anyInt(), anyInt(), any(String.class));
    }

    @Test
    @DisplayName("should issue authoritative archival audits inside the clinical transaction")
    void shouldIssueAuditInsideTransaction_whenArchiving() {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(1001);
        bean.getReRxDrugIdList().add("3003");
        when(mockRxManager.archiveDrug(any(), eq(3003), eq(1001), eq(Drug.REPRESCRIBED), any())).thenReturn(true);
        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            assertThat(action.archiveReRxDrugs(mockLoggedInInfo, bean, Set.of(3003), java.util.Map.of(), "127.0.0.1", "audit")).isTrue();
            verifyAudited(logAction, 3003);
            TestTransaction.flagForRollback();
            TestTransaction.end();
            // Physical rollback of strict audit rows is exercised by RxSaveReceiptCommitIntegrationTest.
        }
        verify(mockRxManager).archiveDrug(any(), eq(3003), eq(1001), eq(Drug.REPRESCRIBED), any());
    }

    /**
     * These tests replace drug persistence/archival with mocks, so committing writes no fixture rows.
     * Keep the audit mock open through the real commit; authoritative audit calls now join that transaction.
     */
    private void commitAuditTransaction(MockedStatic<LogAction> logAction) {
        TestTransaction.flagForCommit();
        TestTransaction.end();
    }

    /**
     * Asserts an archived drug left the full audit trail: re-prescribed by the provider, then
     * discontinued by the system.
     */
    private void verifyAudited(MockedStatic<LogAction> logAction, int drugId) {
        logAction.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.REPRESCRIBE), any(),
                eq("drugid=" + drugId), any(), any(), any()));
        logAction.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.DISCONTINUE), any(),
                eq("drugid=" + drugId), any(), any(), any()));
    }

    /** Asserts a drug that was not archived left no audit trail of either kind. */
    private void verifyNotAudited(MockedStatic<LogAction> logAction, int drugId) {
        logAction.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.REPRESCRIBE), any(),
                eq("drugid=" + drugId), any(), any(), any()), never());
        logAction.verify(() -> LogAction.addLogStrict(any(), eq(LogConst.DISCONTINUE), any(),
                eq("drugid=" + drugId), any(), any(), any()), never());
    }

    /**
     * Puts an Rx session for {@code demographicNo} in place, without any request parameters.
     *
     * @return the session bean, so tests can assert on what did or did not get staged
     */
    private RxSessionBean stageReRxSession(int demographicNo) {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        RxSessionBeanResolver.register(getMockSession(), bean);
        return bean;
    }

    /**
     * Puts an Rx session for {@code demographicNo} in place and wires up the request parameters
     * the re-Rx staging endpoint reads.
     *
     * @return the session bean, so tests can assert on what did or did not get staged
     */
    private RxSessionBean stageReRxRequest(int demographicNo, String reRxAction, String drugId) {
        RxSessionBean bean = stageReRxSession(demographicNo);
        // Staging only acts on the patient the request names (#3875).
        addRequestParameter("demographicNo", String.valueOf(demographicNo));
        addRequestParameter("action", reRxAction);
        addRequestParameter("reRxDrugId", drugId);
        return bean;
    }

    /** Builds a persisted-looking drug row owned by {@code demographicNo}. */
    private Drug drugOwnedBy(int drugId, int demographicNo) {
        Drug drug = new Drug();
        drug.setId(drugId);
        drug.setProviderNo("999998");
        drug.setDemographicId(demographicNo);
        drug.setSpecial("Take one tablet daily");
        drug.setScriptNo(4004);
        return drug;
    }
}
