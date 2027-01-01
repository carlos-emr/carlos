/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.writers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Tag;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.billings.ca.bc.service.ReferralDoctorService;
import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;

@Tag("unit")
class ReferralDoctorServicePhoneUnitTest extends DirectoryPhoneWriterTestBase {
    @Override protected String input() { return "phone"; }
    @Override protected String number(Object row) { return (String) ReflectionTestUtils.getField(row, "phone"); }

    @Override protected String post(String shown, String typed) throws Exception {
        var dao = bean(BillingreferralDao.class);
        var row = new Billingreferral();
        row.setBillingreferralNo(37);
        ReflectionTestUtils.setField(row, "phone", shown);
        when(dao.findForUpdate(37)).thenReturn(row);
        doAnswer(this::written).when(dao).updateBillingreferral(any());
        request.setParameter(input(), typed);
        try {
            new ReferralDoctorService(dao,
                    bean(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                    bean(org.springframework.transaction.PlatformTransactionManager.class))
                    .change(37, "07400", doctor -> { }, request);
            return "saved";
        } catch (PhoneColumnForm.Refused refused) {
            return answer(refused);
        }
    }
}
