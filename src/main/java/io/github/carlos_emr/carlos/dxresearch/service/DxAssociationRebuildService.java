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

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.model.DxAssociation;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.LinkedHashSet;
import java.util.Set;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Rebuilds the disease registry entries that issue-to-diagnosis associations generate (Administration ▸
 * Disease Registry ▸ the associations page's auto-populate).
 *
 * <p>The rebuild deletes every generated entry ({@code dxresearch.association = 1}) and adds one for each certain
 * chart issue that matches an association. It used to run as separate DAO transactions from the action: a failure
 * after the delete (reading the issues, or saving one entry) left the registry with some or all generated entries
 * gone. The delete and the additions now commit or roll back together, so a failed rebuild leaves the earlier
 * entries in place.</p>
 *
 * <p>That write transaction is kept short, because the registry is used from every chart while it runs. The
 * matching (every certain issue, its issue and its association) is read first, in a read-only transaction, and the
 * write transaction only deletes the generated entries by key ({@link DxresearchDAO#removeAllAssociationEntries()})
 * and adds one entry per patient and diagnosis.</p>
 *
 * @since 2026-12-08
 */
@Service
public class DxAssociationRebuildService {

    private final CaseManagementIssueDAO caseManagementIssueDao;
    private final IssueDAO issueDao;
    private final DxDao dxDao;
    private final DxresearchDAO dxresearchDao;
    private final CaseManagementManager caseManagementManager;
    private final PlatformTransactionManager transactionManager;

    // applicationContext.xml defines some of these DAOs twice (CaseManagementIssueDAO and caseManagementIssueDAO, and
    // the XML beans beside their scanned @Repository classes): name the ones the rest of the application uses.
    public DxAssociationRebuildService(@Qualifier("CaseManagementIssueDAO") CaseManagementIssueDAO caseManagementIssueDao,
            @Qualifier("IssueDAO") IssueDAO issueDao, @Qualifier("DxDao") DxDao dxDao,
            @Qualifier("DxresearchDAO") DxresearchDAO dxresearchDao,
            @Qualifier("caseManagementManager") CaseManagementManager caseManagementManager,
            PlatformTransactionManager transactionManager) {
        this.caseManagementIssueDao = caseManagementIssueDao;
        this.issueDao = issueDao;
        this.dxDao = dxDao;
        this.dxresearchDao = dxresearchDao;
        this.caseManagementManager = caseManagementManager;
        this.transactionManager = transactionManager;
    }

    /**
     * Replaces the generated disease registry entries with those the current associations and certain issues give,
     * all or nothing. The matches are read first, in a read-only transaction; the delete and the additions then run in
     * one write transaction, which the DAOs and {@link CaseManagementManager#saveToDx} join, so a failure leaves the
     * earlier entries in place.
     *
     * @param loggedInInfo the administrator running the rebuild, recorded as each new entry's provider
     * @return how many certain issues matched an association (an entry already present is not added twice)
     */
    public int rebuildAssociatedDiagnoses(LoggedInInfo loggedInInfo) {
        TransactionTemplate read = new TransactionTemplate(transactionManager);
        read.setReadOnly(true);
        Matches matches = java.util.Objects.requireNonNull(read.execute(status -> findMatches()));

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            dxresearchDao.removeAllAssociationEntries();
            for (Entry entry : matches.entries()) {
                caseManagementManager.saveToDx(loggedInInfo, entry.demographicNo(), entry.dxCode(), entry.codingSystem(),
                        true);
            }
        });
        return matches.matched();
    }

    /**
     * Every certain issue an association matches, as the entry it gives. Several issues of one patient can give the
     * same entry; {@code saveToDx} adds it once either way, so it is listed once.
     */
    private Matches findMatches() {
        Set<Entry> entries = new LinkedHashSet<>();
        int matched = 0;
        for (CaseManagementIssue certain : caseManagementIssueDao.getAllCertainIssues()) {
            Issue issue = issueDao.getIssue(certain.getIssue().getId());
            DxAssociation association = dxDao.findAssociation(issue.getType(), issue.getCode());
            if (association != null) {
                entries.add(new Entry(certain.getDemographic_no().toString(), association.getDxCode(),
                        association.getDxCodeType()));
                matched++;
            }
        }
        return new Matches(entries, matched);
    }

    /** One registry entry to add: the patient, the diagnosis code and its coding system. */
    private record Entry(String demographicNo, String dxCode, String codingSystem) {
    }

    /** The entries to add, and how many certain issues matched an association. */
    private record Matches(Set<Entry> entries, int matched) {
    }
}
