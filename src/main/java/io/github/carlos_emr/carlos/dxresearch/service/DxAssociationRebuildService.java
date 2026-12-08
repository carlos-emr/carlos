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
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rebuilds the disease registry entries that issue-to-diagnosis associations generate (Administration ▸
 * Disease Registry ▸ the associations page's auto-populate).
 *
 * <p>The rebuild deletes every generated entry ({@code dxresearch.association = 1}) and adds one for each certain
 * chart issue that matches an association. It used to run as separate DAO transactions from the action: a failure
 * after the delete (reading the issues, or saving one entry) left the registry with some or all generated entries
 * gone. The whole rebuild now commits or rolls back together, so a failed rebuild leaves the earlier entries in
 * place.</p>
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

    // applicationContext.xml defines some of these DAOs twice (CaseManagementIssueDAO and caseManagementIssueDAO, and
    // the XML beans beside their scanned @Repository classes): name the ones the rest of the application uses.
    public DxAssociationRebuildService(@Qualifier("CaseManagementIssueDAO") CaseManagementIssueDAO caseManagementIssueDao,
            @Qualifier("IssueDAO") IssueDAO issueDao, @Qualifier("DxDao") DxDao dxDao,
            @Qualifier("DxresearchDAO") DxresearchDAO dxresearchDao,
            @Qualifier("caseManagementManager") CaseManagementManager caseManagementManager) {
        this.caseManagementIssueDao = caseManagementIssueDao;
        this.issueDao = issueDao;
        this.dxDao = dxDao;
        this.dxresearchDao = dxresearchDao;
        this.caseManagementManager = caseManagementManager;
    }

    /**
     * Replaces the generated disease registry entries with those the current associations and certain issues give,
     * all or nothing. The DAOs and {@link CaseManagementManager#saveToDx} join this transaction.
     *
     * @param loggedInInfo the administrator running the rebuild, recorded as each new entry's provider
     * @return how many certain issues matched an association (an entry already present is not added twice)
     */
    @Transactional
    public int rebuildAssociatedDiagnoses(LoggedInInfo loggedInInfo) {
        dxresearchDao.removeAllAssociationEntries();
        int matched = 0;
        for (CaseManagementIssue certain : caseManagementIssueDao.getAllCertainIssues()) {
            Issue issue = issueDao.getIssue(certain.getIssue().getId());
            DxAssociation association = dxDao.findAssociation(issue.getType(), issue.getCode());
            if (association != null) {
                caseManagementManager.saveToDx(loggedInInfo, certain.getDemographic_no().toString(),
                        association.getDxCode(), association.getDxCodeType(), true);
                matched++;
            }
        }
        return matched;
    }
}
