/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.Date;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * H2 integration tests for the Track 4C.3 batch DAO queries across HL7, lab routing, and HRM.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("dao")
@Tag("lab")
@DisplayName("Inbox & HRM batch DAO integration tests")
@Transactional
class InboxBatchDaosIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    private Hl7TextMessageDao hl7TextMessageDao;

    @Autowired
    private PatientLabRoutingDao patientLabRoutingDao;

    @Autowired
    private ProviderLabRoutingDao providerLabRoutingDao;

    @Autowired
    private HRMDocumentDao hrmDocumentDao;

    @Autowired
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;

    @Autowired
    private HRMDocumentToProviderDao hrmDocumentToProviderDao;

    @Autowired
    private HRMCategoryDao hrmCategoryDao;

    @Test
    void shouldReturnMessageTypeOnly_whenFindTypeByIdCalled() {
        Hl7TextMessage msg = new Hl7TextMessage();
        msg.setType("GDML");
        msg.setBase64EncodedeMessage("RkFLRS1ITDc=");
        hl7TextMessageDao.persist(msg);
        entityManager.flush();
        entityManager.clear();

        assertThat(hl7TextMessageDao.findTypeById(msg.getId())).isEqualTo("GDML");
        assertThat(hl7TextMessageDao.findTypeById(-999_999)).isNull();
        assertThat(hl7TextMessageDao.findTypeById(null)).isNull();
    }

    @Test
    void shouldReturnFirstDemographicPerLabNoAndRespectLabType_whenBatchLoadingPatientMatches() {
        entityManager.persist(new PatientLabRouting(8101, PatientLabRoutingDao.HL7, 4242));
        entityManager.persist(new PatientLabRouting(8101, PatientLabRoutingDao.HL7, 4243));
        entityManager.persist(new PatientLabRouting(8102, PatientLabRoutingDao.HL7, 0));
        entityManager.persist(new PatientLabRouting(8102, PatientLabRoutingDao.HL7, 5000));
        entityManager.persist(new PatientLabRouting(8103, "DOC", 6000));
        entityManager.flush();
        entityManager.clear();

        Map<Integer, Integer> matched = patientLabRoutingDao.findFirstDemographicNosByLabTypeAndLabNos(
                PatientLabRoutingDao.HL7, List.of(8101, 8102, 8103, 8104));

        assertThat(matched).containsEntry(8101, 4242);
        assertThat(matched).containsEntry(8102, 0);
        assertThat(matched).doesNotContainKeys(8103, 8104);
        assertThat(patientLabRoutingDao.findFirstDemographicNosByLabTypeAndLabNos(
                PatientLabRoutingDao.HL7, List.of())).isEmpty();
    }

    @Test
    void shouldBatchCountAcknowledgedRoutingsByLabNoAndType_whenQueried() {
        Date now = new Date();
        entityManager.persist(new ProviderLabRoutingModel("900001", 8201, "A", "", now, "HL7"));
        entityManager.persist(new ProviderLabRoutingModel("900002", 8201, "A", "", now, "HL7"));
        entityManager.persist(new ProviderLabRoutingModel("900003", 8201, "N", "", now, "HL7"));
        entityManager.persist(new ProviderLabRoutingModel("900001", 8201, "A", "", now, "DOC"));
        entityManager.persist(new ProviderLabRoutingModel("900001", 8202, "A", "", now, "HL7"));
        entityManager.flush();
        entityManager.clear();

        Map<Integer, Integer> hl7Counts = providerLabRoutingDao.countByLabNosAndTypeAndStatus(
                List.of(8201, 8202, 8203), "HL7", "A");
        assertThat(hl7Counts).containsEntry(8201, 2).containsEntry(8202, 1).doesNotContainKey(8203);

        Map<Integer, Integer> docCounts = providerLabRoutingDao.countByLabNosAndTypeAndStatus(
                List.of(8201), "DOC", "A");
        assertThat(docCounts).containsEntry(8201, 1);
    }

    @Test
    void shouldBatchLoadHrmLinksDocumentsCategoriesAndSignedCounts_whenQueried() {
        HRMCategory cat = new HRMCategory();
        cat.setCategoryName("FAKE-Cardiology");
        cat.setSubClassNameMnemonic("CARD");
        hrmCategoryDao.persist(cat);

        HRMDocument doc1 = new HRMDocument();
        doc1.setReportFile("fake-1.xml");
        doc1.setHrmCategoryId(cat.getId());
        doc1.setTimeReceived(new Date());
        hrmDocumentDao.persist(doc1);

        HRMDocument doc2 = new HRMDocument();
        doc2.setReportFile("fake-2.xml");
        doc2.setTimeReceived(new Date());
        hrmDocumentDao.persist(doc2);

        HRMDocumentToDemographic link1 = new HRMDocumentToDemographic();
        link1.setHrmDocumentId(doc1.getId());
        link1.setDemographicNo(4242);
        hrmDocumentToDemographicDao.persist(link1);

        HRMDocumentToProvider signed1 = new HRMDocumentToProvider();
        signed1.setHrmDocumentId(doc1.getId());
        signed1.setProviderNo("900001");
        signed1.setSignedOff(1);
        hrmDocumentToProviderDao.persist(signed1);

        HRMDocumentToProvider signed2 = new HRMDocumentToProvider();
        signed2.setHrmDocumentId(doc1.getId());
        signed2.setProviderNo("900002");
        signed2.setSignedOff(1);
        hrmDocumentToProviderDao.persist(signed2);

        HRMDocumentToProvider unsigned = new HRMDocumentToProvider();
        unsigned.setHrmDocumentId(doc2.getId());
        unsigned.setProviderNo("900001");
        unsigned.setSignedOff(0);
        hrmDocumentToProviderDao.persist(unsigned);

        entityManager.flush();
        entityManager.clear();

        assertThat(hrmCategoryDao.findByIds(List.of(cat.getId(), -1)))
                .extracting(HRMCategory::getCategoryName)
                .containsExactly("FAKE-Cardiology");
        assertThat(hrmDocumentDao.findByIds(List.of(doc1.getId(), doc2.getId())))
                .extracting(HRMDocument::getId)
                .containsExactly(doc1.getId(), doc2.getId());
        assertThat(hrmDocumentToDemographicDao.findByHrmDocumentIds(List.of(doc1.getId(), doc2.getId())))
                .hasSize(1)
                .extracting(HRMDocumentToDemographic::getDemographicNo)
                .containsExactly(4242);
        assertThat(hrmDocumentToProviderDao.countSignedByHrmDocumentIds(List.of(doc1.getId(), doc2.getId())))
                .containsEntry(doc1.getId(), 2)
                .doesNotContainKey(doc2.getId());
    }
}
