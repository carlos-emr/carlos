/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.writers;

import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.service.SitePersister;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import org.junit.jupiter.api.Tag;
import org.springframework.test.util.ReflectionTestUtils;
import static org.mockito.Mockito.*;

@Tag("unit")
class SitePersisterPhoneUnitTest extends DirectoryPhoneWriterTestBase {
    @Override protected String input() { return "phone"; }
    @Override protected String number(Object row) { return (String) ReflectionTestUtils.getField(row, "phone"); }

    @Override protected String post(String shown, String typed) throws Exception {
        var dao = bean(SiteDao.class);
        var stored = new Site();
        stored.setSiteId(37);
        ReflectionTestUtils.setField(stored, "phone", shown);
        when(dao.findForUpdate(37)).thenReturn(stored);
        doAnswer(this::written).when(dao).save(any());
        request.setParameter(input(), typed);
        try {
            new SitePersister(dao,
                    bean(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                    bean(org.springframework.transaction.PlatformTransactionManager.class))
                    .change(37, site -> { }, request);
            return "saved";
        } catch (PhoneColumnForm.Refused refused) {
            return answer(refused);
        }
    }
}
