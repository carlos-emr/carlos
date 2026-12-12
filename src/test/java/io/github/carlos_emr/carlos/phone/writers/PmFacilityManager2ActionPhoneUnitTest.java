/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.writers;

import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.PMmodule.web.admin.FacilityManager2Action;
import io.github.carlos_emr.carlos.log.LogAction;
import org.junit.jupiter.api.Tag;
import org.springframework.test.util.ReflectionTestUtils;
import static org.mockito.Mockito.*;

@Tag("unit")
class PmFacilityManager2ActionPhoneUnitTest extends DirectoryPhoneWriterTestBase {
    @Override protected String input() { return "facility.contactPhone"; }
    @Override protected String number(Object row) { return (String) ReflectionTestUtils.getField(row, "contactPhone"); }

    @Override protected String post(String shown, String typed) throws Exception {
        var dao = bean(FacilityDao.class);
        var row = new Facility("FAKE Directory", "FAKE");
        row.setId(37);
        ReflectionTestUtils.setField(row, "contactPhone", shown);
        when(dao.find(Integer.valueOf(37))).thenReturn(row);
        doAnswer(this::written).when(dao).merge(any());
        var action = spy(new FacilityManager2Action());
        doReturn("Facility saved").when(action).getText(anyString(), anyString());
        doReturn("list").when(action).list();
        action.getFacility().setId(37);
        action.getFacility().setName("FAKE Directory");
        action.getFacility().setContactPhone(typed);
        request.setParameter("method", "save"); request.setParameter(input(), typed);
        try (var audit = mockStatic(LogAction.class)) { return action.execute(); }
    }
}
