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

import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link InboxResultsDao}.
 *
 * <p>{@code InboxResultsDao} is a Type C standalone DAO (not extending
 * {@code AbstractDaoImpl} or {@code HibernateDaoSupport}) with direct
 * {@code EntityManager} injection. ALL methods use native SQL queries
 * referencing tables: {@code hl7TextInfo}, {@code patientLabRouting},
 * {@code consultdocs}, {@code providerLabRouting}, {@code document},
 * {@code ctl_document}, {@code demographic}.</p>
 *
 * <p>All referenced tables are now created by hbm2ddl through registered
 * JPA entities (ProviderLabRoutingModel, Hl7TextInfo, PatientLabRouting,
 * ConsultDocs, Document, CtlDocument, Demographic). The test inserts data
 * using both JPA EntityManager and native SQL INSERT statements.</p>
 *
 * <p>Critical for Hibernate 6 migration because:
 * <ul>
 *   <li>All queries are native SQL — schema changes or column type differences will break them</li>
 *   <li>{@code populateDocumentResultsData} dynamically constructs SQL with many conditional branches</li>
 *   <li>{@code populateDocumentResultsData} calls {@code SpringUtils.getBean(SystemPreferencesDao.class)}
 *       and {@code SpringUtils.getBean(DocumentDao.class)} internally</li>
 *   <li>Return types use {@code Object[]} arrays with position-dependent column access</li>
 * </ul>
 *
 * <p>{@code isSentToProvider} binds document and provider identifiers as query
 * parameters. The full Spring test context supplies the document and preference
 * DAOs used while assembling inbox results.</p>
 *
 * @since 2026-03-04
 * @see InboxResultsDao
 * @see InboxResultsDaoImpl
 */
