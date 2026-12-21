/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.waitinglist.util;

import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class WaitingListOwnerUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldOnlyModifyCurrentNamesInTheSelectedGroup() throws Exception {
        var names = createAndRegisterMock(WaitingListNameDao.class);
        var lists = createAndRegisterMock(WaitingListDao.class);
        var row = new WaitingListName();
        row.setGroupNo("A");
        row.setName("Original");
        when(names.find(7)).thenReturn(row);
        assertThrows(SecurityException.class, () -> WLWaitingListNameUtil.removeFromWaitingListName("7", "B"));
        assertThrows(SecurityException.class, () -> WLWaitingListNameUtil.updateWaitingListName("7", "Changed", "B", "1"));
        assertEquals("Original", row.getName());
        verifyNoInteractions(lists);
        verify(names, never()).merge(any());
        WLWaitingListNameUtil.updateWaitingListName("7", "Changed", "A", "1");
        assertEquals("Changed", row.getName());
        WLWaitingListNameUtil.removeFromWaitingListName("7", "A");
        assertEquals("Y", row.getIsHistory());
        verify(names, times(2)).merge(row);
        assertThrows(SecurityException.class, () -> WLWaitingListNameUtil.updateWaitingListName("7", "Old", "A", "1"));
    }
}
