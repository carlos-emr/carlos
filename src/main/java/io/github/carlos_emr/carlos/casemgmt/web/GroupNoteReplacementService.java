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
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional service replacing group note links with a newly saved note revision.
 * Joins the enclosing note-save transaction so link updates commit or roll back with the note.
 *
 * @since 2026-12-31
 */
@Service
public class GroupNoteReplacementService {

    private final GroupNoteDao groupNoteDao;
    private final SecurityInfoManager securityInfoManager;
    private final CaseManagementManager caseManagementMgr;
    private final SystemPreferencesDao systemPreferencesDao;

    /**
     * Creates the group note replacement service.
     *
     * @param groupNoteDao GroupNoteDao persistence access for group note links
     * @param securityInfoManager SecurityInfoManager authorization checks for linked charts
     * @param caseManagementMgr CaseManagementManager program and note access checks
     * @param systemPreferencesDao SystemPreferencesDao feature flag lookup
     */
    public GroupNoteReplacementService(GroupNoteDao groupNoteDao,
                                       SecurityInfoManager securityInfoManager,
                                       CaseManagementManager caseManagementMgr,
                                       SystemPreferencesDao systemPreferencesDao) {
        this.groupNoteDao = groupNoteDao;
        this.securityInfoManager = securityInfoManager;
        this.caseManagementMgr = caseManagementMgr;
        this.systemPreferencesDao = systemPreferencesDao;
    }

    /**
     * Replaces active group links pointing to {@code openedNoteId} with links to {@code savedNoteId}
     * in every chart the authenticated user is allowed to write in.
     *
     * @param login LoggedInInfo the signed-in provider
     * @param openedNoteId long the revision the save started from
     * @param savedNoteId long the newly saved revision ID
     * @param programId String the program of the chart window
     */
    @Transactional
    public void replaceWith(LoggedInInfo login, long openedNoteId, long savedNoteId, String programId) {
        new GroupNoteCopies(groupNoteDao, securityInfoManager, caseManagementMgr, systemPreferencesDao)
                .replaceWith(login, openedNoteId, savedNoteId, programId);
    }
}