@DisplayName("InboxResultsDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("inbox")
@Transactional
public class InboxResultsDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private InboxResultsDao inboxResultsDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private static final String PROVIDER_NO = "999001";

    private Date today;
    private Integer demoId;

    @BeforeEach
    void setUp() {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.MARCH, 4, 12, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        today = cal.getTime();

        // Create a demographic record (HBM-mapped) — let identity generator assign ID
        demoId = createDemographic();
    }

    private Integer createDemographic() {
        Demographic demo = new Demographic();
            demo.setPrefName("");
        demo.setFirstName("Test");
        demo.setLastName("Patient");
        demo.setHin("1234567890");
        demo.setSex("M");
        demo.setProviderNo(PROVIDER_NO);
        demo.setPatientStatus("AC");
        demo.setPatientStatusDate(today);
        demo.setDateJoined(today);
        hibernateTemplate.save(demo);
        hibernateTemplate.flush();
        return demo.getDemographicNo();
    }

    /**
     * Creates a ProviderLabRouting entry linking a document to a provider.
     */
    private ProviderLabRoutingModel createProviderLabRouting(String providerNo, Integer labNo, String labType, String status) {
        ProviderLabRoutingModel plr = new ProviderLabRoutingModel();
        plr.setProviderNo(providerNo);
        plr.setLabNo(labNo);
        plr.setLabType(labType);
        plr.setStatus(status);
        plr.setTimestamp(today);
        entityManager.persist(plr);
        entityManager.flush();
        return plr;
    }

    /**
     * Creates a Document entity.
     */
    private Document createDocument(String doctype, String creator, char status) {
        return createDocument(doctype, "Test document", creator, status);
    }

    /**
     * Creates a Document entity with the given description.
     */
    private Document createDocument(String doctype, String docdesc, String creator, char status) {
        Document doc = new Document();
        doc.setDoctype(doctype);
        doc.setDocdesc(docdesc);
        doc.setDocfilename("test.pdf");
        doc.setDoccreator(creator);
        doc.setResponsible(creator);
        doc.setStatus(status);
        doc.setContenttype("application/pdf");
        doc.setPublic1(0);
        doc.setNumberofpages(1);
        doc.setObservationdate(today);
        doc.setUpdatedatetime(today);
        doc.setContentdatetime(today);
        entityManager.persist(doc);
        entityManager.flush();
        return doc;
    }

    /**
     * Creates a CtlDocument linking a document to a module/moduleId.
     */
    private CtlDocument createCtlDocument(String module, Integer moduleId, Integer documentNo) {
        CtlDocument ctl = new CtlDocument();
        ctl.setId(new CtlDocumentPK(module, moduleId, documentNo));
        ctl.setStatus("A");
        entityManager.persist(ctl);
        entityManager.flush();
        return ctl;
    }

    // ========================================================================
    // Bean Wiring
    // ========================================================================

    @Nested
    @DisplayName("Bean Wiring")
    class BeanWiring {

        @Test
        @DisplayName("should autowire InboxResultsDao bean")
        void shouldAutowireBean() {
            // Then
            assertThat(inboxResultsDao).isNotNull();
            assertThat(inboxResultsDao).isInstanceOf(InboxResultsDaoImpl.class);
        }
    }

    // ========================================================================
    // isSentToProvider
    // ========================================================================

    @Nested
    @DisplayName("isSentToProvider")
    @Tag("read")
    class IsSentToProvider {

        @Test
        @DisplayName("should return true when document is sent to provider")
        void shouldReturnTrue_whenDocSentToProvider() {
            // Given
            createProviderLabRouting(PROVIDER_NO, 100, "DOC", "N");

            // When
            boolean result = inboxResultsDao.isSentToProvider("100", PROVIDER_NO);

            // Then
            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("should return false when document is not sent to provider")
        void shouldReturnFalse_whenDocNotSentToProvider() {
            // When
            boolean result = inboxResultsDao.isSentToProvider("99999", PROVIDER_NO);

            // Then
            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should return false when docNo is null")
        void shouldReturnFalse_whenDocNoIsNull() {
            // When
            boolean result = inboxResultsDao.isSentToProvider(null, PROVIDER_NO);

            // Then
            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should return false when providerNo is null")
        void shouldReturnFalse_whenProviderNoIsNull() {
            // When
            boolean result = inboxResultsDao.isSentToProvider("100", null);

            // Then
            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should only match DOC lab_type entries")
        void shouldOnlyMatchDocLabType() {
            // Given — entry with HL7 lab_type
            createProviderLabRouting(PROVIDER_NO, 200, "HL7", "N");

            // When
            boolean result = inboxResultsDao.isSentToProvider("200", PROVIDER_NO);

            // Then — HL7 entries should not match (query filters lab_type='DOC')
            assertThat(result).isFalse();
        }
    }

    // ========================================================================
    // populateHL7ResultsData
    // ========================================================================

    @Nested
    @DisplayName("populateHL7ResultsData")
    @Tag("read")
    class PopulateHL7ResultsData {

        @Test
        @DisplayName("should return empty list when no matching labs")
        @SuppressWarnings("unchecked")
        void shouldReturnEmpty_whenNoMatchingLabs() {
            // When
            ArrayList result = inboxResultsDao.populateHL7ResultsData("99999", "1", false);

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should return empty list when demographic has no lab routing")
        @SuppressWarnings("unchecked")
        void shouldReturnEmpty_whenNoLabRouting() {
            // Given — demographic exists but no patientLabRouting entries
            // When
            ArrayList result = inboxResultsDao.populateHL7ResultsData(String.valueOf(demoId), "1", false);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // populateDocumentResultsData — simplest overload (non-paged)
    // ========================================================================

    @Nested
    @DisplayName("populateDocumentResultsData (simple)")
    @Tag("read")
    class PopulateDocumentResultsDataSimple {

        @Test
        @DisplayName("should return empty list when no documents exist")
        @SuppressWarnings("unchecked")
        void shouldReturnEmpty_whenNoDocuments() {
            // When
            ArrayList result = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, String.valueOf(demoId), "", "", "", "");

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should return empty list for provider with no routed documents")
        @SuppressWarnings("unchecked")
        void shouldReturnEmpty_forProviderWithNoRoutedDocs() {
            // Given — document exists but no providerLabRouting to this provider
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", demoId, doc.getDocumentNo());

            // When
            ArrayList result = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, String.valueOf(demoId), "", "", "", "");

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // populateDocumentResultsData — patient-name search without a HIN
    // ========================================================================

    /**
     * A blank HIN filter must not drop a patient whose {@code hin} is NULL, and a non-blank one
     * must still exclude them. Both the separate-documents path ({@code mixLabsAndDocs=false})
     * and the mixed inbox path ({@code true}) build the HIN predicate, so each is its own test.
     */
    @Nested
    @DisplayName("populateDocumentResultsData (name search, patient without HIN)")
    @Tag("read")
    @Tag("search")
    class PopulateDocumentResultsDataWithoutHin {

        @Test
        @DisplayName("should include a patient without a HIN when documents are listed separately")
        void shouldFindDocumentForPatientWithoutHin_whenNotMixingLabsAndDocs() {
            assertNameSearchMatchesPatientWithoutHin(false);
        }

        @Test
        @DisplayName("should include a patient without a HIN when labs and documents are mixed")
        void shouldFindDocumentForPatientWithoutHin_whenMixingLabsAndDocs() {
            assertNameSearchMatchesPatientWithoutHin(true);
        }

        private void assertNameSearchMatchesPatientWithoutHin(boolean mixLabsAndDocs) {
            Demographic patient = entityManager.find(Demographic.class, demoId);
            patient.setHin(null);
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", demoId, doc.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "N");
            entityManager.flush();

            ArrayList<LabResultData> matches = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, null, "Test", "Patient", "", "N",
                    false, null, null, mixLabsAndDocs, null);
            assertThat(matches).extracting(result -> result.segmentID)
                    .containsExactly(doc.getDocumentNo().toString());

            assertThat(inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, null, "Test", "Patient", "other-hin", "N",
                    false, null, null, mixLabsAndDocs, null)).isEmpty();
        }
    }

    // ========================================================================
    // populateDocumentResultsData — full overload with demographicNo
    // ========================================================================

    @Nested
    @DisplayName("populateDocumentResultsData (full, !mixLabsAndDocs)")
    @Tag("read")
    class PopulateDocumentResultsDataFull {

        @Test
        @DisplayName("should return documents for specific demographic when routing exists")
        @SuppressWarnings("unchecked")
        void shouldReturnDocuments_forDemographicWithRouting() {
            // Given
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", demoId, doc.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "N");

            // When — !mixLabsAndDocs, specific demographicNo
            ArrayList<LabResultData> result = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, String.valueOf(demoId), "", "", "", "",
                    false, null, null, false, null);

            // Then
            assertThat(result).hasSize(1);
            LabResultData lrd = result.get(0);
            assertThat(lrd.labType).isEqualTo(LabResultData.DOCUMENT);
            assertThat(lrd.segmentID).isEqualTo(String.valueOf(doc.getDocumentNo()));
        }

        @Test
        @DisplayName("should leave a deleted document out without reporting an incomplete page")
        void shouldSkipDeletedDocument_withoutReportingIncompletePage() {
            // Given: a document still routed, unread, to the provider, and one deleted afterwards;
            // deleting keeps the routing so that the document can be restored.
            Document kept = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", demoId, kept.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, kept.getDocumentNo(), "DOC", "N");
            Document deleted = createDocument("lab", PROVIDER_NO, 'D');
            createCtlDocument("demographic", demoId, deleted.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, deleted.getDocumentNo(), "DOC", "N");

            // When
            InboxDocumentResults result = inboxResultsDao.readDocumentResults(
                    PROVIDER_NO, String.valueOf(demoId), "", "", "", "N",
                    false, null, null, false, null, null, null, null);

            // Then
            assertThat(result.items()).extracting(row -> row.segmentID)
                    .containsExactly(String.valueOf(kept.getDocumentNo()));
            assertThat(result.omittedRows()).isZero();
        }

        /**
         * CodeRabbit on #7019: deleted documents were dropped after LIMIT, so a page that held only deleted
         * documents came back empty and the Inbox stopped paging before the active documents after it. Each query
         * shape now leaves them out before LIMIT: with one document per page, page 0 is the active one.
         */
        @ParameterizedTest(name = "mixLabsAndDocs={0}, onePatient={1}")
        @CsvSource({"false, true", "true, true", "false, false", "true, false"})
        @DisplayName("should page past deleted documents to the active one")
        void shouldPagePastDeletedDocuments_toTheActiveOne(boolean mixLabsAndDocs, boolean onePatient) {
            // Given: an active document, then a deleted one that sorts first (same dates, higher number).
            Document kept = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", demoId, kept.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, kept.getDocumentNo(), "DOC", "N");
            Document deleted = createDocument("lab", PROVIDER_NO, 'D');
            createCtlDocument("demographic", demoId, deleted.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, deleted.getDocumentNo(), "DOC", "N");
            assertThat(deleted.getDocumentNo()).isGreaterThan(kept.getDocumentNo());

            // When
            InboxDocumentResults page0 = inboxResultsDao.readDocumentResults(
                    PROVIDER_NO, onePatient ? String.valueOf(demoId) : null, "", "", "", "N",
                    true, 0, 1, mixLabsAndDocs, null, null, null, null);

            // Then
            assertThat(page0.items()).extracting(row -> row.segmentID)
                    .containsExactly(String.valueOf(kept.getDocumentNo()));
            assertThat(page0.omittedRows()).isZero();
        }

        @Test
        @DisplayName("should return documents filtered by status")
        @SuppressWarnings("unchecked")
        void shouldReturnDocuments_filteredByStatus() {
            // Given
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", demoId, doc.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "N");

            // When — filter by status "N"
            ArrayList<LabResultData> result = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, String.valueOf(demoId), "", "", "", "N",
                    false, null, null, false, null);

            // Then
            assertThat(result).hasSize(1);
        }

        @Test
        @DisplayName("should return empty when status doesn't match")
        @SuppressWarnings("unchecked")
        void shouldReturnEmpty_whenStatusDoesntMatch() {
            // Given
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", demoId, doc.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "N");

            // When — filter by status "A" (but routing has "N")
            ArrayList<LabResultData> result = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, String.valueOf(demoId), "", "", "", "A",
                    false, null, null, false, null);

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should return empty when provider doesn't match")
        @SuppressWarnings("unchecked")
        void shouldReturnEmpty_whenProviderDoesntMatch() {
            // Given
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", demoId, doc.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "N");

            // When — different provider
            ArrayList<LabResultData> result = inboxResultsDao.populateDocumentResultsData(
                    "OTHER", String.valueOf(demoId), "", "", "", "",
                    false, null, null, false, null);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // populateDocumentResultsData — unmatched demographics (demoNo="0")
    // ========================================================================

    @Nested
    @DisplayName("populateDocumentResultsData (unmatched, demographicNo=0)")
    @Tag("read")
    class PopulateDocumentResultsDataUnmatched {

        @Test
        @DisplayName("should return unmatched documents when demographicNo is 0")
        @SuppressWarnings("unchecked")
        void shouldReturnUnmatchedDocs_whenDemoNoIsZero() {
            // Given — document linked to moduleId=-1 (unmatched)
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", -1, doc.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "N");

            // When — demographicNo="0" triggers unmatched documents path
            ArrayList<LabResultData> result = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, "0", "", "", "", "",
                    false, null, null, false, null);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).labType).isEqualTo(LabResultData.DOCUMENT);
        }

        @Test
        @DisplayName("should return empty when no unmatched documents")
        @SuppressWarnings("unchecked")
        void shouldReturnEmpty_whenNoUnmatchedDocs() {
            // Given — no documents at all

            // When
            ArrayList<LabResultData> result = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, "0", "", "", "", "",
                    false, null, null, false, null);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // populateDocumentResultsData — date filtering
    // ========================================================================

    @Nested
    @DisplayName("populateDocumentResultsData (date filtering)")
    @Tag("read")
    @Tag("filter")
    class PopulateDocumentResultsDataDateFiltering {

        @Test
        @DisplayName("should filter documents by start and end dates")
        @SuppressWarnings("unchecked")
        void shouldFilterDocuments_byDateRange() {
            // Given
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", demoId, doc.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "N");

            Calendar cal = Calendar.getInstance();
            cal.set(2026, Calendar.MARCH, 1, 0, 0, 0);
            Date startDate = cal.getTime();
            cal.set(2026, Calendar.MARCH, 31, 23, 59, 59);
            Date endDate = cal.getTime();

            // When — with date range that includes the document
            ArrayList<LabResultData> result = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, String.valueOf(demoId), "", "", "", "",
                    false, null, null, false, null, startDate, endDate);

            // Then
            assertThat(result).hasSize(1);
        }

        @Test
        @DisplayName("should preserve time boundaries when filtering by received date")
        void shouldFilterDocumentsByTime_whenReceivedDatePreferenceIsSelected() {
            entityManager.persist(new SystemPreferences("inboxDateSearchType", "receivedCreated"));
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", demoId, doc.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "N");
            Date before = new Date(today.getTime() - 1000);
            Date after = new Date(today.getTime() + 1000);

            ArrayList<LabResultData> results = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, String.valueOf(demoId), "", "", "", "",
                    false, null, null, false, null, before, after);
            assertThat(results).hasSize(1);
            assertThat(results.get(0).getDateObj().getTime()).isEqualTo(today.getTime());
            assertThat(results.get(0).dateTime).isEqualTo("2026-03-04 12:00:00");
            assertThat(inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, String.valueOf(demoId), "", "", "", "",
                    false, null, null, false, null, after, new Date(after.getTime() + 1000))).isEmpty();
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
        void shouldKeepDocumentInInbox_whenObservationDateIsMissing(boolean updateDateAlsoMissing) {
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", demoId, doc.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "N");
            // Model @PreUpdate correctly stamps ordinary edits with the current time.
            // Seed historical/missing dates directly, then discard the cached entity.
            var seedDates = entityManager.createNativeQuery("UPDATE document SET observationdate=NULL, updatedatetime="
                    + (updateDateAlsoMissing ? "NULL" : ":updated") + " WHERE document_no=:id");
            seedDates.setParameter("id", doc.getDocumentNo());
            if (!updateDateAlsoMissing) seedDates.setParameter("updated", new java.sql.Timestamp(today.getTime()));
            seedDates.executeUpdate();
            entityManager.clear();

            ArrayList<LabResultData> results = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, String.valueOf(demoId), "", "", "", "",
                    false, null, null, false, null);

            assertThat(results).hasSize(1);
            assertThat(results.get(0).segmentID).isEqualTo(doc.getDocumentNo().toString());
            assertThat(results.get(0).getDateObj().getTime()).isEqualTo(today.getTime());
            assertThat(results.get(0).dateTime).isEqualTo(updateDateAlsoMissing
                    ? "2026-03-04 12:00:00" : "2026-03-04");
        }

        @Test
        @DisplayName("should return empty when documents are outside date range")
        @SuppressWarnings("unchecked")
        void shouldReturnEmpty_whenOutsideDateRange() {
            // Given
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", demoId, doc.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "N");

            Calendar cal = Calendar.getInstance();
            cal.set(2025, Calendar.JANUARY, 1, 0, 0, 0);
            Date startDate = cal.getTime();
            cal.set(2025, Calendar.JANUARY, 31, 23, 59, 59);
            Date endDate = cal.getTime();

            // When — date range before document creation
            ArrayList<LabResultData> result = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, String.valueOf(demoId), "", "", "", "",
                    false, null, null, false, null, startDate, endDate);

            // Then
            assertThat(result).isEmpty();
        }
    }

    /**
     * The Inbox Hub's Acknowledged toggle lists what was acknowledged today, bounded by WHEN the
     * routing row was acknowledged rather than by the document's own dates: a document scanned or
     * observed long ago and acknowledged today must still be listed, and one acknowledged last year
     * must not drag the provider's whole history into the list. Every query shape the toggle can
     * combine with (patient, unmatched, name search) takes the bound.
     */
    @Nested
    @DisplayName("populateDocumentResultsData (acknowledged-since bound)")
    @Tag("read")
    @Tag("filter")
    class PopulateDocumentResultsDataAcknowledgedSince {

        private final Date startOfToday = java.sql.Timestamp.valueOf("2026-10-15 00:00:00");

        private int routeAcknowledgedDocument(int moduleId, String acknowledgedAt) {
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", moduleId, doc.getDocumentNo());
            ProviderLabRoutingModel routing = createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "A");
            routing.setTimestamp(java.sql.Timestamp.valueOf(acknowledgedAt));
            entityManager.flush();
            return doc.getDocumentNo();
        }

        /**
         * Shapes: the provider's whole list of patient documents, and of unmatched ones (the
         * separate-documents listing reads those in a second subquery); one patient; a name
         * search; the unmatched view. The bound is inclusive: a document acknowledged exactly at
         * the start of the day is listed, one acknowledged a second earlier is not.
         */
        @ParameterizedTest(name = "{0}, mixLabsAndDocs={1}")
        @CsvSource({"provider,true", "provider,false", "providerUnmatched,true", "providerUnmatched,false",
                "patient,true", "patient,false", "nameSearch,true", "nameSearch,false", "unmatched,true", "unmatched,false"})
        @DisplayName("should list only documents acknowledged since the bound, whatever their own dates")
        void shouldListOnlyDocumentsAcknowledgedSinceBound_inEveryInboxQueryShape(String shape, boolean mixLabsAndDocs) {
            int moduleId = "unmatched".equals(shape) || "providerUnmatched".equals(shape) ? -1 : demoId;
            // The documents' own observation and content dates are 2026-03-04: only the
            // acknowledgement time tells them apart.
            int acknowledgedThisMorning = routeAcknowledgedDocument(moduleId, "2026-10-15 09:12:00");
            int acknowledgedAtMidnight = routeAcknowledgedDocument(moduleId, "2026-10-15 00:00:00");
            int acknowledgedLastNight = routeAcknowledgedDocument(moduleId, "2026-10-14 23:59:59");
            int acknowledgedLastYear = routeAcknowledgedDocument(moduleId, "2025-01-10 16:40:00");
            String demographicNo = "patient".equals(shape) ? String.valueOf(demoId) : "unmatched".equals(shape) ? "0" : null;
            String lastName = "nameSearch".equals(shape) ? "Patient" : "";

            List<LabResultData> unbounded = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, demographicNo, "", lastName, "", "A",
                    false, null, null, mixLabsAndDocs, null, null, null, null);
            List<LabResultData> bounded = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, demographicNo, "", lastName, "", "A",
                    false, null, null, mixLabsAndDocs, null, null, null, startOfToday);

            assertThat(unbounded).as("every document is acknowledged, so an unbounded search lists them all")
                    .extracting(result -> result.segmentID)
                    .containsExactlyInAnyOrder(String.valueOf(acknowledgedThisMorning), String.valueOf(acknowledgedAtMidnight),
                            String.valueOf(acknowledgedLastNight), String.valueOf(acknowledgedLastYear));
            assertThat(bounded).extracting(result -> result.segmentID)
                    .containsExactlyInAnyOrder(String.valueOf(acknowledgedThisMorning), String.valueOf(acknowledgedAtMidnight));
        }
    }

    /**
     * Every Inbox view shows a document's type in its Discipline column, as clinicians sort by it
     * (#5685). The row carries the type as its discipline and the saved description
     * ({@code document.docdesc}) as its description. Before, the column showed the type in six of
     * the query shapes and the description in the other two, depending only on which view was
     * open, and the discipline was the routing marker "DOC". A document with no type was worse:
     * mapping the null type threw, and the catch-all ended the page there, dropping that row and
     * every row after it.
     */
    @Nested
    @DisplayName("populateDocumentResultsData document type and description")
    @Tag("read")
    class PopulateDocumentResultsDataDescription {

        private int routeDocument(int moduleId, String doctype, String docdesc) {
            Document doc = createDocument(doctype, docdesc, PROVIDER_NO, 'A');
            createCtlDocument("demographic", moduleId, doc.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "N");
            entityManager.flush();
            return doc.getDocumentNo();
        }

        /**
         * The same ten shapes as the acknowledged-since bound: the provider's whole list of
         * patient documents and of unmatched ones, one patient, a name search and the unmatched
         * view, each with labs and documents mixed and separate. Together they reach every query
         * the method builds. Empty and whitespace-only types and descriptions are returned as
         * none and must not truncate the list. Nonblank text, including surrounding spaces and
         * literal markup, must be returned unchanged.
         */
        @ParameterizedTest(name = "{0}, mixLabsAndDocs={1}")
        @CsvSource({"provider,true", "provider,false", "providerUnmatched,true", "providerUnmatched,false",
                "patient,true", "patient,false", "nameSearch,true", "nameSearch,false", "unmatched,true", "unmatched,false"})
        @DisplayName("should list each document with its type as discipline and its saved description")
        void shouldListDocumentTypeAndSavedDescription_inEveryInboxQueryShape(String shape, boolean mixLabsAndDocs) {
            int moduleId = "unmatched".equals(shape) || "providerUnmatched".equals(shape) ? -1 : demoId;
            int described = routeDocument(moduleId, "lab", "FAKE CT head report");
            int untyped = routeDocument(moduleId, null, "FAKE referral letter");
            int undescribed = routeDocument(moduleId, "consult", "");
            int whitespaceDescription = routeDocument(moduleId, "consult", " \t ");
            int literalDescription = routeDocument(moduleId, "consult", "  FAKE <report> & follow-up  ");
            int blankType = routeDocument(moduleId, " \t ", "FAKE discharge note");
            String demographicNo = "patient".equals(shape) ? String.valueOf(demoId) : "unmatched".equals(shape) ? "0" : null;
            String lastName = "nameSearch".equals(shape) ? "Patient" : "";

            List<LabResultData> result = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, demographicNo, "", lastName, "", "N",
                    false, null, null, mixLabsAndDocs, null, null, null, null);

            assertThat(result).extracting(row -> row.segmentID, row -> row.discipline, row -> row.description)
                    .containsExactlyInAnyOrder(
                            tuple(String.valueOf(described), "lab", "FAKE CT head report"),
                            tuple(String.valueOf(untyped), null, "FAKE referral letter"),
                            tuple(String.valueOf(undescribed), "consult", null),
                            tuple(String.valueOf(whitespaceDescription), "consult", null),
                            tuple(String.valueOf(literalDescription), "consult", "  FAKE <report> & follow-up  "),
                            tuple(String.valueOf(blankType), null, "FAKE discharge note"));
            assertThat(result).allSatisfy(row -> assertThat(row.isDocument()).isTrue());
        }
    }

    /**
     * The Inbox patient search matched a document through {@code d.hin LIKE :patientHealthNumber},
     * which a NULL HIN never satisfies, so a patient without a health card number disappeared from
     * every name search.
     */
    @Nested
    @DisplayName("populateDocumentResultsData patient search with a missing health card number")
    @Tag("search")
    class PopulateDocumentResultsDataNullHin {

        private Integer createPatientWithoutHin(String lastName) {
            Demographic demo = new Demographic();
            demo.setPrefName("");
            demo.setFirstName("Nohin");
            demo.setLastName(lastName);
            demo.setHin(null);
            demo.setSex("F");
            demo.setProviderNo(PROVIDER_NO);
            demo.setPatientStatus("AC");
            demo.setPatientStatusDate(today);
            demo.setDateJoined(today);
            hibernateTemplate.save(demo);
            hibernateTemplate.flush();
            return demo.getDemographicNo();
        }

        @ParameterizedTest(name = "mixLabsAndDocs={0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("should find a routed document by name when the patient has no HIN")
        @SuppressWarnings("unchecked")
        void shouldFindDocument_whenPatientHinIsNull(boolean mixLabsAndDocs) {
            Integer patient = createPatientWithoutHin("Nullhindoc");
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", patient, doc.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "N");

            ArrayList<LabResultData> result = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, "", "", "Nullhindoc", "", "N",
                    false, null, null, mixLabsAndDocs, null);

            assertThat(result).extracting(lrd -> lrd.segmentID)
                    .containsExactly(String.valueOf(doc.getDocumentNo()));
        }

        @ParameterizedTest(name = "mixLabsAndDocs={0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("should not match a patient without a HIN when a health number is searched")
        @SuppressWarnings("unchecked")
        void shouldExcludeNullHinPatient_whenHealthNumberIsSearched(boolean mixLabsAndDocs) {
            Integer patient = createPatientWithoutHin("Nullhinexcluded");
            Document doc = createDocument("lab", PROVIDER_NO, 'A');
            createCtlDocument("demographic", patient, doc.getDocumentNo());
            createProviderLabRouting(PROVIDER_NO, doc.getDocumentNo(), "DOC", "N");

            ArrayList<LabResultData> result = inboxResultsDao.populateDocumentResultsData(
                    PROVIDER_NO, "", "", "Nullhinexcluded", "12345", "N",
                    false, null, null, mixLabsAndDocs, null);

            assertThat(result).isEmpty();
        }
    }
}
