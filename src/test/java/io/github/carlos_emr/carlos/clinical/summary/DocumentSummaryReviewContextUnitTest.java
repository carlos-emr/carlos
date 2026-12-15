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
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * The review route's own document and patient gates, run for real: the action tests stub {@code load}, so each
 * denial here is the only test that fails when its check is removed. Every patient is a FAKE synthetic fixture.
 */
@Tag("unit")
@DisplayName("DocumentSummaryReviewContext.load gates")
class DocumentSummaryReviewContextUnitTest extends CarlosUnitTestBase {
    private static final int PATIENT = 3001;
    private static final int DOCUMENT = 42;

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DocumentManager documents = mock(DocumentManager.class);
    private final DemographicManager demographics = mock(DemographicManager.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final Provider provider = new Provider();
    private final DocumentSummaryReviewContext context =
            new DocumentSummaryReviewContext(documents, security, demographics);
    private MockedStatic<CarlosProperties> settings;
    private MockedStatic<EDocUtil> visibility;
    private Demographic patient;

    @BeforeEach
    void setUp() {
        injectDependency(context, "entityManager", entityManager);
        settings = mockStatic(CarlosProperties.class);
        CarlosProperties properties = mock(CarlosProperties.class);
        settings.when(CarlosProperties::getInstance).thenReturn(properties);
        when(properties.getProperty(eq("patient_portal.clinic_id"), anyString())).thenReturn("clinic-a");

        provider.setProviderNo("101");
        provider.setProviderType("doctor");
        when(actor.getLoggedInProvider()).thenReturn(provider);
        when(actor.getLoggedInProviderNo()).thenReturn("101");
        when(security.hasPrivilege(actor, "_edoc", "r", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_edoc", "r", PATIENT)).thenReturn(true);
        when(security.hasPrivilege(actor, "_eChart", "w", PATIENT)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, PATIENT)).thenReturn(true);

        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", PATIENT, DOCUMENT));
        when(documents.getCtlDocumentByDocumentId(actor, DOCUMENT)).thenReturn(link);

        // The first synthetic fixture of nhs-generation-fixtures.json: its chart number, alias and label.
        patient = new Demographic();
        patient.setChartNo("NHSSYN001");
        patient.setAlias("NHS synthetic 28570119-9cdc-4120-98c0-4edb76cf36a3");
        patient.setLastName("FAKE-NHS Wells");
        patient.setFirstName("Judith Ada");
        when(demographics.getDemographic(actor, Integer.valueOf(PATIENT))).thenReturn(patient);

        visibility = mockStatic(EDocUtil.class);
        EDoc listed = mock(EDoc.class);
        when(listed.getDocId()).thenReturn(Integer.toString(DOCUMENT));
        visibility.when(() -> EDocUtil.listDocs(actor, "demographic", Integer.toString(PATIENT), "all",
                EDocUtil.PRIVATE, EDocUtil.EDocSort.OBSERVATIONDATE, "active"))
                .thenReturn(new ArrayList<>(List.of(listed)));

        Document document = new Document();
        document.setDocumentNo(DOCUMENT);
        document.setDocfilename("synthetic.txt");
        document.setContenttype("text/plain");
        document.setDocdesc("FAKE discharge letter");
        document.setStatus('A');
        when(documents.getDocument(actor, DOCUMENT)).thenReturn(document);
    }

    @AfterEach
    void tearDown() {
        visibility.close();
        settings.close();
    }

    @Test
    void shouldLoadTheSnapshot_whenEveryGatePasses() {
        // The control for every denial below: the same setup with nothing taken away is admitted.
        DocumentSummaryReviewContext.Snapshot snapshot = context.load(actor, DOCUMENT);

        assertThat(snapshot.scope().patientId()).isEqualTo(PATIENT);
        assertThat(snapshot.scope().documentId()).isEqualTo(DOCUMENT);
        assertThat(snapshot.metadata().filename()).isEqualTo("synthetic.txt");
    }

    @Test
    void shouldRefuse_whenTheReviewerIsNotADoctor() {
        provider.setProviderType("nurse");

        assertThatThrownBy(() -> context.load(actor, DOCUMENT)).isInstanceOf(SecurityException.class);
        verify(documents, never()).getCtlDocumentByDocumentId(any(), anyInt());
    }

    @Test
    void shouldRefuse_withoutDocumentReadRightForThatPatient() {
        when(security.hasPrivilege(actor, "_edoc", "r", PATIENT)).thenReturn(false);

        assertThatThrownBy(() -> context.load(actor, DOCUMENT)).isInstanceOf(SecurityException.class);
        verify(demographics, never()).getDemographic(any(), any(Integer.class));
        verify(documents, never()).getDocument(any(), anyInt());
    }

    @Test
    void shouldRefuse_withoutChartWriteRightForThatPatient() {
        when(security.hasPrivilege(actor, "_eChart", "w", PATIENT)).thenReturn(false);

        assertThatThrownBy(() -> context.load(actor, DOCUMENT)).isInstanceOf(SecurityException.class);
        verify(demographics, never()).getDemographic(any(), any(Integer.class));
        verify(documents, never()).getDocument(any(), anyInt());
    }

    @Test
    void shouldRefuse_whenThePatientRecordIsNotAccessible() {
        when(security.isAllowedAccessToPatientRecord(actor, PATIENT)).thenReturn(false);

        assertThatThrownBy(() -> context.load(actor, DOCUMENT)).isInstanceOf(SecurityException.class);
        verify(demographics, never()).getDemographic(any(), any(Integer.class));
        verify(documents, never()).getDocument(any(), anyInt());
    }

    @Test
    void shouldRefuse_forAPatientWhoIsNotASyntheticFixture() {
        // One field off the fixture is a real chart as far as the trial is concerned.
        patient.setChartNo("NHSSYN999");

        assertThatThrownBy(() -> context.load(actor, DOCUMENT))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("synthetic patient fixtures");
        verify(documents, never()).getDocument(any(), anyInt());
    }

    @Test
    void shouldRefuse_whenTheDocumentIsNotVisibleInThePatientsList() {
        visibility.when(() -> EDocUtil.listDocs(actor, "demographic", Integer.toString(PATIENT), "all",
                EDocUtil.PRIVATE, EDocUtil.EDocSort.OBSERVATIONDATE, "active")).thenReturn(new ArrayList<>());

        assertThatThrownBy(() -> context.load(actor, DOCUMENT)).isInstanceOf(SecurityException.class);
        verify(documents, never()).getDocument(any(), anyInt());
    }
}
