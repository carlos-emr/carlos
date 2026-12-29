/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.writers;

import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.AddReferralDocController;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.AddReferralDocForm;
import org.junit.jupiter.api.Tag;
import org.springframework.test.util.ReflectionTestUtils;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

import java.util.HashMap;
import java.util.Map;

@Tag("unit")
class AddReferralDocControllerPhoneUnitTest extends DirectoryPhoneWriterTestBase {
    @Override protected String input() { return "phone"; }
    @Override protected String number(Object row) { return (String) ReflectionTestUtils.getField(row, "phone"); }

    @Override protected String post(String shown, String typed) throws Exception {
        var dao = bean(BillingreferralDao.class);
        var row = new Billingreferral();
        row.setBillingreferralNo(37);
        ReflectionTestUtils.setField(row, "phone", shown);
        when(dao.getById(37)).thenReturn(row);
        doAnswer(this::written).when(dao).updateBillingreferral(any());
        var action = newController(AddReferralDocController.class);
        Map<String, Object> form = new HashMap<>();
        form.put("referral_no", "7400"); form.put("phone", typed); request.setParameter("id", "37");
        request.setParameter(input(), typed);
        return action.execute(request, response, Forms.of(AddReferralDocForm.class, form));
    }
}
