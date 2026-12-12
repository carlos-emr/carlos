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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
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
    private EFormDocsDao eFormDocsDao;

    private static final String PROVIDER_NO = "999001";

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private ConsultDocs createConsultDoc(int requestId, int documentNo, String docType, String deleted) {
        ConsultDocs doc = new ConsultDocs();
        doc.setRequestId(requestId);
        doc.setDocumentNo(documentNo);
        doc.setDocType(docType);
        doc.setProviderNo(PROVIDER_NO);
        doc.setDeleted(deleted);
        // Read/filter fixtures include pre-migration bare lab rows. New lab writes are
        // validated separately by LabAttachmentSourceDaoIntegrationTest.
        if ("L".equals(docType)) entityManager.persist(doc);
        else consultDocsDao.persist(doc);
        return doc;
    }

    /** A saved eForm instance owning attachments in the {@code eform_docs} tests. */
    private EFormData createEFormData(int demographicNo, boolean patientIndependent) {
        Date now = new Date();
        EFormData eFormData = new EFormData();
        eFormData.setDemographicId(demographicNo);
        eFormData.setFormId(1);
        eFormData.setFormName("TestForm");
        eFormData.setSubject("Test Subject");
        eFormData.setCurrent(true);
        eFormData.setFormDate(now);
        eFormData.setFormTime(now);
        eFormData.setProviderNo(PROVIDER_NO);
        eFormData.setFormData("<form>test</form>");
        eFormData.setShowLatestFormOnly(false);
        eFormData.setPatientIndependent(patientIndependent);
        eFormData.setRoleType("");
        entityManager.persist(eFormData);
        entityManager.flush();
        return eFormData;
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
        @DisplayName("should find every active eForm attachment of the document owned by current eForms, excluding retired owners, in id order")
        void shouldFindActiveEFormAttachments_ofDocumentAcrossEForms() {
            EFormData currentFirst = createEFormData(100, false);
            EFormData currentSecond = createEFormData(100, false);
            EFormData currentForDeleted = createEFormData(100, false);
            EFormData currentForDoc = createEFormData(100, false);
            EFormData currentForOther = createEFormData(100, false);
            EFormData retiredOwner = createEFormData(100, false);
            retiredOwner.setCurrent(false);
            entityManager.merge(retiredOwner);

            EFormDocs first = new EFormDocs(currentFirst.getId(), 5, EFormDocs.DOCTYPE_EFORM, PROVIDER_NO);
            eFormDocsDao.persist(first);
            EFormDocs second = new EFormDocs(currentSecond.getId(), 5, EFormDocs.DOCTYPE_EFORM, PROVIDER_NO);
            eFormDocsDao.persist(second);
            EFormDocs deleted = new EFormDocs(currentForDeleted.getId(), 5, EFormDocs.DOCTYPE_EFORM, PROVIDER_NO);
            deleted.setDeleted(EFormDocs.DELETED);
            eFormDocsDao.persist(deleted);
            eFormDocsDao.persist(new EFormDocs(currentForDoc.getId(), 5, EFormDocs.DOCTYPE_DOC, PROVIDER_NO));
            eFormDocsDao.persist(new EFormDocs(currentForOther.getId(), 6, EFormDocs.DOCTYPE_EFORM, PROVIDER_NO));
            eFormDocsDao.persist(new EFormDocs(retiredOwner.getId(), 5, EFormDocs.DOCTYPE_EFORM, PROVIDER_NO));
            entityManager.flush();

            List<EFormDocs> found = eFormDocsDao.findActiveByAttachedDocumentForUpdate(EFormDocs.DOCTYPE_EFORM, 5);

            assertThat(found).extracting(EFormDocs::getId).containsExactly(first.getId(), second.getId());
        }
    }
}
