/* SPDX-License-Identifier: AGPL-3.0-or-later */
/* Copyright (c) 2026 CARLOS Contributors */
package io.github.carlos_emr.carlos.lab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyChar;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.ReportChainUpdate;
import io.github.carlos_emr.carlos.lab.service.LabMacroService.Outcome;
import io.github.carlos_emr.carlos.lab.service.LabMacroService.Report;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.MockedStatic.Verification;

/** What a macro does to a report and its tickler, also when the audit fails afterwards. */
@Tag("unit")
@DisplayName("Macros for the reports of the Inbox")
class LabMacroServiceUnitTest extends CarlosUnitTestBase {

    private static final String NAME = "fixture";
    private static final String ACKNOWLEDGE = "\"acknowledge\": {\"comment\": \"reviewed\"}";
    private static final String TICKLER = "\"tickler\": {\"taskAssignedTo\": \"999997\", \"message\": \"fixture tickler\"}";
    private static final Map<DocumentType, Set<String>> THE_LAB = Map.of(DocumentType.LAB, Set.of("HL7:123"));

    private final UserPropertyDAO preferences = mock(UserPropertyDAO.class);
    private final TicklerAttachmentService ticklers = mock(TicklerAttachmentService.class);
    private final LoggedInInfo user = new LoggedInInfo();
    private final LabMacroService service = new LabMacroService(preferences, ticklers);
    private MockedStatic<CommonLabResultData> reports;
    private LogCapture log;

    @BeforeEach
    void open() {
        user.setLoggedInProvider(new Provider("999998"));
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        reports = mockStatic(CommonLabResultData.class);
        log = LogCapture.forLogger(LabMacroService.class);
        doAnswer(call -> {
            call.<Tickler>getArgument(1).setId(77);
            return null;
        }).when(ticklers).createWithAttachments(any(), any(), any());
    }

    @AfterEach
    void close() {
        log.close();
        reports.close();
    }

    private void keep(String... macros) {
        UserProperty stored = new UserProperty();
        stored.setValue("[" + String.join(", ", macros) + "]");
        when(preferences.getProp("999998", UserProperty.LAB_MACRO_JSON)).thenReturn(stored);
    }

    private static String macro(String... parts) {
        return "{\"name\": \"" + NAME + "\"" + (parts.length == 0 ? "" : ", ") + String.join(", ", parts) + "}";
    }

    private Outcome run(Report report) throws JsonProcessingException {
        return service.run(user, NAME, report).orElseThrow();
    }

    private static Report lab(String number) {
        return new Report(number, "HL7", "1", null);
    }

    private static Report document(String number) {
        return new Report(number, "DOC", "1", null);
    }

    private void acknowledged(int number, String comment, String type, ReportChainUpdate stored) {
        reports.when(() -> CommonLabResultData.updateReviewedReportStatus(number, user, 'A', comment, type, false, null))
                .thenReturn(stored);
    }

    private static Verification anyAcknowledgement() {
        return () -> CommonLabResultData.updateReviewedReportStatus(anyInt(), any(), anyChar(), any(), any(), anyBoolean(), any());
    }

    private Tickler stored(Map<DocumentType, Set<String>> attachment) {
        ArgumentCaptor<Tickler> tickler = ArgumentCaptor.forClass(Tickler.class);
        verify(ticklers).createWithAttachments(eq(user), tickler.capture(), eq(attachment));
        return tickler.getValue();
    }

    private void assertNothingDone(Outcome outcome) {
        assertThat(outcome).isEqualTo(new Outcome(false, false, 0, List.of()));
        reports.verify(anyAcknowledgement(), never());
        verify(ticklers, never()).createWithAttachments(any(), any(), any());
        logActionMock.verifyNoInteractions();
    }

    private void assertPrivateLog() {
        assertThat(log.messages().toString()).doesNotContain("PRIVATE_");
        assertThat(log.events()).isNotEmpty().allMatch(event -> event.getThrown() == null);
    }

