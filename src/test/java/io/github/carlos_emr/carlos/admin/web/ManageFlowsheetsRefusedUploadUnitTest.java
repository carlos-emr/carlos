/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * An upload that is refused before the action runs. The page it led to read the files again and stored them, although it
 * asked only for the right to read.
 */
@Tag("unit")
class ManageFlowsheetsRefusedUploadUnitTest extends CarlosUnitTestBase {

    private static final String UPLOAD = """
            --FAKE
            Content-Disposition: form-data; name="flowsheet_file"; filename="empty.xml"
            Content-Type: text/xml


            --FAKE
            Content-Disposition: form-data; name="other"; filename="flowsheet.xml"
            Content-Type: text/xml

            <flowsheet name="FAKE"/>
            --FAKE--
            """.replace("\n", "\r\n");

    @Test
    @DisplayName("should store nothing when one file of the upload is empty")
    void shouldStoreNothing_whenOneFileOfTheUploadIsEmpty() throws Exception {
        var flowsheets = mock(MeasurementTemplateFlowSheetConfig.class);
        SecurityInfoManager everyRight = mock(SecurityInfoManager.class);
        when(everyRight.hasPrivilege(any(), any(), any(), nullable(String.class))).thenReturn(true);
        try (var registry = mockStatic(MeasurementTemplateFlowSheetConfig.class);
             var pages = PageServletFixture.with(everyRight, ManageFlowsheetsUploadController.class,
                     () -> new ManageFlowsheetsUploadController())) {
            registry.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(flowsheets);
            MockHttpServletRequest request = pages.signedIn("POST", "/admin/ManageFlowsheetsUpload");
            request.setContentType("multipart/form-data; boundary=FAKE");
            request.setContent(UPLOAD.getBytes(StandardCharsets.UTF_8));

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/uploadRejected.jsp");

            verifyNoInteractions(flowsheets);
        }
    }
}
