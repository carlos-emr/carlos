/*
 * Copyright (c) 2026 CARLOS Contributors.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.model.DxAssociation;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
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

    @BeforeEach
    void setUp() {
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
        when(registry.findAssociationEntryIds()).thenReturn(List.of(501, 502));

        assertThat(service.rebuildAssociatedDiagnoses(admin)).isEqualTo(1);

        InOrder order = inOrder(transactions, registry, issues, charts);
        order.verify(transactions).getTransaction(argThat(TransactionDefinition::isReadOnly));
        order.verify(registry).findAssociationEntryIds();
        order.verify(issues).getAllCertainIssues();
        order.verify(transactions).commit(any());
        order.verify(transactions).getTransaction(argThat(definition -> !definition.isReadOnly()));
        order.verify(registry).removeAssociationEntries(List.of(501, 502));
        order.verify(charts).saveToDx(admin, "101", "E11", "icd10", true);
        order.verify(transactions).commit(any());
        verify(charts, never()).saveToDx(any(LoggedInInfo.class), org.mockito.ArgumentMatchers.eq("102"), anyString(),
                anyString(), anyBoolean());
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
        when(registry.findAssociationEntryIds()).thenReturn(List.of(501, 502)).thenReturn(List.of(501, 502, 503));

        service.rebuildAssociatedDiagnoses(admin);

        verify(registry, times(1)).findAssociationEntryIds();
        verify(registry).removeAssociationEntries(List.of(501, 502));
        verify(registry, never()).removeAllAssociationEntries();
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

    private static DxAssociation association(String dxCodeType, String dxCode) {
        DxAssociation association = new DxAssociation();
        association.setDxCodeType(dxCodeType);
        association.setDxCode(dxCode);
        return association;
    }
}
