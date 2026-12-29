/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.providers.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

import java.util.HashMap;
import java.util.Map;

@Tag("unit")
class ProEditPrinterControllerUnitTest extends CarlosWebTestBase {
    private UserPropertyDAO properties;

    private ProEditPrinterController action(String method, boolean allowed) {
        mockRequest.setMethod(method);
        properties = mock(UserPropertyDAO.class);
        replaceSpringUtilsBean(UserPropertyDAO.class, properties);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(allowed);
        return newController(ProEditPrinterController.class);
    }

    @Test void shouldPreservePrinterSettings_whenOpeningPreferences() throws Exception {
        assertThat(action("GET", true).execute(mockRequest, mockResponse, Forms.of(ProEditPrinterForm.class, Map.of()))).isEqualTo("success");
        assertThat(mockRequest.getAttribute("status")).isNull();
        verifyNoInteractions(properties);
    }

    @Test void shouldRejectWithoutChangingSettings_whenMethodUnsupported() throws Exception {
        assertThat(action("PUT", true).execute(mockRequest, mockResponse, Forms.of(ProEditPrinterForm.class, Map.of()))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        verifyNoInteractions(properties);
    }

    @Test void shouldPreserveSettings_whenSaveDenied() {
        ProEditPrinterController action = action("POST", false);
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(properties);
    }

    @Test void shouldPersistPrinterAndReportSuccess_whenSaveExplicit() throws Exception {
        ProEditPrinterController action = action("POST", true);
        Map<String, Object> form = new HashMap<>();
        form.put("defaultPrinterNamePDFLabel", "Clinic's Label Printer");
        form.put("silentPrintPDFLabel", true);
        assertThat(action.execute(mockRequest, mockResponse, Forms.of(ProEditPrinterForm.class, form))).isEqualTo("success");
        ArgumentCaptor<UserProperty> saved = ArgumentCaptor.forClass(UserProperty.class);
        verify(properties, times(12)).saveProp(saved.capture());
        assertThat(saved.getAllValues()).anySatisfy(prop -> {
            assertThat(prop.getName()).isEqualTo(UserProperty.DEFAULT_PRINTER_PDF_LABEL);
            assertThat(prop.getValue()).isEqualTo("Clinic's Label Printer");
        }).anySatisfy(prop -> {
            assertThat(prop.getName()).isEqualTo(UserProperty.DEFAULT_PRINTER_PDF_LABEL_SILENT_PRINT);
            assertThat(prop.getValue()).isEqualTo("yes");
        });
        assertThat(mockRequest.getAttribute("status")).isEqualTo("complete");
    }
}
