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
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.Recommendation;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * The changes of the flowsheet editor: who may make them, for whom they apply, and what the editor shows next.
 */
@DisplayName("The changes of the flowsheet editor")
@Tag("unit")
@Tag("clinical")
class FlowSheetCustomControllerTest extends CarlosUnitTestBase {

    private static final String CHANGE = "/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustom";
    private static final String EDITOR = "/carlos/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomEditor?flowsheet=tracker";
    private static final String REFUSED = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet.jsp";
    private static final Map<String, String> WEIGHT = Map.of("measurement", "WT", "measurement_type", "WT",
            "display_name", "Weight", "guideline", "", "graphable", "yes", "value_name", "Weight");

    private final MeasurementTemplateFlowSheetConfig templates = mock(MeasurementTemplateFlowSheetConfig.class);
    private FlowSheetCustomizationDao stored;
    private SecurityInfoManager security;
    private PageServletFixture pages;
    private MockHttpServletRequest request;
    private MockedConstruction<EctMeasurementTypeBeanHandler> measurementTypes;
    private MockedStatic<MeasurementTemplateFlowSheetConfig> templateLookup;

    @BeforeEach
    void prepare() {
        stored = createAndRegisterMock(FlowSheetCustomizationDao.class);
        createAndRegisterMock(DemographicDao.class);
        createAndRegisterMock(DemographicCustDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosEditFlowsheetViewModelAssembler.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        allow("_flowsheet");
        allow("_demographic");
        lenient().when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        // The clinic's measurement type table: weight is the only type it defines.
        measurementTypes = mockConstruction(EctMeasurementTypeBeanHandler.class, (types, context) ->
                when(types.getMeasurementType("WT"))
                        .thenReturn(new EctMeasurementTypesBean(1, "WT", "Weight", "Weight", "in kg", "1")));
        templateLookup = mockStatic(MeasurementTemplateFlowSheetConfig.class);
        templateLookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(templates);
        lenient().when(templates.getFlowSheet(eq("tracker"), any(), any())).thenReturn(new MeasurementFlowSheet());
        lenient().when(templates.getItemFromObject(any())).thenCallRealMethod();
        lenient().when(templates.getItemFromString(anyString())).thenCallRealMethod();
        pages = PageServletFixture.withRegisteredMocks(FlowSheetCustomController.class);
    }

    @AfterEach
    void release() {
        pages.close();
        templateLookup.close();
        measurementTypes.close();
    }

    private void allow(String object) {
        lenient().when(security.hasPrivilege(any(), eq(object), eq("w"), any())).thenReturn(true);
    }

    private MockHttpServletResponse send(String verb, String change, Map<String, String> values) throws Exception {
        request = pages.signedIn(verb, CHANGE + change);
        request.setParameter("flowsheet", "tracker");
        request.setParameter("measurement", "WT");
        values.forEach(request::setParameter);
        return pages.send(request);
    }

    private MockHttpServletResponse send(String change, String... namesAndValues) throws Exception {
        Map<String, String> values = new Hashtable<>();
        if (change.startsWith("Add") || change.startsWith("Update")) {
            values.putAll(WEIGHT);
        }
        for (int i = 0; i < namesAndValues.length; i += 2) {
            values.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        return send("POST", change, values);
    }

    private void assertRefused(MockHttpServletResponse response, String message) {
        assertThat(response.getForwardedUrl()).isEqualTo(REFUSED);
        assertThat(request.getAttribute("errorMessage")).isEqualTo(message);
        verifyNothingStored();
    }

    private void verifyNothingStored() {
        verify(stored, never()).persist(any());
        verify(stored, never()).merge(any());
        verify(stored, never()).remove(any(Object.class));
    }

    private FlowSheetCustomization added() {
        var saved = ArgumentCaptor.forClass(FlowSheetCustomization.class);
        verify(stored).persist(saved.capture());
        return saved.getValue();
    }

    private static FlowSheetCustomization row(int id, String action, String provider, String patient) {
        FlowSheetCustomization row = new FlowSheetCustomization();
        row.setId(id);
        row.setFlowsheet("tracker");
        row.setMeasurement("WT");
        row.setAction(action);
        row.setProviderNo(provider);
        row.setDemographicNo(patient);
        return row;
    }

    // ---- Who may change a flowsheet ----

    @ParameterizedTest
    @ValueSource(strings = {"AddMeasurement", "UpdateMeasurement", "HideMeasurement", "RestoreMeasurement", "RevertMeasurement",
            "RemoveChange"})
    void shouldRefuseTheChange_withoutOneOfTheRights(String change) throws Exception {
        for (String missing : List.of("_flowsheet", "_demographic")) {
            allow("_flowsheet");
            allow("_demographic");
            when(security.hasPrivilege(any(), eq(missing), anyString(), any())).thenReturn(false);

            assertThat(send(change, "id", "7").getStatus()).as(missing).isEqualTo(403);
        }
        for (String verb : List.of("GET", "HEAD", "PUT")) {
            assertThat(send(verb, change, WEIGHT).getStatus()).as(verb).isEqualTo(405);
        }

        verifyNoInteractions(stored);
    }

    @ParameterizedTest
    @ValueSource(strings = {"AddMeasurement", "UpdateMeasurement", "HideMeasurement", "RestoreMeasurement", "RevertMeasurement",
            "RemoveChange"})
    void shouldRefuseTheChange_whenThePatientsRecordIsClosedToTheUser(String change) throws Exception {
        when(security.hasPrivilege(any(), eq("_demographic"), eq("w"), eq("42"))).thenReturn(false);
        assertThat(send(change, "demographic", "42", "id", "7").getStatus()).isEqualTo(403);

        allow("_demographic");
        when(security.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(false);
        assertThat(send(change, "demographic", "42", "id", "7").getStatus()).isEqualTo(403);

        verifyNoInteractions(stored);
    }

    @ParameterizedTest
    @ValueSource(strings = {"AddMeasurement", "UpdateMeasurement", "HideMeasurement", "RestoreMeasurement", "RevertMeasurement",
            "RemoveChange"})
    void shouldRefuseTheChange_forTheClinicWithoutTheRightToAdminister(String change) throws Exception {
        assertThat(send(change, "scope", "clinic", "id", "7").getStatus()).isEqualTo(403);

        verifyNoInteractions(stored);
    }

    @ParameterizedTest
    @ValueSource(strings = {"AddMeasurement", "UpdateMeasurement", "RemoveChange"})
    void shouldRefuseAChangeForTheClinic_whenItNamesAPatientWhoseRecordIsClosed(String change) throws Exception {
        allow("_admin");
        when(security.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(false);

        assertThat(send(change, "demographic", "42", "scope", "clinic", "id", "7").getStatus()).isEqualTo(403);

        verifyNoInteractions(stored);
    }

    @ParameterizedTest
    @CsvSource({"0,", "0,clinic", "'',", "42,clinic"})
    void shouldAskTheGeneralRight_whenTheChangeIsNotForOnePatient(String demographic, String scope) throws Exception {
        // The evaluator refuses "0", which is no patient; only the question without a patient is granted.
        when(security.hasPrivilege(any(), eq("_demographic"), eq("w"), any())).thenReturn(false);
        when(security.hasPrivilege(any(), eq("_demographic"), eq("w"), isNull())).thenReturn(true);
        allow("_admin");

        MockHttpServletResponse response = scope == null ? send("HideMeasurement", "demographic", demographic)
                : send("HideMeasurement", "demographic", demographic, "scope", scope);

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(added().getDemographicNo()).isEqualTo("0");
    }

    @ParameterizedTest
    @CsvSource({"HideMeasurement,demographic,abc", "RemoveChange,id,abc", "RemoveChange,id,''", "AddMeasurement,count,abc",
            "AddMeasurement,count,-1", "AddMeasurement,count,2", "HideMeasurement,measurement,' '",
            "RestoreMeasurement,measurement,''", "RevertMeasurement,measurement,''", "RestoreMeasurement,flowsheet,''"})
    void shouldAnswer400_whenAValueCannotBeUsed(String change, String field, String value) throws Exception {
        assertThat(send(change, field, value).getStatus()).isEqualTo(400);

        verifyNothingStored();
    }

    // ---- What is stored, and for whom ----

    @ParameterizedTest
    @CsvSource({"AddMeasurement,add,", "UpdateMeasurement,update,WT", "HideMeasurement,delete,WT"})
    void shouldStoreTheChange_forTheClinicTheProviderOrThePatient(String change, String action, String measurement) throws Exception {
        allow("_admin");

        assertThat(send(change).getRedirectedUrl()).isEqualTo(EDITOR);
        assertThat(send(change, "scope", "clinic").getRedirectedUrl()).isEqualTo(EDITOR + "&scope=clinic");
        assertThat(send(change, "demographic", "42", "htracker", "slim", "appointmentNo", "501").getRedirectedUrl())
                .isEqualTo(EDITOR + "&demographic=42&htracker=slim&appointmentNo=501");

        var saved = ArgumentCaptor.forClass(FlowSheetCustomization.class);
        verify(stored, times(3)).persist(saved.capture());
        assertThat(saved.getAllValues()).allSatisfy(row -> {
            assertThat(row.getFlowsheet()).isEqualTo("tracker");
            assertThat(row.getAction()).isEqualTo(action);
            assertThat(row.getMeasurement()).isEqualTo(measurement);
        });
        assertThat(saved.getAllValues()).extracting(FlowSheetCustomization::getProviderNo).containsExactly("999998", "", "999998");
        assertThat(saved.getAllValues()).extracting(FlowSheetCustomization::getDemographicNo).containsExactly("0", "0", "42");
    }

    @Test
    void shouldAddTheMeasurement_toAFlowsheetKnownOnlyInThePatientsChart() throws Exception {
        var sheet = new MeasurementFlowSheet();
        for (String type : List.of("BP", "HR")) {
            sheet.addListItem(new FlowSheetItem(new Hashtable<>(Map.of("measurement_type", type, "display_name", type))));
        }
        when(templates.getFlowSheet("fpat", "999998", 42)).thenReturn(sheet);

        send("AddMeasurement", "flowsheet", "fpat", "count", "1", "demographic", "42");

        assertThat(added().getMeasurement()).as("the row it goes after").isEqualTo("HR");
        assertThat(added().getDemographicNo()).isEqualTo("42");
        assertThat(added().getCreateDate()).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({"HideMeasurement,hide", "RestoreMeasurement,restore"})
    void shouldRefuseTheChange_whenTheClinicHidTheMeasurement(String change, String word) throws Exception {
        when(stored.findHigherLevelCustomization("tracker", "WT", FlowSheetCustomization.DELETE, "999998", "42"))
                .thenReturn(row(3, FlowSheetCustomization.DELETE, "", "0"));

        assertRefused(send(change, "demographic", "42"), "Cannot " + word + " measurement: blocked at clinic level");
    }

    @Test
    void shouldRefuseToAdd_whatTheClinicHasAdded() throws Exception {
        FlowSheetCustomization clinic = row(3, FlowSheetCustomization.ADD, "", "0");
        clinic.setMeasurement("BP");
        clinic.setPayload("<item measurement_type=\"WT\"/>");
        when(stored.getFlowSheetCustomizations("tracker", "999998")).thenReturn(List.of(clinic));

        assertRefused(send("AddMeasurement", "demographic", "42"), "Cannot add measurement: blocked at clinic level");
    }

    @ParameterizedTest
    @ValueSource(strings = {"AddMeasurement", "UpdateMeasurement", "HideMeasurement"})
    void shouldAnswer404_whenThereIsNoSuchFlowsheet(String change) throws Exception {
        assertThat(send(change, "flowsheet", "Synthetic template").getStatus()).isEqualTo(404);

        request = pages.signedIn("POST", CHANGE + change);
        WEIGHT.forEach(request::setParameter);
        assertThat(pages.send(request).getStatus()).as("no flowsheet named").isEqualTo(404);
        verifyNothingStored();
    }

    // ---- The rules of a measurement ----

    @ParameterizedTest
    @ValueSource(strings = {"0", "FAKE_REMOVED"})
    void shouldRefuseTheMeasurement_whenItsTypeDoesNotExist(String measurement) throws Exception {
        // "0" was the value of the "choose" entry in the editor's own list.
        assertRefused(send("AddMeasurement", "measurement", measurement),
                "Choose a measurement from the list to add it to the flowsheet.");
    }

    @Test
    void shouldRefuseToAdd_whenNoMeasurementIsNamed() throws Exception {
        assertRefused(send("AddMeasurement", "measurement", ""), "Measurement is required to save a flowsheet customization.");
    }

    @ParameterizedTest
    @CsvSource({"AddMeasurement,monthrange,invalid range", "UpdateMeasurement,target,invalid range", "UpdateMeasurement,target,''",
            "UpdateMeasurement,recommendation,''"})
    void shouldRefuseTheRule_whenItCannotBeRead(String change, String rule, String value) throws Exception {
        MockHttpServletResponse response = switch (rule) {
            case "monthrange" -> send(change, "monthrange1", value, "strength1", "warning", "text1", "Review weight");
            case "target" -> send(change, "col1", "HIGH", "targettype1c1", "getDataAsDouble", "targetvalue1c1", value);
            default -> send(change, "strength1", "warning", "text1", "Review weight",
                    "type1c1", "monthrange", "param1c1", "WT", "value1c1", value);
        };

        assertRefused(response, "Invalid rule definition.");
    }

    @Test
    void shouldKeepConditionsWithoutAValue_whenOtherRowsOfTheEditorAreBlank() throws Exception {
        send("UpdateMeasurement", "strength1", "warning", "text1", "Review weight",
                "type1c1", "monthrange", "param1c1", "", "value1c1", "",
                "type1c2", "monthrange", "param1c2", "WT", "value1c2", "3 - 6",
                "type1c3", "lastValueAsInt", "type1c4", "isMale",
                "col1", "HIGH", "targettype1c1", "isMale", "targetvalue1c1", "",
                "col2", "LOW", "targettype2c1", "isFemale");

        var reloaded = templates.getItemFromString(added().getPayload());
        assertThat(reloaded.getRecommendations()).singleElement().satisfies(rule -> {
            assertThat(rule.getText()).isEqualTo("Review weight");
            assertThat(rule.getRecommendationCondition()).satisfiesExactly(
                    condition -> {
                        assertThat(condition.getType()).isEqualTo("monthrange");
                        assertThat(condition.getParam()).isEqualTo("WT");
                        assertThat(condition.getValue()).isEqualTo("3 - 6");
                    }, condition -> assertThat(condition.getType()).isEqualTo("isMale"));
        });
        assertThat(reloaded.getTargetColour()).flatExtracting(target -> target.getTargetConditions())
                .satisfiesExactly(condition -> {
                    assertThat(condition.getType()).isEqualTo("isMale");
                    assertThat(condition.getValue()).isNull();
                }, condition -> {
                    assertThat(condition.getType()).isEqualTo("isFemale");
                    assertThat(condition.getValue()).isNull();
                });
    }

    @Test
    void shouldStoreTheReminder_whenAMeasurementIsAdded() throws Exception {
        send("AddMeasurement", "monthrange1", "3 - 6", "strength1", "warning", "text1", "Review weight", "monthrange2", " ");

        var reloaded = templates.getItemFromString(added().getPayload());
        assertThat(reloaded.getItemName()).isEqualTo("WT");
        assertThat(reloaded.getRecommendations()).singleElement()
                .satisfies(rule -> assertThat(rule.getText()).isEqualTo("Review weight"));
    }

    /** The last colour whose conditions are met counts, so the order of the page has to stay. */
    @Test
    void shouldKeepTheOrderOfThePage_forTargetsAndReminders() throws Exception {
        List<String> lines = IntStream.rangeClosed(1, 12).mapToObj(Integer::toString).toList();
        Map<String, String> fields = new Hashtable<>(WEIGHT);
        for (String line : lines) {
            fields.putAll(Map.of("col" + line, "FAKE " + line, "targettype" + line + "c1", "getDataAsDouble",
                    "targetvalue" + line + "c1", ">" + line, "strength" + line, "warning", "text" + line, "FAKE " + line,
                    "type" + line + "c1", "monthrange", "param" + line + "c1", "WT", "value" + line + "c1", ">" + line));
        }
        send("POST", "UpdateMeasurement", fields);

        var reloaded = templates.getItemFromString(added().getPayload());
        assertThat(reloaded.getTargetColour()).extracting(TargetColour::getIndicationColor)
                .containsExactlyElementsOf(lines.stream().map("FAKE "::concat).toList());
        assertThat(reloaded.getRecommendations()).extracting(Recommendation::getText)
                .containsExactlyElementsOf(lines.stream().map("FAKE "::concat).toList());
    }

    @Test
    void shouldKeepTheOrderOfThePage_forTheRemindersOfANewMeasurement() throws Exception {
        send("AddMeasurement", "monthrange1", ">3", "strength1", "recommendation", "text1", "FAKE 1",
                "monthrange2", ">6", "strength2", "warning", "text2", "FAKE 2",
                "monthrange3", ">9", "strength3", "warning", "text3", "FAKE 3");

        assertThat(templates.getItemFromString(added().getPayload()).getRecommendations())
                .extracting(Recommendation::getText).containsExactly("FAKE 1", "FAKE 2", "FAKE 3");
    }

    // ---- The editor after a change ----

    @Test
    void shouldShowTheEditor_withTheRightsOfTheChangeAlone() throws Exception {
        when(security.hasPrivilege(any(), eq("_eChart"), anyString(), any())).thenReturn(false);
        String editor = send("HideMeasurement", "demographic", "42").getRedirectedUrl();

        request = pages.signedIn("GET", editor.substring("/carlos".length(), editor.indexOf('?')));
        request.setParameter("flowsheet", "tracker");
        request.setParameter("demographic", "42");
        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(REFUSED);
        assertThat(request.getAttribute("errorMessage")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"_flowsheet,,", "_demographic,,", "_demographic,42,", "_admin,,clinic", "record,42,", "record,42,clinic"})
    void shouldNotShowTheEditor_withoutTheRightsOfTheChange(String missing, String patient, String scope) throws Exception {
        allow("_admin");
        when(security.hasPrivilege(any(), eq(missing), anyString(), any())).thenReturn(false);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(!"record".equals(missing));

        request = pages.signedIn("GET", CHANGE + "Editor");
        request.setParameter("flowsheet", "tracker");
        if (patient != null) request.setParameter("demographic", patient);
        if (scope != null) request.setParameter("scope", scope);

        assertThat(pages.send(request).getStatus()).isEqualTo(403);
        verifyNoInteractions(stored);
    }

    @Test
    void shouldShowTheClinic_afterAChangeForItThatAlsoNamedAPatient() throws Exception {
        allow("_admin");

        assertThat(send("HideMeasurement", "scope", "clinic", "demographic", "42").getRedirectedUrl())
                .isEqualTo(EDITOR + "&scope=clinic");
        assertThat(added().getDemographicNo()).isEqualTo("0");
    }

    // ---- Taking changes back ----

    @ParameterizedTest
    @CsvSource({"RestoreMeasurement,''", "RestoreMeasurement,0", "RevertMeasurement,''", "RevertMeasurement,'   '"})
    void shouldChangeOnlyTheRowsOfTheUser_whenNoPatientIsNamed(String change, String demographic) throws Exception {
        boolean restore = change.startsWith("Restore");
        FlowSheetCustomization own = row(7, restore ? FlowSheetCustomization.DELETE : FlowSheetCustomization.UPDATE, "999998", "0");
        when(stored.getProviderLevelCustomizations("tracker", "999998")).thenReturn(List.of(own));

        assertThat(send(change, "demographic", demographic).getRedirectedUrl()).isEqualTo(EDITOR);

        verify(stored, never()).getPatientLevelCustomizations(anyString(), anyString());
        verify(stored, never()).getClinicLevelCustomizations(anyString());
        if (restore) {
            verify(stored).remove(7);
        } else {
            verify(stored).merge(own);
            assertThat(own.isArchived()).isTrue();
        }
    }

    /** An undo that cannot change every matching row reports it and changes none of them. */
    @ParameterizedTest
    @CsvSource({"RestoreMeasurement,restore,delete", "RevertMeasurement,revert,update"})
    void shouldReportTheRefusal_whenOneOfTheRowsBelongsToSomebodyElse(String change, String word, String action) throws Exception {
        FlowSheetCustomization own = row(7, action, "999998", "0");
        when(stored.getProviderLevelCustomizations("tracker", "999998")).thenReturn(List.of(own, row(8, action, "", "0")));

        assertRefused(send(change), "Cannot " + word + " measurement: blocked at clinic level");
        assertThat(own.isArchived()).isFalse();
    }

    @Test
    void shouldTakeTheChangeBack_whenItWasMadeForThisPatient() throws Exception {
        FlowSheetCustomization change = row(7, FlowSheetCustomization.UPDATE, "101", "42");
        when(stored.getFlowSheetCustomization(7)).thenReturn(change);

        assertThat(send("RemoveChange", "id", "7", "demographic", "42").getRedirectedUrl()).isEqualTo(EDITOR + "&demographic=42");

        verify(stored).merge(change);
        assertThat(change.isArchived()).isTrue();
        assertThat(change.getArchivedDate()).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({"42,,provider,102,0", "42,,patient,999998,43", ",,patient,999998,42", ",,clinic,'',0", "0,clinic,provider,999998,0"})
    void shouldRefuseToTakeAChangeBack_whenItWasMadeForSomebodyElse(String demographic, String scope, String level,
            String provider, String patient) throws Exception {
        allow("_admin");
        when(stored.getFlowSheetCustomization(7)).thenReturn(row(7, FlowSheetCustomization.UPDATE, provider, patient));

        assertRefused(send("RemoveChange", "id", "7", "demographic", demographic == null ? "" : demographic,
                "scope", scope == null ? "" : scope), "Cannot remove customization: created at " + level + " level");
    }

    @Test
    void shouldRefuseToTakeAChangeBack_whenItBelongsToAnotherFlowsheet() throws Exception {
        when(stored.getFlowSheetCustomization(7)).thenReturn(row(7, FlowSheetCustomization.UPDATE, "999998", "0"));

        assertThat(send("RemoveChange", "id", "7", "flowsheet", "other").getStatus()).isEqualTo(403);

        verifyNothingStored();
    }

    @Test
    void shouldShowTheEditor_whenTheChangeIsGoneAlready() throws Exception {
        assertThat(send("RemoveChange", "id", "7").getRedirectedUrl()).isEqualTo(EDITOR);

        verifyNothingStored();
    }
}
