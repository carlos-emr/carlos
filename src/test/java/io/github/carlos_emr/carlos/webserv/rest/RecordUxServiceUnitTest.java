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
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementPrint;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.model.CdsLegacyProjectionException;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.conversion.summary.Summary;
import io.github.carlos_emr.carlos.webserv.rest.to.model.SummaryTo1;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RecordUxService} clinical-summary and print-stream authorization.
 *
 * <p>Verifies that {@code getFullSummmary()} — the shared entry point for the
 * eight clinical-summary REST shortcuts (family history, medical history,
 * ongoing concerns, other meds, reminders, risk factors, allergies,
 * preventions) — enforces a patient-specific {@code _eChart} read privilege
 * before returning any PHI. Uses a testable subclass overriding
 * {@code getLoggedInInfo()} to avoid requiring the CXF HTTP request context.</p>
 *
 * @since 2026-06-24
 * @see RecordUxService
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("RecordUxService clinical-summary and print authorization")
@Tag("read")
class RecordUxServiceUnitTest extends CarlosUnitTestBase {

    private static final Integer DEMOGRAPHIC_NO = 12345;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private CdsLegacyProjectionService mockCdsProjection;

    private LoggedInInfo loggedInInfo;
    private RecordUxService service;

    @BeforeEach
    void setUp() {
        loggedInInfo = new LoggedInInfo();
        loggedInInfo.setIp("127.0.0.1");

        LoggedInInfo capturedInfo = loggedInInfo;
        service = new RecordUxService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return capturedInfo;
            }
        };

        injectDependency(service, "securityInfoManager", mockSecurityInfoManager);
        service.setCdsLegacyProjectionService(mockCdsProjection);
        injectDependency(service, "preventionDates", mock(org.springframework.beans.factory.ObjectProvider.class));
        injectDependency(service, "cdsTemporalReads", mock(org.springframework.beans.factory.ObjectProvider.class));
        injectDependency(service, "programManager2", mock(org.springframework.beans.factory.ObjectProvider.class));
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, DEMOGRAPHIC_NO)).thenReturn(true);
    }

    @Test
    void shouldLogTheRecordMenuWithoutThePatientOrAnError_whenItIsRequested() {
        try (var logs = LogCapture.forLogger(RecordUxService.class)) {
            assertThat(service.getRecordMenu(DEMOGRAPHIC_NO)).isEmpty();

            assertThat(logs.messages()).containsExactly("Getting record menu");
            assertThat(logs.events()).allSatisfy(event -> assertThat(event.getLevel()).isEqualTo(Level.DEBUG));
        }
    }

    @Test
    @DisplayName("should throw SecurityException without fetching summary when user lacks _eChart read privilege")
    void shouldThrowSecurityException_whenUserLacksEChartReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), anyInt())).thenReturn(false);

        assertThatThrownBy(() -> service.getFullSummmary(DEMOGRAPHIC_NO, SummaryTo1.ALLERGIES))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eChart)");

        // Bean lookup for the summary must never happen once access is denied.
        springUtilsMock.verify(() -> SpringUtils.getBean(anyString()), never());
    }

    @Test
    @DisplayName("should perform a patient-specific privilege check using the demographicNo")
    void shouldPerformPatientSpecificCheck_withDemographicNo() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), anyInt())).thenReturn(false);

        assertThatThrownBy(() -> service.getFullSummmary(DEMOGRAPHIC_NO, SummaryTo1.MEDICALHISTORY_CODE))
                .isInstanceOf(SecurityException.class);

        verify(mockSecurityInfoManager).hasPrivilege(loggedInInfo, "_eChart", "r", DEMOGRAPHIC_NO);
    }

    @Test
    @DisplayName("should return the summary when user has _eChart read privilege")
    void shouldReturnSummary_whenUserHasEChartReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, "_casemgmt.notes", "r", String.valueOf(DEMOGRAPHIC_NO))).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, "_newCasemgmt.familyHistory", "r", String.valueOf(DEMOGRAPHIC_NO))).thenReturn(true);

        SummaryTo1 expected = new SummaryTo1();
        Summary summaryBean = mock(Summary.class);
        when(summaryBean.getSummary(eq(loggedInInfo), eq(DEMOGRAPHIC_NO), eq(SummaryTo1.FAMILYHISTORY_CODE)))
                .thenReturn(expected);
        injectDependency(service, "summaries", java.util.Map.of("issueNoteSummary", summaryBean));

        SummaryTo1 result = service.getFullSummmary(DEMOGRAPHIC_NO, SummaryTo1.FAMILYHISTORY_CODE);

        assertThat(result).isSameAs(expected);
    }

    @Test
    void shouldReturnClinicalSummary_withoutFormattingRecordsOrLoggingContext() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, "_casemgmt.notes", "r", String.valueOf(DEMOGRAPHIC_NO))).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, "_newCasemgmt.familyHistory", "r", String.valueOf(DEMOGRAPHIC_NO))).thenReturn(true);
        SummaryTo1 expected = new SummaryTo1() {
            @Override public String toString() { throw new AssertionError("clinical summary dump"); }
        };
        Summary summaryBean = mock(Summary.class);
        when(summaryBean.getSummary(loggedInInfo, DEMOGRAPHIC_NO, SummaryTo1.FAMILYHISTORY_CODE))
                .thenReturn(expected);
        injectDependency(service, "summaries", java.util.Map.of("issueNoteSummary", summaryBean));
        try (var logs = LogCapture.forLogger(RecordUxService.class)) {
            assertThat(service.getSummary(DEMOGRAPHIC_NO, "right")).isEmpty();
            assertThat(service.getFullSummmary(DEMOGRAPHIC_NO, SummaryTo1.FAMILYHISTORY_CODE)).isSameAs(expected);
            assertThat(logs.messages()).containsExactly("Getting record summary", "Record summary prepared");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"_demographic", "_eChart", "_casemgmt.notes", "record"})
    void shouldRefuseBeforeReturningAStream_whenThePrintPatientReadBoundaryIsDenied(String boundary) {
        grantPrintRead();
        if ("record".equals(boundary)) {
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, DEMOGRAPHIC_NO)).thenReturn(false);
        } else {
            when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, boundary, "r", DEMOGRAPHIC_NO)).thenReturn(false);
        }
        RetainedDraft retained = retainedDraft();
        try (var printers = mockConstruction(CaseManagementPrint.class)) {
            assertThatThrownBy(() -> service.print(DEMOGRAPHIC_NO, "FAKE invalid options", retained.request()))
                    .isInstanceOf(RestForbiddenException.class)
                    .satisfies(thrown -> assertThat(((RestForbiddenException) thrown).getStatus()).isEqualTo(403));
            assertThat(printers.constructed()).isEmpty();
        }
        assertRetainedDraft(retained);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void shouldRejectBeforeAuthorizationOrPrinting_whenTheRestPrintPatientIsNotPositive(Integer patient) {
        try (var printers = mockConstruction(CaseManagementPrint.class)) {
            assertThatThrownBy(() -> service.print(patient, "FAKE invalid options", new MockHttpServletRequest()))
                    .isInstanceOf(RestBadRequestException.class)
                    .satisfies(thrown -> assertThat(((RestBadRequestException) thrown).getStatus()).isEqualTo(400));
            assertThat(printers.constructed()).isEmpty();
        }
        verifyNoInteractions(mockSecurityInfoManager);
    }

    @Test
    void shouldReturnALazyStream_whenAllPrintModuleAndRecordReadsAreGranted() {
        grantPrintRead();
        MockHttpServletRequest request = new MockHttpServletRequest();
        try (var printers = mockConstruction(CaseManagementPrint.class)) {
            assertThat(service.print(DEMOGRAPHIC_NO,
                    "{\"printType\":\"selected\",\"selectedList\":[\"501\"]}", request)).isNotNull();
            assertThat(printers.constructed()).hasSize(1);
            CaseManagementPrint printer = printers.constructed().getFirst();
            verify(printer).requirePrintable(loggedInInfo, DEMOGRAPHIC_NO, false, new String[]{"501"}, request);
            verifyNoMoreInteractions(printer); // the PDF is generated only when the stream is written
        }
        for (String module : new String[]{"_demographic", "_eChart", "_casemgmt.notes"}) {
            verify(mockSecurityInfoManager).hasPrivilege(loggedInInfo, module, "r", DEMOGRAPHIC_NO);
        }
        verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(loggedInInfo, DEMOGRAPHIC_NO);
    }

    @Test
    void shouldRefuseWithoutOutputOrDraftChanges_whenThePdfStreamDeniesASelectedNote() throws Exception {
        assertPrintStreamFailure(new CaseManagementPrint.NoteAccessDeniedException(), 403);
    }

    @Test
    void shouldKeepRenderingFailuresAsServerErrors_whenThePdfStreamCannotBeGenerated() throws Exception {
        assertPrintStreamFailure(new IOException("FAKE PDF renderer failure"), 500);
    }

    @Test
    void shouldKeepTemporaryPathFailuresAsServerErrors_whenPdfFileValidationFails() throws Exception {
        assertPrintStreamFailure(new FileValidationException("FAKE PDF temporary path configuration"), 500);
    }

    @ParameterizedTest
    @ValueSource(strings = {"blank", "forged", "ambiguous", "foreign"})
    void shouldRefuseBeforeReturningAStream_whenThePrintChartContextIsInvalid(String invalid) {
        grantPrintRead();
        CaseManagementManager manager = printManager;
        PreventionManager preventions = createAndRegisterMock(PreventionManager.class);
        AllergyDao allergies = createAndRegisterMock(AllergyDao.class);
        RetainedDraft retained = retainedDraft();
        MockHttpServletRequest request = retained.request();
        String own = programToken(request, DEMOGRAPHIC_NO.toString(), "7");
        String other = programToken(request, DEMOGRAPHIC_NO.toString(), "8");
        switch (invalid) {
            case "blank" -> request.setParameter("chartContext", "");
            case "forged" -> request.setParameter("chartContext", "forged.context");
            case "ambiguous" -> request.setParameter("chartContext", own, other);
            case "foreign" -> {
                // The REST path is authoritative even if both query aliases match another token.
                request.setParameter("demographicNo", "67890");
                request.setParameter("demographic_no", "67890");
                request.setParameter("chartContext", programToken(request, "67890", "7"));
            }
            default -> throw new IllegalArgumentException(invalid);
        }

        // No CaseManagementPrint construction mock: the actual shared context boundary executes, and it
        // refuses before a stream exists, because CXF logs a refusal thrown while it writes as a failed write.
        assertThatThrownBy(() -> service.print(DEMOGRAPHIC_NO,
                "{\"printType\":\"selected\",\"selectedList\":[\"501\"]}", request))
                .isInstanceOf(RestForbiddenException.class)
                .satisfies(thrown -> {
                    assertThat(((RestForbiddenException) thrown).getStatus()).isEqualTo(403);
                    assertThat(thrown.getCause()).isInstanceOf(CaseManagementPrint.NoteAccessDeniedException.class);
                    assertThat(thrown.getCause().getCause()).isInstanceOf(SecurityException.class);
                });

        verify(manager).isClientInProgramDomain(any(), eq(DEMOGRAPHIC_NO.toString()));
        org.mockito.Mockito.verifyNoMoreInteractions(manager);
        verifyNoInteractions(preventions, allergies);
        assertRetainedDraft(retained);
    }

    @Test
    void shouldRefuseBeforeReturningAStream_whenASelectedNoteIsHiddenFromTheReader() {
        CaseManagementManager manager = selectNote(List.of());
        PreventionManager preventions = createAndRegisterMock(PreventionManager.class);
        AllergyDao allergies = createAndRegisterMock(AllergyDao.class);
        RetainedDraft retained = retainedDraft();
        MockHttpServletRequest request = retained.request();

        assertThatThrownBy(() -> service.print(DEMOGRAPHIC_NO,
                "{\"printType\":\"selected\",\"selectedList\":[\"501\"]}", request))
                .isInstanceOf(RestForbiddenException.class)
                .satisfies(thrown -> {
                    assertThat(((RestForbiddenException) thrown).getStatus()).isEqualTo(403);
                    assertThat(thrown.getCause()).isInstanceOf(CaseManagementPrint.NoteAccessDeniedException.class)
                            .hasNoCause();
                });

        verify(manager).filterNotes(eq(loggedInInfo), any(), any(), eq("7"));
        verifyNoInteractions(preventions, allergies);
        assertRetainedDraft(retained);
    }

    @Test
    void shouldReturnAStreamAfterReadingOnlyTheSelection_whenEverySelectedNoteIsReadable() {
        CaseManagementNote selected = selectedNote();
        CaseManagementManager manager = selectNote(List.of(selected));
        PreventionManager preventions = createAndRegisterMock(PreventionManager.class);
        AllergyDao allergies = createAndRegisterMock(AllergyDao.class);
        RetainedDraft retained = retainedDraft();

        assertThat(service.print(DEMOGRAPHIC_NO,
                "{\"printType\":\"selected\",\"selectedList\":[\"501\"]}", retained.request())).isNotNull();

        verify(manager).isClientInProgramDomain(any(), eq(DEMOGRAPHIC_NO.toString()));
        verify(manager).getNote("501");
        verify(manager).filterNotes(eq(loggedInInfo), any(), eq(List.of(selected)), eq("7"));
        verifyNoMoreInteractions(manager);
        verifyNoInteractions(preventions, allergies);
        assertRetainedDraft(retained);
    }

    @Test
    void shouldAnswerServerErrorBeforeReturningAStream_whenThePrintReadBoundaryCannotBeChecked() throws Exception {
        grantPrintRead();
        IllegalStateException failure = new IllegalStateException("FAKE note lookup failure");
        try (var logs = LogCapture.forLogger(RecordUxService.class);
             var printers = mockConstruction(CaseManagementPrint.class, (printer, context) ->
                     doThrow(failure).when(printer).requirePrintable(any(), any(), anyBoolean(), any(), any()))) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            assertThatThrownBy(() -> service.print(DEMOGRAPHIC_NO,
                    "{\"printType\":\"selected\",\"selectedList\":[\"501\"]}", request))
                    .isInstanceOf(RestHttpException.class)
                    .isNotInstanceOf(RestForbiddenException.class)
                    .satisfies(thrown -> {
                        assertThat(((RestHttpException) thrown).getStatus()).isEqualTo(500);
                        assertThat(thrown.getCause()).isSameAs(failure);
                    });

            assertThat(logs.messages()).containsExactly("Chart print failed (IllegalStateException)");
            verify(printers.constructed().getFirst(), never()).doPrint(any(), any(), anyBoolean(), any(),
                    anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean(),
                    any(), any(), any(), any());
        }
    }

    @Test
    void shouldRefuseWithConflictBeforeReturningAStream_whenAPrintedCategoryHoldsUnprintableCdsData() {
        grantPrintRead();
        CdsLegacyProjectionException unsupported = new CdsLegacyProjectionException();
        doThrow(unsupported).when(mockCdsProjection).requireSupported(DEMOGRAPHIC_NO, Set.of("ClinicalNotes",
                "PersonalHistory", "FamilyHistory", "PastHealth", "ProblemList", "RiskFactors", "AlertsAndSpecialNeeds"));
        MockHttpServletRequest request = new MockHttpServletRequest();
        try (var logs = LogCapture.forLogger(RecordUxService.class);
             var printers = mockConstruction(CaseManagementPrint.class)) {
            assertThatThrownBy(() -> service.print(DEMOGRAPHIC_NO,
                    "{\"printType\":\"selected\",\"selectedList\":[\"501\"]}", request))
                    .isInstanceOf(RestHttpException.class)
                    .satisfies(thrown -> {
                        var response = ((RestHttpException) thrown).getResponse();
                        assertThat(response.getStatusCode().value()).isEqualTo(409);
                        assertThat(response.getHeaders().getContentType()).hasToString("text/plain");
                        assertThat(response.getBody()).isEqualTo(unsupported.getMessage());
                        assertThat(response.getHeaders().getFirst("Cache-Control")).isEqualTo("no-store");
                        assertThat(thrown.getCause()).isSameAs(unsupported);
                    });

            // The read boundary ran first; the PDF was never generated and the refusal is not logged as a failure.
            CaseManagementPrint printer = printers.constructed().getFirst();
            verify(printer).requirePrintable(loggedInInfo, DEMOGRAPHIC_NO, false, new String[]{"501"}, request);
            verifyNoMoreInteractions(printer);
            assertThat(logs.messages()).isEmpty();
        }
    }

    @ParameterizedTest
    @MethodSource("printedCategories")
    void shouldAskTheCdsProjectionAboutEachPrintedCategory_whenThePrintIsRequested(String options, Set<String> categories) {
        grantPrintRead();
        for (String object : List.of("_rx", "_lab", "_prevention", "_allergy")) {
            lenient().when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, object, "r", DEMOGRAPHIC_NO))
                    .thenReturn(true);
        }
        try (var _ = mockConstruction(CaseManagementPrint.class)) {
            assertThat(service.print(DEMOGRAPHIC_NO, options, new MockHttpServletRequest())).isNotNull();
        }
        verify(mockCdsProjection).requireSupported(DEMOGRAPHIC_NO, categories);
        verifyNoMoreInteractions(mockCdsProjection);
    }

    static Stream<Arguments> printedCategories() {
        // Without the CPP sections, history entries among the printed notes print in the notes body.
        Set<String> notesWithHistory = Set.of("ClinicalNotes", "PersonalHistory", "FamilyHistory", "PastHealth",
                "ProblemList", "RiskFactors", "AlertsAndSpecialNeeds");
        return Stream.of(
                Arguments.of("{\"printType\":\"all\",\"selectedList\":[]}", notesWithHistory),
                Arguments.of("{\"printType\":\"all\",\"selectedList\":[],\"cpp\":false}", notesWithHistory),
                Arguments.of("{\"printType\":\"selected\",\"selectedList\":[\"501\"]}", notesWithHistory),
                Arguments.of("{\"printType\":\"selected\",\"selectedList\":[],\"cpp\":true}",
                        Set.of("PersonalHistory", "FamilyHistory", "PastHealth", "ProblemList", "RiskFactors",
                                "AlertsAndSpecialNeeds")),
                Arguments.of("{\"printType\":\"selected\",\"selectedList\":[],\"rx\":true}",
                        Set.of("MedicationsAndTreatments")),
                Arguments.of("{\"printType\":\"selected\",\"selectedList\":[],\"labs\":true}",
                        Set.of("LaboratoryResults")),
                Arguments.of("{\"printType\":\"selected\",\"selectedList\":[],\"preventions\":true}",
                        Set.of("Immunizations")),
                Arguments.of("{\"printType\":\"selected\",\"selectedList\":[],\"allergies\":true}",
                        Set.of("AllergiesAndAdverseReactions")),
                Arguments.of("{\"printType\":\"all\",\"selectedList\":[],\"cpp\":true,\"rx\":true,"
                                + "\"labs\":true,\"preventions\":true,\"allergies\":true}",
                        Set.of("ClinicalNotes", "PersonalHistory", "FamilyHistory", "PastHealth", "ProblemList",
                                "RiskFactors", "AlertsAndSpecialNeeds", "MedicationsAndTreatments",
                                "LaboratoryResults", "Immunizations", "AllergiesAndAdverseReactions")));
    }

    @ParameterizedTest
    @CsvSource({"rx,_rx", "labs,_lab", "preventions,_prevention", "allergies,_allergy"})
    void shouldRefuseASectionBeforeTheCdsCheckOrAStream_whenTheReaderMayNotReadIt(String section, String object) {
        grantPrintRead();
        MockHttpServletRequest request = new MockHttpServletRequest();
        String options = "{\"printType\":\"all\",\"selectedList\":[],\"" + section + "\":true}";
        try (var printers = mockConstruction(CaseManagementPrint.class)) {
            assertThatThrownBy(() -> service.print(DEMOGRAPHIC_NO, options, request))
                    .isInstanceOf(RestForbiddenException.class)
                    .hasMessage("missing required sec object (" + object + ")");
            assertThat(printers.constructed()).isEmpty();
        }
        verify(mockSecurityInfoManager).hasPrivilege(loggedInInfo, object, "r", DEMOGRAPHIC_NO);
        // The CDS check would tell a reader without the section's object whether imported data exists there.
        verifyNoInteractions(mockCdsProjection);
    }

    @Test
    void shouldNotAskTheCdsProjection_whenThePrintShowsNoCategory() {
        grantPrintRead();
        try (var _ = mockConstruction(CaseManagementPrint.class)) {
            // An empty category set would ask the service about the whole chart.
            assertThat(service.print(DEMOGRAPHIC_NO, "{\"printType\":\"selected\",\"selectedList\":[]}",
                    new MockHttpServletRequest())).isNotNull();
        }
        verifyNoInteractions(mockCdsProjection);
    }

    /** Exercises the returned lazy stream itself, including the real REST exception mapping. */
    private void assertPrintStreamFailure(Exception failure, int expectedStatus) throws Exception {
        grantPrintRead();
        RetainedDraft retained = retainedDraft();
        MockHttpServletRequest request = retained.request();
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        try (var printers = mockConstruction(CaseManagementPrint.class, (printer, context) ->
                doThrow(failure).when(printer).doPrint(any(), any(), anyBoolean(), any(),
                        anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean(),
                        any(), any(), any(), any()))) {
            var stream = service.print(DEMOGRAPHIC_NO,
                    "{\"printType\":\"selected\",\"selectedList\":[\"501\"]}", request);
            assertThat(printers.constructed()).hasSize(1);
            CaseManagementPrint printer = printers.constructed().getFirst();
            verify(printer).requirePrintable(loggedInInfo, DEMOGRAPHIC_NO, false, new String[]{"501"}, request);
            verifyNoMoreInteractions(printer); // PDF generation remains lazy until write

            assertThatThrownBy(() -> stream.write(output)).isInstanceOf(RestHttpException.class)
                    .satisfies(thrown -> {
                        RestHttpException response = (RestHttpException) thrown;
                        assertThat(response.getStatus()).isEqualTo(expectedStatus);
                        assertThat(response.getCause()).isSameAs(failure);
                        if (expectedStatus == 403) assertThat(response).isInstanceOf(RestForbiddenException.class);
                        else assertThat(response).isNotInstanceOf(RestForbiddenException.class);
                    });

            assertThat(printers.constructed()).hasSize(1);
            verify(printers.constructed().getFirst()).doPrint(eq(loggedInInfo), eq(DEMOGRAPHIC_NO), eq(false),
                    eq(new String[]{"501"}), eq(false), eq(false), eq(false), eq(false), eq(false), eq(false),
                    eq(null), eq(null), eq(request), eq(output));
        }
        assertThat(output.toByteArray()).isEmpty();
        assertRetainedDraft(retained);
    }

    private RetainedDraft retainedDraft() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/rs/recordUX/12345/print");
        request.setParameter("demographicNo", DEMOGRAPHIC_NO.toString());
        CaseManagementEntryFormBean form = new CaseManagementEntryFormBean();
        CaseManagementNote draft = new CaseManagementNote();
        draft.setDemographic_no(DEMOGRAPHIC_NO.toString());
        draft.setNote("FAKE retained draft\n  H&P + café 中文 <literal> ");
        form.setCaseNote(draft);
        form.setIssueCheckList(new ArrayList<>());
        request.setParameter("chartContext", programToken(request, DEMOGRAPHIC_NO.toString(), "7"));
        String key = ChartProgramContext.formKey(request, DEMOGRAPHIC_NO.toString());
        request.getSession().setAttribute(key, form);
        Object bystander = new Object();
        request.getSession().setAttribute("FAKE-other-chart-draft", bystander);
        return new RetainedDraft(request, key, form, draft, form.getIssueCheckList(), bystander);
    }

    private void assertRetainedDraft(RetainedDraft before) {
        assertThat(before.request().getSession().getAttribute(before.key())).isSameAs(before.form());
        assertThat(before.form().getCaseNote()).isSameAs(before.note());
        assertThat(before.note().getNote()).isEqualTo("FAKE retained draft\n  H&P + café 中文 <literal> ");
        assertThat(before.form().getIssueCheckList()).isSameAs(before.issues());
        assertThat(before.request().getSession().getAttribute("FAKE-other-chart-draft")).isSameAs(before.bystander());
    }

    private String programToken(MockHttpServletRequest request, String patient, String program) {
        MockHttpServletRequest chart = new MockHttpServletRequest();
        chart.setSession(request.getSession());
        chart.setParameter("demographicNo", patient);
        ChartProgramContext.remember(chart, program);
        return ChartProgramContext.token(chart);
    }

    /** Grants the print reads and serves note 501 to the chart's program 7, which shows {@code readable}. */
    private CaseManagementManager selectNote(List<CaseManagementNote> readable) {
        grantPrintRead();
        CaseManagementManager manager = printManager;
        CaseManagementNote selected = readable.isEmpty() ? selectedNote() : readable.getFirst();
        when(manager.getNote("501")).thenReturn(selected);
        when(manager.filterNotes(eq(loggedInInfo), any(), any(), eq("7"))).thenReturn(readable);
        return manager;
    }

    private static CaseManagementNote selectedNote() {
        CaseManagementNote note = new CaseManagementNote();
        note.setId(501L);
        note.setDemographic_no(DEMOGRAPHIC_NO.toString());
        note.setProviderNo("999998");
        note.setNote("FAKE selected note");
        return note;
    }

    private CaseManagementManager printManager;

    private void grantPrintRead() {
        printManager = createAndRegisterMock(CaseManagementManager.class);
        injectDependency(service, "caseManagementManager", printManager);
        lenient().when(printManager.isClientInProgramDomain(any(), eq(DEMOGRAPHIC_NO.toString()))).thenReturn(true);
        for (String module : new String[]{"_demographic", "_eChart", "_casemgmt.notes"}) {
            when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, module, "r", DEMOGRAPHIC_NO)).thenReturn(true);
        }
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, DEMOGRAPHIC_NO)).thenReturn(true);
    }

    private record RetainedDraft(MockHttpServletRequest request, String key, CaseManagementEntryFormBean form,
                                 CaseManagementNote note, Object issues, Object bystander) {
    }

    @ParameterizedTest
    @ValueSource(strings = {"famhx", "medhx", "ongoingconcerns", "othermeds", "reminders", "riskfactors", "allergies", "preventions"})
    void shouldRejectEveryClinicalSummary_whenChartAccessAloneIsGranted(String code) {
        when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", DEMOGRAPHIC_NO)).thenReturn(true);
        assertThatThrownBy(() -> service.getFullSummmary(DEMOGRAPHIC_NO, code)).isInstanceOf(SecurityException.class);
        springUtilsMock.verify(() -> SpringUtils.getBean(anyString()), org.mockito.Mockito.never());
    }

    @Test
    void shouldRequirePatientAccess_beforeLoadingAnySummarySection() {
        when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", DEMOGRAPHIC_NO)).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, DEMOGRAPHIC_NO)).thenReturn(false);
        assertThatThrownBy(() -> service.getFamilyHistory(DEMOGRAPHIC_NO)).isInstanceOf(RestForbiddenException.class);
    }
}
