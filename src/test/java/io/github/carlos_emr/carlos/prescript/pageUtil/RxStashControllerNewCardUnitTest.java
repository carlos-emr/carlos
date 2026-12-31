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

import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxInteractionData;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Vector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Staging a catalogue drug keeps the name the prescriber picked exactly as it was chosen (#3952).
 *
 * <p>A name that is encoded before it is stored, {@code CHILDREN\'S ...} for {@code CHILDREN'S ...}, is staged,
 * saved and printed that way. The name
 * is clinical text: it is stored raw and every view encodes it for its own output context.
 *
 * @since 2026-10-08
 */
@DisplayName("RxStashController: a new card for a drug, a custom drug or a note")
@Tag("unit")
@Tag("prescript")
class RxStashControllerNewCardUnitTest extends CarlosUnitTestBase {

    private static final int DEMOGRAPHIC_NO = 1001;
    private static final String DRUG_ID = "17210";
    /** The request attribute naming the staging pane's notice by bundle key. */
    private static final String STAGE_ERROR_KEY = "rxStageErrorKey";

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<RxPatientData> patientDataMock;
    private MockedStatic<RxInteractionData> interactionDataMock;
    private AutoCloseable mocks;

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
    private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest request;
    private RxSessionBean bean;
    private PrescribingPage page;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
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

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("POST");

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        // Staging a card starts the interaction and allergy preloads on worker threads; stub their
        // sources so no worker reaches the DrugRef service (construction mocks are thread-local).
        // AllergyDao is registered first because RxPatientData.Patient's <clinit> resolves it via
        // SpringUtils: a failed first initialization poisons the class for the rest of the fork.
        registerMock(AllergyDao.class, mock(AllergyDao.class));
        RxPatientData.Patient patient = mock(RxPatientData.Patient.class);
        when(patient.getActiveAllergies()).thenReturn(new Allergy[0]);
        patientDataMock = mockStatic(RxPatientData.class);
        patientDataMock.when(() -> RxPatientData.getPatient(any(LoggedInInfo.class), anyInt())).thenReturn(patient);
        interactionDataMock = mockStatic(RxInteractionData.class);
        RxInteractionData interactions = mock(RxInteractionData.class);
        interactionDataMock.when(RxInteractionData::getInstance).thenReturn(interactions);

        bean = new RxSessionBean();
        bean.setDemographicNo(DEMOGRAPHIC_NO);
        bean.setProviderNo("999998");
        RxSessionBeanResolver.register(request.getSession(), bean);

        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("randomId", "4242");
        request.setParameter("drugId", DRUG_ID);

        page = new PrescribingPage();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (interactionDataMock != null) {
            interactionDataMock.close();
        }
        if (patientDataMock != null) {
            patientDataMock.close();
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "CHILDREN'S BENADRYL ALLERGY LIQUID",
            "TYLENOL \"EXTRA STRENGTH\" 500MG",
            "ACÉTAMINOPHÈNE O'NEIL \"FORTE\" \\ 325MG"})
    @DisplayName("should stage the picked name exactly as chosen when it holds quotes, accents or backslashes")
    void shouldStagePickedNameRaw_whenNameHoldsQuotes(String pickedName) throws Exception {
        request.setParameter("text", pickedName);

        RxPrescriptionData.Prescription staged = stage(monograph("CHILDREN'S BENADRYL ALLERGY LIQUID"));

        assertThat(staged.getDrugPrescribed()).isEqualTo(pickedName);
        assertThat(staged.getBrandName()).isEqualTo("CHILDREN'S BENADRYL ALLERGY LIQUID");
        assertThat(request.getAttribute(STAGE_ERROR_KEY)).isNull();
    }

    /**
     * The generic name lists every ingredient with its strength. A strength was left out when the
     * text built so far already contained it anywhere, and "5mg" is inside "12.5mg": the second
     * ingredient of a combination lost its strength once strengths were written without a
     * trailing zero (#6185).
     */
    @Test
    @DisplayName("should name every ingredient of a combination with its own strength")
    void shouldNameEveryIngredientWithItsStrength_forCombinationProduct() throws Exception {
        request.setParameter("text", "SYNTHETIC COMBINATION");

        RxPrescriptionData.Prescription staged = stage(combination("TABLET",
                new String[] {"HYDROCHLOROTHIAZIDE", "12.5", "MG"}, new String[] {"RAMIPRIL", "5.0", "MG"}));

        assertThat(staged.getGenericName()).isEqualTo("HYDROCHLOROTHIAZIDE 12.5mg tablet / RAMIPRIL 5mg tablet");
        assertThat(staged.getDosage().trim()).isEqualTo("12.5mg 5mg");
    }

    @ParameterizedTest(name = "{0} {1} with {2} {3}")
    @CsvSource({
        "125.0, MG, 25.0, MG, FIRST 125mg tablet / SECOND 25mg tablet",
        "2.5, MG, 0.5, MG, FIRST 2.5mg tablet / SECOND 0.5mg tablet",
        "50.0, MG, 50.0, MG, FIRST 50mg tablet / SECOND 50mg tablet",
        "1.0, G, 250.0, MG, FIRST 1g tablet / SECOND 250mg tablet"
    })
    @DisplayName("should not drop a strength that is part of, or equal to, an earlier ingredient's strength")
    void shouldKeepEachStrength_whenOneStrengthTextContainsAnother(String firstStrength, String firstUnit,
            String secondStrength, String secondUnit, String expected) throws Exception {
        request.setParameter("text", "SYNTHETIC COMBINATION");

        RxPrescriptionData.Prescription staged = stage(combination("TABLET",
                new String[] {"FIRST", firstStrength, firstUnit}, new String[] {"SECOND", secondStrength, secondUnit}));

        assertThat(staged.getGenericName()).isEqualTo(expected);
    }

    @Test
    @DisplayName("should not repeat a strength the ingredient's own name already states")
    void shouldNotRepeatStrength_whenIngredientNameStatesIt() throws Exception {
        request.setParameter("text", "SYNTHETIC SINGLE");

        RxPrescriptionData.Prescription staged = stage(combination("CAPSULE",
                new String[] {"SYNTHETIC 250MG", "250.0", "MG"}));

        assertThat(staged.getGenericName()).isEqualTo("SYNTHETIC 250MG capsule");
    }

    @ParameterizedTest
    @CsvSource({"7 days, 7, days, D", "7.0 days, 7, days, D", "2.00 weeks, 2, weeks, W", "3.0mo, 3, mo, M"})
    @DisplayName("should apply Mitte default quantity cleanly when staging a new prescription")
    void shouldApplyMitteDefaultQuantity_whenStagingNewRx(String typed, String amount, String unit, String durationUnit)
            throws Exception {
        storeDefaultQuantity(request, "999998", typed);
        request.setParameter("text", "SYNTHETIC SINGLE");

        RxPrescriptionData.Prescription staged = stage(combination("CAPSULE",
                new String[] {"SYNTHETIC 250MG", "250.0", "MG"}));

        assertThat(staged.getDuration()).isEqualTo(amount);
        assertThat(staged.getDurationUnit()).isEqualTo(durationUnit);
        assertThat(staged.getQuantity()).isEqualTo(amount);
        assertThat(staged.getUnitName()).isEqualTo(unit);
    }

    @ParameterizedTest(name = "stored \"{0}\" -> {1}")
    @CsvSource(nullValues = "NO_ROW", value = {"NO_ROW, 30", "'', 30", "' ', 30", "45, 45"})
    @DisplayName("should start new cards at the system default when the prescriber's default quantity is blank")
    void shouldStartCardAtSystemDefault_whenStoredDefaultQuantityIsBlank(String stored, String expected) throws Exception {
        storeDefaultQuantity(request, "999998", stored);
        request.setParameter("text", "SYNTHETIC SINGLE");
        request.setParameter("name", "FAKE CUSTOM DRUG");

        assertThat(stage(monograph("SYNTHETIC SINGLE")).getQuantity()).as("catalogue drug").isEqualTo(expected);

        request.setParameter("randomId", "4243");
        assertThat(page.addCustomDrug(request, response)).isEqualTo("rx/prescribe");
        assertThat(bean.getStashItem(1).getCustomName()).isEqualTo("FAKE CUSTOM DRUG");
        assertThat(bean.getStashItem(1).getQuantity()).as("custom drug").isEqualTo(expected);
    }

    @Test
    @DisplayName("should keep each prescriber's own default quantity when two cards are staged at the same moment")
    void shouldKeepOwnDefaultQuantity_whenAnotherPrescriberStagesMeanwhile() throws Exception {
        storeDefaultQuantity(request, "999998", "45");
        request.setParameter("text", "SYNTHETIC SINGLE");

        // The second prescriber, without a stored default, has a session and a chart of their own.
        MockHttpServletRequest otherRequest = new MockHttpServletRequest();
        otherRequest.setMethod("POST");
        RxSessionBean otherBean = new RxSessionBean();
        otherBean.setDemographicNo(DEMOGRAPHIC_NO + 1);
        otherBean.setProviderNo("999997");
        RxSessionBeanResolver.register(otherRequest.getSession(), otherBean);
        otherRequest.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO + 1));
        otherRequest.setParameter("randomId", "5151");
        otherRequest.setParameter("name", "FAKE CUSTOM DRUG");
        storeDefaultQuantity(otherRequest, "999997", null);

        // The first card waits for DrugRef; the second one is staged completely in that gap.
        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class,
                (mock, context) -> when(mock.getDrug2(anyString())).thenAnswer(lookup -> {
                    assertThat(page.addCustomDrug(otherRequest, response)).isEqualTo("rx/prescribe");
                    return monograph("SYNTHETIC SINGLE");
                }))) {
            assertThat(page.addDrug(request, response)).isEqualTo("rx/prescribe");
        }

        assertThat(otherBean.getStashItem(0).getQuantity()).isEqualTo("30");
        assertThat(bean.getStashItem(0).getQuantity()).isEqualTo("45");
    }

    @Test
    @DisplayName("should mark the system fallback as a suggestion when the stored quantity is blank")
    void shouldUseDefault30_whenStoredDefaultQuantityIsBlank() throws Exception {
        storeDefaultQuantity(request, "999998", "   ");
        request.setParameter("text", "SYNTHETIC SINGLE");

        RxPrescriptionData.Prescription staged = stage(combination("TABLET",
                new String[] {"SYNTHETIC 250MG", "250.0", "MG"}));

        assertThat(staged.getQuantity()).isEqualTo("30");
        assertThat(staged.getDefaultQuantity()).isEqualTo("30");
        assertThat(staged.isQuantitySuggested()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldCalculateFromAZeroPreferenceOrAbsentPriorQuantity(boolean carried) throws Exception {
        storeDefaultQuantity(request, "999998", "0");
        request.setParameter("text", "SYNTHETIC SINGLE");
        if (carried) {
            Drug previous = new Drug();
            previous.setSpecial("Take as directed");
            previous.setExactMedicationDetails(null, null, null, null);
            when(mockDrugDao.findByRegionBrandDemographicAndProvider("02017849", "SYNTHETIC PRODUCT",
                    DEMOGRAPHIC_NO, "999998")).thenReturn(List.of(previous));
        }
        var staged = stage(combination("TABLET", new String[] {"SYNTHETIC 250MG", "250.0", "MG"}));
        assertThat(staged.getDispenseQuantityText()).isEmpty();

        // The card parses its initial directions before the prescriber enters a course.
        request.setParameter("draftRevision", staged.getDraftRevision());
        request.setParameter("calculationAck", "0");
        request.setParameter("calculationSequence", "1");
        request.setParameter("instruction", staged.getSpecial());
        page.parseInstructions(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(staged.getRecordedQuantity()).isNull();

        request.setParameter("calculationAck", "1");
        request.setParameter("calculationSequence", "2");
        request.setParameter("instruction", "Take 1 tab BID x 7 days");
        page.parseInstructions(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(staged.getDispenseQuantityText()).isEqualTo("14");
        assertThat(staged.isQuantityTyped()).isFalse();
    }

    @Test
    @DisplayName("should not repeat a strength when the ingredient name omits its leading zero")
    void shouldNotRepeatStrength_whenIngredientNameOmitsLeadingZero() throws Exception {
        request.setParameter("text", "LORAZEPAM .5MG");

        RxPrescriptionData.Prescription staged = stage(combination("TABLET",
                new String[] {"LORAZEPAM .5MG", ".5", "MG"}));

        assertThat(staged.getGenericName()).isEqualTo("LORAZEPAM .5MG tablet");
    }

    @Test
    @DisplayName("should not repeat a strength the ingredient's name states with a trailing zero")
    void shouldNotRepeatStrength_whenIngredientNameStatesItWithTrailingZero() throws Exception {
        request.setParameter("text", "SYNTHETIC SINGLE");

        RxPrescriptionData.Prescription staged = stage(combination("CAPSULE",
                new String[] {"SYNTHETIC 250.0MG", "250.0", "MG"}));

        // The name is DrugRef's text and is kept as sent; the strength is not added a second time.
        assertThat(staged.getGenericName()).isEqualTo("SYNTHETIC 250.0MG capsule");
    }

    @ParameterizedTest(name = "name \"{0}\", strength \"{1}\" -> stated: {2}")
    @CsvSource({
        "amoxicillin 250mg, 250mg, true",
        "250mg amoxicillin, 250mg, true",
        "amoxicillin 250.0mg, 250mg, true",
        "amoxicillin 250.0mg, 250.0mg, true",
        "amoxicillin 250.0mg/5.0ml, 250.0mg/5.0ml, true",
        "amoxicillin 1250mg, 250mg, false",
        "amoxicillin 1.250mg, 250mg, false",
        "synthetic 2500, 250, false",
        "synthetic 250.5, 250, false",
        "synthetic 250mg/ml, 250mg, false",
        "synthetic 250mgx, 250mg, false",
        "synthetic 250mg., 250mg, true",
        // ".250mg" is a quarter of a milligram written without its leading zero, not 250 mg.
        "amoxicillin .250mg, 250mg, false",
        // A longer number first does not hide the strength stated after it.
        "amoxicillin 1250mg or 250mg, 250mg, true",
        "amoxicillin, 250mg, false",
        "amoxicillin, '', true"
    })
    @DisplayName("should treat a strength as stated only when the name holds it as a whole number")
    void shouldFindStrengthInName_onlyAtANumberBoundary(String name, String strength, boolean stated) {
        assertThat(RxCardComposer.namesStrength(name, strength)).isEqualTo(stated);
    }

    @Test
    @DisplayName("should treat a missing name as stating no strength")
    void shouldNotFindStrength_whenNameIsMissing() {
        assertThat(RxCardComposer.namesStrength(null, "250mg")).isFalse();
        assertThat(RxCardComposer.namesStrength(null, "")).isTrue();
    }

    @Test
    @DisplayName("should stage an ingredient that has no strength under its name alone")
    void shouldStageNameAlone_whenIngredientHasNoStrength() throws Exception {
        request.setParameter("text", "SYNTHETIC SINGLE");

        RxPrescriptionData.Prescription staged = stage(combination("CREAM", new String[] {"SYNTHETIC BASE", "", ""}));

        assertThat(staged.getGenericName()).isEqualTo("SYNTHETIC BASE cream");
    }

    @Test
    @DisplayName("should stage a single ingredient's strength without a trailing zero")
    void shouldStagePlainStrength_forSingleIngredient() throws Exception {
        request.setParameter("text", "SYNTHETIC SINGLE");

        RxPrescriptionData.Prescription staged = stage(combination("CAPSULE",
                new String[] {"AMOXICILLIN", "250.0", "MG"}));

        assertThat(staged.getGenericName()).isEqualTo("AMOXICILLIN 250mg capsule");
        assertThat(staged.getDosage().trim()).isEqualTo("250mg");
    }

    @Test
    @DisplayName("should fall back to the raw picked name as brand name when DrugRef has no product name")
    void shouldUseRawPickedName_forBrandNameWithoutProduct() throws Exception {
        request.setParameter("text", "CHILDREN'S \"JUNIOR\" SYRUP");

        RxPrescriptionData.Prescription staged = stage(monograph(null));

        assertThat(staged.getBrandName()).isEqualTo("CHILDREN'S \"JUNIOR\" SYRUP");
        assertThat(staged.getDrugPrescribed()).isEqualTo("CHILDREN'S \"JUNIOR\" SYRUP");
        assertThat(staged.getBrandName()).doesNotContain("\\");
    }

    @Test
    @DisplayName("should leave the not-prescribable notice's bundle key when DrugRef has no product for the id")
    void shouldLeaveNotPrescribableKey_whenDrugRefHasNoProduct() throws Exception {
        request.setParameter("text", "STATINS");

        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class,
                (mock, context) -> when(mock.getDrug2(anyString())).thenReturn(new RxDrugData().new DrugMonograph()))) {
            page.addDrug(request, response);
        }

        assertThat(request.getAttribute(STAGE_ERROR_KEY))
                .isEqualTo("SearchDrug.msgStageNotPrescribable");
        assertThat(bean.getStashSize()).as("nothing is staged").isZero();
    }

    @Test
    @DisplayName("should leave the load-failed notice's bundle key when looking the drug up throws")
    void shouldLeaveLoadFailedKey_whenDrugLookupThrows() throws Exception {
        // DrugRef's no-match placeholder row has id 0; looking it up threw a ClassCastException.
        request.setParameter("drugId", "0");
        request.setParameter("text", "None found");

        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class,
                (mock, context) -> when(mock.getDrug2(anyString())).thenThrow(new ClassCastException()))) {
            page.addDrug(request, response);
        }

        assertThat(request.getAttribute(STAGE_ERROR_KEY))
                .isEqualTo("SearchDrug.msgStageLoadFailed");
        assertThat(bean.getStashSize()).as("nothing is staged").isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"addCustomDrug", "addNote"})
    @DisplayName("should leave the load-failed notice's bundle key when a custom drug or a note cannot be staged")
    void shouldLeaveLoadFailedKey_whenACustomCardCannotBeStaged(String operation) throws Exception {
        request.setParameter("name", "FAKE compounded cream");

        try (MockedStatic<RxUtil> cards = mockStatic(RxUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            cards.when(() -> RxUtil.setDefaultSpecialQuantityRepeat(any(), anyString()))
                    .thenThrow(new IllegalStateException("FAKE failure"));

            assertThat(page.send(operation, request, response)).isEqualTo("rx/prescribe");
        }

        assertThat(request.getAttribute(STAGE_ERROR_KEY)).isEqualTo("SearchDrug.msgStageLoadFailed");
        assertThat(bean.getStashSize()).as("nothing is staged").isZero();
    }

    @Test
    @DisplayName("should leave the already-staged notice's bundle key when the same drug is picked twice")
    void shouldLeaveAlreadyStagedKey_whenSameDrugPickedTwice() throws Exception {
        request.setParameter("text", "CHILDREN'S BENADRYL ALLERGY LIQUID");
        stage(monograph("CHILDREN'S BENADRYL ALLERGY LIQUID"));
        request.removeAttribute(STAGE_ERROR_KEY);

        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class,
                (mock, context) -> when(mock.getDrug2(anyString())).thenReturn(monograph("CHILDREN'S BENADRYL ALLERGY LIQUID")))) {
            page.addDrug(request, response);
        }

        assertThat(request.getAttribute(STAGE_ERROR_KEY))
                .isEqualTo("SearchDrug.msgStageAlreadyStaged");
        assertThat(bean.getStashSize()).as("the stash keeps one copy").isEqualTo(1);
    }

    @Test
    @DisplayName("should draw the card it adds when a re-prescribed copy of the same product is already staged")
    void shouldDrawAddedCard_whenRenewalOfSameProductIsStaged() throws Exception {
        String product = "CHILDREN'S BENADRYL ALLERGY LIQUID";
        RxPrescriptionData.Prescription renewal = renewalOf(77);
        renewal.setBrandName(product);
        renewal.setGCN_SEQNO(DRUG_ID);
        request.setParameter("text", product);

        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class,
                (mock, context) -> when(mock.getDrug2(anyString())).thenReturn(monograph(product)))) {
            assertThat(page.addDrug(request, response)).isEqualTo("rx/prescribe");
        }

        assertStagedAndDrawn(2);
    }

    @Test
    @DisplayName("should draw the custom card it adds when a re-prescribed copy with the same name is already staged")
    void shouldDrawAddedCustomCard_whenRenewalWithSameNameIsStaged() throws Exception {
        renewalOf(77).setCustomName("FAKE compounded cream");
        request.setParameter("name", "FAKE compounded cream");

        assertThat(page.addCustomDrug(request, response)).isEqualTo("rx/prescribe");

        assertStagedAndDrawn(2);
    }

    @Test
    @DisplayName("should say that a custom drug is already staged when its name is entered twice")
    void shouldLeaveAlreadyStagedKey_whenCustomNameEnteredTwice() throws Exception {
        request.setParameter("name", "FAKE compounded cream");
        page.addCustomDrug(request, response);
        assertStagedAndDrawn(1);

        assertThat(page.addCustomDrug(request, response)).isEqualTo("rx/prescribe");

        assertThat(bean.getStashSize()).isEqualTo(1);
        assertThat((List<?>) request.getAttribute("listRxDrugs")).isEmpty();
        assertThat(request.getAttribute(STAGE_ERROR_KEY)).isEqualTo("SearchDrug.msgStageAlreadyStaged");
    }

    @Test
    @DisplayName("should stage nothing when the discontinued-before check fails")
    void shouldStageNothing_whenDiscontinuedCheckThrows() throws Exception {
        when(mockDrugDao.findByDemographicId(DEMOGRAPHIC_NO)).thenThrow(new IllegalStateException("FAKE lookup failure"));
        request.setParameter("text", "SYNTHETIC SINGLE");

        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class,
                (mock, context) -> when(mock.getDrug2(anyString())).thenReturn(monograph("SYNTHETIC SINGLE")))) {
            page.addDrug(request, response);
        }

        // Save compares the page's cards with the draft: a card the page never drew would block it.
        assertThat(request.getAttribute(STAGE_ERROR_KEY)).isEqualTo("SearchDrug.msgStageLoadFailed");
        assertThat(bean.getStashSize()).isZero();
    }

    /** Stages a copy made to renew the saved drug {@code sourceDrugId}. */
    private RxPrescriptionData.Prescription renewalOf(int sourceDrugId) {
        RxPrescriptionData.Prescription renewal = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
        renewal.setRandomId(11);
        renewal.setDrugReferenceId(sourceDrugId);
        bean.getStashList().add(renewal);
        return renewal;
    }

    /** The draft holds {@code size} cards and the page draws exactly the last one, without a notice. */
    private void assertStagedAndDrawn(int size) {
        assertThat(bean.getStashSize()).isEqualTo(size);
        @SuppressWarnings("unchecked")
        List<RxPrescriptionData.Prescription> drawn =
                (List<RxPrescriptionData.Prescription>) request.getAttribute("listRxDrugs");
        assertThat(drawn).containsExactly(bean.getStashItem(size - 1));
        assertThat(request.getAttribute(STAGE_ERROR_KEY)).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "en    | That prescription is already staged.",
            "fr    | Cette prescription a déjà été ajoutée.",
            "es    | Esta prescripción ya se agregó.",
            "pl    | Ta recepta jest już dodana.",
            "pt-BR | Esta prescrição já foi adicionada.",
    })
    @DisplayName("should show the already-staged notice in the user's language when the same drug is picked twice")
    void shouldShowAlreadyStagedNoticeInUserLanguage_whenSameDrugPickedTwice(String languageTag, String expected)
            throws Exception {
        request.setParameter("text", "CHILDREN'S BENADRYL ALLERGY LIQUID");
        stage(monograph("CHILDREN'S BENADRYL ALLERGY LIQUID"));
        request.removeAttribute(STAGE_ERROR_KEY);

        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class,
                (mock, context) -> when(mock.getDrug2(anyString())).thenReturn(monograph("CHILDREN'S BENADRYL ALLERGY LIQUID")))) {
            page.addDrug(request, response);
        }

        // prescribe.jsp shows the notice with <fmt:message key="${requestScope.rxStageErrorKey}"/> from the
        // oscarResources bundle in the user's locale; look the key up the same way, with no fallback locale.
        String key = (String) request.getAttribute(STAGE_ERROR_KEY);
        assertThat(key).as("the staging pane gets the notice's bundle key").isNotNull();
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(languageTag),
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
        assertThat(bundle.getString(key)).isEqualTo(expected);
    }

    /** Lets {@code provider} send the request, whose stored preference is {@code quantity}. */
    private void storeDefaultQuantity(MockHttpServletRequest signedIn, String provider, String quantity) {
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn(provider);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(signedIn)).thenReturn(user);
        if (quantity != null) {
            UserProperty property = new UserProperty();
            property.setValue(quantity);
            when(mockUserPropertyDAO.getProp(provider, UserProperty.RX_DEFAULT_QUANTITY)).thenReturn(property);
        }
    }

    private RxPrescriptionData.Prescription stage(RxDrugData.DrugMonograph monograph) throws Exception {
        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class,
                (mock, context) -> when(mock.getDrug2(anyString())).thenReturn(monograph))) {
            assertThat(page.addDrug(request, response)).isEqualTo("rx/prescribe");
            verify(drugData.constructed().get(0)).getDrug2(DRUG_ID);
        }
        assertThat(bean.getStashSize()).as("the card is staged").isEqualTo(1);
        @SuppressWarnings("unchecked")
        List<RxPrescriptionData.Prescription> rendered =
                (List<RxPrescriptionData.Prescription>) request.getAttribute("listRxDrugs");
        assertThat(rendered).as("the staged card is rendered").containsExactly(bean.getStashItem(0));
        return bean.getStashItem(0);
    }

    /** A product with the given form and ingredients, each as name, DrugRef strength text and unit. */
    private static RxDrugData.DrugMonograph combination(String drugForm, String[]... ingredients) {
        Hashtable<String, Object> hash = new Hashtable<>();
        hash.put("name", ingredients[0][0]);
        hash.put("atc", "C09BA05");
        hash.put("product", "SYNTHETIC PRODUCT");
        hash.put("regional_identifier", "02017849");
        hash.put("drugForm", drugForm);
        hash.put("drugId", DRUG_ID);
        Vector<Hashtable<String, Object>> components = new Vector<>();
        for (String[] ingredient : ingredients) {
            Hashtable<String, Object> component = new Hashtable<>();
            component.put("name", ingredient[0]);
            component.put("strength", ingredient[1]);
            component.put("unit", ingredient[2]);
            components.add(component);
        }
        hash.put("components", components);
        return new RxDrugData().new DrugMonograph(hash);
    }

    /** The shape the live DrugRef returns for a single-ingredient product, without needing the service. */
    private static RxDrugData.DrugMonograph monograph(String product) {
        Hashtable<String, Object> hash = new Hashtable<>();
        hash.put("name", "DIPHENHYDRAMINE HYDROCHLORIDE");
        hash.put("atc", "R06AA02");
        if (product != null) {
            hash.put("product", product);
        }
        hash.put("regional_identifier", "02017849");
        hash.put("drugForm", "LIQUID");
        hash.put("drugId", DRUG_ID);
        Vector<String> route = new Vector<>();
        route.add("ORAL");
        hash.put("drugRoute", route);
        Vector<Hashtable<String, Object>> components = new Vector<>();
        Hashtable<String, Object> component = new Hashtable<>();
        component.put("name", "DIPHENHYDRAMINE HYDROCHLORIDE");
        component.put("unit", "MG");
        component.put("strength", "12.5");
        components.add(component);
        hash.put("components", components);
        return new RxDrugData().new DrugMonograph(hash);
    }
}
