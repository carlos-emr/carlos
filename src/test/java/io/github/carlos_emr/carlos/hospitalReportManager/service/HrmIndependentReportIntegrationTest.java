/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Making a report independent also writes its later versions. What a colleague stores in one of them while the change
 * waits for its row must stay. Both sides commit for real, so the rows are deleted at the end.
 */
@Tag("integration")
@Tag("hrm")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class HrmIndependentReportIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager em;
    @Autowired private HRMDocumentDao documents;
    @Autowired private HRMDocumentToDemographicDao patientLinks;
    @Autowired private HRMDocumentToProviderDao routes;
    @Autowired private HRMDocumentCommentDao comments;
    @Autowired private HRMCategoryDao categories;
    @Autowired private HrmReportSubClassAssignmentRepository subClasses;
    @Autowired private HrmProviderRoutingService routing;
    @Autowired private MrpRoutingService mrpRouting;
    @Autowired private PlatformTransactionManager transactions;

    private final List<Integer> stored = new ArrayList<>();

    @AfterEach
    void deleteReports() {
        new TransactionTemplate(transactions).executeWithoutResult(_ -> {
            em.createQuery("DELETE FROM HRMDocument d WHERE d.id IN :ids").setParameter("ids", stored).executeUpdate();
            em.createQuery("DELETE FROM OscarLog l WHERE l.content = 'hrm' AND l.contentId IN :ids")
                    .setParameter("ids", stored.stream().map(String::valueOf).toList()).executeUpdate();
        });
    }

    @Test
    void shouldKeepWhatAColleagueStores_whileItWaitsForTheRow() {
        Integer original = store(null);
        Integer second = store(original);
        Integer third = store(original);
        HRMDocumentDao watched = mock(HRMDocumentDao.class, delegatesTo(documents));
        for (Integer version : List.of(second, third)) {
            // The colleague commits before the row is locked for this change.
            doAnswer(_ -> {
                describeInAnotherTransaction(version);
                return documents.findForUpdate(version);
            }).when(watched).findForUpdate(version);
        }

        assertThat(service(watched).makeIndependent(user(), original.toString()).success()).isTrue();

        assertThat(read(second)).satisfies(report -> {
            assertThat(report.getParentReport()).isNull();
            assertThat(report.getDescription()).isEqualTo("FAKE of a colleague " + second);
        });
        assertThat(read(third)).satisfies(report -> {
            assertThat(report.getParentReport()).isEqualTo(second);
            assertThat(report.getDescription()).isEqualTo("FAKE of a colleague " + third);
        });
    }

    private void describeInAnotherTransaction(Integer id) {
        TransactionTemplate colleague = new TransactionTemplate(transactions);
        colleague.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        colleague.executeWithoutResult(_ ->
                em.createQuery("UPDATE HRMDocument d SET d.description = :text WHERE d.id = :id")
                        .setParameter("text", "FAKE of a colleague " + id).setParameter("id", id).executeUpdate());
    }

    private Integer store(Integer parent) {
        Integer id = new TransactionTemplate(transactions).execute(_ -> {
            HRMDocument report = new HRMDocument();
            report.setTimeReceived(new Date());
            report.setReportType("Diagnostic Imaging");
            report.setReportHash("fake-independent-" + stored.size());
            report.setReportStatus("S");
            report.setReportFile("fake-independent-" + stored.size() + ".xml");
            report.setSourceFacility("FAKE");
            report.setReportDate(new Date());
            report.setDescription("FAKE before");
            report.setParentReport(parent);
            documents.persist(report);
            return report.getId();
        });
        stored.add(id);
        return id;
    }

    private HRMDocument read(Integer id) {
        return new TransactionTemplate(transactions).execute(_ -> documents.find(id.intValue()));
    }

    private HrmReportMutationService service(HRMDocumentDao reports) {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        return new HrmReportMutationService(security, reports, patientLinks, routes, comments, categories, subClasses,
                null, mock(DemographicDao.class), mock(ProviderDao.class), routing, mrpRouting, transactions);
    }

    private static LoggedInInfo user() {
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        return user;
    }
}
