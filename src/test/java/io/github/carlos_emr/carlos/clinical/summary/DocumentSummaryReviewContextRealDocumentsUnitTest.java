/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The reviewed document route's patient gate (design v2, L2 test 14): a real patient's document is loaded only with
 * {@code real_documents=local-only} and the clinic AI machine adapter; a synthetic fixture loads in every mode.
 */
@Tag("unit")
class DocumentSummaryReviewContextRealDocumentsUnitTest extends CarlosUnitTestBase {
    private static final String REFUSED = "This review trial accepts only the verified synthetic patient fixtures.";
    private final DocumentManager documents = mock(DocumentManager.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DemographicManager demographics = mock(DemographicManager.class);
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final CarlosProperties properties = mock(CarlosProperties.class);
    private final Properties settings = new Properties();
    private MockedStatic<CarlosProperties> carlosProperties;
    private MockedStatic<EDocUtil> visibility;
    private DocumentSummaryReviewContext context;
    private Demographic patient;

    @BeforeEach
    void setUp() {
        carlosProperties = mockStatic(CarlosProperties.class);
        carlosProperties.when(CarlosProperties::getInstance).thenReturn(properties);
        when(properties.getProperty(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(call -> settings.getProperty(call.getArgument(0), call.getArgument(1)));
        settings.setProperty("patient_portal.clinic_id", "FAKECLINIC1");
        visibility = mockStatic(EDocUtil.class);
        Provider provider = mock(Provider.class);
        when(provider.getProviderType()).thenReturn("doctor");
        when(actor.getLoggedInProvider()).thenReturn(provider);
        when(security.hasPrivilege(actor, "_edoc", "r", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_edoc", "r", 3001)).thenReturn(true);
        when(security.hasPrivilege(actor, "_eChart", "w", 3001)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 3001)).thenReturn(true);
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", 3001, 42));
        when(documents.getCtlDocumentByDocumentId(actor, 42)).thenReturn(link);
        EDoc visible = mock(EDoc.class);
        when(visible.getDocId()).thenReturn("42");
        visibility.when(() -> EDocUtil.listDocs(actor, "demographic", "3001", "all", EDocUtil.PRIVATE,
                EDocUtil.EDocSort.OBSERVATIONDATE, "active")).thenReturn(new ArrayList<>(List.of(visible)));
        Document document = new Document();
        document.setDocumentNo(42);
        document.setDocfilename("FAKE-referral.pdf");
        document.setContenttype("application/pdf");
        document.setStatus('A');
        when(documents.getDocument(actor, 42)).thenReturn(document);
        patient = mock(Demographic.class);
        when(patient.getChartNo()).thenReturn("FAKE-0001");
        when(patient.getAlias()).thenReturn("FAKE real patient");
        when(patient.getDisplayName()).thenReturn("FAKE-Real, Pat");
        when(demographics.getDemographic(actor, Integer.valueOf(3001))).thenReturn(patient);
        // The patient has not opted out of summaries (a mock answers false); the opt-out has its own test class.
        context = new DocumentSummaryReviewContext(documents, security, demographics, mock(SavedDocumentSummaryService.class));
        ReflectionTestUtils.setField(context, "entityManager", mock(EntityManager.class));
    }

    @AfterEach
    void tearDown() {
        visibility.close();
        carlosProperties.close();
    }

    @Test
    void shouldRefuseARealPatient_withoutTheLocalOnlySetting() {
        settings.setProperty("clinical.ai_summary_generation.agent", "clinic");
        assertThatThrownBy(() -> context.load(actor, 42)).isInstanceOf(IllegalStateException.class).hasMessage(REFUSED);
    }

    @Test
    void shouldRefuseARealPatient_whenLocalOnlyIsSetButTheAdapterIsNotTheClinicMachine() {
        settings.setProperty(ClinicalSummaryAgents.REAL_DOCUMENTS, "local-only");
        for (String agent : new String[] {"http", "ollama"}) {
            settings.setProperty("clinical.ai_summary_generation.agent", agent);
            assertThatThrownBy(() -> context.load(actor, 42)).as(agent)
                    .isInstanceOf(IllegalStateException.class).hasMessage(REFUSED);
        }
        settings.remove("clinical.ai_summary_generation.agent");
        assertThatThrownBy(() -> context.load(actor, 42)).isInstanceOf(IllegalStateException.class).hasMessage(REFUSED);
    }

    @Test
    void shouldLoadARealPatient_withLocalOnlyAndTheClinicMachine() {
        settings.setProperty(ClinicalSummaryAgents.REAL_DOCUMENTS, "local-only");
        settings.setProperty("clinical.ai_summary_generation.agent", "clinic");
        var snapshot = context.load(actor, 42);
        assertThat(snapshot.scope().patientId()).isEqualTo(3001);
    }

    @Test
    void shouldStillApplyEveryOtherCheck_toARealPatientWithLocalOnly() {
        settings.setProperty(ClinicalSummaryAgents.REAL_DOCUMENTS, "local-only");
        settings.setProperty("clinical.ai_summary_generation.agent", "clinic");
        when(security.isAllowedAccessToPatientRecord(actor, 3001)).thenReturn(false);
        assertThatThrownBy(() -> context.load(actor, 42)).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldLoadASyntheticFixture_inEveryMode() {
        when(patient.getChartNo()).thenReturn("NHSSYN001");
        when(patient.getAlias()).thenReturn("NHS synthetic 28570119-9cdc-4120-98c0-4edb76cf36a3");
        when(patient.getDisplayName()).thenReturn("FAKE-NHS Wells, Judith Ada");
        assertThat(context.load(actor, 42).scope().patientId()).isEqualTo(3001);
        settings.setProperty("clinical.ai_summary_generation.agent", "clinic");
        settings.setProperty(ClinicalSummaryAgents.REAL_DOCUMENTS, "local-only");
        assertThat(context.load(actor, 42).scope().patientId()).isEqualTo(3001);
    }
}
