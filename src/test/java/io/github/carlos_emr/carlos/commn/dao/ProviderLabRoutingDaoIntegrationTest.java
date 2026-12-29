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

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * H2 integration tests for {@link ProviderLabRoutingJpaDao} covering all 17 active methods,
 * coordination locking, atomic transitions, and MDS {@code LEFT JOIN} projections.
 *
 * @since 2026-12-19
 */
@DisplayName("ProviderLabRoutingDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("lab")
class ProviderLabRoutingDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private ProviderLabRoutingDao providerLabRoutingDao;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @BeforeEach
    void ensureLockTableExistsInIsolatedTransaction() {
        TransactionTemplate ddlTx = new TransactionTemplate(transactionManager);
        ddlTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        ddlTx.executeWithoutResult(status -> entityManager.createNativeQuery(
                "CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)")
                .executeUpdate());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldRejectMandatoryLockingMethods_whenInvokedOutsideTransaction() {
        assertThat(providerLabRoutingDao).isInstanceOf(ProviderLabRoutingJpaDao.class);
        assertThatThrownBy(() -> providerLabRoutingDao.lockRoutingReport(100))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> providerLabRoutingDao.findRoutingForUpdate(100, "HL7", "999998"))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> providerLabRoutingDao.transitionNewRoutingRows(100, "HL7", "999998", 'A'))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    @Transactional
    void shouldExecuteRoutingFindersLockingAndAtomicTransitions_whenWithinActiveTransaction() {
        Provider provider = new Provider();
        provider.setProviderNo("710001");
        provider.setFirstName("FAKE-Alex");
        provider.setLastName("FAKE-Clinician");
        provider.setProviderType("doctor");
        provider.setSpecialty("");
        provider.setSex("F");
        provider.setStatus("1");
        entityManager.persist(provider);

        ProviderLabRoutingModel hl7Route = new ProviderLabRoutingModel(
                "710001", 81001, "N", "  Initial note  ", new Date(), "HL7");
        entityManager.persist(hl7Route);

        ProviderLabRoutingModel dupRoute = new ProviderLabRoutingModel(
                "0", 81001, "N", "", new Date(), "HL7");
        entityManager.persist(dupRoute);

        Document doc = new Document();
        doc.setDocdesc("FAKE-Doc");
        doc.setDocfilename("fake.pdf");
        doc.setDoccreator("710001");
        doc.setResponsible("710001");
        doc.setStatus('A');
        doc.setContenttype("application/pdf");
        doc.setPublic1(0);
        doc.setNumberofpages(1);
        entityManager.persist(doc);
        entityManager.flush();

        ProviderLabRoutingModel docRoute = new ProviderLabRoutingModel(
                "710001", doc.getDocumentNo(), "N", "", new Date(), "DOC");
        ProviderLabRoutingModel unclaimedDocRoute = new ProviderLabRoutingModel(
                "0", doc.getDocumentNo(), "N", "", new Date(), "DOC");
        entityManager.persist(docRoute);
        entityManager.persist(unclaimedDocRoute);
        entityManager.flush();

        // Coordination lock + pessimistic read + refresh
        providerLabRoutingDao.lockRoutingReport(81001);
        providerLabRoutingDao.lockRoutingReport(81001);
        List<ProviderLabRoutingModel> locked =
                providerLabRoutingDao.findRoutingForUpdate(81001, "HL7", "710001");
        assertThat(locked).hasSize(1);
        assertThat(locked.get(0).getComment()).isEqualTo("  Initial note  ");

        // Transition 'N' -> 'N' is a no-op; 'N' -> 'A' transitions once.
        assertThat(providerLabRoutingDao.transitionNewRoutingRows(81001, "HL7", "710001", 'N')).isZero();
        assertThat(providerLabRoutingDao.transitionNewRoutingRows(81001, "HL7", "710001", 'A')).isEqualTo(1);
        assertThat(providerLabRoutingDao.transitionNewRoutingRows(81001, "HL7", "710001", 'F')).isZero();
        entityManager.clear();

        // Active finders
        assertThat(providerLabRoutingDao.findAllLabRoutingByIdandType(81001, "HL7")).hasSize(2);
        assertThat(providerLabRoutingDao.findByLabNo(81001)).isNotNull();
        assertThat(providerLabRoutingDao.findByLabNoAndLabType(81001, "HL7")).isNotNull();
        assertThat(providerLabRoutingDao.findByLabNoAndLabTypeAndProviderNo(81001, "HL7", "710001"))
                .extracting(ProviderLabRoutingModel::getStatus)
                .containsExactly("A");
        assertThat(providerLabRoutingDao.findByLabNoIncludingPotentialDuplicates(81001)).hasSize(2);
        assertThat(providerLabRoutingDao.findByProviderNo("710001", "A"))
                .extracting(ProviderLabRoutingModel::getLabNo)
                .contains(81001);
        assertThat(providerLabRoutingDao.findByStatusANDLabNoType(81001, "HL7", "A")).hasSize(1);
        assertThat(providerLabRoutingDao.findLastRoutingIdGroupedByProviderAndCreatedByDocCreator("710001"))
                .containsExactly(docRoute.getId());
        assertThat(providerLabRoutingDao.findProviderAndLabRoutingById(hl7Route.getId())).hasSize(1);
        assertThat(providerLabRoutingDao.findProviderAndLabRoutingByIdAndLabType(81001, "HL7")).hasSize(1);
        assertThat(providerLabRoutingDao.getProviderLabRoutings(81001, "HL7")).hasSize(1);

        // getProviderLabRoutingDocuments: DOC-only, ordered by id ASC, excludes HL7, empty on null
        ProviderLabRoutingModel sameIdHl7 = new ProviderLabRoutingModel(
                "710001", doc.getDocumentNo(), "N", "", new Date(), "HL7");
        entityManager.persist(sameIdHl7);
        entityManager.flush();
        entityManager.clear();

        List<ProviderLabRoutingModel> docRoutes =
                providerLabRoutingDao.getProviderLabRoutingDocuments(doc.getDocumentNo());
        assertThat(docRoutes)
                .extracting(ProviderLabRoutingModel::getId)
                .containsExactly(docRoute.getId(), unclaimedDocRoute.getId());
        assertThat(docRoutes)
                .extracting(ProviderLabRoutingModel::getLabType)
                .containsOnly("DOC");
        assertThat(providerLabRoutingDao.getProviderLabRoutingDocuments(81001)).isEmpty();
        assertThat(providerLabRoutingDao.getProviderLabRoutingDocuments(null)).isEmpty();
    }

    @Test
    @Transactional
    void shouldPreserveLeftJoinRowsAndUncorruptedStatus_forAllThreeMdsFinders() {
        int mdsLabWithMissingSegments = 82001;
        int mdsLabWithSegments = 82002;
        int patientId = 55001;

        // Lab 1: routed in MDS with NO mdsMSH / mdsPID rows (must still appear via LEFT JOIN)
        entityManager.persist(new ProviderLabRoutingModel(
                "710002", mdsLabWithMissingSegments, "N", "", new Date(), "MDS"));
        entityManager.persist(new PatientLabRouting(mdsLabWithMissingSegments, "MDS", patientId));

        // Lab 2: routed to two providers with different statuses ('A' and 'N'), plus mdsZFR abnormal flags
        entityManager.persist(new ProviderLabRoutingModel(
                "710002", mdsLabWithSegments, "A", "", new Date(), "MDS"));
        entityManager.persist(new ProviderLabRoutingModel(
                "710003", mdsLabWithSegments, "N", "", new Date(), "MDS"));
        entityManager.persist(new PatientLabRouting(mdsLabWithSegments, "MDS", patientId));

        entityManager.createNativeQuery(
                "INSERT INTO mdsMSH (segmentID, messageConID, dateTime, demographic_no) VALUES (:id, :ctrl, :dt, :demo)")
                .setParameter("id", mdsLabWithSegments)
                .setParameter("ctrl", "ACC-MDS-82002")
                .setParameter("dt", new Date())
                .setParameter("demo", patientId)
                .executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO mdsPID (segmentID, patientName, healthNumber, sex) VALUES (:id, :name, :hin, :sex)")
                .setParameter("id", mdsLabWithSegments)
                .setParameter("name", "FAKE-LAST^FAKE-FIRST")
                .setParameter("hin", "1122334455")
                .setParameter("sex", "M")
                .executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO mdsZFR (segmentID, abnormalFlag, reportFormStatus) VALUES (:id, :abn, :rfs)")
                .setParameter("id", mdsLabWithSegments)
                .setParameter("abn", "1")
                .setParameter("rfs", "1")
                .executeUpdate();
        entityManager.flush();

        // Blank mdsPID filters MUST NOT collapse LEFT JOIN, so missing-segment lab 82001 is returned!
        List<Object[]> allForProvider = providerLabRoutingDao.findMdsResultResultDataByManyThings(
                "", "710002", "", "", "");
        assertThat(allForProvider)
                .extracting(r -> ((Number) r[0]).intValue())
                .containsExactlyInAnyOrder(mdsLabWithMissingSegments, mdsLabWithSegments);
        assertThat(allForProvider)
                .filteredOn(r -> ((Number) r[0]).intValue() == mdsLabWithSegments)
                .extracting(r -> String.valueOf(r[2]))
                .containsExactly("A");

        // By demographic + labNo returns 12 columns and preserves distinct per-routing statuses ('A' and 'N')
        List<Object[]> byDemoAndLab = providerLabRoutingDao
                .findMdsResultResultDataByDemographicNoAndLabNo(patientId, mdsLabWithSegments);
        assertThat(byDemoAndLab).hasSize(2);
        assertThat(byDemoAndLab.get(0)).hasSize(12);
        assertThat(byDemoAndLab)
                .extracting(r -> String.valueOf(r[2]))
                .containsExactlyInAnyOrder("A", "N");

        // By demoId returns 11 columns including missing-segment lab, and rejects invalid demo strings
        List<Object[]> byDemo = providerLabRoutingDao.findMdsResultResultDataByDemoId(String.valueOf(patientId));
        assertThat(byDemo)
                .extracting(r -> ((Number) r[0]).intValue())
                .containsExactlyInAnyOrder(mdsLabWithMissingSegments, mdsLabWithSegments);
        assertThat(byDemo.get(0)).hasSize(11);
        assertThat(providerLabRoutingDao.findMdsResultResultDataByDemoId("not-a-number")).isEmpty();
        assertThat(providerLabRoutingDao.findMdsResultResultDataByDemoId("0")).isEmpty();
        assertThat(providerLabRoutingDao.findMdsResultResultDataByDemoId("-5")).isEmpty();

        // Sargable status and providerNo predicate branches (null, blank, '%', exact, '_', '\\', trailing space, multi-char)
        assertThat(providerLabRoutingDao.findMdsResultResultDataByManyThings(null, null, "", "", ""))
                .extracting(r -> ((Number) r[0]).intValue())
                .contains(mdsLabWithMissingSegments, mdsLabWithSegments);
        assertThat(providerLabRoutingDao.findMdsResultResultDataByManyThings("%", "   ", "", "", ""))
                .extracting(r -> ((Number) r[0]).intValue())
                .contains(mdsLabWithMissingSegments, mdsLabWithSegments);
        assertThat(providerLabRoutingDao.findMdsResultResultDataByManyThings("A", "%", "", "", ""))
                .extracting(r -> ((Number) r[0]).intValue())
                .containsExactly(mdsLabWithSegments);
        assertThat(providerLabRoutingDao.findMdsResultResultDataByManyThings("_", "710002", "", "", ""))
                .extracting(r -> ((Number) r[0]).intValue())
                .containsExactlyInAnyOrder(mdsLabWithMissingSegments, mdsLabWithSegments);
        assertThat(providerLabRoutingDao.findMdsResultResultDataByManyThings(" ", "710%", "", "", ""))
                .isEmpty();
        assertThat(providerLabRoutingDao.findMdsResultResultDataByManyThings("\\", "710_02", "", "", ""))
                .isEmpty();
        assertThat(providerLabRoutingDao.findMdsResultResultDataByManyThings("AN", "710\\02", "", "", ""))
                .isEmpty();
        assertThat(providerLabRoutingDao.findMdsResultResultDataByManyThings("A", "710002 ", "", "", ""))
                .isEmpty();
    }
}
