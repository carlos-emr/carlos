/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Integration tests for the document result builders of {@link DocumentResultsDao}.
 *
 * <p>The three builders return the same {@link LabResultData} rows the Inbox views render, and
 * every view shows a document row's {@code description}. The builders never set it, so any row
 * they built had none (#5685). Two of them also threw on a document with no type, and their
 * catch-all then ended the list at that row. The Inbox Hub list itself is built by
 * {@link InboxResultsDao}; {@code InboxResultsDaoIntegrationTest} covers its description column.</p>
 *
 * <p>The test uses the production {@code documentResultsDao} bean,
 * {@link DocumentResultsMergedDemographicDaoImpl}. With no patient given it looks up the merges of
 * no patient, so it returns the builders' rows unchanged.</p>
 *
 * @since 2026-11-05
 * @see DocumentResultsDaoImpl
 */
@DisplayName("DocumentResultsDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("inbox")
@Tag("read")
@Transactional
public class DocumentResultsDaoIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER_NO = "999002";

    @Autowired
    private DocumentResultsDao documentResultsDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    /** Saves a document of the given type and description and routes it, New, to the test provider. */
    private int routeDocument(String doctype, String docdesc) {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.MARCH, 4, 12, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        Date observed = cal.getTime();

        Document doc = new Document();
        doc.setDoctype(doctype);
        doc.setDocdesc(docdesc);
        doc.setDocfilename("test.pdf");
        doc.setDoccreator(PROVIDER_NO);
        doc.setResponsible(PROVIDER_NO);
        doc.setStatus('A');
        doc.setContenttype("application/pdf");
        doc.setPublic1(0);
        doc.setNumberofpages(1);
        // Two builders format the observation date without a null check; @PrePersist stamps
        // updatedatetime itself.
        doc.setObservationdate(observed);
        doc.setContentdatetime(observed);
        entityManager.persist(doc);

        ProviderLabRoutingModel routing = new ProviderLabRoutingModel();
        routing.setProviderNo(PROVIDER_NO);
        routing.setLabNo(doc.getDocumentNo());
        routing.setLabType("DOC");
        routing.setStatus("N");
        routing.setTimestamp(observed);
        entityManager.persist(routing);
        entityManager.flush();
        return doc.getDocumentNo();
    }

    @org.junit.jupiter.api.Test
    void shouldReadOnlyAccessMetadataForLiveInboxDocuments() {
        int live = routeDocument("Test", "Live");
        int deleted = routeDocument("Test", "Deleted");
        var stored = entityManager.find(Document.class, live);
        stored.setProgramId(4);
        stored.setRestrictToProgram(true);
        stored.setDocxml("<test/>");
        entityManager.find(Document.class, deleted).setStatus('D');
        entityManager.flush();
        entityManager.clear();
        assertThat(documentResultsDao.findInboxAccess(List.of(live, deleted)))
                .containsExactly(new DocumentResultsDao.InboxDocument(live, 4, true));
        assertThat(documentResultsDao.findInboxAccess(List.of())).isEmpty();
    }

    @org.junit.jupiter.api.Test
    void shouldMatchDirectDelivery_whenProviderAndDocumentFiltersOverlap() {
        int one = routeDocument("Test", "First");
        int two = routeDocument("Test", "Second");
        assertThat(documentResultsDao.findSentToProvider(List.of(one, one, two), " " + PROVIDER_NO))
                .containsExactlyInAnyOrder(one, two);
        assertThat(documentResultsDao.findSentToProvider(List.of(two), PROVIDER_NO)).containsExactly(two);
        assertThat(documentResultsDao.findSentToProvider(List.of(one), "other")).isEmpty();
        assertThat(documentResultsDao.findSentToProvider(List.of(), PROVIDER_NO)).isEmpty();
        assertThat(documentResultsDao.findSentToProvider(List.of(one), null)).isEmpty();
        assertThat(documentResultsDao.findSentToProvider(List.of(one), "  ")).isEmpty();
    }

    /** Runs the named builder for the test provider, for any patient, over New routing rows. */
    private List<LabResultData> build(String builder) {
        return switch (builder) {
            case "ofAllProviders" -> documentResultsDao.populateDocumentResultsDataOfAllProviders(PROVIDER_NO, null, "N");
            case "linkToProvider" -> documentResultsDao.populateDocumentResultsDataLinkToProvider(PROVIDER_NO, null, "N");
            case "providerOrUnassigned" -> documentResultsDao.populateDocumentResultsData(PROVIDER_NO, null, "N");
            default -> throw new IllegalArgumentException(builder);
        };
    }

    /**
     * Each builder returns a described document with its description, an untyped one without
     * dropping it or the rows after it, and empty or whitespace-only descriptions as none.
     * Nonblank text keeps its surrounding spaces and literal markup for the view to encode.
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ofAllProviders", "linkToProvider", "providerOrUnassigned"})
    @DisplayName("should carry each document's saved description, and none for a blank one")
    void shouldCarrySavedDescription_inEveryDocumentResultBuilder(String builder) {
        int described = routeDocument("lab", "FAKE discharge summary");
        int untyped = routeDocument(null, "FAKE referral letter");
        int undescribed = routeDocument("consult", "");
        int whitespaceDescription = routeDocument("consult", " \t ");
        int literalDescription = routeDocument("consult", "  FAKE <report> & follow-up  ");
        Set<String> owned = Set.of(String.valueOf(described), String.valueOf(untyped), String.valueOf(undescribed),
                String.valueOf(whitespaceDescription), String.valueOf(literalDescription));

        List<LabResultData> result = build(builder);

        assertThat(result).filteredOn(row -> owned.contains(row.segmentID))
                .extracting(row -> row.segmentID, row -> row.description, row -> row.discipline)
                .containsExactlyInAnyOrder(
                        tuple(String.valueOf(described), "FAKE discharge summary", "lab"),
                        tuple(String.valueOf(untyped), "FAKE referral letter", null),
                        tuple(String.valueOf(undescribed), null, "consult"),
                        tuple(String.valueOf(whitespaceDescription), null, "consult"),
                        tuple(String.valueOf(literalDescription), "  FAKE <report> & follow-up  ", "consult"));
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should batch-load demographics and honor all status and provider predicate branches")
    void shouldBatchLoadDemographicsAndHonorPredicates_acrossDocumentResultBuilders() {
        io.github.carlos_emr.carlos.commn.model.Demographic demo = new io.github.carlos_emr.carlos.commn.model.Demographic();
        demo.setFirstName("FAKE-Jamie");
        demo.setLastName("FAKE-Patient");
        demo.setHin("1234567890");
        demo.setSex("F");
        demo.setPatientStatus("AC");
        entityManager.persist(demo);
        entityManager.flush();

        int matchedDoc = routeDocument("lab", "FAKE matched doc");
        int unmatchedDoc = routeDocument("lab", "FAKE unmatched doc");

        io.github.carlos_emr.carlos.commn.model.CtlDocument linked = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
        linked.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", demo.getDemographicNo(), matchedDoc));
        linked.setStatus("A");
        entityManager.persist(linked);

        io.github.carlos_emr.carlos.commn.model.CtlDocument unassignedLink = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
        unassignedLink.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", -1, unmatchedDoc));
        unassignedLink.setStatus("A");
        entityManager.persist(unassignedLink);

        // Second routing row for matchedDoc exercises duplicate documentNo deduplication in batch lookup
        ProviderLabRoutingModel secondRoute = new ProviderLabRoutingModel();
        secondRoute.setProviderNo("0");
        secondRoute.setLabNo(matchedDoc);
        secondRoute.setLabType("DOC");
        secondRoute.setStatus("N");
        secondRoute.setTimestamp(new Date());
        entityManager.persist(secondRoute);
        entityManager.flush();

        // Status branches: empty, single literal, '%', '_', '\\', ' ', multi-char
        for (String status : List.of("", "N", "%", "_", "\\", " ", "NF")) {
            List<LabResultData> allRows = documentResultsDao.populateDocumentResultsDataOfAllProviders(PROVIDER_NO, null, status);
            List<LabResultData> linkedRows = documentResultsDao.populateDocumentResultsDataLinkToProvider(PROVIDER_NO, null, status);
            List<LabResultData> providerRows = documentResultsDao.populateDocumentResultsData(PROVIDER_NO, null, status);
            if (status.isEmpty() || "N".equals(status) || "%".equals(status) || "_".equals(status)) {
                assertThat(allRows).anyMatch(r -> String.valueOf(matchedDoc).equals(r.segmentID)
                        && r.isMatchedToPatient
                        && "FAKE-Patient, FAKE-Jamie".equals(r.patientName));
                assertThat(linkedRows).anyMatch(r -> String.valueOf(matchedDoc).equals(r.segmentID) && r.isMatchedToPatient);
                assertThat(providerRows).anyMatch(r -> String.valueOf(unmatchedDoc).equals(r.segmentID) && !r.isMatchedToPatient);
            } else {
                assertThat(allRows).noneMatch(r -> String.valueOf(matchedDoc).equals(r.segmentID));
            }
        }

        // Provider branches in populateDocumentResultsData: empty, exact, '%', '_', '\\', trailing space, and empty result set
        assertThat(documentResultsDao.populateDocumentResultsData("", null, "N"))
                .anyMatch(r -> String.valueOf(matchedDoc).equals(r.segmentID));
        assertThat(documentResultsDao.populateDocumentResultsData("999%", null, "N"))
                .anyMatch(r -> String.valueOf(matchedDoc).equals(r.segmentID));
        assertThat(documentResultsDao.populateDocumentResultsData("999_02", null, "N"))
                .anyMatch(r -> String.valueOf(matchedDoc).equals(r.segmentID));
        assertThat(documentResultsDao.populateDocumentResultsData("999\\02", null, "N"))
                .anyMatch(r -> String.valueOf(matchedDoc).equals(r.segmentID));
        assertThat(documentResultsDao.populateDocumentResultsData(PROVIDER_NO + " ", null, "N"))
                .anyMatch(r -> String.valueOf(matchedDoc).equals(r.segmentID));
        assertThat(documentResultsDao.populateDocumentResultsData("777777", null, "Z")).isEmpty();
        assertThat(documentResultsDao.populateDocumentResultsData(PROVIDER_NO, "123", "N")).isEmpty();
    }
}
