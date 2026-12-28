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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import java.sql.Timestamp;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * H2 integration tests for {@link InboxDocumentResultsDao} ({@code inboxResultsDao}).
 *
 * @since 2026-12-19
 */
@DisplayName("InboxDocumentResultsDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("lab")
@Transactional
class InboxDocumentResultsDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private InboxResultsDao inboxResultsDao;

    @Autowired
    private SystemPreferencesDao systemPreferencesDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    void shouldResolveByBeanNameAndHandleAllDocumentInboxModesAndSqlDateHydration_whenQueried() {
        assertThat(SpringUtils.getBean("inboxResultsDao")).isInstanceOf(InboxDocumentResultsDao.class);

        String provider = "720001";
        Demographic noHinPatient = createPatient(provider, "FAKE-First", "FAKE-NoHinDoc", null);

        // Matched active document with sql.Date observationdate and updatedatetime
        Document matchedDoc = persistDoc(
                "Consult Report", "consult", 'A', true,
                java.sql.Date.valueOf("2026-11-10"),
                Timestamp.valueOf("2026-11-12 09:30:00"),
                Timestamp.valueOf("2026-11-11 14:00:00"));
        entityManager.persist(createCtlDocument("demographic", noHinPatient.getDemographicNo(), matchedDoc.getDocumentNo(), "A"));
        // Also persist a non-demographic ctl_document row to prove ON-clause isolation
        entityManager.persist(createCtlDocument("provider", 720001, matchedDoc.getDocumentNo(), "A"));
        entityManager.persist(new ProviderLabRoutingModel(provider, matchedDoc.getDocumentNo(), "A", "",
                Timestamp.valueOf("2026-11-15 08:00:00"), "DOC"));

        // Unmatched active document (module_id = -1)
        Document unmatchedDoc = persistDoc(
                "   ", "   ", 'A', false,
                java.sql.Date.valueOf("2026-11-05"),
                Timestamp.valueOf("2026-11-06 10:00:00"),
                Timestamp.valueOf("2026-11-05 11:00:00"));
        entityManager.persist(createCtlDocument("demographic", -1, unmatchedDoc.getDocumentNo(), "A"));
        entityManager.persist(new ProviderLabRoutingModel(provider, unmatchedDoc.getDocumentNo(), "N", "",
                Timestamp.valueOf("2026-11-06 10:00:00"), "DOC"));

        // Soft-deleted document (must be filtered pre-LIMIT without counting as omitted)
        Document deletedDoc = persistDoc(
                "Deleted Doc", "lab", 'D', false,
                java.sql.Date.valueOf("2026-11-20"),
                Timestamp.valueOf("2026-11-20 12:00:00"),
                Timestamp.valueOf("2026-11-20 12:00:00"));
        entityManager.persist(createCtlDocument("demographic", -1, deletedDoc.getDocumentNo(), "A"));
        entityManager.persist(new ProviderLabRoutingModel(provider, deletedDoc.getDocumentNo(), "N", "",
                Timestamp.valueOf("2026-11-20 12:00:00"), "DOC"));

        // Removed 'X' routing row (must be excluded when status is blank)
        Document removedRouteDoc = persistDoc(
                "Removed Route Doc", "lab", 'A', false,
                java.sql.Date.valueOf("2026-11-18"),
                Timestamp.valueOf("2026-11-18 12:00:00"),
                Timestamp.valueOf("2026-11-18 12:00:00"));
        entityManager.persist(createCtlDocument("demographic", -1, removedRouteDoc.getDocumentNo(), "A"));
        entityManager.persist(new ProviderLabRoutingModel(provider, removedRouteDoc.getDocumentNo(), "X", "",
                Timestamp.valueOf("2026-11-18 12:00:00"), "DOC"));

        // Flush and clear so Hibernate 7 hydrates java.sql.Date from H2 rather than L1 cache.
        entityManager.flush();
        entityManager.clear();

        // 1. Clinic/provider-wide with blank status excludes 'X' and 'D', returns matched + unmatched
        InboxDocumentResults all = inboxResultsDao.readDocumentResults(
                provider, null, "", "", "", "", true, 0, 10, true, null, null, null, null);
        assertThat(all.omittedRows()).isZero();
        assertThat(all.items())
                .extracting(LabResultData::getSegmentID)
                .containsExactly(String.valueOf(matchedDoc.getDocumentNo()), String.valueOf(unmatchedDoc.getDocumentNo()));

        LabResultData hydratedMatched = all.items().get(0);
        assertThat(hydratedMatched.labType).isEqualTo(LabResultData.DOCUMENT);
        assertThat(hydratedMatched.isMatchedToPatient).isTrue();
        assertThat(hydratedMatched.patientName).isEqualTo("FAKE-NoHinDoc, FAKE-First");
        assertThat(hydratedMatched.discipline).isEqualTo("consult");
        assertThat(hydratedMatched.description).isEqualTo("Consult Report");
        assertThat(hydratedMatched.dateTime).isEqualTo("2026-11-10");
        assertThat(hydratedMatched.lastUpdateDate).isEqualTo("2026-11-11");
        assertThat(hydratedMatched.abn).isTrue();
        assertThat(hydratedMatched.resultStatus).isEqualTo("A");
        assertThat(hydratedMatched.acknowledgedStatus).isEqualTo("A");

        LabResultData hydratedUnmatched = all.items().get(1);
        assertThat(hydratedUnmatched.isMatchedToPatient).isFalse();
        assertThat(hydratedUnmatched.patientName).isEqualTo("Not, Assigned");
        assertThat(hydratedUnmatched.discipline).isNull();
        assertThat(hydratedUnmatched.description).isNull();
        assertThat(hydratedUnmatched.acknowledgedStatus).isEqualTo("N");

        // 2. Unmatched mode ("0") MUST set acknowledgedStatus = "U"
        List<LabResultData> unmatchedOnly = inboxResultsDao.populateDocumentResultsData(
                provider, "0", "", "", "", "", false, 0, 10, false, null, null, null, null);
        assertThat(unmatchedOnly).extracting(LabResultData::getSegmentID)
                .containsExactly(String.valueOf(unmatchedDoc.getDocumentNo()));
        assertThat(unmatchedOnly.get(0).acknowledgedStatus).isEqualTo("U");

        // 3. Single patient mode & invalid demographic string short-circuit
        List<LabResultData> patientOnly = inboxResultsDao.populateDocumentResultsData(
                "-1", String.valueOf(noHinPatient.getDemographicNo()), "", "", "", "", false, 0, 10, false, null, null, null, null);
        assertThat(patientOnly).extracting(LabResultData::getSegmentID)
                .containsExactly(String.valueOf(matchedDoc.getDocumentNo()));
        assertThat(patientOnly.get(0).acknowledgedStatus).isEqualTo("U");

        assertThat(inboxResultsDao.readDocumentResults(
                provider, "invalid-demo", "", "", "", "", false, 0, 10, false, null, null, null, null).items())
                .isEmpty();
        assertThat(inboxResultsDao.readDocumentResults(
                provider, "-99", "", "", "", "", false, 0, 10, false, null, null, null, null).items())
                .isEmpty();

        // 4. Patient name search with NULL HIN included when HIN search is blank
        List<LabResultData> nameSearch = inboxResultsDao.populateDocumentResultsData(
                provider, null, "", "FAKE-NoHinDoc", "", "", false, 0, 10, false, null, null, null, null);
        assertThat(nameSearch).extracting(LabResultData::getSegmentID)
                .containsExactly(String.valueOf(matchedDoc.getDocumentNo()));

        // 5. acknowledgedSince filters on routing timestamp
        List<LabResultData> ackSince = inboxResultsDao.populateDocumentResultsData(
                provider, null, "", "", "", "", false, 0, 10, false, null, null, null,
                Timestamp.valueOf("2026-11-14 00:00:00"));
        assertThat(ackSince).extracting(LabResultData::getSegmentID)
                .containsExactly(String.valueOf(matchedDoc.getDocumentNo()));

        // 6. receivedCreated date mode uses contentdatetime formatted as yyyy-MM-dd HH:mm:ss
        searchByDateReceived();

        List<LabResultData> receivedMode = inboxResultsDao.populateDocumentResultsData(
                provider, String.valueOf(noHinPatient.getDemographicNo()), "", "", "", "", false, 0, 10, false, null, null, null, null);
        assertThat(receivedMode).hasSize(1);
        assertThat(receivedMode.get(0).dateTime).isEqualTo("2026-11-12 09:30:00");
    }

    @ParameterizedTest
    @ValueSource(ints = {-2, -1, 0, 1, 2})
    void shouldMatchTheDocumentEntity_whenAbnormalFlagIsALegacyInteger(int flag) {
        String provider = "720001";
        Timestamp date = Timestamp.valueOf("2026-11-06 10:00:00");
        Document doc = persistDoc("Consult Report", "consult", 'A', false, date, date, date);
        int id = doc.getDocumentNo();
        entityManager.createNativeQuery("UPDATE document SET abnormal = :flag WHERE document_no = :id")
                .setParameter("flag", flag).setParameter("id", id).executeUpdate();
        entityManager.persist(createCtlDocument("demographic", -1, id, "A"));
        entityManager.persist(new ProviderLabRoutingModel(provider, id, "N", "", date, "DOC"));
        entityManager.flush();
        entityManager.clear();

        boolean expected = entityManager.find(Document.class, id).isAbnormal();
        InboxDocumentResults results = inboxResultsDao.readDocumentResults(
                provider, null, "", "", "", "", true, 0, 10, true, null, null, null, null);
        assertThat(results.items()).singleElement().satisfies(item -> {
            assertThat(item.abn).isEqualTo(expected);
            assertThat(item.resultStatus).isEqualTo(expected ? "A" : "N");
        });
    }

    @Test
    void shouldListASharedDocument_forEachOfItsPatients() {
        String provider = "720003";
        Demographic first = createPatient(provider, "FAKE-Anna", "FAKE-Alpha", "9000000001");
        Demographic second = createPatient(provider, "FAKE-Bert", "FAKE-Beta", null);
        Document shared = routedDoc(provider, "2026-11-10");
        entityManager.persist(createCtlDocument("demographic", first.getDemographicNo(), shared.getDocumentNo(), "A"));
        entityManager.persist(createCtlDocument("demographic", second.getDemographicNo(), shared.getDocumentNo(), "A"));
        Document own = routedDoc(provider, "2026-11-09");
        entityManager.persist(createCtlDocument("demographic", first.getDemographicNo(), own.getDocumentNo(), "A"));
        Document unmatched = routedDoc(provider, "2026-11-08");
        entityManager.persist(createCtlDocument("demographic", -1, unmatched.getDocumentNo(), "A"));
        entityManager.flush();
        entityManager.clear();

        String alpha = shared.getDocumentNo() + " FAKE-Alpha, FAKE-Anna";
        String beta = shared.getDocumentNo() + " FAKE-Beta, FAKE-Bert";
        String alphaOnly = own.getDocumentNo() + " FAKE-Alpha, FAKE-Anna";
        String nobody = unmatched.getDocumentNo() + " Not, Assigned";
        String firstNo = String.valueOf(first.getDemographicNo());
        String secondNo = String.valueOf(second.getDemographicNo());

        assertThat(inbox(provider, firstNo, "", "", "")).containsExactly(alpha, alphaOnly);
        assertThat(inbox(provider, secondNo, "", "", "")).containsExactly(beta);
        assertThat(inbox(provider, null, "", "fake-alpha", "")).containsExactly(alpha, alphaOnly);
        assertThat(inbox(provider, null, "anna", "", "")).containsExactly(alpha, alphaOnly);
        assertThat(inbox(provider, null, "", "", "9000000001")).containsExactly(alpha, alphaOnly);
        assertThat(inbox(provider, null, "", "fake-beta", "")).containsExactly(beta);
        // One row for a document, whichever of its patients match, so that a page holds as many as asked for.
        assertThat(inbox(provider, null, "", "fake-", "")).containsExactly(beta, alphaOnly);
        assertThat(inbox(provider, null, "", "", "")).containsExactly(beta, alphaOnly, nobody);
        assertThat(inbox(provider, "0", "", "", "")).containsExactly(nobody);
        assertThat(inboxResultsDao.readDocumentResults(provider, null, "", "fake-", "", "N", true, 1, 1, false,
                null, null, null, null).items())
                .extracting(LabResultData::getSegmentID).containsExactly(String.valueOf(own.getDocumentNo()));
    }

    /** The Inbox Hub passes the midnight that starts the last day, the classic inbox the end of that day. */
    @ParameterizedTest
    @ValueSource(strings = {"2026-11-10 00:00:00", "2026-11-10 23:59:59.999"})
    void shouldIncludeTheWholeLastDay_inBothDateModes(String end) {
        String provider = "720004";
        Document firstMinute = routedDoc(provider, "2026-11-10", "2026-11-10 00:00:00");
        Document evening = routedDoc(provider, "2026-11-10", "2026-11-10 23:59:59");
        Document nextDay = routedDoc(provider, "2026-11-11", "2026-11-11 00:00:00");
        Document dayBefore = routedDoc(provider, "2026-11-09", "2026-11-09 23:59:59");
        entityManager.flush();
        entityManager.clear();
        Date start = Timestamp.valueOf("2026-11-10 00:00:00");

        assertThat(documentsBetween(provider, start, Timestamp.valueOf(end)))
                .containsExactlyInAnyOrder(firstMinute.getDocumentNo(), evening.getDocumentNo());

        searchByDateReceived();

        assertThat(documentsBetween(provider, start, Timestamp.valueOf(end)))
                .containsExactly(evening.getDocumentNo(), firstMinute.getDocumentNo());
        assertThat(documentsBetween(provider, null, java.sql.Date.valueOf("2026-11-10")))
                .containsExactly(evening.getDocumentNo(), firstMinute.getDocumentNo(), dayBefore.getDocumentNo());
        assertThat(documentsBetween(provider, start, null))
                .containsExactly(nextDay.getDocumentNo(), evening.getDocumentNo(), firstMinute.getDocumentNo());
    }

    private List<Integer> documentsBetween(String provider, Date start, Date end) {
        return inboxResultsDao.readDocumentResults(provider, null, "", "", "", "N", false, 0, 20, false,
                        null, start, end, null).items().stream()
                .map(item -> Integer.valueOf(item.getSegmentID())).toList();
    }

    private List<String> inbox(String provider, String patient, String firstName, String lastName, String hin) {
        return inboxResultsDao.readDocumentResults(provider, patient, firstName, lastName, hin, "N", false, 0, 20, false,
                        null, null, null, null).items().stream()
                .map(item -> item.getSegmentID() + " " + item.patientName).toList();
    }

    private Document routedDoc(String provider, String observed) {
        return routedDoc(provider, observed, observed + " 09:00:00");
    }

    private Document routedDoc(String provider, String observed, String received) {
        Timestamp receivedAt = Timestamp.valueOf(received);
        Document doc = persistDoc("FAKE report", "lab", 'A', false, java.sql.Date.valueOf(observed), receivedAt, receivedAt);
        entityManager.persist(new ProviderLabRoutingModel(provider, doc.getDocumentNo(), "N", "", receivedAt, "DOC"));
        return doc;
    }

    private void searchByDateReceived() {
        systemPreferencesDao.upsertPreference(
                SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType, "receivedCreated");
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void shouldSurfaceOmittedRowAndThrowInPopulate_whenRoutedDocumentIsMissing() {
        String provider = "720002";
        int missingDocNo = 998_765;
        entityManager.persist(createCtlDocument("demographic", -1, missingDocNo, "A"));
        entityManager.persist(new ProviderLabRoutingModel(provider, missingDocNo, "N", "", new Date(), "DOC"));
        entityManager.flush();
        entityManager.clear();

        InboxDocumentResults partial = inboxResultsDao.readDocumentResults(
                provider, "0", "", "", "", "N", false, 0, 10, false, null, null, null, null);
        assertThat(partial.items()).isEmpty();
        assertThat(partial.omittedRows()).isEqualTo(1);

        assertThatThrownBy(() -> inboxResultsDao.populateDocumentResultsData(
                provider, "0", "", "", "", "N", false, 0, 10, false, null, null, null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("inbox items");
    }

    @Test
    void shouldWrapPersistenceExceptionAsIllegalStateException_whenQueryFails() {
        InboxDocumentResultsDao failingDao = new InboxDocumentResultsDao();
        EntityManager failingEm = mock(EntityManager.class);
        when(failingEm.createNativeQuery(anyString())).thenThrow(new PersistenceException("db down"));
        failingDao.entityManager = failingEm;

        assertThatThrownBy(() -> failingDao.readDocumentResults(
                "720001", null, "", "", "", "N", false, 0, 10, false, null, null, null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasCauseInstanceOf(PersistenceException.class);
    }

    @Test
    void shouldDelegateReadDocumentResultsToPopulate_whenMinimalInboxResultsDaoImplemented() {
        LabResultData stubItem = new LabResultData(LabResultData.DOCUMENT);
        stubItem.segmentID = "42";
        InboxResultsDao minimalDao = (providerNo, demographicNo, firstName, lastName, hin, status,
                isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, startDate, endDate, acknowledgedSince) ->
                List.of(stubItem);

        InboxDocumentResults results = minimalDao.readDocumentResults(
                "720001", null, "", "", "", "", false, 0, 10, false, null, null, null, null);
        assertThat(results.omittedRows()).isZero();
        assertThat(results.items()).containsExactly(stubItem);
    }

    private Demographic createPatient(String providerNo, String firstName, String lastName, String hin) {
        Demographic demo = new Demographic();
        demo.setPrefName("");
        demo.setFirstName(firstName);
        demo.setLastName(lastName);
        demo.setHin(hin);
        demo.setSex("F");
        demo.setProviderNo(providerNo);
        demo.setPatientStatus("AC");
        demo.setPatientStatusDate(new Date());
        demo.setDateJoined(new Date());
        hibernateTemplate.save(demo);
        hibernateTemplate.flush();
        return demo;
    }

    private Document persistDoc(
            String desc,
            String docType,
            char status,
            boolean abnormal,
            Date observationDate,
            Date contentDateTime,
            Date updateDateTime) {
        Document doc = new Document();
        doc.setDocdesc(desc);
        doc.setDoctype(docType);
        doc.setDocfilename("fake-inbox.pdf");
        doc.setDoccreator("720001");
        doc.setResponsible("720001");
        doc.setStatus(status);
        doc.setContenttype("application/pdf");
        doc.setPublic1(0);
        doc.setNumberofpages(1);
        doc.setAbnormal(abnormal);
        doc.setObservationdate(observationDate);
        doc.setContentdatetime(contentDateTime);
        doc.setUpdatedatetime(updateDateTime);
        entityManager.persist(doc);
        entityManager.flush();
        if (updateDateTime != null) {
            entityManager.createNativeQuery("UPDATE document SET updatedatetime = :ts WHERE document_no = :id")
                    .setParameter("ts", updateDateTime)
                    .setParameter("id", doc.getDocumentNo())
                    .executeUpdate();
        }
        return doc;
    }

    private static CtlDocument createCtlDocument(String module, int moduleId, int documentNo, String status) {
        CtlDocument ctl = new CtlDocument();
        ctl.setId(new CtlDocumentPK(module, moduleId, documentNo));
        ctl.setStatus(status);
        return ctl;
    }
}
