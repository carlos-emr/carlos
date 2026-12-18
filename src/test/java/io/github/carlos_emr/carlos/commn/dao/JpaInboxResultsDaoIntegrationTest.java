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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room JPA integration tests for {@link JpaInboxResultsDao} ({@code inboxResultsDao}).
 *
 * @since 2026-12-18
 */
@DisplayName("JpaInboxResultsDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Transactional
public class JpaInboxResultsDaoIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    @Qualifier("inboxResultsDao")
    private InboxResultsDao inboxResultsDao;

    @Autowired
    private DocumentDao documentDao;

    @Autowired
    private CtlDocumentDao ctlDocumentDao;

    @Autowired
    private DemographicDao demographicDao;

    @Autowired
    private ProviderLabRoutingDao providerLabRoutingDao;

    @Test
    void shouldIncludeNullHinPatientOnCoalescedSearchAndExcludeDeletedPreLimit() {
        Demographic newborn = new Demographic();
        newborn.setFirstName("Baby");
        newborn.setLastName("NullHin");
        newborn.setHin(null);
        newborn.setSex("F");
        demographicDao.save(newborn);
        entityManager.flush();

        Document activeDoc = createDocument("lab", "Newborn Screen", Date.from(Instant.parse("2026-06-10T00:00:00Z")), 'A', true);
        Document deletedDoc = createDocument("lab", "Deleted Note", Date.from(Instant.parse("2026-06-12T00:00:00Z")), 'D', false);
        Document unmatchedDoc = createDocument(" ", "   ", Date.from(Instant.parse("2026-06-09T00:00:00Z")), 'A', false);

        linkDocument(activeDoc.getDocumentNo(), newborn.getDemographicNo());
        linkDocument(deletedDoc.getDocumentNo(), newborn.getDemographicNo());
        linkDocument(unmatchedDoc.getDocumentNo(), -1);

        Date ackTime = Date.from(Instant.parse("2026-06-15T12:00:00Z"));
        routeDocument("555001", activeDoc.getDocumentNo(), "A", ackTime);
        routeDocument("555001", deletedDoc.getDocumentNo(), "A", ackTime);
        routeDocument("555001", unmatchedDoc.getDocumentNo(), "N", Date.from(Instant.parse("2026-06-01T00:00:00Z")));
        entityManager.flush();

        assertThat(inboxResultsDao.isSentToProvider(String.valueOf(activeDoc.getDocumentNo()), "555001")).isTrue();
        assertThat(inboxResultsDao.isSentToProvider("not-a-number", "555001")).isFalse();
        assertThat(inboxResultsDao.isSentToProvider(null, "555001")).isFalse();

        // Patient search with blank HIN must still find the patient whose HIN is NULL
        InboxDocumentResults searchResults = inboxResultsDao.readDocumentResults(
                "555001", null, "", "NullHin", "", "", true, 0, 1, false, null, null, null, null);
        assertThat(searchResults.omittedRows()).isZero();
        assertThat(searchResults.items()).hasSize(1);
        LabResultData activeItem = searchResults.items().get(0);
        assertThat(activeItem.getSegmentID()).isEqualTo(String.valueOf(activeDoc.getDocumentNo()));
        assertThat(activeItem.isDocument()).isTrue();
        assertThat(activeItem.isMatchedToPatient).isTrue();
        assertThat(activeItem.patientName).isEqualTo("NullHin, Baby");
        assertThat(activeItem.abn).isTrue();
        assertThat(activeItem.resultStatus).isEqualTo("A");
        assertThat(activeItem.discipline).isEqualTo("lab");
        assertThat(activeItem.description).isEqualTo("Newborn Screen");
        assertThat(activeItem.acknowledgedStatus).isEqualTo("A");

        // Unmatched document shape ("0") and null-safe blank discipline/description
        InboxDocumentResults unmatchedResults = inboxResultsDao.readDocumentResults(
                "555001", "0", "", "", "", "N", false, null, null, true, Boolean.FALSE, null, null, null);
        assertThat(unmatchedResults.omittedRows()).isZero();
        assertThat(unmatchedResults.items()).hasSize(1);
        assertThat(unmatchedResults.items().get(0).patientName).isEqualTo("Not, Assigned");
        assertThat(unmatchedResults.items().get(0).discipline).isNull();
        assertThat(unmatchedResults.items().get(0).description).isNull();

        // acknowledgedSince filters on plr.timestamp
        List<LabResultData> recentAck = inboxResultsDao.populateDocumentResultsData(
                "555001", null, "", "", "", "", false, null, null, false, null, null, null,
                Date.from(Instant.parse("2026-06-14T00:00:00Z")));
        assertThat(recentAck)
                .extracting(LabResultData::getSegmentID)
                .containsExactly(String.valueOf(activeDoc.getDocumentNo()));
    }

    @Test
    void shouldCountMissingDocumentRowsAsOmittedAndFailRequireComplete() {
        routeDocument("555002", 998_877, "N", new Date());
        entityManager.flush();

        InboxDocumentResults results = inboxResultsDao.readDocumentResults(
                "555002", null, "", "", "", "N", false, null, null, false, null, null, null, null);
        assertThat(results.items()).isEmpty();
        assertThat(results.omittedRows()).isEqualTo(1);
        assertThatThrownBy(results::requireComplete)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Some inbox items could not be listed");
    }

    @Test
    void shouldWrapPersistenceExceptionAsIllegalStateException() {
        JpaInboxResultsDao brokenDao = new JpaInboxResultsDao();
        EntityManager failingEm = mock(EntityManager.class);
        when(failingEm.createNativeQuery(anyString())).thenThrow(new PersistenceException("db down"));
        brokenDao.entityManager = failingEm;

        assertThatThrownBy(() -> brokenDao.readDocumentResults(
                "555001", null, "", "", "", "N", false, null, null, false, null, null, null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Could not read inbox documents");
    }

    private Document createDocument(String doctype, String desc, Date obsDate, char status, boolean abnormal) {
        Document doc = new Document();
        doc.setDoctype(doctype);
        doc.setDocdesc(desc);
        doc.setDocfilename("synthetic.pdf");
        doc.setDoccreator("555001");
        doc.setResponsible("555001");
        doc.setContenttype("application/pdf");
        doc.setObservationdate(obsDate);
        doc.setUpdatedatetime(obsDate);
        doc.setContentdatetime(obsDate);
        doc.setStatus(status);
        doc.setAbnormal(abnormal);
        documentDao.persist(doc);
        return doc;
    }

    private void linkDocument(Integer documentNo, Integer moduleId) {
        CtlDocument ctl = new CtlDocument();
        ctl.setId(new CtlDocumentPK("demographic", moduleId, documentNo));
        ctl.setStatus("A");
        ctlDocumentDao.persist(ctl);
    }

    private void routeDocument(String providerNo, Integer documentNo, String status, Date ts) {
        ProviderLabRoutingModel routing = new ProviderLabRoutingModel(providerNo, documentNo, status, "", ts, "DOC");
        providerLabRoutingDao.persist(routing);
    }
}
