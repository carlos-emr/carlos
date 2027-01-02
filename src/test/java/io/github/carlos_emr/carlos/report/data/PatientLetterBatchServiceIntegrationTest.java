/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report.data;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import io.github.carlos_emr.carlos.commn.dao.LogLettersDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.ReportLettersDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ReportLetters;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.reports.FollowupManagement;
import io.github.carlos_emr.carlos.report.letter.PatientLetterPdfService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTokenLoader;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Real HTML-to-PDF rendering/merge and a real Spring/H2 transaction with injected failures. */
@Tag("integration")
class PatientLetterBatchServiceIntegrationTest extends CarlosUnitTestBase {
    @TempDir Path directory;
    private SecurityInfoManager security;
    private DemographicManager demographics;
    private ReportLettersDao reports;
    private ProgramManager2 programs;
    private LogLettersDao logs;
    private LoggedInInfo info;
    private JdbcTemplate jdbc;
    private DataSourceTransactionManager transactions;
    private ReportLetters template;
    private Set<String> knownTokens;
    private boolean failMerge;
    private boolean failFile;
    private boolean failSecondRender;
    private boolean unknownCommit;
    private boolean afterCommitFailure;

    @BeforeEach
    void prepare() {
        security = mock(SecurityInfoManager.class);
        demographics = mock(DemographicManager.class);
        reports = mock(ReportLettersDao.class);
        programs = mock(ProgramManager2.class);
        logs = mock(LogLettersDao.class);
        info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(eq(info), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(demographics.getDemographic(eq(info), anyString())).thenReturn(new Demographic());
        var dataSource = new DriverManagerDataSource("jdbc:h2:mem:letters-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        transactions = new DataSourceTransactionManager(dataSource) {
            @Override protected void doCleanupAfterCompletion(Object transaction) {
                super.doCleanupAfterCompletion(transaction);
                if (afterCommitFailure) throw new org.springframework.transaction.TransactionSystemException("cleanup failed after commit");
            }
            @Override protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) {
                super.doCommit(status);
                if (unknownCommit) throw new org.springframework.transaction.TransactionSystemException("commit acknowledgement lost");
            }
        };
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("CREATE TABLE clinical_effect (kind VARCHAR(20), patient VARCHAR(20))");
        doAnswer(call -> { jdbc.update("INSERT INTO clinical_effect VALUES ('log', '')"); return null; }).when(logs).persist(any());
        knownTokens = new LinkedHashSet<>(Set.of(
                "clinic_name",
                "clinic_addressLineFull",
                "clinic_phone",
                "today",
                "first_last_name",
                "addressline",
                "patient_nameF",
                "next_appt_date",
                "doctor"
        ));
        template = new ReportLetters();
        template.setId(7);
        template.setArchive("0");
        template.setReportName("Synthetic letter");
        template.setReportFile(fixture("starter-letter.html"));
        when(reports.find(7)).thenReturn(template);
    }

    @org.junit.jupiter.api.AfterEach
    void closeDatabase() { if (jdbc != null) jdbc.execute("SHUTDOWN"); }