    @Test
    void shouldNotAcknowledge_whenTheNumberOfTheReportCannotBeRead() throws Exception {
        keep(macro("\"acknowledge\": {\"comment\": \"PRIVATE_CLINICAL_COMMENT\"}"));

        assertNothingDone(run(new Report("PRIVATE_SEGMENT_VALUE", "HL7", null, null)));

        verifyNoInteractions(ticklers);
        assertThat(log.messages()).anyMatch(message -> message.contains("NumberFormatException"));
        assertPrivateLog();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "\"acknowledge\": {\"comment\": \"reviewed\"} | reviewed", "\"acknowledge\": {} | ''",
            "\"acknowledge\": {\"comment\": null} | ''", "\"acknowledge\": null | ''"})
    void shouldReportTheCommittedAcknowledgement_whenItsAuditFails(String part, String comment) throws Exception {
        String stored = "''".equals(comment) ? "" : comment;
        keep(macro(part, TICKLER));
        acknowledged(123, stored, "HL7", new ReportChainUpdate(3, List.of(121, 122, 123), null));
        auditFails();

        assertThat(run(lab("123"))).isEqualTo(new Outcome(true, true, 3, List.of(121, 122, 123)));

        stored(THE_LAB);
        assertThat(log.messages()).filteredOn(message -> message.contains("audit logging failed")).hasSize(2);
        assertPrivateLog();
    }

    @Test
    void shouldReportThatTheReportIsStillNew_afterAMacroThatOnlyFilesATickler() throws Exception {
        keep(macro(TICKLER));
        auditFails();

        assertThat(run(lab("123"))).isEqualTo(new Outcome(true, false, 0, List.of()));

        reports.verify(anyAcknowledgement(), never());
        verify(ticklers).requireAttachable(user, 1, THE_LAB);
        Tickler tickler = stored(THE_LAB);
        assertThat(tickler.getDemographicNo()).isEqualTo(1);
        assertThat(tickler.getTaskAssignedTo()).isEqualTo("999997");
        assertThat(tickler.getMessage()).isEqualTo("fixture tickler");
        assertThat(tickler.getCreator()).isEqualTo("999998");
        assertPrivateLog();
    }

    private void auditFails() {
        logActionMock.when(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), anyString(), anyString(), anyString(), any(), any()))
                .thenThrow(new IllegalStateException("PRIVATE_AUDIT_MESSAGE", new IllegalArgumentException("PRIVATE_AUDIT_CAUSE")));
    }

    @Test
    void shouldAcknowledgeWithoutATickler_whenThePageHasNoPatient() throws Exception {
        keep(macro(ACKNOWLEDGE, TICKLER));
        acknowledged(123, "reviewed", "HL7", new ReportChainUpdate(1, List.of(123), null));

        assertThat(run(new Report("123", "HL7", "", null)).acknowledged()).isTrue();

        verifyNoInteractions(ticklers);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"message\": \"fixture tickler\"}", "{\"taskAssignedTo\": \"999997\"}"})
    void shouldAcknowledgeWithoutATickler_whenItsDefinitionIsIncomplete(String definition) throws Exception {
        keep(macro(ACKNOWLEDGE, "\"tickler\": " + definition));
        acknowledged(123, "reviewed", "HL7", new ReportChainUpdate(1, List.of(123), null));

        assertThat(run(lab("123")).acknowledged()).isTrue();

        verifyNoInteractions(ticklers);
    }

    @ParameterizedTest
    @CsvSource({"1, DAYS", "7, WEEKS", "30, MONTHS", "365, YEARS"})
    void shouldSetTheDayOfTheTickler_fromTheUnitOfThePreferences(String unit, ChronoUnit expected) throws Exception {
        assertThat(ChronoUnit.DAYS.between(LocalDate.now().plus(2, expected), dayOfTickler("2", unit)))
                .as("a test may run over midnight").isBetween(0L, 1L);
    }

    @ParameterizedTest
    @CsvSource({"PRIVATE_QUANTITY, 1", "1, PRIVATE_UNITS", "0, 1", "-3, 1", "2, 14"})
    void shouldMakeTheTicklerDueToday_whenItsTimeCannotBeUsed(String quantity, String unit) throws Exception {
        assertThat(dayOfTickler(quantity, unit)).isCloseTo(LocalDate.now(), within(1, ChronoUnit.DAYS));
        assertPrivateLog();
    }

    private LocalDate dayOfTickler(String quantity, String unit) throws Exception {
        keep(macro("""
                "tickler": {"taskAssignedTo": "999997", "message": "fixture tickler", "quantity": "%s", "timeUnits": "%s"}"""
                .formatted(quantity, unit)));

        assertThat(run(lab("123")).success()).isTrue();

        return new Timestamp(stored(THE_LAB).getServiceDate().getTime()).toLocalDateTime().toLocalDate();
    }

    @Test
    void shouldDoNothing_whenTheNumberOfTheReportCannotBeAttached() throws Exception {
        keep(macro(TICKLER));
        doThrow(new IllegalArgumentException("attachment id is not numeric")).when(ticklers)
                .requireAttachable(user, 1, Map.of(DocumentType.LAB, Set.of("HL7:PRIVATE_SEGMENT_VALUE")));

        assertNothingDone(run(lab("PRIVATE_SEGMENT_VALUE")));

        assertThat(log.messages()).anyMatch(message -> message.contains("IllegalArgumentException"));
        assertPrivateLog();
    }

    @Test
    void shouldNotAcknowledge_whenTheReportMayNotBeAttachedForThisPatient() throws Exception {
        keep(macro(ACKNOWLEDGE, TICKLER));
        doThrow(new SecurityException("lab attachment does not belong to the patient PRIVATE_DETAIL"))
                .when(ticklers).requireAttachable(user, 1, THE_LAB);

        assertNothingDone(run(lab("123")));

        assertThat(log.messages()).anyMatch(message -> message.contains("lab attachment refused"));
        assertPrivateLog();
    }

    @Test
    void shouldAttachADocumentAsADocument_whenTheDocumentViewerRunsTheMacro() throws Exception {
        keep(macro(ACKNOWLEDGE, TICKLER));
        acknowledged(456, "reviewed", "DOC", new ReportChainUpdate(1, List.of(456), "1"));

        assertThat(run(document("456"))).isEqualTo(new Outcome(true, true, 1, List.of(456)));

        Map<DocumentType, Set<String>> theDocument = Map.of(DocumentType.DOC, Set.of("456"));
        verify(ticklers).requireAttachable(user, 1, theDocument);
        stored(theDocument);
    }

    @Test
    void shouldNotAcknowledgeADocument_whenItMayNotBeAttachedForThisPatient() throws Exception {
        keep(macro(ACKNOWLEDGE, TICKLER));
        doThrow(new SecurityException("doc attachment does not belong to the patient"))
                .when(ticklers).requireAttachable(user, 1, Map.of(DocumentType.DOC, Set.of("456")));

        assertNothingDone(run(document("456")));
    }

    @Test
    void shouldDoNothing_whenThePageNamesNoDocument() throws Exception {
        keep(macro(TICKLER));

        assertNothingDone(run(document(null)));

        verifyNoInteractions(ticklers);
    }

    /**
     * The audit page of a patient selects its rows by the patient: the one whose chart has the report. The request only repeats what
     * the page was opened with. A report that is in no chart has no patient.
     */
    @ParameterizedTest
    @CsvSource(value = {"HL7, mds lab, 42", "HL7, mds lab, NULL", "DOC, document, 42", "DOC, document, NULL"}, nullValues = "NULL")
    void shouldLogThePatientOfTheReport_whenAMacroAcknowledges(String type, String content, String patient) throws Exception {
        keep(macro(ACKNOWLEDGE));
        acknowledged(123, "reviewed", type, new ReportChainUpdate(1, List.of(123), patient));

        assertThat(run(new Report("123", type, "1", null)).success()).isTrue();

        logActionMock.verify(() -> LogAction.addLogSynchronous(user, LogConst.ACK, content, "123", patient, "labType=" + type));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldLogTheTicklerAndItsPatient_whenAMacroFilesATickler() throws Exception {
        keep(macro(TICKLER));

        run(lab("123"));

        logActionMock.verify(() -> LogAction.addLogSynchronous(user, LogConst.ADD, LogConst.CON_TICKLER, "77", "1", null));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldSendTheVersionsOfThePage_andLeaveTheCommentToThePreference() throws Exception {
        UserProperty skip = new UserProperty();
        skip.setValue("Yes");
        when(preferences.getProp("999998", UserProperty.LAB_ACK_COMMENT)).thenReturn(skip);
        keep(macro(ACKNOWLEDGE));
        reports.when(() -> CommonLabResultData.updateReviewedReportStatus(123, user, 'A', "reviewed", "HL7", true, "121,123"))
                .thenReturn(new ReportChainUpdate(2, List.of(121, 123), null));

        assertThat(run(new Report("123", "HL7", "1", "121,123")).clearedCount()).isEqualTo(2);
    }

    /** The second one only stamps again what the first one has taken out of the new ones. */
    @Test
    void shouldRunEveryMacroOfTheName_andCountTheRowsOnce() throws Exception {
        keep(macro(ACKNOWLEDGE), macro("\"acknowledge\": {\"comment\": \"again\"}"), macro(TICKLER),
                "{\"name\": \"another\", \"acknowledge\": {\"comment\": \"no\"}}");
        acknowledged(123, "reviewed", "HL7", new ReportChainUpdate(2, List.of(121, 123), null));
        acknowledged(123, "again", "HL7", new ReportChainUpdate(0, List.of(123), null));

        assertThat(run(lab("123"))).isEqualTo(new Outcome(true, true, 2, List.of(121, 123)));

        reports.verify(anyAcknowledgement(), times(2));
        stored(THE_LAB);
    }

    @Test
    void shouldSayThatNothingWasDone_whenNoMacroHasTheName() throws Exception {
        keep("{\"name\": \"another\", \"acknowledge\": {}}", "{\"acknowledge\": {}}");

        assertNothingDone(run(lab("123")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", ""})
    void shouldAnswerNothing_whenTheProviderKeepsNoMacros(String value) throws Exception {
        if (value.isEmpty()) {
            UserProperty empty = new UserProperty();
            empty.setValue(value);
            when(preferences.getProp("999998", UserProperty.LAB_MACRO_JSON)).thenReturn(empty);
        }

        assertThat(service.run(user, NAME, lab("123"))).isEmpty();
    }

    @Test
    void shouldFail_whenTheStoredMacrosCannotBeRead() {
        keep("{\"name\": ");

        assertThatThrownBy(() -> run(lab("123"))).isInstanceOf(JsonProcessingException.class);
        reports.verify(anyAcknowledgement(), never());
    }
}
