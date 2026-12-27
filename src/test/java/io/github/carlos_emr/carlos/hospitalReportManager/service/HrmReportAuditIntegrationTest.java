/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;

/** Every change to a hospital report leaves an audit row that says what the change replaced. */
@Tag("integration")
@Tag("hrm")
@DisplayName("Audit of changes to an HRM report")
class HrmReportAuditIntegrationTest extends CarlosTestBase {

    private static final String USER = "999998";
    private static final String COLLEAGUE = "999997";
    private static final int WRONG_CHART = 984_201;
    private static final int RIGHT_CHART = 984_202;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager em;
    @Autowired private HRMDocumentDao documents;
    @Autowired private HRMDocumentToDemographicDao patientLinks;
    @Autowired private HRMDocumentToProviderDao routes;
    @Autowired private HRMDocumentCommentDao comments;
    @Autowired private HRMCategoryDao categories;
    @Autowired private HrmReportSubClassAssignmentRepository subClasses;
    @Autowired private HrmFacilitySubClassRuleRepository subClassRules;
    @Autowired private HrmProviderRoutingService routing;
    @Autowired private MrpRoutingService mrpRouting;
    @Autowired private PlatformTransactionManager transactions;

    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DemographicDao demographics = mock(DemographicDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private HrmReportMutationService service;
    private HRMDocument report;
    private String id;

    @BeforeEach
    void setUp() {
        Provider signedIn = new Provider();
        signedIn.setProviderNo(USER);
        when(user.getLoggedInProvider()).thenReturn(signedIn);
        when(user.getLoggedInProviderNo()).thenReturn(USER);
        when(user.getIp()).thenReturn("192.0.2.1");
        when(security.isAllowedAccessToPatientRecord(eq(user), anyInt())).thenReturn(true);
        when(security.hasPrivilege(eq(user), anyString(), anyString(), anyString())).thenReturn(true);
        when(demographics.getDemographicById(any())).thenReturn(new Demographic());
        when(providers.getProvider(anyString())).thenReturn(signedIn);
        service = new HrmReportMutationService(security, documents, patientLinks, routes, comments, categories,
                subClasses, subClassRules, demographics, providers, routing, mrpRouting, transactions);
        report = report("FAKE chest X-ray", null);
        id = report.getId().toString();
        route(report, "-1");
    }

    @Test
    void shouldNameBothCharts_whenAReportIsMovedOrRemoved() {
        assertThat(service.assignDemographic(user, id, String.valueOf(WRONG_CHART)).success()).isTrue();
        assertThat(service.assignDemographic(user, id, String.valueOf(RIGHT_CHART)).success()).isTrue();
        assertThat(service.removeDemographic(user, id).success()).isTrue();

        assertThat(rows(report)).containsExactly(
                "match patient|984201|previous chart assignments []",
                "reassign patient|984201|report moved to chart 984202",
                "match patient|984202|previous chart assignments [984201]",
                "unlink|984202|report removed from chart");
    }

    @Test
    void shouldKeepTheSignOffOfTheMainProvider_whenTheReportIsMovedToAnotherChart() {
        String providers = routeToMainProviderOfWrongChart();

        assertThat(service.assignDemographic(user, id, String.valueOf(RIGHT_CHART)).success()).isTrue();

        assertThat(routes.findByHrmDocumentId(report.getId())).extracting(HRMDocumentToProvider::getProviderNo)
                .containsExactly("-1");
        assertThat(rows(report)).containsExactly(
                "reassign patient|984201|report moved to chart 984202" + providers,
                "match patient|984202|previous chart assignments [984201]" + providers);
    }

    @Test
    void shouldKeepTheSignOffOfTheMainProvider_whenTheReportIsRemovedFromTheChart() {
        String providers = routeToMainProviderOfWrongChart();

        assertThat(service.removeDemographic(user, id).success()).isTrue();

        assertThat(rows(report)).containsExactly("unlink|984201|report removed from chart" + providers);
    }

    @Test
    void shouldRecordWhoHadTheReport_whenRoutingOrSignOffChanges() {
        fileTo(RIGHT_CHART);

        assertThat(service.signOff(user, new String[] {id}, new String[] {"1"}).success()).isTrue();
        String signedAt = "999998 signed off 2026-12-01 10:15:00";
        em.createQuery("UPDATE HRMDocumentToProvider SET signedOffTimestamp = :at WHERE hrmDocumentId = :id")
                .setParameter("at", Timestamp.valueOf("2026-12-01 10:15:00")).setParameter("id", report.getId()).executeUpdate();
        em.clear();
        assertThat(service.signOff(user, new String[] {id}, new String[] {"0"}).success()).isTrue();
        assertThat(service.assignProvider(user, id, COLLEAGUE).success()).isTrue();
        Integer mine = routes.findByHrmDocumentIdAndProviderNoList(report.getId(), USER).get(0).getId();
        assertThat(service.removeProvider(user, mine.toString()).success()).isTrue();

        List<String> rows = rows(report);
        assertThat(rows).hasSize(4).allSatisfy(row -> assertThat(row).contains("|984202|"));
        assertThat(rows.get(0)).startsWith("reviewed|984202|signed off; providers before: [-1]; after: [999998 signed off 2");
        assertThat(rows.subList(1, 4)).containsExactly(
                "update|984202|sign-off withdrawn; providers before: [" + signedAt + "]; after: [999998]",
                "update|984202|provider 999997 assigned; providers before: [999998]; after: [999998, 999997]",
                "update|984202|provider 999998 removed; providers before: [999998, 999997]; after: [999997]");
    }

    @Test
    void shouldRecordTheUnknownRecipient_whenAUserSettlesIt() {
        report.setUnmatchedProviders("D888888 (FAKE-B)");
        em.flush();
        assertThat(service.dismissUnknownRecipients(user, id).success()).as("nobody holds the report yet").isFalse();
        assertThat(service.assignProvider(user, id, COLLEAGUE)).satisfies(outcome -> {
            assertThat(outcome.success()).isTrue();
            assertThat(outcome.unknownRecipients()).isFalse();
        });
        report.setUnmatchedProviders("D888888 (FAKE-B); D777777 (FAKE-C)");
        route(report, "-1");
        em.flush();
        assertThat(service.assignProvider(user, id, USER).unknownRecipients()).isTrue();
        assertThat(service.dismissUnknownRecipients(user, id)).satisfies(outcome -> {
            assertThat(outcome.success()).isTrue();
            assertThat(outcome.unknownRecipients()).isFalse();
        });

        assertThat(rows(report)).filteredOn(row -> !row.contains("[-1]; after: [-1]")).containsExactly(
                "update|null|provider 999997 assigned; providers before: [-1]; after: [999997]"
                        + "; unknown recipients before: [D888888 (FAKE-B)]; after: []",
                "update|null|provider 999998 assigned; providers before: [999997, -1]; after: [999997, -1, 999998]",
                "update|null|unknown recipients dismissed; providers before: [999997, -1, 999998]; after: [999997, 999998]"
                        + "; unknown recipients before: [D888888 (FAKE-B), D777777 (FAKE-C)]; after: []");
    }

    @Test
    void shouldKeepTheReplacedValue_whenDescriptionCategorySubclassOrCommentsChange() {
        fileTo(RIGHT_CHART);
        HRMCategory category = new HRMCategory();
        category.setCategoryName("FAKE category");
        em.persist(category);
        report.setHrmCategoryId(7);
        HRMDocumentSubClass previous = subClass(true);
        HRMDocumentSubClass chosen = subClass(false);
        em.flush();

        assertThat(service.setDescription(user, id, "FAKE corrected", Locale.ENGLISH).success()).isTrue();
        assertThat(service.updateCategory(user, id, category.getId().toString()).success()).isTrue();
        assertThat(service.makeActiveSubClass(user, id, chosen.getId().toString()).success()).isTrue();
        assertThat(service.addComment(user, id, "FAKE comment").success()).isTrue();
        String comment = em.createQuery("SELECT c.id FROM HRMDocumentComment c WHERE c.hrmDocumentId = :id")
                .setParameter("id", report.getId()).getSingleResult().toString();
        assertThat(service.deleteComment(user, comment).success()).isTrue();

        assertThat(rows(report)).containsExactly(
                "update|984202|description before: FAKE chest X-ray; after: FAKE corrected",
                "update|984202|category before: 7; after: " + category.getId(),
                "update|984202|active subclass before: [" + previous.getId() + "]; after: " + chosen.getId(),
                "update|984202|comment " + comment + " added",
                "update|984202|comment " + comment + " deleted");
    }

    @Test
    void shouldRecordEachRelinkedReport_whenTheOriginalIsMadeIndependent() {
        HRMDocument second = report("FAKE second version", report.getId());
        HRMDocument third = report("FAKE third version", report.getId());

        assertThat(service.makeIndependent(user, id).success()).isTrue();

        assertThat(rows(report)).containsExactly("update|null|made independent; original report before: none");
        assertThat(rows(second)).containsExactly("update|null|original report before: " + id + "; after: none");
        assertThat(rows(third)).containsExactly("update|null|original report before: " + id + "; after: " + second.getId());
        assertThat(service.makeIndependent(user, third.getId().toString()).success()).isTrue();
        assertThat(rows(third)).endsWith("update|null|made independent; original report before: " + second.getId());
    }

    @Test
    void shouldLeaveTheOriginalUnclaimed_whenANewerVersionIsSignedAndWithdrawn() {
        HRMDocument newer = report("FAKE corrected version", report.getId());
        route(newer, USER);

        assertThat(service.signOff(user, new String[] {newer.getId().toString()}, new String[] {"1"}).success()).isTrue();
        assertThat(service.signOff(user, new String[] {newer.getId().toString()}, new String[] {"0"}).success()).isTrue();

        assertThat(routes.findByHrmDocumentId(report.getId())).singleElement().satisfies(route -> {
            assertThat(route.getProviderNo()).isEqualTo("-1");
            assertThat(route.getSignedOff()).isZero();
        });
        assertThat(rows(report)).isEmpty();
    }

    @Test
    void shouldRecordNothing_whenTheChangeIsRefused() {
        fileTo(WRONG_CHART);
        when(security.isAllowedAccessToPatientRecord(user, WRONG_CHART)).thenReturn(false);

        assertThat(service.setDescription(user, id, "FAKE", Locale.ENGLISH).httpStatus()).isEqualTo(403);

        assertThat(rows(report)).isEmpty();
    }

    private List<String> rows(HRMDocument of) {
        em.flush();
        List<String> rows = new ArrayList<>();
        for (OscarLog row : em.createQuery("SELECT l FROM OscarLog l WHERE l.content = 'hrm' AND l.contentId = :id ORDER BY l.id",
                OscarLog.class).setParameter("id", of.getId().toString()).getResultList()) {
            assertThat(row.getProviderNo()).isEqualTo(USER);
            assertThat(row.getIp()).isEqualTo("192.0.2.1");
            rows.add(row.getAction() + "|" + row.getDemographicId() + "|" + row.getData());
        }
        return rows;
    }

    private HRMDocument report(String description, Integer original) {
        HRMDocument document = new HRMDocument();
        document.setDescription(description);
        document.setParentReport(original);
        documents.persist(document);
        return document;
    }

    private void fileTo(int patient) {
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(report.getId());
        link.setDemographicNo(patient);
        patientLinks.persist(link);
    }

    /** The rule for the patient's main provider routed the report, and the provider signed it off. */
    private String routeToMainProviderOfWrongChart() {
        fileTo(WRONG_CHART);
        em.createQuery("UPDATE HRMDocumentToProvider SET providerNo = :provider, mrpDemographicNo = :chart, "
                        + "signedOff = 1, signedOffTimestamp = :at WHERE hrmDocumentId = :id")
                .setParameter("provider", COLLEAGUE).setParameter("chart", WRONG_CHART)
                .setParameter("at", Timestamp.valueOf("2026-12-01 10:15:00")).setParameter("id", report.getId()).executeUpdate();
        em.clear();
        return "; providers before: [999997 signed off 2026-12-01 10:15:00]; after: [-1]";
    }

    private void route(HRMDocument to, String provider) {
        HRMDocumentToProvider route = new HRMDocumentToProvider();
        route.setHrmDocumentId(to.getId());
        route.setProviderNo(provider);
        route.setSignedOff(0);
        routes.persist(route);
    }

    private HRMDocumentSubClass subClass(boolean active) {
        HRMDocumentSubClass subClass = new HRMDocumentSubClass();
        subClass.setHrmDocumentId(report.getId());
        subClass.setSubClass("FAKE");
        subClass.setActive(active);
        em.persist(subClass);
        return subClass;
    }
}
