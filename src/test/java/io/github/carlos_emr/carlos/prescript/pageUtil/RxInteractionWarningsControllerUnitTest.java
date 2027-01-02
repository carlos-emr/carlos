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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Vector;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

import jakarta.servlet.http.HttpServletRequest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.RxInteractionWarningLevelResolver;
import io.github.carlos_emr.carlos.prescript.util.RxInteractionWarningService;
import io.github.carlos_emr.carlos.prescript.util.RxInteractionWarningService.CurrentDrug;
import io.github.carlos_emr.carlos.prescript.util.SimpleXmlRpcClient;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;

/**
 * {@link RxInteractionWarningsController}: the JSON the Rx page fills its interaction markers from
 * (issue #4506), and who may read it.
 *
 * @since 2026-10-15
 */
@Tag("unit")
@Tag("rx")
@DisplayName("RxInteractionWarningsController")
class RxInteractionWarningsControllerUnitTest {

    private static final int PATIENT = 1001;
    private static final String PROVIDER = "999998";
    private static final String CIPRO = "J01MA02";
    private static final String THEOPHYLLINE = "R03DA04";

    private final ObjectMapper mapper = new ObjectMapper();
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private UserPropertyDAO userPropertyDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private final List<List<String>> lookups = new ArrayList<>();
    private List<Map<?, ?>> drugRefAnswer;
    private Collection<CurrentDrug> currentMedications;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), anyInt())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        request = new MockHttpServletRequest("GET", "/rx/interactionWarnings");
        response = new MockHttpServletResponse();
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        Hashtable<String, Object> interaction = new Hashtable<>();
        interaction.put("affectingatc", CIPRO);
        interaction.put("affectingdrug", "CIPROFLOXACIN");
        interaction.put("effect", "A");
        interaction.put("affectedatc", THEOPHYLLINE);
        interaction.put("affecteddrug", "THEOPHYLLINE <b>");
        interaction.put("significance", "3");
        interaction.put("evidence", "G");
        interaction.put("comment", "Monitor levels.");
        drugRefAnswer = List.of(interaction);
        currentMedications = List.of(new CurrentDrug(THEOPHYLLINE, "Theophylline"));
    }

    @AfterEach
    void tearDown() {
        loggedInInfoMock.close();
    }

    private RxInteractionWarningsController action() {
        return action(new RxInteractionWarningService(codes -> {
            lookups.add(codes);
            return drugRefAnswer;
        }));
    }

    private RxInteractionWarningsController action(RxInteractionWarningService service) {
        return action(service, demographicNo -> {
            assertThat(demographicNo).isEqualTo(PATIENT);
            return currentMedications;
        });
    }

    private RxInteractionWarningsController action(RxInteractionWarningService service,
            IntFunction<Collection<CurrentDrug>> medications) {
        var action = spy(new RxInteractionWarningsController(securityInfoManager,
                new RxInteractionWarningLevelResolver(userPropertyDao, mock(DemographicExtDao.class)), service));
        doAnswer(call -> medications.apply(call.getArgument(1))).when(action).activeMedications(any(), anyInt());
        return action;
    }

    /** Opens Rx for the patient with one staged ciprofloxacin card. */    /** Opens Rx for the patient with one staged ciprofloxacin card. */
    private RxSessionBean stageCipro() {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(PATIENT);
        bean.setProviderNo(PROVIDER);
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, PROVIDER, PATIENT);
        rx.setRandomId(424242L);
        rx.setAtcCode(CIPRO);
        bean.getStashList().add(rx);
        RxSessionBeanResolver.register(request.getSession(), bean);
        return bean;
    }

    private JsonNode json() throws Exception {
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        return mapper.readTree(response.getContentAsByteArray());
    }

    @ParameterizedTest
    @ValueSource(ints = {128, 129})
    void shouldReportTheCatalogueLimit_whenCheckingTheCompleteMedicationList(int count) throws Exception {
        stageCipro();
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        currentMedications = new ArrayList<>();
        IntStream.range(1, count).forEach(i -> currentMedications.add(new CurrentDrug("A" + i, "Drug " + i)));
        currentMedications.add(new CurrentDrug(null, "Synthetic cream"));
        try (var clients = mockConstruction(SimpleXmlRpcClient.class, (client, context) ->
                when(client.execute(eq("fetch"), any())).thenAnswer(call -> {
                    Vector<?> parameters = call.getArgument(1);
                    assertThat((List<?>) parameters.get(1)).hasSize(count);
                    var sources = new Hashtable<String, Object>();
                    sources.put("Holbrook Drug Interactions", count == 128 ? new Vector<>()
                            : Map.of("Code", "ATC_LIST_TOO_LARGE", "MaxCodes", 128));
                    return sources;
                }))) {
            action(new RxInteractionWarningService()).check(loggedInInfo, request, response);
            assertThat(clients.constructed()).hasSize(1);
        }
        JsonNode result = json();
        assertThat(result.get("warnings")).isEmpty();
        assertThat(result.get("uncheckedCurrent")).extracting(JsonNode::asText).containsExactly("Synthetic cream");
        if (count == 128) {
            assertThat(result.get("status").asText()).isEqualTo("checked");
            assertThat(result.has("maxCodes")).isFalse();
        } else {
            assertThat(result.get("status").asText()).isEqualTo("too_many_codes");
            assertThat(result.get("maxCodes").intValue()).isEqualTo(128);
        }
    }

    @Test
    @DisplayName("should answer the staged card's major interaction with a current medication")
    void shouldReturnWarnings_forStagedCardAndCurrentMedication() throws Exception {
        stageCipro();
        request.setParameter("demographicNo", String.valueOf(PATIENT));

        action().check(loggedInInfo, request, response);

        JsonNode json = json();
        assertThat(json.get("status").asText()).isEqualTo("checked");
        assertThat(json.get("level").asInt()).isZero();
        assertThat(json.get("levelSource").asText()).isEqualTo("clinic");
        assertThat(json.get("uncheckedCurrent")).isEmpty();
        assertThat(json.get("warnings")).hasSize(1);
        JsonNode warning = json.get("warnings").get(0);
        assertThat(warning.get("randomId").asText()).isEqualTo("424242");
        assertThat(warning.get("severity").asText()).isEqualTo("major");
        // DrugRef text travels as data; the page writes it with textContent.
        assertThat(warning.get("partner").asText()).isEqualTo("THEOPHYLLINE <b>");
        assertThat(warning.get("summary").asText()).isEqualTo("CIPROFLOXACIN augments THEOPHYLLINE <b>");
        assertThat(warning.get("evidence").asText()).isEqualTo("good");
        assertThat(warning.get("comment").asText()).isEqualTo("Monitor levels.");
        assertThat(json.get("unchecked")).isEmpty();
        assertThat(lookups).containsExactly(List.of(CIPRO, THEOPHYLLINE));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldIncludeThePrimaryMedicationOrReportUnavailable_whenPrescribingFromAChild(boolean readable) throws Exception {
        stageCipro();
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        int primary = 1002;
        var merges = mock(DemographicMergeResolver.class);
        when(merges.findHead(PATIENT)).thenReturn(primary);
        when(merges.getTail(primary)).thenReturn(new ArrayList<>(List.of(String.valueOf(PATIENT))));
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(primary))).thenReturn(readable);
        var existing = medication(42, "Theophylline");
        existing.setDemographicId(primary);
        existing.setAtc(THEOPHYLLINE);
        var local = medication(43, "Local cream");
        var drugs = mock(DrugDao.class);
        when(drugs.findByDemographicId(PATIENT)).thenReturn(List.of(local));
        when(drugs.findByDemographicId(primary)).thenReturn(List.of(existing, local));
        var settings = mock(DemographicExtDao.class);
        var high = new DemographicExt();
        high.setValue("3");
        when(settings.getLatestDemographicExt(PATIENT, RxInteractionWarningLevelResolver.PROPERTY_NAME)).thenReturn(high);
        try (var spring = mockStatic(SpringUtils.class);
             var clients = mockConstruction(SimpleXmlRpcClient.class, (client, context) ->
                     when(client.execute(eq("fetch"), any())).thenReturn(
                             new Hashtable<>(Map.of("Holbrook Drug Interactions", new Vector<>(drugRefAnswer)))))) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            spring.when(() -> SpringUtils.getBean(UserPropertyDAO.class)).thenReturn(userPropertyDao);
            spring.when(() -> SpringUtils.getBean(DemographicExtDao.class)).thenReturn(settings);
            spring.when(() -> SpringUtils.getBean(SystemPreferencesDao.class)).thenReturn(mock(SystemPreferencesDao.class));
            spring.when(() -> SpringUtils.getBean(DemographicMergeResolver.class)).thenReturn(merges);
            spring.when(() -> SpringUtils.getBean(DrugDao.class)).thenReturn(drugs);
            newController(RxInteractionWarningsController.class).check(loggedInInfo, request, response);
            assertThat(clients.constructed()).hasSize(readable ? 1 : 0);
        }
        assertThat(json().path("status").asText()).isEqualTo(readable ? "checked" : "unavailable");
        if (readable) {
            assertThat(json().path("warnings").get(0).path("partner").asText()).contains("THEOPHYLLINE");
            assertThat(json().path("uncheckedCurrent")).extracting(JsonNode::asText).containsExactly("Local cream");
        }
    }

    @Test
    void shouldNameOnlyActiveUncodedMedications_whenNoComparisonCanRun() throws Exception {
        stageCipro();
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        Drug custom = medication(1, "Synthetic <cream> & gel");
        Drug imported = medication(2, null);
        imported.setGenericName("Synthetic imported");
        imported.setCdsCurrentness("CURRENT");
        imported.setEndDate(null);
        Drug stopped = medication(3, "Stopped");
        stopped.setArchived(true);
        stopped.setArchivedReason(Drug.NO_LONGER_NECESSARY);
        stopped.setArchivedDate(new java.util.Date());
        Drug expired = medication(4, "Expired");
        expired.setEndDate(java.sql.Date.valueOf(java.time.LocalDate.now().minusDays(5)));
        Drug note = medication(5, "A note");
        note.setCustomNote(true);
        Drug coded = medication(6, "Coded");
        coded.setAtc(CIPRO); // Already on the staged card, so there is still only one distinct code.
        Drug codedNote = medication(7, "A note with a code");
        codedNote.setCustomNote(true);
        codedNote.setAtc(THEOPHYLLINE);
        Drug undated = medication(8, "Undated");
        undated.setEndDate(null);
        Drug suspended = medication(9, "Suspended");
        suspended.setCdsCurrentness("SUSPENDED");
        DrugDao drugs = mock(DrugDao.class);
        when(drugs.findByDemographicId(PATIENT)).thenReturn(List.of(
                custom, imported, stopped, expired, note, coded, codedNote, undated, suspended));
        DemographicExtDao settings = mock(DemographicExtDao.class);
        DemographicExt high = new DemographicExt();
        high.setValue("3");
        when(settings.getLatestDemographicExt(PATIENT, RxInteractionWarningLevelResolver.PROPERTY_NAME)).thenReturn(high);

        try (var spring = mockStatic(SpringUtils.class);
             var clients = mockConstruction(SimpleXmlRpcClient.class)) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            spring.when(() -> SpringUtils.getBean(UserPropertyDAO.class)).thenReturn(userPropertyDao);
            spring.when(() -> SpringUtils.getBean(DemographicExtDao.class)).thenReturn(settings);
            spring.when(() -> SpringUtils.getBean(SystemPreferencesDao.class)).thenReturn(mock(SystemPreferencesDao.class));
            var merges = mock(DemographicMergeResolver.class);
            when(merges.findHead(PATIENT)).thenReturn(PATIENT);
            spring.when(() -> SpringUtils.getBean(DemographicMergeResolver.class)).thenReturn(merges);
            spring.when(() -> SpringUtils.getBean(DrugDao.class)).thenReturn(drugs);
            newController(RxInteractionWarningsController.class).check(loggedInInfo, request, response);
            assertThat(clients.constructed()).as("a coded note must not trigger a drug lookup").isEmpty();
        }

        JsonNode json = json();
        assertThat(json.get("status").asText()).isEqualTo("checked");
        assertThat(json.get("warnings")).isEmpty();
        assertThat(json.get("unchecked")).isEmpty();
        assertThat(json.path("uncheckedCurrent")).extracting(JsonNode::asText)
                .containsExactly("Synthetic <cream> & gel", "Synthetic imported", "Undated");
        assertThat(json.get("level").asInt()).isEqualTo(3);
        assertThat(json.path("levelSource").asText()).isEqualTo("patient");
    }

    private static Drug medication(int id, String name) {
        Drug drug = new Drug();
        drug.setId(id);
        drug.setDemographicId(PATIENT);
        drug.setProviderNo(PROVIDER);
        drug.setCustomName(name);
        drug.setSpecial("Private directions");
        drug.setEndDate(java.sql.Date.valueOf(java.time.LocalDate.now().plusDays(10)));
        return drug;
    }

    @Test
    @DisplayName("should list a staged drug with no ATC code as unchecked and leave custom notes out")
    void shouldListUncheckedCard_whenAStagedDrugHasNoAtcCode() throws Exception {
        RxSessionBean bean = stageCipro();
        currentMedications = List.of(new CurrentDrug(THEOPHYLLINE, "Theophylline"), new CurrentDrug(null, "Existing cream"));
        RxPrescriptionData.Prescription custom = new RxPrescriptionData.Prescription(0, PROVIDER, PATIENT);
        custom.setRandomId(515151L);
        custom.setCustomName("Compounded cream");
        bean.getStashList().add(custom);
        RxPrescriptionData.Prescription note = new RxPrescriptionData.Prescription(0, PROVIDER, PATIENT);
        note.setRandomId(626262L);
        note.setCustomNote(true);
        bean.getStashList().add(note);
        request.setParameter("demographicNo", String.valueOf(PATIENT));

        action().check(loggedInInfo, request, response);

        JsonNode json = json();
        assertThat(json.get("status").asText()).isEqualTo("checked");
        assertThat(json.get("uncheckedCurrent")).extracting(JsonNode::asText).containsExactly("Existing cream");
        assertThat(json.get("unchecked")).hasSize(1);
        assertThat(json.get("unchecked").get(0).asText()).isEqualTo("515151");
        assertThat(json.get("warnings").get(0).get("randomId").asText()).isEqualTo("424242");
    }

    @Test
    @DisplayName("should apply the provider's warning level")
    void shouldApplyProviderWarningLevel_whenItIsNone() throws Exception {
        stageCipro();
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        currentMedications = null; // Off must not read the medication list.
        UserProperty none = new UserProperty();
        none.setValue("4");
        when(userPropertyDao.getProp(PROVIDER, RxInteractionWarningLevelResolver.PROPERTY_NAME)).thenReturn(none);

        action().check(loggedInInfo, request, response);

        JsonNode json = json();
        assertThat(json.get("status").asText()).isEqualTo("off");
        assertThat(json.get("level").asInt()).isEqualTo(4);
        assertThat(json.path("levelSource").asText()).isEqualTo("prescriber");
        assertThat(json.get("uncheckedCurrent")).isEmpty();
        assertThat(json.get("warnings")).isEmpty();
        assertThat(lookups).isEmpty();
    }

    @Test
    @DisplayName("should answer unavailable when DrugRef cannot be asked")
    void shouldReturnUnavailable_whenDrugRefFails() throws Exception {
        stageCipro();
        currentMedications = List.of(new CurrentDrug(null, "Synthetic cream"), new CurrentDrug(THEOPHYLLINE, "Theophylline"));
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        RxInteractionWarningsController failing = action(new RxInteractionWarningService(codes -> {
            throw new java.net.SocketTimeoutException("timed out");
        }), demographicNo -> currentMedications);

        failing.check(loggedInInfo, request, response);

        assertThat(json().get("status").asText()).isEqualTo("unavailable");
        assertThat(json().get("uncheckedCurrent")).extracting(JsonNode::asText).containsExactly("Synthetic cream");
    }

    @Test
    @DisplayName("should answer unavailable when the current medications cannot be read")
    void shouldReturnUnavailable_whenCurrentMedicationsCannotBeRead() throws Exception {
        stageCipro();
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        RxInteractionWarningsController failing = action(new RxInteractionWarningService(codes -> drugRefAnswer),
                demographicNo -> {
                    throw new IllegalStateException("database down");
                });

        failing.check(loggedInInfo, request, response);

        assertThat(json().get("status").asText()).isEqualTo("unavailable");
    }

    @Test
    @DisplayName("should answer an empty check without reading medications when nothing is staged")
    void shouldReturnNoWarnings_whenNothingIsStaged() throws Exception {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(PATIENT);
        RxSessionBeanResolver.register(request.getSession(), bean);
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        currentMedications = null; // reading them would fail the check

        action().check(loggedInInfo, request, response);

        JsonNode json = json();
        assertThat(json.get("status").asText()).isEqualTo("checked");
        assertThat(json.get("warnings")).isEmpty();
        assertThat(lookups).isEmpty();
    }

    @Test
    @DisplayName("should refuse a caller without global Rx read before any lookup")
    void shouldThrowSecurityException_whenRxReadIsMissing() {
        stageCipro();
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull())).thenReturn(false);

        RxInteractionWarningsController action = action();
        assertThatThrownBy(() -> DeclaredRights.check(action, "check", securityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");
        assertThat(lookups).isEmpty();
    }

    @Test
    @DisplayName("should refuse a caller whose Rx read is withheld for the named patient")
    void shouldThrowSecurityException_whenPatientLevelRxReadIsMissing() {
        stageCipro();
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), eq(PATIENT))).thenReturn(false);

        RxInteractionWarningsController action = action();
        assertThatThrownBy(() -> action.check(loggedInInfo, request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");
        assertThat(lookups).isEmpty();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should refuse a caller who may not read the named patient")
    void shouldThrowSecurityException_whenPatientIsNotAccessible() {
        stageCipro();
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(false);

        RxInteractionWarningsController action = action();
        assertThatThrownBy(() -> action.check(loggedInInfo, request, response)).isInstanceOf(SecurityException.class);
        assertThat(lookups).isEmpty();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"", "0", "-3", "abc"})
    @DisplayName("should answer 400 unless the request names one valid patient")
    void shouldRejectRequest_whenPatientIsNotNamed(String demographicNo) throws Exception {
        stageCipro(); // the active patient is never used as a fallback
        if (!demographicNo.isEmpty()) {
            request.setParameter("demographicNo", demographicNo);
        }

        assertRefused(400);
        assertThat(lookups).isEmpty();
    }

    @Test
    @DisplayName("should answer 400 when demographicNo and demographic_no disagree")
    void shouldRejectRequest_whenPatientParametersConflict() throws Exception {
        stageCipro();
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        request.setParameter("demographic_no", "2002");

        assertRefused(400);
    }

    @Test
    @DisplayName("should answer 404 when Rx is not open for the named patient")
    void shouldReturnNotFound_whenRxIsNotOpenForPatient() throws Exception {
        stageCipro();
        request.setParameter("demographicNo", "2002");

        assertRefused(404);
        assertThat(lookups).isEmpty();
    }

    private void assertRefused(int status) {
        assertThatThrownBy(() -> action().check(loggedInInfo, request, response))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        refused -> assertThat(refused.getStatusCode().value()).isEqualTo(status));
    }
}
