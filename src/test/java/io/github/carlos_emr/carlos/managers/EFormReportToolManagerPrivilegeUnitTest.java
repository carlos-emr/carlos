/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormReportToolDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.EFormReportTool;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the {@code _admin.eformreporttool} privilege checks of
 * {@link EFormReportToolManagerImpl}.
 *
 * <p>Listing and counting report tables needs the read privilege; marking the latest forms, adding
 * a tool, clearing its data and removing it need the write privilege. Every test starts from a
 * user who holds nothing and grants only what the case needs, so a dropped check, or one that asks
 * for the wrong access level, fails a test. A refusal must leave the DAOs untouched.</p>
 *
 * <p>{@code populateReportTable} is checked for a user with no privilege only. It clears and
 * rewrites the report table yet asks for the read privilege; that level is not pinned here.</p>
 *
 * @since 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("EFormReportToolManagerImpl _admin.eformreporttool privileges")
@Tag("unit")
@Tag("fast")
@Tag("manager")
@Tag("security")
class EFormReportToolManagerPrivilegeUnitTest extends CarlosUnitTestBase {

    private static final Integer TOOL_ID = 77;

    @Mock
    private EFormReportToolDao eformReportToolDao;
    @Mock
    private EFormDao eformDao;
    @Mock
    private EFormValueDao eformValueDao;
    @Mock
    private EFormDataDao eformDataDao;
    @Mock
    private SecurityInfoManager securityInfoManager;
    @Mock
    private LoggedInInfo loggedInInfo;

    private EFormReportToolManagerImpl manager;

    @BeforeEach
    void setUp() {
        manager = new EFormReportToolManagerImpl();
        injectDependency(manager, "eformReportToolDao", eformReportToolDao);
        injectDependency(manager, "eformDao", eformDao);
        injectDependency(manager, "eformValueDao", eformValueDao);
        injectDependency(manager, "eformDataDao", eformDataDao);
        injectDependency(manager, "securityInfoManager", securityInfoManager);
        // A mock answers false to every hasPrivilege call, so nothing is allowed until a test grants it.
    }

    private void grant(String level) {
        lenient().when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.eformreporttool", level, (String) null))
                .thenReturn(true);
    }

    private void verifyNoDaoWasUsed() {
        verifyNoInteractions(eformReportToolDao, eformDao, eformValueDao, eformDataDao);
    }

    private static EFormReportTool tool() {
        EFormReportTool tool = new EFormReportTool();
        tool.setId(TOOL_ID);
        tool.setEformId(500);
        tool.setTableName("eft_fake_report");
        return tool;
    }

    @Test
    @DisplayName("should refuse to list the report tools when nothing is allowed")
    void shouldRefuseToList_whenNothingIsAllowed() {
        assertThatThrownBy(() -> manager.findAll(loggedInInfo, 0, 10))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        verifyNoDaoWasUsed();
    }

    @Test
    @DisplayName("should refuse to list the report tools when the user can only write")
    void shouldRefuseToList_whenTheUserCanOnlyWrite() {
        grant("w");

        assertThatThrownBy(() -> manager.findAll(loggedInInfo, 0, 10))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        verifyNoDaoWasUsed();
    }

    @Test
    @DisplayName("should list the report tools when the read is allowed")
    void shouldList_whenTheReadIsAllowed() {
        grant("r");
        List<EFormReportTool> tools = List.of(tool());
        when(eformReportToolDao.findAll(0, 10)).thenReturn(tools);

        assertThat(manager.findAll(loggedInInfo, 0, 10)).isSameAs(tools);
    }

