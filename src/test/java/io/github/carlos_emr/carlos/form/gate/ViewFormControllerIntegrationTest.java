/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.gate;

import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.Growth0To36FormService;
import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.web.AnnualAndLabReqFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcAr2007FormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcAr2012FormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcAr2020FormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcArClassicFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcNewbornFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcPerinatalOtherFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.ClinicalPartAFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.ClinicalPartBFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.FormPageViewModelAssembler;
import io.github.carlos_emr.carlos.form.web.MentalHealthFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.RehabStudyPartAFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.RehabStudyPartBFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.RhAndGrowthFormPageAssembler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A form can refuse the record only while its page is drawn. The user must see a refusal then, not a fault of the server.
 *
 * @since 2026-12-31
 */
@Tag("integration")
@Tag("form")
@DisplayName("Pages of the forms that refuse while they are drawn")
class ViewFormControllerIntegrationTest {

    @TempDir
    Path directory;

    @ParameterizedTest
    @CsvSource({"SecurityException, 403", "IllegalStateException, 500"})
    void shouldAnswerForThePage_thatFailsWhileItIsDrawn(String failure, int status) throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        RehabStudyFormService questionnaires = mock(RehabStudyFormService.class);
        FormViewVersionValidator versions = new FormViewVersionValidator(questionnaires,
                mock(Growth0To36FormService.class), mock(ClinicalFormService.class));
        FormPageViewModelAssembler pages = new FormPageViewModelAssembler(
                questionnaires,
                mock(AnnualAndLabReqFormPageAssembler.class),
                mock(BcAr2007FormPageAssembler.class),
                mock(BcAr2012FormPageAssembler.class),
                mock(BcAr2020FormPageAssembler.class),
                mock(BcArClassicFormPageAssembler.class),
                mock(BcNewbornFormPageAssembler.class),
                mock(BcPerinatalOtherFormPageAssembler.class),
                mock(ClinicalPartAFormPageAssembler.class),
                mock(ClinicalPartBFormPageAssembler.class),
                mock(MentalHealthFormPageAssembler.class),
                mock(RehabStudyPartAFormPageAssembler.class),
                mock(RehabStudyPartBFormPageAssembler.class),
                mock(RhAndGrowthFormPageAssembler.class));
        try (JspRenderServer server = JspRenderServer.builder(directory)
                .file("WEB-INF/jsp/form/formannual.jsp", "<p>FAKE half a form</p><% if (true) throw new "
                        + failure + "(\"FAKE refusal\"); %>")
                .controller(ViewFormController.class,
                        () -> new ViewFormController(rights, versions, mock(RemovedForms.class), pages))
                .grantRole("doctor", "_form", rights)
                .start()) {
            JspRenderServer.RenderedPage page = server.open("/form/formannual").parameter("demographic_no", "123")
                    .render(setup -> setup.getSession().setAttribute("userrole", "doctor"));

            assertThat(page.status()).isEqualTo(status);
            assertThat(page.body()).doesNotContain("FAKE half a form", "FAKE refusal");
        }
    }
}
