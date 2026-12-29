/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.writers;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.model.Institution;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConAddInstitutionController;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConAddInstitutionForm;
import org.junit.jupiter.api.Tag;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class EctConAddInstitutionControllerPhoneUnitTest extends DirectoryPhoneWriterTestBase {
    @Override protected String input() { return "phone"; }
    @Override protected String number(Object row) { return (String) ReflectionTestUtils.getField(row, "phone"); }

    @Override protected String post(String shown, String typed) throws Exception {
        var dao = bean(InstitutionDao.class);
        var row = new Institution();
        row.setId(37);
        ReflectionTestUtils.setField(row, "phone", shown);
        when(dao.find(Integer.valueOf(37))).thenReturn(row);
        doAnswer(this::written).when(dao).merge(any());
        var action = newController(EctConAddInstitutionController.class);
        EctConAddInstitutionForm form = new EctConAddInstitutionForm();
        form.setWhichType(2); form.setId("37"); form.setName("FAKE Institution"); form.setPhone(typed);
        request.setParameter(input(), typed);
        return action.execute(request, response, form, new ExtendedModelMap(), PageRequests.messages());
    }
}
