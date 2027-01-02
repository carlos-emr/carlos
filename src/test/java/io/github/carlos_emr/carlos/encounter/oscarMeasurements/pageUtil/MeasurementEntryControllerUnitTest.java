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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.text.MessageFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.EncounterDraftService;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** What the save checks, stores and answers. The requests are those of the forms, for the FAKE patient 123. */
@Tag("unit")
@Tag("measurement")
class MeasurementEntryControllerUnitTest extends CarlosUnitTestBase {

    private static final String RESULT_PAGE = "encounter/oscarMeasurements/ProcessMeasurementsSubmission";
    private static final String DRAFT_ID = EncounterDraftService.DRAFT_ID_HEADER;
    private static final FormSubmissionGuard.Scope SCOPE = FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final MeasurementDao measurements = mock(MeasurementDao.class);
    private final CaseManagementManager notes = mock(CaseManagementManager.class);
    private final FlowSheetCustomizationDao customizations = mock(FlowSheetCustomizationDao.class);
    private final SecRoleDao roles = mock(SecRoleDao.class);
    private final EncounterDraftService drafts = mock(EncounterDraftService.class);
    private final MeasurementTypeDao types = mock(MeasurementTypeDao.class);
    private final ValidationsDao rules = mock(ValidationsDao.class);

    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/encounter/Measurements");
    private MockHttpServletResponse response;
    private PageMessages messages;

    @BeforeEach
    void setUp() {
        registerMock(MeasurementTypeDao.class, types);
        registerMock(ValidationsDao.class, rules);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(rights.hasPrivilege(eq(user), any(), eq("w"), eq("123"))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(user, 123)).thenReturn(true);
        when(types.findByTypeAndMeasuringInstruction(any(), any())).thenReturn(List.of());
        request.setParameter("demographicNo", "123");
        request.setParameter("ajax", "true");
        request.setParameter("skipCreateNote", "true");
    }

    @Test
    void shouldSayWhatIsWrong_asJsonForAScript() throws Exception {
        enter(reading("TEST", "1", "").on("invalid-date"));

        assertThat(save()).isNull();

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(errors()).containsExactly("errors.invalidDate:TEST");
        verifyNothingStored();
    }

    @Test
    void shouldSayWhatIsWrong_onThePageWithoutAScript() throws Exception {
        request.removeParameter("ajax");
        enter();

        assertThat(save()).isEqualTo(RESULT_PAGE);

        assertThat(messages.errors()).containsExactly("oscarEncounter.measurements.enterReading");
        verifyNothingStored();
    }

    @Test
    void shouldStoreAReading_withoutAScript() throws Exception {
        request.removeParameter("ajax");
        enter(reading("WT", "70", ""));

        assertThat(save()).isEqualTo(RESULT_PAGE);

        assertThat(messages.errors()).isEmpty();
        verify(measurements).persist(any(Measurement.class));
    }

    @Test
    void shouldRefuseAReading_ofTheFuture() throws Exception {
        enter(reading("WT", "70", "").on(LocalDate.now().plusYears(1) + " 09:30:00"));

        save();

        assertThat(errors()).containsExactly("errors.futureDate:WT");
        verifyNothingStored();
    }

    @Test
    void shouldStoreAReading_ofTheDayThatABrowserEastOfTheServerHasReached() throws Exception {
        enter(reading("WT", "70", "").on(LocalDate.now() + " 23:59:59"),
                reading("WT", "71", "").on(LocalDate.now().plusDays(1).toString()));

        save();

        verify(measurements, times(2)).persist(any(Measurement.class));
    }

