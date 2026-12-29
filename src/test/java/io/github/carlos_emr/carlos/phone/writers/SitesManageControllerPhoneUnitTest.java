/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.writers;

import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.web.SitesManageController;
import org.junit.jupiter.api.Tag;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class SitesManageControllerPhoneUnitTest extends DirectoryPhoneWriterTestBase {
    @Override protected String input() { return "site.phone"; }
    @Override protected String number(Object row) { return (String) ReflectionTestUtils.getField(row, "phone"); }

    @Override protected String post(String shown, String typed) throws Exception {
        var dao = bean(SiteDao.class);
        var stored = new Site();
        stored.setSiteId(37);
        ReflectionTestUtils.setField(stored, "phone", shown);
        when(dao.getById(37)).thenReturn(stored);
        doAnswer(this::written).when(dao).save(any());
        var action = newController(SitesManageController.class);
        var bound = new Site();
        bound.setSiteId(37);
        bound.setName("FAKE Directory"); bound.setShortName("FAKE"); bound.setBgColor("#aabbcc");
        bound.setPhone(typed);
        action.setSite(bound);
        request.setParameter("method", "save"); request.setParameter(input(), typed);
        return action.execute(request, response, new ExtendedModelMap());
    }
}
