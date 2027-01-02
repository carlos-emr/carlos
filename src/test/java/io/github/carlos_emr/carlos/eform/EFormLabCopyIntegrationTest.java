/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttach;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager.AmbiguousLabLinksException;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Browser copies retain only confirmed selections and explicitly retained historical markers. */
@Tag("integration")
@Tag("eform")
class EFormLabCopyIntegrationTest extends CarlosTestBase {
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entities;
    @Autowired private EFormDocsDao links;
    @Autowired private EFormDataDao forms;
    @Autowired private org.springframework.transaction.PlatformTransactionManager transactions;
    @Autowired private io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao routing;
    private final DocumentAttachmentManagerImpl manager = new DocumentAttachmentManagerImpl();
    private final LoggedInInfo clinician = new LoggedInInfo();
    private int patient;
    private int source;

    @BeforeEach
    void setUpCopy() {
        var person = new Demographic();
        person.setFirstName("Synthetic");
        person.setLastName("Patient");
        person.setSex("U");
        person.setPrefName("");
        person.setProviderNo("999998");
        entities.persist(person);
        patient = person.getDemographicNo();
        source = form(patient, 1);
        var security = mock(SecurityInfoManager.class);
        when(security.isAllowedAccessToPatientRecord(clinician, patient)).thenReturn(true);
        when(security.hasPrivilege(clinician, "_eform", "r", patient)).thenReturn(true);
        when(security.hasPrivilege(clinician, "_lab", "r", patient)).thenReturn(true);
        when(security.hasPrivilege(clinician, "_lab", "r", null)).thenReturn(true);
        ReflectionTestUtils.setField(manager, "eFormDataDao", forms);
        ReflectionTestUtils.setField(manager, "eFormDocsDao", links);
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
    }

    private int form(int owner, int template) {
        var saved = new EFormData();
        saved.setDemographicId(owner);
        saved.setFormId(template);
        saved.setFormName("Synthetic letter");
        saved.setProviderNo("999998");
        saved.setCurrent(true);
        saved.setFormData("<form></form>");
        entities.persist(saved);
        return saved.getId();
    }

    private EFormDocs imported(int number, String type) {
        var link = new EFormDocs(source, number, "L", "999997");
        link.setLabType(type);
        link.setAttachDate(new Date(1685577600000L));
        entities.persist(link);
        return link;
    }

    @Test
    void shouldLeaveBothImportedRowsIntact_whenTwoActiveLinksHaveTheSameLabNumber() {
        var first = imported(77, "UNRESOLVED");
        var second = imported(77, "UNRESOLVED");
        first.setAttachDate(java.sql.Date.valueOf("2023-06-01"));
        second.setProviderNo("999998");
        second.setAttachDate(java.sql.Date.valueOf("2023-06-02"));
        entities.flush();
        entities.clear();

        var snapshot = new EFormSubmissionGuard.CopySource(source, Set.of("UNRESOLVED:77"));
        String[] submitted = {"UNRESOLVED:77", "UNRESOLVED:77"};
        assertThatThrownBy(() -> manager.prepareLabCopy(clinician, snapshot, patient, 1, submitted))
                .isInstanceOf(AmbiguousLabLinksException.class);
        entities.flush();
        entities.clear();
        assertThat(links.findByFdidIdDocType(source, "L"))
                .extracting(EFormDocs::getId, EFormDocs::getProviderNo, EFormDocs::getAttachDate)
                .containsExactlyInAnyOrder(
                        tuple(first.getId(), "999997", first.getAttachDate()),
                        tuple(second.getId(), "999998", second.getAttachDate()));
    }

    @Test
    void shouldKeepOnlySelectedMarkers_whenOneLabIsConfirmedOnACopy() {
        imported(77, "UNRESOLVED");
        imported(78, "UNRESOLVED");
        imported(79, "UNRESOLVED");
        entities.persist(new PatientLabRouting(77, "MDS", patient));
        entities.persist(new PatientLabRouting(78, "HL7", patient));
        entities.flush();
        entities.clear();
        var snapshot = new EFormSubmissionGuard.CopySource(source,
                Set.of("UNRESOLVED:77", "UNRESOLVED:78", "UNRESOLVED:79"));
        String[] submitted = {"MDS:77", "UNRESOLVED:78", "UNRESOLVED:78", "UNRESOLVED:79"};
        var retained = manager.prepareLabCopy(clinician, snapshot, patient, 1, submitted);
        int target = form(patient, 1);
        retained.forEach(marker -> marker.copyTo(target));
        new DocumentAttach(patient, false, new DocumentAttach.Collaborators(
                null, links, null, null, transactions, null, null, null, forms, routing, null, null))
                .attachToEForm(submitted, DocumentType.LAB, "999998", target);
        entities.flush();
        entities.clear();

        var original = links.findByFdidIdDocType(source, "L");
        assertThat(original).hasSize(3).extracting(EFormDocs::getLabType).containsOnly("UNRESOLVED");
        var copied = links.findByFdidIdDocType(target, "L");
        assertThat(copied).extracting(row -> row.getLabType() + ":" + row.getDocumentNo())
                .containsExactlyInAnyOrder("MDS:77", "UNRESOLVED:78", "UNRESOLVED:79");
        assertThat(copied).filteredOn("labType", "UNRESOLVED").allSatisfy(row -> {
            assertThat(row.getProviderNo()).isEqualTo("999997");
            assertThat(row.getAttachDate()).isEqualTo(original.getFirst().getAttachDate());
        });
        assertThat(links.findLabs(target)).hasSize(1);
    }

    @Test
    void shouldRefuseInventedDeletedNativeAndForeignMarkers_whenCopyingHistoricalRows() {
        var active = imported(77, "UNRESOLVED");
        var deleted = imported(78, "UNRESOLVED");
        deleted.setDeleted("Y");
        var nativeLink = imported(79, null);
        var resolved = imported(80, "HL7");
        int target = form(patient, 1);
        int foreign = form(patient + 1, 1);
        int differentTemplate = form(patient, 2);
        entities.flush();
        entities.clear();
        for (int row : new int[]{-1, deleted.getId(), nativeLink.getId(), resolved.getId()}) {
            assertThatThrownBy(() -> links.copyImportedLabMarker(source, row, target))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        for (int invalid : new int[]{source, foreign, differentTemplate}) {
            assertThatThrownBy(() -> links.copyImportedLabMarker(source, active.getId(), invalid))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(links.findByFdid(target)).isEmpty();
        links.copyImportedLabMarker(source, active.getId(), target);
        assertThatThrownBy(() -> links.copyImportedLabMarker(source, active.getId(), target))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(links.findByFdid(target)).hasSize(1);
    }
}
