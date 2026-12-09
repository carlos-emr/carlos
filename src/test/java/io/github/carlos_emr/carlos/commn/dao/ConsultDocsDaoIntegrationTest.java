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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link ConsultDocsDao} covering consultation
 * document attachment CRUD and filtering by request/docType.
 *
 * <p>Migrated from legacy {@code ConsultDocsDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see ConsultDocsDao
 */
@DisplayName("ConsultDocsDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("consultation")
@Transactional
public class ConsultDocsDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private ConsultDocsDao consultDocsDao;

    @Autowired
    private EFormDataDao eFormDataDao;

    @Autowired
    private EFormDocsDao eFormDocsDao;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private static final String PROVIDER_NO = "999001";
    private static final String INSERT_DEMOGRAPHIC_SQL = "INSERT INTO demographic (demographic_no, first_name, last_name, sex, provider_no, patient_status) VALUES (:id, 'Test', 'Patient', 'M', :providerNo, 'AC')";

    private ConsultDocs createConsultDoc(int requestId, int documentNo, String docType, String deleted) {
        ConsultDocs doc = new ConsultDocs();
        doc.setRequestId(requestId);
        doc.setDocumentNo(documentNo);
        doc.setDocType(docType);
        doc.setDeleted(deleted);
        // Read/filter fixtures include pre-migration bare lab rows. New lab writes are
        // validated separately by LabAttachmentSourceDaoIntegrationTest.
        if ("L".equals(docType)) entityManager.persist(doc);
        else consultDocsDao.persist(doc);
        return doc;
    }

    private void createDemographic(int demographicNo) {
        entityManager.createNativeQuery(INSERT_DEMOGRAPHIC_SQL)
                .setParameter("id", demographicNo)
                .setParameter("providerNo", PROVIDER_NO)
                .executeUpdate();
        entityManager.flush();
    }

    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist consult doc with generated ID")
        void shouldPersistConsultDoc_whenValidDataProvided() {
            ConsultDocs doc = createConsultDoc(1001, 2001, "D", null);
            assertThat(doc.getId()).isPositive();
        }

        @Test
        @Tag("read")
        @DisplayName("should find consult doc by ID")
        void shouldFindConsultDoc_whenValidIdProvided() {
            ConsultDocs saved = createConsultDoc(1002, 2002, "L", null);
            ConsultDocs found = consultDocsDao.find(saved.getId());
            assertThat(found).isNotNull();
            assertThat(found.getRequestId()).isEqualTo(1002);
            assertThat(found.getDocType()).isEqualTo("L");
        }
    }

    @Nested
    @DisplayName("Query operations")
    class QueryOperations {

        @BeforeEach
        void setUp() {
            createConsultDoc(3001, 4001, "D", null);
            createConsultDoc(3001, 4002, "D", null);
            createConsultDoc(3001, 4003, "L", null);
            createConsultDoc(3001, 4004, "D", "Y");
            createConsultDoc(3002, 4005, "D", null);
        }

        @Test
        @Tag("query")
        @DisplayName("should find docs by request ID, doc no, and doc type excluding deleted")
        void shouldFindDocs_byRequestIdDocNoDocType() {
            List<ConsultDocs> results = consultDocsDao.findByRequestIdDocNoDocType(3001, 4001, "D");
            assertThat(results).hasSize(1);
        }

        @Test
        @Tag("query")
        @DisplayName("should find docs by request ID and doc type")
        void shouldFindDocs_byRequestIdAndDocType() {
            List<ConsultDocs> results = consultDocsDao.findByRequestIdDocType(3001, "D");
            assertThat(results).hasSize(2);
        }

        @Test
        @Tag("query")
        @DisplayName("should find all docs by request ID")
        void shouldFindDocs_byRequestId() {
            List<ConsultDocs> results = consultDocsDao.findByRequestId(3001);
            assertThat(results).hasSizeGreaterThanOrEqualTo(3);
        }

        @Test
        @Tag("query")
        @DisplayName("should exclude deleted docs from results")
        void shouldExcludeDeletedDocs_fromResults() {
            List<ConsultDocs> results = consultDocsDao.findByRequestIdDocNoDocType(3001, 4004, "D");
            assertThat(results).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list for non-existent request")
        void shouldReturnEmptyList_whenRequestNotFound() {
            List<ConsultDocs> results = consultDocsDao.findByRequestId(99999);
            assertThat(results).isEmpty();
        }
    }

    /**
     * The attachments that point at one document, which an eForm revision moves to its new fdid
     * (EFormInstanceService). Both lookups must find every active row naming the document, in
     * every packet or eForm, and nothing else.
     */
    @Nested
    @DisplayName("findActiveByAttachedDocumentForUpdate")
    class AttachedDocumentLookup {

        @Test
        @DisplayName("should find every active consultation attachment of the document, across requests, in id order")
        void shouldFindActiveConsultAttachments_ofDocumentAcrossRequests() {
            ConsultDocs first = createConsultDoc(701, 5, ConsultDocs.DOCTYPE_EFORM, null);
            ConsultDocs second = createConsultDoc(702, 5, ConsultDocs.DOCTYPE_EFORM, null);
            createConsultDoc(703, 5, ConsultDocs.DOCTYPE_EFORM, ConsultDocs.DELETED); // removed from its packet
            createConsultDoc(704, 5, ConsultDocs.DOCTYPE_DOC, null);                  // document 5, not eForm 5
            createConsultDoc(705, 6, ConsultDocs.DOCTYPE_EFORM, null);                // another eForm

            List<ConsultDocs> found = consultDocsDao.findActiveByAttachedDocumentForUpdate(ConsultDocs.DOCTYPE_EFORM, 5);

            assertThat(found).extracting(ConsultDocs::getId).containsExactly(first.getId(), second.getId());
        }

        @Test
        @DisplayName("should find every active eForm attachment of the document, across eForms, in id order")
        void shouldFindActiveEFormAttachments_ofDocumentAcrossEForms() {
            EFormDocs first = new EFormDocs(801, 5, EFormDocs.DOCTYPE_EFORM, PROVIDER_NO);
            eFormDocsDao.persist(first);
            EFormDocs second = new EFormDocs(802, 5, EFormDocs.DOCTYPE_EFORM, PROVIDER_NO);
            eFormDocsDao.persist(second);
            EFormDocs deleted = new EFormDocs(803, 5, EFormDocs.DOCTYPE_EFORM, PROVIDER_NO);
            deleted.setDeleted(EFormDocs.DELETED);
            eFormDocsDao.persist(deleted);
            eFormDocsDao.persist(new EFormDocs(804, 5, EFormDocs.DOCTYPE_DOC, PROVIDER_NO));
            eFormDocsDao.persist(new EFormDocs(805, 6, EFormDocs.DOCTYPE_EFORM, PROVIDER_NO));
            entityManager.flush();

            List<EFormDocs> found = eFormDocsDao.findActiveByAttachedDocumentForUpdate(EFormDocs.DOCTYPE_EFORM, 5);

            assertThat(found).extracting(EFormDocs::getId).containsExactly(first.getId(), second.getId());
        }

        @Test
        @DisplayName("should copy active attachments including unrouted or reassigned labs while skipping deleted links")
        void shouldCopyActiveAttachments_whenLabNoLongerRoutedToPatient() {
            createDemographic(991001);
            createDemographic(991002);
            EFormData source = new EFormData();
            source.setFormId(1);
            source.setDemographicId(991001);
            source.setCurrent(true);
            source.setFormName("Source");
            source.setFormData("<html>source</html>");
            source.setProviderNo(PROVIDER_NO);
            eFormDataDao.persist(source);

            EFormData target = new EFormData();
            target.setFormId(1);
            target.setDemographicId(991001);
            target.setCurrent(true);
            target.setFormName("Revision");
            target.setFormData("<html>revision</html>");
            target.setProviderNo(PROVIDER_NO);
            eFormDataDao.persist(target);

            // Lab 991500 is routed to a DIFFERENT patient (991002), simulating a lab reassigned after save.
            entityManager.persist(new PatientLabRouting(991500, "HL7", 991002));
            EFormDocs reassignedLab = new EFormDocs(source.getId(), 991500, EFormDocs.DOCTYPE_LAB, PROVIDER_NO);
            reassignedLab.setLabType("HL7");
            entityManager.persist(reassignedLab);

            // Deleted attachment on the old row must not be copied.
            EFormDocs deletedDoc = new EFormDocs(source.getId(), 991501, EFormDocs.DOCTYPE_DOC, PROVIDER_NO);
            deletedDoc.setDeleted(EFormDocs.DELETED);
            entityManager.persist(deletedDoc);

            // Active non-lab attachment must be copied too.
            EFormDocs activeDoc = new EFormDocs(source.getId(), 991502, EFormDocs.DOCTYPE_DOC, PROVIDER_NO);
            entityManager.persist(activeDoc);
            entityManager.flush();

            eFormDocsDao.copyActiveAttachmentsToRevision(source.getId(), target.getId());
            entityManager.flush();
            entityManager.clear();

            List<EFormDocs> copied = eFormDocsDao.findByFdid(target.getId());
            assertThat(copied)
                    .extracting(EFormDocs::getDocType, EFormDocs::getDocumentNo, EFormDocs::getLabType)
                    .containsExactlyInAnyOrder(
                            tuple(EFormDocs.DOCTYPE_LAB, 991500, "HL7"),
                            tuple(EFormDocs.DOCTYPE_DOC, 991502, null));
            // Reassigned lab stays omitted from patient-filtered lab reads.
            assertThat(eFormDocsDao.findLabs(target.getId())).isEmpty();
            // Source row keeps its historical attachments untouched.
            assertThat(eFormDocsDao.findByFdid(source.getId())).hasSize(2);
        }

        @Test
        @DisplayName("should refuse to copy attachments across different patients")
        void shouldRefuseAttachmentCopy_whenInstancesBelongToDifferentPatients() {
            createDemographic(991011);
            createDemographic(991012);
            EFormData source = new EFormData();
            source.setFormId(1);
            source.setDemographicId(991011);
            source.setCurrent(true);
            source.setFormName("PatientA");
            source.setFormData("<html>a</html>");
            source.setProviderNo(PROVIDER_NO);
            eFormDataDao.persist(source);

            EFormData otherPatient = new EFormData();
            otherPatient.setFormId(1);
            otherPatient.setDemographicId(991012);
            otherPatient.setCurrent(true);
            otherPatient.setFormName("PatientB");
            otherPatient.setFormData("<html>b</html>");
            otherPatient.setProviderNo(PROVIDER_NO);
            eFormDataDao.persist(otherPatient);
            entityManager.flush();

            assertThatThrownBy(() -> eFormDocsDao.copyActiveAttachmentsToRevision(source.getId(), otherPatient.getId()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("same patient");
        }
    }
}
