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
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("The chart's issue list")
@Tag("unit")
@Tag("fast")
class CaseManagementIssueListLoaderUnitTest {

    @Test
    void shouldQueryCaseManagementMgr_whenAddingLocalIssues() {
        CaseManagementManager caseManagementMgr = mock(CaseManagementManager.class);
        when(caseManagementMgr.getIssues(101, false)).thenReturn(List.of());
        when(caseManagementMgr.getIssues(101, null)).thenReturn(List.of());
        var loader = new CaseManagementIssueListLoader(
                caseManagementMgr, mock(IssueDAO.class), mock(CaseManagementNoteDAO.class));
        LoggedInInfo reader = mock(LoggedInInfo.class);

        loader.addLocalIssues(reader, "999998", new ArrayList<>(), 101, true, 1);
        loader.addLocalIssues(reader, "999998", new ArrayList<>(), 101, false, 1);

        verify(caseManagementMgr).getIssues(101, false);
        verify(caseManagementMgr).getIssues(101, null);
    }
}
