/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.dxresearch.service;

import java.util.List;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManagerImpl;
import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.model.DxAssociation;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.MockedStatic;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The disease registry's association rebuild deletes the generated entries and adds them again in one
 * transaction (CodeRabbit on #7019), and reads the matches before it, so that transaction does not hold the
 * registry's rows while every certain issue is read.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dxresearch")
@DisplayName("DxAssociationRebuildService")
class DxAssociationRebuildServiceUnitTest {

    private CaseManagementIssueDAO issues;
    private IssueDAO issueDao;
    private DxDao dxDao;
    private DxresearchDAO registry;
    private CaseManagementManager charts;
    private LoggedInInfo admin;
    private PlatformTransactionManager transactions;
    private DxAssociationRebuildService service;
    private MockedStatic<LogAction> audit;

    @AfterEach
    void closeAuditMock() {
        audit.close();
    }

    @BeforeEach
    void setUp() {
        audit = org.mockito.Mockito.mockStatic(LogAction.class);
        issues = mock(CaseManagementIssueDAO.class);
        issueDao = mock(IssueDAO.class);
        dxDao = mock(DxDao.class);
        registry = mock(DxresearchDAO.class);
        charts = mock(CaseManagementManager.class);
        admin = mock(LoggedInInfo.class);
        transactions = mock(PlatformTransactionManager.class);
        service = new DxAssociationRebuildService(issues, issueDao, dxDao, registry, charts, transactions);
    }

    @Test
    @DisplayName("reads the matches, then deletes the generated entries and adds one for each match in one transaction")
    void shouldReplaceTheGeneratedEntries_withThoseTheAssociationsMatch() {
        CaseManagementIssue matched = certainIssue(11L, 101, "icd9", "250");
        CaseManagementIssue unmatched = certainIssue(12L, 102, "icd9", "999");
        when(issues.getAllCertainIssues()).thenReturn(List.of(matched, unmatched));
        when(dxDao.findAssociation("icd9", "250")).thenReturn(association("icd10", "E11"));
        when(registry.findAssociationEntries()).thenReturn(List.of(generated(501, 101, "E11", "icd10"),
                generated(502, 101, "E10", "icd10")));

        assertThat(service.rebuildAssociatedDiagnoses(admin)).isEqualTo(1);

        audit.verify(() -> LogAction.addLogStrict(admin, LogConst.UPDATE, "DxResearch", null, null,
                "rebuild associations matchedIssues=1"));
        InOrder order = inOrder(transactions, registry, issues, charts);
        order.verify(transactions).getTransaction(argThat(TransactionDefinition::isReadOnly));
        order.verify(registry).findAssociationEntries();
        order.verify(issues).getAllCertainIssues();
        order.verify(transactions).commit(any());
        order.verify(transactions).getTransaction(argThat(definition -> !definition.isReadOnly()
                && definition.getIsolationLevel() == TransactionDefinition.ISOLATION_READ_COMMITTED));
        order.verify(registry).removeAssociationEntries(List.of(501, 502));
        order.verify(charts).saveToDx(admin, "101", "E11", "icd10", true);
        order.verify(transactions).commit(any());
        verify(charts, never()).saveToDx(any(LoggedInInfo.class), org.mockito.ArgumentMatchers.eq("102"), anyString(),
                anyString(), anyBoolean());
    }

    @Test
    void shouldRollBackTheRebuild_whenAuditFails() {
        audit.when(() -> LogAction.addLogStrict(admin, LogConst.UPDATE, "DxResearch", null, null,
                "rebuild associations matchedIssues=0")).thenThrow(new IllegalStateException("audit failed"));

        assertThatThrownBy(() -> service.rebuildAssociatedDiagnoses(admin))
                .isInstanceOf(IllegalStateException.class).hasMessage("audit failed");
        verify(transactions).rollback(any());
        verify(transactions, times(1)).commit(any()); // only the initial read
    }

    @Test
    @DisplayName("a failure while adding entries is thrown, and the transaction holding the delete is rolled back")
    void shouldRollBackTheDelete_whenAnEntryCannotBeAdded() {
        CaseManagementIssue matched = certainIssue(11L, 101, "icd9", "250");
        when(issues.getAllCertainIssues()).thenReturn(List.of(matched));
        when(dxDao.findAssociation("icd9", "250")).thenReturn(association("icd10", "E11"));
        doThrow(new IllegalStateException("synthetic save failure"))
                .when(charts).saveToDx(admin, "101", "E11", "icd10", true);

        assertThatThrownBy(() -> service.rebuildAssociatedDiagnoses(admin))
                .isInstanceOf(IllegalStateException.class);

        InOrder order = inOrder(transactions, registry);
        order.verify(transactions).getTransaction(argThat(definition -> !definition.isReadOnly()));
        order.verify(registry).removeAssociationEntries(List.of());
        order.verify(transactions).rollback(any());
        // Only the read-only transaction that read the matches was committed.
        verify(transactions, times(1)).commit(any());
    }

    @Test
    @DisplayName("a failure while reading the matches deletes nothing")
    void shouldDeleteNothing_whenTheMatchesCannotBeRead() {
        when(issues.getAllCertainIssues()).thenThrow(new IllegalStateException("synthetic read failure"));

        assertThatThrownBy(() -> service.rebuildAssociatedDiagnoses(admin))
                .isInstanceOf(IllegalStateException.class);

        verify(registry, never()).removeAssociationEntries(anyCollection());
        verify(registry, never()).removeAllAssociationEntries();
        verify(transactions, never()).commit(any());
    }

    /**
     * A chart that saves a certain issue while the rebuild runs adds its generated entry after the rebuild read its
     * matches. Deleting every generated entry at write time removed that entry, and the matches could not add it back;
     * only the entries read with the matches are deleted.
     */
    @Test
    @DisplayName("deletes only the generated entries read with the matches, so one a chart adds meanwhile is kept")
    void shouldDeleteOnlyTheEntriesReadWithTheMatches_whenAChartAddsOneMeanwhile() {
        CaseManagementIssue matched = certainIssue(11L, 101, "icd9", "250");
        when(issues.getAllCertainIssues()).thenReturn(List.of(matched));
        when(dxDao.findAssociation("icd9", "250")).thenReturn(association("icd10", "E11"));
        // Entry 503, generated by a chart save after the matches were read, is never listed.
        when(registry.findAssociationEntries())
                .thenReturn(List.of(generated(501, 101, "E11", "icd10"), generated(502, 101, "E10", "icd10")))
                .thenReturn(List.of(generated(501, 101, "E11", "icd10"), generated(502, 101, "E10", "icd10"),
                        generated(503, 104, "E11", "icd10")));

        service.rebuildAssociatedDiagnoses(admin);

        verify(registry, times(1)).findAssociationEntries();
        verify(registry).removeAssociationEntries(List.of(501, 502));
        verify(registry, never()).removeAllAssociationEntries();
    }

    /**
     * A chart that saves a certain issue while the matches are read can find its diagnosis already there, as a
     * generated entry the matches no longer give (its association since changed), and add none. The rebuild then
     * deleted the entry the chart relied on (CodeRabbit on #7019). It now reads that patient's certain issues again
     * before it commits, and adds what they give.
     */
    @Test
    @DisplayName("keeps a diagnosis a chart saved meanwhile by reusing a generated entry the matches no longer give")
    void shouldKeepAChartsDiagnosis_whenTheChartReusedAGeneratedEntryWhileTheMatchesWereRead() {
        when(issues.getAllCertainIssues()).thenReturn(List.of());
        when(registry.findAssociationEntries()).thenReturn(List.of(generated(501, 101, "E11", "icd10")));
        CaseManagementIssue signedMeanwhile = certainIssue(15L, 101, "icd9", "250");
        signedMeanwhile.setCertain(true);
        CaseManagementIssue uncertain = certainIssue(16L, 101, "icd9", "401");
        when(issues.getIssuesByDemographic("101")).thenReturn(List.of(signedMeanwhile, uncertain));
        when(dxDao.findAssociation("icd9", "250")).thenReturn(association("icd10", "E11"));
        when(dxDao.findAssociation("icd9", "401")).thenReturn(association("icd10", "I10"));

        assertThat(service.rebuildAssociatedDiagnoses(admin)).isZero();

        InOrder order = inOrder(registry, issues, charts);
        order.verify(registry).removeAssociationEntries(List.of(501));
        order.verify(issues).getIssuesByDemographic("101");
        order.verify(charts).saveToDx(admin, "101", "E11", "icd10", true);
        verify(charts, never()).saveToDx(admin, "101", "I10", "icd10", true);
    }

    /** A patient whose generated entries the matches all give again loses nothing, so is not read again. */
    @Test
    @DisplayName("a chart inserts its own diagnosis when the old entry is locked after the closing read")
    void shouldInsertOutsideTheDeleteSet_whenChartCannotReuseTheOldEntry() {
        CaseManagementManagerImpl chart = new CaseManagementManagerImpl();
        chart.setDxresearchDAO(registry);
        when(registry.findAssociationEntries()).thenReturn(List.of(generated(501, 101, "E11", "icd10")));
        when(registry.entryExists(101, "icd10", "E11")).thenReturn(true);
        when(registry.reuseEntry(any(Dxresearch.class))).thenReturn(false);
        when(issues.getIssuesByDemographic("101")).thenAnswer(call -> {
            chart.saveToDx(admin, "101", "E11", "icd10", true);
            return List.of();
        });

        service.rebuildAssociatedDiagnoses(admin);

        InOrder order = inOrder(registry, issues, transactions);
        order.verify(registry).removeAssociationEntries(List.of(501));
        order.verify(issues).getIssuesByDemographic("101");
        order.verify(registry).reuseEntry(any(Dxresearch.class));
        order.verify(registry).save(argThat(dx -> dx.getId() == null && dx.getDemographicNo() == 101
                && dx.getAssociation() == 1 && "E11".equals(dx.getDxresearchCode())));
        order.verify(transactions).commit(any());
    }

    @Test
    @DisplayName("reads no patient again whose generated entries the matches all give")
    void shouldReadNoPatientAgain_whenTheMatchesGiveEveryGeneratedEntry() {
        CaseManagementIssue matched = certainIssue(11L, 101, "icd9", "250");
        when(issues.getAllCertainIssues()).thenReturn(List.of(matched));
        when(dxDao.findAssociation("icd9", "250")).thenReturn(association("icd10", "E11"));
        when(registry.findAssociationEntries()).thenReturn(List.of(generated(501, 101, "E11", "icd10")));

        service.rebuildAssociatedDiagnoses(admin);

        verify(issues, never()).getIssuesByDemographic(anyString());
        verify(charts, times(1)).saveToDx(admin, "101", "E11", "icd10", true);
    }

    @Test
    @DisplayName("several certain issues giving one patient the same diagnosis add it once and all count as matched")
    void shouldAddOneEntry_whenSeveralIssuesGiveOnePatientTheSameDiagnosis() {
        CaseManagementIssue first = certainIssue(11L, 101, "icd9", "250");
        CaseManagementIssue second = certainIssue(13L, 101, "icd9", "250.0");
        CaseManagementIssue otherPatient = certainIssue(14L, 103, "icd9", "250");
        when(issues.getAllCertainIssues()).thenReturn(List.of(first, second, otherPatient));
        when(dxDao.findAssociation("icd9", "250")).thenReturn(association("icd10", "E11"));
        when(dxDao.findAssociation("icd9", "250.0")).thenReturn(association("icd10", "E11"));

        assertThat(service.rebuildAssociatedDiagnoses(admin)).isEqualTo(3);

        verify(charts, times(1)).saveToDx(admin, "101", "E11", "icd10", true);
        verify(charts, times(1)).saveToDx(admin, "103", "E11", "icd10", true);
    }

    /**
     * applicationContext.xml defines CaseManagementIssueDAO twice, and DxDao and DxresearchDAO also exist as their
     * scanned @Repository beans. A constructor that asked for these by type alone stopped the web application from
     * starting; it names the beans the rest of the application uses.
     */
    @Test
    @DisplayName("the service is wired from the application's named beans when their types are defined twice")
    void shouldWireTheNamedBeans_whenTheApplicationDefinesTheirTypesTwice() {
        CaseManagementIssueDAO namedIssues = mock(CaseManagementIssueDAO.class);
        DxDao namedDx = mock(DxDao.class);
        DxresearchDAO namedRegistry = mock(DxresearchDAO.class);
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            var beans = context.getBeanFactory();
            beans.registerSingleton("CaseManagementIssueDAO", namedIssues);
            beans.registerSingleton("caseManagementIssueDAO", mock(CaseManagementIssueDAO.class));
            beans.registerSingleton("IssueDAO", issueDao);
            beans.registerSingleton("DxDao", namedDx);
            beans.registerSingleton("dxDaoImpl", mock(DxDao.class));
            beans.registerSingleton("DxresearchDAO", namedRegistry);
            beans.registerSingleton("dxresearchDAOImpl", mock(DxresearchDAO.class));
            beans.registerSingleton("caseManagementManager", charts);
            beans.registerSingleton("transactionManager", transactions);
            context.register(DxAssociationRebuildService.class);
            context.refresh();

            when(namedIssues.getAllCertainIssues()).thenReturn(List.of());
            context.getBean(DxAssociationRebuildService.class).rebuildAssociatedDiagnoses(admin);

            verify(namedRegistry).removeAssociationEntries(List.of());
            verify(namedIssues).getAllCertainIssues();
        }
    }

    private CaseManagementIssue certainIssue(long issueId, int demographicNo, String type, String code) {
        Issue issue = new Issue();
        issue.setId(issueId);
        issue.setType(type);
        issue.setCode(code);
        when(issueDao.getIssue(issueId)).thenReturn(issue);
        CaseManagementIssue certain = new CaseManagementIssue();
        certain.setIssue(issue);
        certain.setDemographic_no(demographicNo);
        return certain;
    }

    private static DxresearchDAO.AssociationEntry generated(int id, int demographicNo, String code,
            String codingSystem) {
        return new DxresearchDAO.AssociationEntry(id, demographicNo, code, codingSystem);
    }

    private static DxAssociation association(String dxCodeType, String dxCode) {
        DxAssociation association = new DxAssociation();
        association.setDxCodeType(dxCodeType);
        association.setDxCode(dxCode);
        return association;
    }
}