    @Test
    @DisplayName("should refuse to mark the latest forms when nothing is allowed")
    void shouldRefuseToMarkLatest_whenNothingIsAllowed() {
        assertThatThrownBy(() -> manager.markLatest(loggedInInfo, TOOL_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        verifyNoDaoWasUsed();
    }

    @Test
    @DisplayName("should refuse to mark the latest forms when the user can only read")
    void shouldRefuseToMarkLatest_whenTheUserCanOnlyRead() {
        grant("r");

        assertThatThrownBy(() -> manager.markLatest(loggedInInfo, TOOL_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        verifyNoDaoWasUsed();
    }

    @Test
    @DisplayName("should mark the latest forms when the write is allowed")
    void shouldMarkLatest_whenTheWriteIsAllowed() {
        grant("w");

        manager.markLatest(loggedInInfo, TOOL_ID);

        verify(eformReportToolDao).markLatest(TOOL_ID);
    }

    @Test
    @DisplayName("should refuse to add a report tool when nothing is allowed")
    void shouldRefuseToAdd_whenNothingIsAllowed() {
        assertThatThrownBy(() -> manager.addNew(loggedInInfo, tool()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        verifyNoDaoWasUsed();
    }

    @Test
    @DisplayName("should refuse to add a report tool when the user can only read")
    void shouldRefuseToAdd_whenTheUserCanOnlyRead() {
        grant("r");

        assertThatThrownBy(() -> manager.addNew(loggedInInfo, tool()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        verifyNoDaoWasUsed();
    }

    @Test
    @DisplayName("should refuse to rebuild a report table when nothing is allowed")
    void shouldRefuseToPopulate_whenNothingIsAllowed() {
        assertThatThrownBy(() -> manager.populateReportTable(loggedInInfo, TOOL_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        verifyNoDaoWasUsed();
    }

    @Test
    @DisplayName("should refuse to clear a report table when nothing is allowed")
    void shouldRefuseToClear_whenNothingIsAllowed() {
        assertThatThrownBy(() -> manager.deleteAllData(loggedInInfo, TOOL_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        verifyNoDaoWasUsed();
    }

    @Test
    @DisplayName("should refuse to clear a report table when the user can only read")
    void shouldRefuseToClear_whenTheUserCanOnlyRead() {
        grant("r");

        assertThatThrownBy(() -> manager.deleteAllData(loggedInInfo, TOOL_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        verifyNoDaoWasUsed();
    }

    @Test
    @DisplayName("should refuse to remove a report tool when nothing is allowed")
    void shouldRefuseToRemove_whenNothingIsAllowed() {
        assertThatThrownBy(() -> manager.remove(loggedInInfo, TOOL_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        verifyNoDaoWasUsed();
    }

    @Test
    @DisplayName("should refuse to remove a report tool when the user can only read")
    void shouldRefuseToRemove_whenTheUserCanOnlyRead() {
        grant("r");

        assertThatThrownBy(() -> manager.remove(loggedInInfo, TOOL_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        verifyNoDaoWasUsed();
    }

    @Test
    @DisplayName("should clear the report table of a tool when the write is allowed")
    void shouldClear_whenTheWriteIsAllowed() {
        grant("w");
        EFormReportTool tool = tool();
        tool.setDateLastPopulated(new Date());
        tool.setLatestMarked(true);
        // dao.find(Integer) resolves to find(Object); the stub must match that overload.
        when(eformReportToolDao.find((Object) TOOL_ID)).thenReturn(tool);

        manager.deleteAllData(loggedInInfo, TOOL_ID);

        verify(eformReportToolDao).deleteAllData(tool);
        verify(eformReportToolDao).merge(tool);
        assertThat(tool.getDateLastPopulated()).isNull();
        assertThat(tool.isLatestMarked()).isFalse();
    }

    @Test
    @DisplayName("should drop and remove a report tool when the write is allowed")
    void shouldRemove_whenTheWriteIsAllowed() {
        grant("w");
        EFormReportTool tool = tool();
        when(eformReportToolDao.find((Object) TOOL_ID)).thenReturn(tool);

        manager.remove(loggedInInfo, TOOL_ID);

        // The report table is dropped first and its row removed after.
        InOrder inOrder = inOrder(eformReportToolDao);
        inOrder.verify(eformReportToolDao).drop(tool);
        inOrder.verify(eformReportToolDao).remove((Object) TOOL_ID);
    }

    @Test
    @DisplayName("should count the records of the tool found by number when the read is allowed")
    void shouldCountByNumber_whenTheReadIsAllowed() {
        grant("r");
        EFormReportTool tool = tool();
        when(eformReportToolDao.find((Object) TOOL_ID)).thenReturn(tool);
        when(eformReportToolDao.getNumRecords(tool)).thenReturn(12);

        assertThat(manager.getNumRecords(loggedInInfo, TOOL_ID)).isEqualTo(12);
    }

    @Test
    @DisplayName("should refuse to count the records of a tool when nothing is allowed")
    void shouldRefuseToCount_whenNothingIsAllowed() {
        assertThatThrownBy(() -> manager.getNumRecords(loggedInInfo, tool()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        verifyNoDaoWasUsed();
    }

    @Test
    @DisplayName("should refuse to count the records of a tool when the user can only write")
    void shouldRefuseToCount_whenTheUserCanOnlyWrite() {
        grant("w");

        assertThatThrownBy(() -> manager.getNumRecords(loggedInInfo, tool()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        verifyNoDaoWasUsed();
    }

    @Test
    @DisplayName("should refuse to count the records of a tool given by number when nothing is allowed")
    void shouldRefuseToCountByNumber_whenNothingIsAllowed() {
        assertThatThrownBy(() -> manager.getNumRecords(loggedInInfo, TOOL_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_admin.eformreporttool");

        // The tool is looked up before the check, which is not pinned; what must never happen is the count.
        // any() also matches the null tool a mock returns for the lookup, which any(Class) would not.
        verify(eformReportToolDao, never()).getNumRecords(any());
    }

    @Test
    @DisplayName("should count the records of a tool when the read is allowed")
    void shouldCount_whenTheReadIsAllowed() {
        grant("r");
        EFormReportTool tool = tool();
        when(eformReportToolDao.getNumRecords(tool)).thenReturn(12);

        assertThat(manager.getNumRecords(loggedInInfo, tool)).isEqualTo(12);
    }
}