    @Test
    void shouldRefuseAComment_longerThanItsColumn() throws Exception {
        enter(reading("TEMP", "37.1", "x".repeat(256)));

        save();

        assertThat(errors()).containsExactly("oscarEncounter.measurements.commentTooLong:TEMP,255");
        verifyNothingStored();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "fr", "pl", "pt-BR"})
    void shouldNameEachCommentThatIsTooLong_asPlainTextInTheLanguageOfTheUser(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);
        ResourceBundle texts = ResourceBundle.getBundle("oscarResources", locale);
        assertThat(texts.getLocale()).isEqualTo(locale);
        enter(reading("A1C", "6.2", "x".repeat(256)), reading("TEMP", "37.1", "x".repeat(255)),
                reading("EGFR", "90", "x".repeat(256)));
        request.setParameter("inputTypeDisplayName-2", "Estimated GFR");

        save(PageRequests.messages(locale));

        var warning = new MessageFormat(texts.getString("oscarEncounter.measurements.commentTooLong"), locale);
        assertThat(errors()).containsExactly(warning.format(new Object[]{"A1C", "255"}),
                warning.format(new Object[]{"Estimated GFR", "255"}));
        assertThat(errors()).allSatisfy(error -> assertThat(error).doesNotContain("<", ">", "&"));
        if (Locale.ENGLISH.equals(locale)) {
            assertThat(errors().getFirst()).isEqualTo("A1C cannot be more than 255 characters");
        }
        verifyNothingStored();
    }

    @Test
    void shouldNameTheBounds_withoutTrailingZeros() throws Exception {
        Validations rule = new Validations();
        rule.setMinValue(0.25d);
        rule.setMaxValue(20.0d);
        rule.setNumeric(true);
        checkWith("INR", rule);
        enter(reading("INR", "25", ""));

        save();

        assertThat(errors()).containsExactly("errors.range:INR,0.25,20");
    }

    @Test
    void shouldCheckEachReading_byTheRuleOfItsOwnType() throws Exception {
        Validations numeric = new Validations();
        numeric.setNumeric(true);
        checkWith("TEMP", numeric);
        String rhythm = "FAKE sinus rhythm, rate 72 bpm, no acute ST changes";
        enter(reading("TEMP", "37.1", ""), reading("ECGT", rhythm, ""));

        save();

        ArgumentCaptor<Measurement> stored = ArgumentCaptor.forClass(Measurement.class);
        verify(measurements, times(2)).persist(stored.capture());
        assertThat(stored.getAllValues())
                .extracting(Measurement::getType, Measurement::getDemographicId, Measurement::getDataField)
                .containsExactly(tuple("TEMP", 123, "37.1"), tuple("ECGT", 123, rhythm));
        assertThat(json().path("demographicNo").asText()).isEqualTo("123");
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 501, Integer.MAX_VALUE})
    void shouldAnswer400_forARowCountThatNoFormHas(int rows) {
        request.setParameter("numType", String.valueOf(rows));

        assertThatThrownBy(this::save).isInstanceOfSatisfying(ResponseStatusException.class,
                refused -> assertThat(refused.getStatusCode().value()).isEqualTo(400));
        verifyNoInteractions(types, measurements);
    }

    @Test
    void shouldAuditEachStoredReading_withoutItsValueAndComment() throws Exception {
        AtomicInteger ids = new AtomicInteger(700);
        doAnswer(call -> {
            ReflectionTestUtils.setField(call.<Object>getArgument(0), "id", ids.incrementAndGet());
            return null;
        }).when(measurements).persist(any(Measurement.class));
        request.setRemoteAddr("192.0.2.7");
        enter(reading("BP", "128/82", "FAKE-COMMENT after exertion"), reading("HR", "", ""),
                reading("TEMP", "37.1", ""));

        save();

        for (String id : List.of("701", "702")) {
            logActionMock.verify(() -> LogAction.addLogStrict("999998", LogConst.ADD, LogConst.CON_MEASUREMENT, id,
                    "192.0.2.7", "123", null));
        }
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldUseTheNamesOfTheFlowsheet_andTheTypeOfAnItemThatItLost() throws Exception {
        MeasurementFlowSheet sheet = new MeasurementFlowSheet();
        sheet.addListItem(new FlowSheetItem(new Hashtable<>(
                Map.of("measurement_type", "WT", "display_name", "Weight at home"))));
        MeasurementTemplateFlowSheetConfig flowsheets = mock(MeasurementTemplateFlowSheetConfig.class);
        when(customizations.getFlowSheetCustomizations("fpat", "999998", 123)).thenReturn(List.of());
        when(flowsheets.getFlowSheet("fpat", "999998", 123, List.of())).thenReturn(sheet);
        request.setParameter("template", "fpat");
        enter(reading("WT", "70", ""), reading("HR", "72", ""));

        try (var lookup = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            lookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(flowsheets);
            save();
        }

        assertThat(json().path("encounterText").asText()).isEqualTo("Weight at home    70 \nHR    72 \n");
    }

    @Test
    void shouldStoreASignedNote_withTheReadings() throws Exception {
        noteOfItsOwn(role(2));
        enter(reading("TEMP", "37.1", ""));

        try (var program = programOfTheUser()) {
            save();
        }

        verify(measurements).persist(any(Measurement.class));
        ArgumentCaptor<CaseManagementNote> stored = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(notes).saveNoteSimple(stored.capture());
        assertThat(stored.getValue().getNote()).endsWith(" .: ]\nTEMP    37.1 NA \n");
        assertThat(stored.getValue().isSigned()).isTrue();
        assertThat(stored.getValue().getProgram_no()).isEqualTo("1001");
    }

    @ParameterizedTest
    @ValueSource(strings = {"_eChart", "_casemgmt.notes"})
    void shouldStoreNothing_withoutTheRightToWriteTheNote(String missing) {
        noteOfItsOwn(role(2));
        when(rights.hasPrivilege(user, missing, "w", "123")).thenReturn(false);
        enter(reading("TEMP", "37.1", ""));

        assertThatThrownBy(this::save).isInstanceOf(SecurityException.class).hasMessageContaining(missing);
        verifyNothingStored();
    }

    @Test
    void shouldStoreNothing_whenTheProgramOnlyLetsTheUserReadNotes() {
        noteOfItsOwn(role(2));
        when(notes.hasAccessRight("note-read-only", "access", "999998", "123", "1001")).thenReturn(true);
        enter(reading("TEMP", "37.1", ""));

        try (var program = programOfTheUser()) {
            assertThatThrownBy(this::save).isInstanceOf(SecurityException.class);
        }
        verifyNothingStored();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldLeaveTheFormRetryable_withoutAUsableDoctorRole(boolean known) {
        noteOfItsOwn(known ? role(null) : null);
        String token = useToken();
        enter(reading("TEMP", "37.1", ""));

        try (var program = programOfTheUser()) {
            assertThatThrownBy(this::save).isInstanceOf(IllegalStateException.class);
        }

        verifyNothingStored();
        assertThat(verdict(token)).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
    }

    @Test
    void shouldGiveTheOpenNoteANewToken_whenAReadingHasNoDate() throws Exception {
        String token = useToken();
        request.setParameter("note", "Unsaved chart draft");
        enter(reading("TEMP", "37.1", "").on(" "));

        save();

        assertThat(errors()).containsExactly("errors.invalidDate:TEMP");
        String replacement = json().path("replacementSubmission").asText();
        assertThat(replacement).isNotBlank().isNotEqualTo(token);
        assertThat(verdict(token)).isEqualTo(FormSubmissionGuard.Verdict.STALE);
        assertThat(verdict(replacement)).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
        verifyNothingStored();
    }

    @Test
    void shouldRollTheReadingsBack_whenTheOpenNoteCannotBeWritten() throws Exception {
        String token = useToken();
        request.setParameter("note", "Original draft.");
        enter(reading("TEMP", "37.1", ""));
        when(drafts.authorizedDraftWriter(any(), any())).thenReturn(text -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            return false;
        });

        save();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(transactions.rollbacks).isOne();
        verifyNothingStored();
        assertThat(verdict(token)).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
    }

    @Test
    void shouldRepeatItsAnswer_whenTheOpenNoteIsSentAgain() throws Exception {
        List<String> written = saveWithTheOpenNote("42");
        String receipt = response.getContentAsString();
        assertThat(written).containsExactly("Original draft.\nTEMP    37.1 NA \n");
        assertThat(json().path("draftSaved").asBoolean()).isTrue();

        for (int repeat = 0; repeat < 2; repeat++) {
            save();
            assertThat(response.getContentAsString()).isEqualTo(receipt);
            assertThat(response.getHeader(DRAFT_ID)).isEqualTo("42");
        }
        assertThat(written).hasSize(1);
        verify(measurements).persist(any(Measurement.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"encounterDraftId", "inputValue-0"})
    void shouldRefuseARepeat_whoseContentHasChanged(String changed) throws Exception {
        saveWithTheOpenNote("42");

        request.setParameter(changed, "43");
        save();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader(DRAFT_ID)).isNull();
        assertThat(errors()).containsExactly("oscarEncounter.measurements.previouslySaved");
        assertThat(transactions.commits).isOne();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-1", "invalid", "2147483648"})
    void shouldRepeatItsAnswerWithoutADraft_whenTheFirstSaveNamedNone(String draftId) throws Exception {
        saveWithTheOpenNote(draftId);
        String receipt = response.getContentAsString();

        save();

        assertThat(response.getContentAsString()).isEqualTo(receipt);
        assertThat(response.getHeader(DRAFT_ID)).isNull();
        verify(measurements).persist(any(Measurement.class));
    }

    /** Stores one reading with the note that is open in the chart. Returns what the note got, call by call. */
    private List<String> saveWithTheOpenNote(String draftId) throws Exception {
        useToken();
        request.setParameter("note", "Original draft.");
        request.setParameter("note_id", "0");
        request.setParameter("encounterDraftId", "41");
        enter(reading("TEMP", "37.1", ""));
        List<String> written = new ArrayList<>();
        when(drafts.authorizedDraftWriter(any(), any())).thenReturn(text -> {
            if (draftId != null) {
                response.setHeader(DRAFT_ID, draftId);
            }
            return written.add(text);
        });
        save();
        return written;
    }

    private String save() throws Exception {
        return save(PageRequests.messageKeys());
    }

    private String save(PageMessages texts) throws Exception {
        response = new MockHttpServletResponse();
        messages = texts;
        var persister = new io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementEntryPersister(
                transactions, measurements, notes);
        var controller = new MeasurementEntryController(rights, persister, notes, customizations,
                roles, drafts, mock(CarlosMeasurementEntryViewModelAssembler.class));
        return controller.save(request, response, user, messages, Integer.parseInt(request.getParameter("numType")),
                Boolean.parseBoolean(request.getParameter("ajax")), request.getParameter("note"),
                Boolean.parseBoolean(request.getParameter("skipCreateNote")));
    }

    private record Reading(String type, String value, String comment, String date) {
        Reading on(String day) {
            return new Reading(type, value, comment, day);
        }
    }

    private static Reading reading(String type, String value, String comment) {
        return new Reading(type, value, comment, "2026-03-04");
    }

    private void enter(Reading... readings) {
        request.setParameter("numType", String.valueOf(readings.length));
        for (int i = 0; i < readings.length; i++) {
            request.setParameter("inputType-" + i, readings[i].type());
            request.setParameter("inputTypeDisplayName-" + i, readings[i].type());
            request.setParameter("inputValue-" + i, readings[i].value());
            request.setParameter("inputMInstrc-" + i, "NA");
            request.setParameter("comments-" + i, readings[i].comment());
            request.setParameter("date-" + i, readings[i].date());
        }
    }

    /** As the entry window sends it when no note is open in the chart. */
    private void noteOfItsOwn(SecRole doctor) {
        request.removeParameter("skipCreateNote");
        when(roles.findByName("doctor")).thenReturn(doctor);
    }

    private static SecRole role(Integer id) {
        SecRole role = new SecRole();
        ReflectionTestUtils.setField(role, "id", id);
        return role;
    }

    private static MockedConstruction<EctProgram> programOfTheUser() {
        return mockConstruction(EctProgram.class,
                (program, context) -> when(program.getProgram("999998")).thenReturn("1001"));
    }

    private String useToken() {
        String token = FormSubmissionGuard.issue(request.getSession(), SCOPE, "123");
        request.setParameter(FormSubmissionGuard.PARAMETER, token);
        return token;
    }

    private FormSubmissionGuard.Verdict verdict(String token) {
        var attempt = FormSubmissionGuard.attempt(request.getSession(), token, SCOPE, "123", 0);
        if (attempt.claim() != null) {
            attempt.claim().close();
        }
        return attempt.verdict();
    }

    private void checkWith(String type, Validations rule) {
        MeasurementType measured = new MeasurementType();
        measured.setValidation("10");
        when(types.findByTypeAndMeasuringInstruction(type, "NA")).thenReturn(List.of(measured));
        when(rules.find((Object) 10)).thenReturn(rule);
    }

    private JsonNode json() throws Exception {
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    private List<String> errors() throws Exception {
        List<String> errors = new ArrayList<>();
        json().path("errors").forEach(error -> errors.add(error.asText()));
        return errors;
    }

    private void verifyNothingStored() {
        verifyNoInteractions(measurements);
        verify(notes, never()).saveNoteSimple(any());
        logActionMock.verifyNoInteractions();
    }
}