    private byte[] fixture(String relativePath) {
        try (var stream = getClass().getResourceAsStream("/patient-letter-templates/" + relativePath)) {
            assertThat(stream).as("fixture %s", relativePath).isNotNull();
            return stream.readAllBytes();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private PatientLetterBatchService service() {
        PatientLetterTokenLoader tokenLoader = new PatientLetterTokenLoader() {
            @Override public Set<String> knownTokens() {
                return Set.copyOf(knownTokens);
            }

            @Override public Map<String, String> load(Collection<String> requested, String demographicNo) {
                Map<String, String> values = new LinkedHashMap<>();
                for (String token : requested) {
                    values.put(token, "FAKE-" + token);
                }
                return values;
            }
        };
        PatientLetterPdfService pdfService = new PatientLetterPdfService(HtmlPdfTestServices.newService()) {
            private int calls;

            @Override public byte[] render(String letterHtml) throws PatientLetterRenderException {
                if (failSecondRender && ++calls == 2) {
                    throw new PatientLetterRenderException(PatientLetterRenderException.Reason.NOT_PRINTABLE);
                }
                return super.render(letterHtml);
            }
        };
        return new PatientLetterBatchService(security, demographics,
                new PatientLetterTemplateService(reports, logs, tokenLoader), programs, transactions, tokenLoader,
                pdfService, mock(MeasurementDao.class)) {
            @Override Path documentDirectory() { return failFile ? directory.resolve("missing") : directory; }
            @Override byte[] merge(List<Path> files) {
                if (failMerge) throw new IllegalStateException("injected merge failure");
                return super.merge(files);
            }
        };
    }

    private MockedStatic<EDocUtil> documentWrites(boolean failSecond) {
        MockedStatic<EDocUtil> edocs = mockStatic(EDocUtil.class);
        edocs.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenAnswer(call -> {
            EDoc doc = call.getArgument(0);
            assertThat(directory.resolve(doc.getFileName())).exists();
            jdbc.update("INSERT INTO clinical_effect VALUES ('document', ?)", doc.getModuleId());
            if (failSecond && "2".equals(doc.getModuleId())) throw new IllegalStateException("injected database failure");
            return "1";
        });
        return edocs;
    }

    private byte[] generate(boolean followUp) throws Exception {
        return service().generate(info, "7", new String[]{"1", "2", "01"}, followUp, "FLUF", "L1", "Synthetic follow-up");
    }

    private void assertNoEffects() throws Exception {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM clinical_effect", Integer.class)).isZero();
        try (var files = Files.list(directory)) { assertThat(files.toList()).isEmpty(); }
    }

    @Test
    void shouldFileOneLetterPerPatient_forStarterLetter() throws Exception {
        try (var _ = documentWrites(false)) {
            byte[] merged = generate(false);
            try (var pdf = Loader.loadPDF(merged)) {
                assertThat(pdf.getNumberOfPages()).isEqualTo(2);
                PDFTextStripper stripper = new PDFTextStripper();
                stripper.setSortByPosition(true);
                assertThat(stripper.getText(pdf).replaceAll("\\s+", " "))
                        .contains("Dear FAKE-patient_nameF,");
            }
            try (var files = Files.list(directory)) { assertThat(files.toList()).hasSize(2); }
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM clinical_effect WHERE kind='document'", Integer.class)).isEqualTo(2);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM clinical_effect WHERE kind='log'", Integer.class)).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "legacy/java-expression.jrxml",
            "legacy/pre-jr7-dtd.jrxml",
            "refused/script.html",
            "refused/style-url.html"
    })
    void shouldRefuseBatch_whenStoredTemplateIsNotAccepted(String file) throws Exception {
        template.setReportFile(fixture(file));
        assertThatThrownBy(() -> generate(false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Letter template is unavailable");
        assertNoEffects();
    }

    @Test
    void shouldRefuseBatch_whenStoredTemplateUsesATokenThatNoLongerExists() throws Exception {
        knownTokens.remove("next_appt_date");
        assertThatThrownBy(() -> generate(false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Letter template is unavailable");
        assertNoEffects();
    }

    @Test
    void shouldFileNothing_whenOnePatientsLetterCannotBePrinted() throws Exception {
        failSecondRender = true;
        try (var _ = documentWrites(false)) {
            assertThatThrownBy(() -> generate(false)).isInstanceOf(PatientLetterRenderException.class);
            assertNoEffects();
        }
    }

    @Test
    void shouldLeaveMarkerUnset_whenStoredTemplateContainsJava() throws Exception {
        System.clearProperty("carlos.test.letter.marker");
        try {
            template.setReportFile(fixture("legacy/java-expression.jrxml"));
            assertThatThrownBy(() -> generate(false))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Letter template is unavailable");
            assertNoEffects();
            assertThat(System.getProperty("carlos.test.letter.marker")).isNull();
        } finally {
            System.clearProperty("carlos.test.letter.marker");
        }
    }

    @Test
    void shouldSetMarker_whenJasperCompilesTheSameTemplateDirectly() throws Exception {
        System.clearProperty("carlos.test.letter.marker");
        try {
            var compiled = net.sf.jasperreports.engine.JasperCompileManager.compileReport(
                    new ByteArrayInputStream(fixture("legacy/java-expression.jrxml")));
            net.sf.jasperreports.engine.JasperFillManager.fillReport(
                    compiled, new java.util.HashMap<>(), new net.sf.jasperreports.engine.JREmptyDataSource());
            assertThat(System.getProperty("carlos.test.letter.marker")).isEqualTo("ran");
        } finally {
            System.clearProperty("carlos.test.letter.marker");
        }
    }

    @Test
    void shouldKeepEveryPatientAndPriorFiles_whenBatchesSucceed() throws Exception {
        try (var _ = documentWrites(false)) {
            byte[] first = generate(false);
            byte[] second = generate(false);
            try (var pdf = Loader.loadPDF(first); var other = Loader.loadPDF(second)) {
                assertThat(pdf.getNumberOfPages()).isEqualTo(2);
                assertThat(other.getNumberOfPages()).isEqualTo(2);
            }
            try (var files = Files.list(directory)) { assertThat(files.toList()).hasSize(4); }
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM clinical_effect WHERE kind='document'", Integer.class)).isEqualTo(4);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM clinical_effect WHERE kind='log'", Integer.class)).isEqualTo(2);
        }
    }

    @Test
    void shouldLeaveNoEffects_whenMergeFails() throws Exception {
        failMerge = true;
        try (var _ = documentWrites(false)) {
            assertThatThrownBy(() -> generate(false)).isInstanceOf(IllegalStateException.class);
            assertNoEffects();
        }
    }

    @Test
    void shouldRollBackAndRemoveFiles_whenSecondDocumentWriteFails() throws Exception {
        try (var _ = documentWrites(true)) {
            assertThatThrownBy(() -> generate(false)).isInstanceOf(IllegalStateException.class);
            assertNoEffects();
        }
    }

    @Test
    void shouldRollBackDocumentsAndLog_whenFollowUpFails() throws Exception {
        try (var _ = documentWrites(false);
             var _ = mockConstruction(FollowupManagement.class, (mock, context) ->
                 doAnswer(call -> {
                     jdbc.update("INSERT INTO clinical_effect VALUES ('followup', '1')");
                     throw new IllegalStateException("injected follow-up failure");
                 }).when(mock).markFollowupProcedure(anyString(), anyString(), any(String[].class), anyString(), any(), any()))) {
            assertThatThrownBy(() -> generate(true)).isInstanceOf(IllegalStateException.class);
            assertNoEffects();
        }
    }

    @Test
    void shouldUseDeduplicatedPatients_whenFollowUpsSucceed() throws Exception {
        try (var _ = documentWrites(false);
             var _ = mockConstruction(FollowupManagement.class, (mock, context) ->
                 doAnswer(call -> {
                     String[] ids = call.getArgument(2);
                     assertThat(ids).containsExactly("1", "2");
                     for (String id : ids) jdbc.update("INSERT INTO clinical_effect VALUES ('followup', ?)", id);
                     return null;
                 }).when(mock).markFollowupProcedure(anyString(), anyString(), any(String[].class), anyString(), any(), any()))) {
            generate(true);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM clinical_effect", Integer.class)).isEqualTo(5);
        }
    }

    @Test
    void shouldStopBeforeTemplateAccess_whenPatientIsUnavailableOrRestricted() throws Exception {
        when(demographics.getDemographic(info, "2")).thenReturn(null);
        assertThatThrownBy(() -> generate(false)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(reports);
        assertNoEffects();
        when(demographics.getDemographic(info, "2")).thenThrow(new SecurityException("denied"));
        assertThatThrownBy(() -> generate(false)).isInstanceOf(SecurityException.class);
        assertNoEffects();
    }

    @Test
    void shouldPreventClinicalChanges_whenWritePermissionIsMissing() throws Exception {
        when(security.hasPrivilege(info, "_edoc", "w", "2")).thenReturn(false);
        assertThatThrownBy(() -> generate(false)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(reports);
        assertNoEffects();
        when(security.hasPrivilege(info, "_edoc", "w", "2")).thenReturn(true);
        when(security.hasPrivilege(info, "_measurement", "w", "2")).thenReturn(false);
        assertThatThrownBy(() -> generate(true)).isInstanceOf(SecurityException.class);
        assertNoEffects();
    }

    @Test
    void shouldLeaveNoEffects_whenTemplateIsArchivedOrMalformed() throws Exception {
        template.setArchive("1");
        assertThatThrownBy(() -> generate(false)).isInstanceOf(IllegalArgumentException.class);
        template.setArchive("0");
        template.setReportFile("not XML".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> generate(false)).isInstanceOf(IllegalArgumentException.class);
        assertNoEffects();
    }

    @Test
    void shouldRetainFilesAndSignalReconciliation_whenCommitIsUncertain() throws Exception {
        unknownCommit = true;
        try (var _ = documentWrites(false)) {
            assertThatThrownBy(() -> generate(false)).isInstanceOf(PatientLetterBatchService.OutcomeUncertainException.class);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM clinical_effect", Integer.class)).isEqualTo(3);
            try (var files = Files.list(directory)) { assertThat(files.toList()).hasSize(2); }
        }
    }

    @Test
    void shouldRetainFilesAndSignalReconciliation_whenCleanupFailsAfterCommit() throws Exception {
        afterCommitFailure = true;
        try (var writes = documentWrites(false)) {
            assertThatThrownBy(() -> generate(false)).isInstanceOf(PatientLetterBatchService.OutcomeUncertainException.class);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM clinical_effect", Integer.class)).isEqualTo(3);
            writes.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), times(2));
            try (var files = Files.list(directory)) { assertThat(files.toList()).hasSize(2); }
        }
    }

    @Test
    void shouldLeaveNoEffects_whenFileCreationFails() throws Exception {
        failFile = true;
        try (var _ = documentWrites(false)) {
            assertThatThrownBy(() -> generate(false)).isInstanceOf(java.io.IOException.class);
            assertNoEffects();
        }
    }

    @Test
    void shouldPreserveFullTemplateName_whenDocumentDescriptionWouldOverflow() {
        String title = "x".repeat(255);
        assertThat(PatientLetterBatchService.documentDescription(7, title)).isEqualTo(title);
        assertThat(PatientLetterBatchService.documentDescription(7, "Short")).isEqualTo("7-Short");
    }

    @Test
    void shouldRejectBeforePatientAccess_whenSelectionOrFollowUpIsInvalid() throws Exception {
        var batch = service();
        for (String id : new String[]{"0", "-1", "2147483648", "99999999999", "١", "../../etc"}) {
            assertThatThrownBy(() -> batch.generate(info, "7", new String[]{id}, false, null, null, null))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> batch.generate(info, "7", new String[]{"1"}, true, "FLUF", null, ""))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(demographics, reports);
        assertNoEffects();
    }
}
