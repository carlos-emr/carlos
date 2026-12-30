/*
 * Copyright (c) 2026 CARLOS Contributors.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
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
 * matching (every certain issue, its issue and its association) and the ids of the generated entries are read first,
 * in a read-only transaction, and the write transaction only deletes those entries by key
 * ({@link DxresearchDAO#removeAssociationEntries}) and adds one entry per patient and diagnosis. A chart that saves a
 * certain issue between the two adds its generated entry after the ids were read, so the rebuild keeps it: deleting
 * every generated entry at write time removed it, and the matches read before could not add it back.</p>
 *
 * <p>A chart save can also find its entry already there, as an earlier generated entry the matches no longer give
 * (an association since changed), and add none: the rebuild then deletes the entry the chart relies on. So the write
 * transaction ends by reading again, at read committed, the certain issues of each patient whose generated entries it
 * deleted and did not add again, and adds what they now give.
 * A chart can reuse a generated entry only while holding its row lock through commit. Either the delete
 * waits for the chart and this last read sees its issue, or the chart skips the locked row and inserts
 * an entry outside the rebuild's id list. The chart never waits for a rebuild lock.</p>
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
    // java:S6830 (bean names should start lower case) does not apply: these are the existing bean names, defined in
    // applicationContext.xml and used across the application, not names this class declares.
    @SuppressWarnings("java:S6830")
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
     * all or nothing. The matches are read first, in a read-only transaction; the delete, the additions and the
     * closing read of the patients whose generated entries go then run in one write transaction, at read committed,
     * which the DAOs and {@link CaseManagementManager#saveToDx} join, so a failure leaves the earlier entries in place.
     *
     * @param loggedInInfo the administrator running the rebuild, recorded as each new entry's provider
     * @return how many certain issues matched an association (an entry already present is not added twice)
     */
    public int rebuildAssociatedDiagnoses(LoggedInInfo loggedInInfo) {
        TransactionTemplate read = new TransactionTemplate(transactionManager);
        read.setReadOnly(true);
        Matches matches = java.util.Objects.requireNonNull(read.execute(status -> findMatches()));

        TransactionTemplate write = new TransactionTemplate(transactionManager);
        // Read committed, so the closing read of the patients' issues sees every chart save committed before it.
        write.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        write.executeWithoutResult(status -> {
            dxresearchDao.removeAssociationEntries(matches.generatedIds());
            for (Entry entry : matches.entries()) {
                save(loggedInInfo, entry);
            }
            for (String demographicNo : matches.patientsLosingEntries()) {
                for (CaseManagementIssue issue : caseManagementIssueDao.getIssuesByDemographic(demographicNo)) {
                    Entry entry = issue.isCertain() ? entryOf(issue) : null;
                    if (entry != null) {
                        save(loggedInInfo, entry);
                    }
                }
            }
            LogAction.addLogStrict(loggedInInfo, LogConst.UPDATE, "DxResearch", null, null,
                    "rebuild associations matchedIssues=" + matches.matched());
        });
        return matches.matched();
    }

    private void save(LoggedInInfo loggedInInfo, Entry entry) {
        caseManagementManager.saveToDx(loggedInInfo, entry.demographicNo(), entry.dxCode(), entry.codingSystem(), true);
    }

    /**
     * Every certain issue an association matches, as the entry it gives, and the generated entries already there.
     * Several issues of one patient can give the same entry; {@code saveToDx} adds it once either way, so it is listed
     * once. The generated entries are read first: an issue saved, with its entry, after that read is either among the
     * issues read here or not, and its entry is kept either way.
     */
    private Matches findMatches() {
        List<DxresearchDAO.AssociationEntry> generated = List.copyOf(dxresearchDao.findAssociationEntries());
        Set<Entry> entries = new LinkedHashSet<>();
        int matched = 0;
        for (CaseManagementIssue certain : caseManagementIssueDao.getAllCertainIssues()) {
            Entry entry = entryOf(certain);
            if (entry != null) {
                entries.add(entry);
                matched++;
            }
        }
        List<Integer> generatedIds = new ArrayList<>(generated.size());
        // Sorted, so the closing reads run in the same order on every rebuild.
        Set<String> patientsLosingEntries = new TreeSet<>();
        for (DxresearchDAO.AssociationEntry entry : generated) {
            generatedIds.add(entry.id());
            String demographicNo = String.valueOf(entry.demographicNo());
            if (!entries.contains(new Entry(demographicNo, entry.code(), entry.codingSystem()))) {
                patientsLosingEntries.add(demographicNo);
            }
        }
        return new Matches(entries, matched, generatedIds, patientsLosingEntries);
    }

    /** The entry certain issue {@code certain} gives, or {@code null} when no association matches its issue. */
    private Entry entryOf(CaseManagementIssue certain) {
        Issue issue = issueDao.getIssue(certain.getIssue().getId());
        DxAssociation association = dxDao.findAssociation(issue.getType(), issue.getCode());
        return association == null ? null
                : new Entry(certain.getDemographic_no().toString(), association.getDxCode(), association.getDxCodeType());
    }

    /** One registry entry to add: the patient, the diagnosis code and its coding system. */
    private record Entry(String demographicNo, String dxCode, String codingSystem) {
    }

    /**
     * The entries to add, how many certain issues matched an association, the generated entries to replace, and the
     * patients some of whose generated entries are deleted and not added again (read again before the commit).
     */
    private record Matches(Set<Entry> entries, int matched, List<Integer> generatedIds,
            Set<String> patientsLosingEntries) {
    }
}
