/* Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.ConsultationResponse;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import java.util.concurrent.atomic.AtomicInteger;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.encounter.data.EctFormData.PatientForm;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.LabManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgentProtocol.JSON;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiClinicalSummaryPrototypeSupplementalSourcesUnitTest extends CarlosUnitTestBase {
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MeasurementDao measurements = mock(MeasurementDao.class);
    private final PatientLabRoutingDao routing = mock(PatientLabRoutingDao.class);
    private final LabManager labs = mock(LabManager.class);
    private final FormsManager forms = mock(FormsManager.class);
    private final DocumentManager documents = mock(DocumentManager.class);
    private final HRMDocumentToDemographicDao hrmRoutes = mock(HRMDocumentToDemographicDao.class);
    private final HRMDocumentDao hrmDocuments = mock(HRMDocumentDao.class);
    private final PreventionManager preventions = mock(PreventionManager.class);
    private final DxresearchDAO problems = mock(DxresearchDAO.class);
    private final ConsultationRequestDao consultationRequests = mock(ConsultationRequestDao.class);
    private final ConsultResponseDao consultationResponses = mock(ConsultResponseDao.class);
    private ObjectNode chart;

    @BeforeEach
    void setUp() throws java.io.IOException {
        registerMock(MeasurementDao.class, measurements);
        registerMock(PatientLabRoutingDao.class, routing);
        registerMock(LabManager.class, labs);
        registerMock(FormsManager.class, forms);
        registerMock(DocumentManager.class, documents);
        chart = JSON.valueToTree(new SyntheticClinicalSummaryProvider().load(null, ClinicalSummaryRequest.synthetic()).getView());
        ((ObjectNode) chart.get("patient_context")).put("id", "demographic-42");
        for (var source : chart.get("sources")) ((ObjectNode) source).put("patient_id", "demographic-42");
    }

    private ClinicalSummaryArtifact load() {
        new SupplementalClinicalSummarySources(security, new SupplementalClinicalSummarySources.Beans(
                () -> measurements, () -> routing, () -> labs, () -> documents, () -> forms, () -> hrmRoutes, () -> hrmDocuments,
                () -> preventions, () -> problems, () -> consultationRequests, () -> consultationResponses)).append(user, 42, chart);
        return new ClinicalSummaryArtifact(chart);
    }

    @Test
    void moduleDenialsPrecedeAllSourceLookups() {
        var result = load();
        assertThat(result.getView().get("validation").toString()).contains("labs_unavailable", "documents_unavailable", "forms_unavailable");
        verifyNoInteractions(measurements, routing, labs, forms, documents);
    }

    @Test
    void measurementsIncludeAllHistoryAndFailOnPatientMismatch() {
        when(security.hasPrivilege(user, "_measurement", "r", 42)).thenReturn(true);
        List<Measurement> history = new ArrayList<>();
        for (int i = 1; i <= 65; i++) {
            Measurement measurement = mock(Measurement.class);
            when(measurement.getId()).thenReturn(i);
            when(measurement.getDemographicId()).thenReturn(42);
            when(measurement.getType()).thenReturn("Blood pressure");
            when(measurement.getDataField()).thenReturn("118/70");
            when(measurement.getMeasuringInstruction()).thenReturn("Seated, mmHg");
            history.add(measurement);
        }
        when(measurements.findByDemographicNo(42)).thenReturn(history);
        assertThat(load().getClaimsById().get("claim-measurement-65").get("text").toString()).contains("118/70", "mmHg");
        when(history.getFirst().getDemographicId()).thenReturn(43);
        assertThatThrownBy(this::load).isInstanceOf(SecurityException.class);
    }

    @Test
    void laboratoryResultsKeepUnitsRangesStatusCommentsAndObservationTime() {
        when(security.hasPrivilege(user, "_lab", "r", 42)).thenReturn(true);
        PatientLabRouting route = mock(PatientLabRouting.class);
        when(route.getDemographicNo()).thenReturn(42);
        when(route.getLabNo()).thenReturn(7);
        when(route.getLabType()).thenReturn("HL7");
        when(routing.findByDemographicAndLabType(42, "HL7")).thenReturn(List.of(route));
        Hl7TextMessage message = mock(Hl7TextMessage.class);
        when(message.getId()).thenReturn(7);
        when(labs.getHl7Message(user, 7)).thenReturn(message);
        MessageHandler parser = mock(MessageHandler.class);
        when(parser.getOBRCount()).thenReturn(1);
        when(parser.getOBXCount(0)).thenReturn(1);
        when(parser.getOBXName(0, 0)).thenReturn("Potassium");
        when(parser.getOBXResult(0, 0)).thenReturn("5.2");
        when(parser.getOBXUnits(0, 0)).thenReturn("mmol/L");
        when(parser.getOBXReferenceRange(0, 0)).thenReturn("3.5-5.0");
        when(parser.getOBXResultStatus(0, 0)).thenReturn("Corrected");
        when(parser.getTimeStamp(0, 0)).thenReturn("2026-09-10 10:30");
        when(parser.getOBXCommentCount(0, 0)).thenReturn(1);
        when(parser.getOBXComment(0, 0, 0)).thenReturn("Sample haemolysed");
        try (var factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler(message)).thenReturn(parser);
            assertThat(load().getClaimsById().get("claim-lab-7").get("text").toString())
                    .contains("5.2", "mmol/L", "3.5-5.0", "Corrected", "2026-09-10 10:30", "Sample haemolysed");
        }
    }

    @Test
    void foreignLabRoutingFailsBeforeReadingAnyReport() {
        when(security.hasPrivilege(user, "_lab", "r", 42)).thenReturn(true);
        PatientLabRouting route = mock(PatientLabRouting.class);
        when(route.getDemographicNo()).thenReturn(43);
        when(routing.findByDemographicAndLabType(42, "HL7")).thenReturn(List.of(route));
        assertThatThrownBy(this::load).isInstanceOf(SecurityException.class);
        verifyNoInteractions(labs);
    }

    @Test
    void eformsExposeStoredValuesWithAnIncompleteExtractionNotice() {
        when(security.hasPrivilege(user, "_eform", "r", 42)).thenReturn(true);
        EFormData form = mock(EFormData.class);
        when(form.getDemographicId()).thenReturn(42);
        when(form.getId()).thenReturn(3);
        when(form.isCurrent()).thenReturn(true);
        when(form.getFormData()).thenReturn("<label>Symptom<textarea name='symptom'>No dizziness</textarea></label>");
        when(forms.findByDemographicId(user, 42)).thenReturn(List.of(form));
        var result = load();
        assertThat(result.getClaimsById().get("claim-eform-3").get("text").toString()).contains("No dizziness");
        assertThat(result.getView().get("validation").toString()).contains("source_extraction_incomplete", "eform-3");
    }

    @Test
    void documentOwnershipIsRecheckedBeforeReadingFiles() {
        when(security.hasPrivilege(user, "_edoc", "r", 42)).thenReturn(true);
        EDoc document = mock(EDoc.class);
        when(document.getDocId()).thenReturn("8");
        CtlDocument ownership = new CtlDocument();
        ownership.setId(new CtlDocumentPK("demographic", 43, 8));
        when(documents.getCtlDocumentByDocumentId(user, 8)).thenReturn(ownership);
        try (var list = mockStatic(EDocUtil.class); var reader = mockStatic(ClinicalSummaryTextExtractor.class)) {
            list.when(() -> EDocUtil.listDocs(user, "demographic", "42", "all", EDocUtil.PRIVATE,
                    EDocUtil.EDocSort.OBSERVATIONDATE, "active")).thenReturn(new ArrayList<>(List.of(document)));
            assertThatThrownBy(this::load).isInstanceOf(SecurityException.class);
            reader.verifyNoInteractions();
        }
    }

    @Test
    void shouldMarkOnlyThatDocumentUnavailable_whenStoredFilenameIsRejected() {
        when(security.hasPrivilege(user, "_edoc", "r", 42)).thenReturn(true);
        EDoc document = mock(EDoc.class);
        when(document.getDocId()).thenReturn("8");
        when(document.getFileName()).thenReturn("../outside.txt");
        when(document.getContentType()).thenReturn("text/plain");
        CtlDocument ownership = new CtlDocument();
        ownership.setId(new CtlDocumentPK("demographic", 42, 8));
        when(documents.getCtlDocumentByDocumentId(user, 8)).thenReturn(ownership);
        try (var list = mockStatic(EDocUtil.class); var reader = mockStatic(ClinicalSummaryTextExtractor.class)) {
            list.when(() -> EDocUtil.listDocs(user, "demographic", "42", "all", EDocUtil.PRIVATE,
                    EDocUtil.EDocSort.OBSERVATIONDATE, "active")).thenReturn(new ArrayList<>(List.of(document)));
            reader.when(() -> ClinicalSummaryTextExtractor.document(eq("../outside.txt"), eq("text/plain"), any()))
                    .thenThrow(new io.github.carlos_emr.carlos.utility.FileValidationException("Invalid filename"));
            String view = load().getView().toString();
            assertThat(view).contains("source_extraction_incomplete", "document-8",
                    "Document content is unavailable or unreadable; open the original.");
        }
    }

    @Test
    void shouldCountTheDocumentsLeftUnread_whenTheOverviewReachesItsReadingLimit() {
        when(security.hasPrivilege(user, "_edoc", "r", 42)).thenReturn(true);
        EDoc document = mock(EDoc.class);
        when(document.getDocId()).thenReturn("8");
        when(document.getFileName()).thenReturn("a.txt");
        when(document.getContentType()).thenReturn("text/plain");
        CtlDocument ownership = new CtlDocument();
        ownership.setId(new CtlDocumentPK("demographic", 42, 8));
        when(documents.getCtlDocumentByDocumentId(user, 8)).thenReturn(ownership);
        try (var list = mockStatic(EDocUtil.class); var reader = mockStatic(ClinicalSummaryTextExtractor.class)) {
            list.when(() -> EDocUtil.listDocs(user, "demographic", "42", "all", EDocUtil.PRIVATE,
                    EDocUtil.EDocSort.OBSERVATIONDATE, "active")).thenReturn(new ArrayList<>(List.of(document)));
            reader.when(() -> ClinicalSummaryTextExtractor.document(eq("a.txt"), eq("text/plain"), any()))
                    .thenReturn(new ClinicalSummaryTextExtractor.Extract("", false, ClinicalSummaryTextExtractor.LIMIT_REASON));
            String view = load().getView().toString();
            assertThat(view).contains("documents_extraction_limited", "1 of the stored documents were not read for this overview");
            // The document is still listed as a source that was not extracted, so nothing is silently missing.
            assertThat(view).contains("document-8");
        }
    }

    @Test
    void shouldSkipOnlyThatReport_whenHrmLinkPointsAtADeletedDocument() {
        when(security.hasPrivilege(user, "_hrm", "r", 42)).thenReturn(true);
        HRMDocumentToDemographic dangling = mock(HRMDocumentToDemographic.class);
        when(dangling.getDemographicNo()).thenReturn(42);
        when(dangling.getHrmDocumentId()).thenReturn(9);
        when(hrmRoutes.findByDemographicNo("42")).thenReturn(List.of(dangling));
        when(hrmDocuments.find(9)).thenReturn(null);
        String view = load().getView().toString();
        assertThat(view).contains("hospital_reports_rows_skipped", "1 of the hospital reports records could not be read");
        assertThat(view).doesNotContain("hrm-9");
    }

    @Test
    void shouldSkipOnlyThoseForms_whenTableNameOrFormIdIsUnreadable() {
        when(security.hasPrivilege(user, "_form", "r", 42)).thenReturn(true);
        PatientForm customTable = mock(PatientForm.class);
        when(customTable.getDemoNo()).thenReturn("42");
        when(customTable.getTable()).thenReturn("form;drop table");
        when(customTable.getFormId()).thenReturn("5");
        PatientForm notANumber = mock(PatientForm.class);
        when(notANumber.getDemoNo()).thenReturn("42");
        when(notANumber.getTable()).thenReturn("formOk");
        when(notANumber.getFormId()).thenReturn("abc");
        when(forms.getEncounterFormsbyDemographicNumber(user, 42, true, false)).thenReturn(List.of(customTable, notANumber));
        String view = load().getView().toString();
        assertThat(view).contains("forms_rows_skipped", "2 of the forms records could not be read");
        // The warning carries a count only: no table name, no form id.
        assertThat(view).doesNotContain("form;drop table", "formOk-");
    }

    @Test
    void shouldSkipOnlyThatDocument_whenItsIdIsNotANumber() {
        when(security.hasPrivilege(user, "_edoc", "r", 42)).thenReturn(true);
        EDoc document = mock(EDoc.class);
        when(document.getDocId()).thenReturn("not-a-number");
        try (var list = mockStatic(EDocUtil.class)) {
            list.when(() -> EDocUtil.listDocs(user, "demographic", "42", "all", EDocUtil.PRIVATE,
                    EDocUtil.EDocSort.OBSERVATIONDATE, "active")).thenReturn(new ArrayList<>(List.of(document)));
            assertThat(load().getView().toString()).contains("documents_rows_skipped", "1 of the documents records could not be read");
        }
        verifyNoInteractions(documents);
    }

    @Test
    void shouldStillRefuseTheChart_whenAnHrmLinkBelongsToAnotherPatient() {
        when(security.hasPrivilege(user, "_hrm", "r", 42)).thenReturn(true);
        HRMDocumentToDemographic foreign = mock(HRMDocumentToDemographic.class);
        when(foreign.getDemographicNo()).thenReturn(43);
        when(hrmRoutes.findByDemographicNo("42")).thenReturn(List.of(foreign));
        assertThatThrownBy(this::load).isInstanceOf(SecurityException.class);
        verifyNoInteractions(hrmDocuments);
    }

    @Test
    void shouldParseAtMostTheHospitalReportBudget_andCountTheRest() {
        when(security.hasPrivilege(user, "_hrm", "r", 42)).thenReturn(true);
        List<HRMDocumentToDemographic> links = new ArrayList<>();
        for (int id = 1; id <= SupplementalClinicalSummarySources.HOSPITAL_REPORTS_PER_OVERVIEW + 1; id++) {
            HRMDocumentToDemographic link = mock(HRMDocumentToDemographic.class);
            when(link.getDemographicNo()).thenReturn(42);
            when(link.getHrmDocumentId()).thenReturn(id);
            links.add(link);
            HRMDocument report = mock(HRMDocument.class);
            when(report.getId()).thenReturn(id);
            // The loader calls find(Object) with the link's Integer id, not find(int).
            when(hrmDocuments.find((Object) id)).thenReturn(report);
        }
        when(hrmRoutes.findByDemographicNo("42")).thenReturn(links);
        try (var parser = mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(eq(user), any(Integer.class))).thenThrow(new RuntimeException("unreadable"));
            String view = load().getView().toString();
            parser.verify(() -> HRMReportParser.parseReport(eq(user), any(Integer.class)),
                    times(SupplementalClinicalSummarySources.HOSPITAL_REPORTS_PER_OVERVIEW));
            assertThat(view).contains("hospital_reports_extraction_limited", "1 of the hospital reports were not read");
            // The report beyond the budget is still listed, as a source that was not extracted.
            assertThat(view).contains("hrm-41");
        }
    }

    @Test
    void shouldParseAtMostTheLabMessageBudget_andCountTheRest() {
        when(security.hasPrivilege(user, "_lab", "r", 42)).thenReturn(true);
        int total = SupplementalClinicalSummarySources.LAB_MESSAGES_PER_OVERVIEW + 1;
        List<PatientLabRouting> routes = new ArrayList<>();
        for (int labNo = 1; labNo <= total; labNo++) {
            PatientLabRouting route = mock(PatientLabRouting.class);
            when(route.getDemographicNo()).thenReturn(42);
            when(route.getLabNo()).thenReturn(labNo);
            when(route.getLabType()).thenReturn("HL7");
            routes.add(route);
            Hl7TextMessage message = mock(Hl7TextMessage.class);
            when(message.getId()).thenReturn(labNo);
            when(labs.getHl7Message(user, labNo)).thenReturn(message);
        }
        when(routing.findByDemographicAndLabType(42, "HL7")).thenReturn(routes);
        MessageHandler parser = mock(MessageHandler.class);
        try (var factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler(any(Hl7TextMessage.class))).thenReturn(parser);
            String view = load().getView().toString();
            factory.verify(() -> Factory.getHandler(any(Hl7TextMessage.class)),
                    times(SupplementalClinicalSummarySources.LAB_MESSAGES_PER_OVERVIEW));
            assertThat(view).contains("labs_extraction_limited", "1 of the labs were not read");
        }
    }

    // ---- the other modules' reading budgets (#3630 F2): N + 1 records read exactly N, the rest counted ----

    private Measurement measurement(int id, int owner, AtomicInteger reads) {
        Measurement row = mock(Measurement.class);
        when(row.getDemographicId()).thenReturn(owner);
        when(row.getId()).thenReturn(id);
        when(row.getDataField()).thenAnswer(call -> {
            reads.incrementAndGet();
            return "120";
        });
        return row;
    }

    @Test
    void shouldReadAtMostTheMeasurementBudget_andCountTheRest() {
        when(security.hasPrivilege(user, "_measurement", "r", 42)).thenReturn(true);
        int cap = SupplementalClinicalSummarySources.MEASUREMENTS_PER_OVERVIEW;
        var reads = new AtomicInteger();
        List<Measurement> rows = new ArrayList<>();
        for (int id = 1; id <= cap + 1; id++) rows.add(measurement(id, 42, reads));
        when(measurements.findByDemographicNo(42)).thenReturn(rows);
        String view = load().getView().toString();
        assertThat(reads.get()).isEqualTo(cap);
        assertThat(view).contains("measurements_extraction_limited", "1 of the measurements were not read");
        // The record beyond the budget is still listed, as a source that was not extracted.
        assertThat(view).contains("measurement-" + (cap + 1));
    }

    @Test
    void shouldListOnlyTheFirstFewLeftOutRecords_andCountAllOfThem() {
        when(security.hasPrivilege(user, "_measurement", "r", 42)).thenReturn(true);
        int cap = SupplementalClinicalSummarySources.MEASUREMENTS_PER_OVERVIEW;
        int listed = SupplementalClinicalSummarySources.LEFT_OUT_LISTED_PER_MODULE;
        var reads = new AtomicInteger();
        List<Measurement> rows = new ArrayList<>();
        for (int id = 1; id <= cap + listed + 15; id++) rows.add(measurement(id, 42, reads));
        when(measurements.findByDemographicNo(42)).thenReturn(rows);
        String view = load().getView().toString();
        assertThat(reads.get()).isEqualTo(cap);
        assertThat(view).contains((listed + 15) + " of the measurements were not read");
        assertThat(view).contains("measurement-" + (cap + listed)).doesNotContain("measurement-" + (cap + listed + 1));
    }

    @Test
    void shouldStillRefuseTheChart_whenARecordBeyondTheBudgetBelongsToAnotherPatient() {
        when(security.hasPrivilege(user, "_measurement", "r", 42)).thenReturn(true);
        int cap = SupplementalClinicalSummarySources.MEASUREMENTS_PER_OVERVIEW;
        var reads = new AtomicInteger();
        List<Measurement> rows = new ArrayList<>();
        for (int id = 1; id <= cap; id++) rows.add(measurement(id, 42, reads));
        rows.add(measurement(cap + 1, 43, reads));
        when(measurements.findByDemographicNo(42)).thenReturn(rows);
        assertThatThrownBy(this::load).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldParseAtMostTheEformBudget_andCountTheRest() {
        when(security.hasPrivilege(user, "_eform", "r", 42)).thenReturn(true);
        int cap = SupplementalClinicalSummarySources.EFORMS_PER_OVERVIEW;
        var parsed = new AtomicInteger();
        List<EFormData> rows = new ArrayList<>();
        for (int id = 1; id <= cap + 1; id++) {
            EFormData row = mock(EFormData.class);
            when(row.getDemographicId()).thenReturn(42);
            when(row.getId()).thenReturn(id);
            when(row.isCurrent()).thenReturn(true);
            when(row.getFormData()).thenAnswer(call -> {
                parsed.incrementAndGet();
                return "<label>Symptom<textarea name='symptom'>FAKE</textarea></label>";
            });
            rows.add(row);
        }
        when(forms.findByDemographicId(user, 42)).thenReturn(rows);
        String view = load().getView().toString();
        assertThat(parsed.get()).isEqualTo(cap);
        assertThat(view).contains("eforms_extraction_limited", "1 of the eforms were not read", "eform-" + (cap + 1));
    }

    @Test
    void shouldReadAtMostTheEncounterFormBudget_andCountTheRest() {
        when(security.hasPrivilege(user, "_form", "r", 42)).thenReturn(true);
        int cap = SupplementalClinicalSummarySources.FORMS_PER_OVERVIEW;
        List<PatientForm> rows = new ArrayList<>();
        for (int id = 1; id <= cap + 1; id++) {
            PatientForm row = mock(PatientForm.class);
            when(row.getDemoNo()).thenReturn("42");
            when(row.getTable()).thenReturn("formFake");
            when(row.getFormId()).thenReturn(String.valueOf(id));
            rows.add(row);
        }
        when(forms.getEncounterFormsbyDemographicNumber(user, 42, true, false)).thenReturn(rows);
        // A reader is created only for a record that is read: count the factories the module builds.
        try (var factories = mockConstruction(FrmRecordFactory.class, (factory, context) -> when(factory.factory(any())).thenReturn(null))) {
            String view = load().getView().toString();
            assertThat(factories.constructed()).hasSize(cap);
            assertThat(view).contains("forms_extraction_limited", "1 of the forms were not read", "formFake-" + (cap + 1));
        }
    }

    @Test
    void shouldReadAtMostThePreventionBudget_andCountTheRest() {
        when(security.hasPrivilege(user, "_prevention", "r", 42)).thenReturn(true);
        int cap = SupplementalClinicalSummarySources.PREVENTIONS_PER_OVERVIEW;
        var reads = new AtomicInteger();
        List<Prevention> rows = new ArrayList<>();
        for (int id = 1; id <= cap + 1; id++) {
            Prevention row = mock(Prevention.class);
            when(row.getDemographicId()).thenReturn(42);
            when(row.getId()).thenReturn(id);
            org.mockito.Mockito.doAnswer(call -> {
                reads.incrementAndGet();
                return null;
            }).when(row).setPreventionExtendedProperties();
            rows.add(row);
        }
        when(preventions.getPreventionsByDemographicNo(user, 42)).thenReturn(rows);
        String view = load().getView().toString();
        assertThat(reads.get()).isEqualTo(cap);
        assertThat(view).contains("preventions_extraction_limited", "1 of the preventions were not read", "prevention-" + (cap + 1));
    }

    @Test
    void shouldLookUpAtMostTheProblemBudget_andCountTheRest() {
        when(security.hasPrivilege(user, "_dxresearch", "r", 42)).thenReturn(true);
        int cap = SupplementalClinicalSummarySources.PROBLEMS_PER_OVERVIEW;
        List<Dxresearch> rows = new ArrayList<>();
        for (int id = 1; id <= cap + 1; id++) {
            Dxresearch row = mock(Dxresearch.class);
            when(row.getDemographicNo()).thenReturn(42);
            when(row.getId()).thenReturn(id);
            rows.add(row);
        }
        when(problems.findNonDeletedByDemographicNo(42)).thenReturn(rows);
        String view = load().getView().toString();
        verify(problems, times(cap)).getDescription(any(), any());
        assertThat(view).contains("problems_extraction_limited", "1 of the problems were not read", "problem-" + (cap + 1));
    }

    @Test
    void shouldReadAtMostTheConsultationBudgets_andCountTheRestOfEach() {
        when(security.hasPrivilege(user, "_con", "r", 42)).thenReturn(true);
        int requestCap = SupplementalClinicalSummarySources.CONSULTATION_REQUESTS_PER_OVERVIEW;
        int responseCap = SupplementalClinicalSummarySources.CONSULTATION_RESPONSES_PER_OVERVIEW;
        var requestReads = new AtomicInteger();
        var responseReads = new AtomicInteger();
        List<ConsultationRequest> requests = new ArrayList<>();
        for (int id = 1; id <= requestCap + 1; id++) {
            ConsultationRequest row = mock(ConsultationRequest.class);
            when(row.getDemographicId()).thenReturn(42);
            when(row.getId()).thenReturn(id);
            when(row.getReasonForReferral()).thenAnswer(call -> {
                requestReads.incrementAndGet();
                return "FAKE reason";
            });
            requests.add(row);
        }
        List<ConsultationResponse> responses = new ArrayList<>();
        for (int id = 1; id <= responseCap + 1; id++) {
            ConsultationResponse row = mock(ConsultationResponse.class);
            when(row.getDemographicNo()).thenReturn(42);
            when(row.getId()).thenReturn(id);
            when(row.getReferralReason()).thenAnswer(call -> {
                responseReads.incrementAndGet();
                return "FAKE reason";
            });
            responses.add(row);
        }
        when(consultationRequests.findByDemographicNo(42)).thenReturn(requests);
        when(consultationResponses.findByDemographicNo(42)).thenReturn(responses);
        String view = load().getView().toString();
        assertThat(requestReads.get()).isEqualTo(requestCap);
        assertThat(responseReads.get()).isEqualTo(responseCap);
        assertThat(view).contains("consultation_requests_extraction_limited", "1 of the consultation requests were not read",
                "consultation_responses_extraction_limited", "1 of the consultation responses were not read",
                "consult-request-" + (requestCap + 1), "consult-response-" + (responseCap + 1));
    }

    @Test
    void shouldAddNoLimitWarning_whenEveryModuleIsWithinItsBudget() {
        when(security.hasPrivilege(user, "_measurement", "r", 42)).thenReturn(true);
        var reads = new AtomicInteger();
        // Build the mocks before stubbing: creating a mock inside a thenReturn(...) argument breaks Mockito's stubbing.
        List<Measurement> rows = List.of(measurement(1, 42, reads), measurement(2, 42, reads));
        when(measurements.findByDemographicNo(42)).thenReturn(rows);
        String view = load().getView().toString();
        assertThat(reads.get()).isEqualTo(2);
        assertThat(view).doesNotContain("_extraction_limited");
    }
}
