/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.mds.pageUtil.LabMacroForm;
import io.github.carlos_emr.carlos.mds.pageUtil.ReportStatusUpdateController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("JSON response header regression tests")
@Tag("unit")
@Tag("web")
class JsonResponseHeaderRegressionTest extends CarlosUnitTestBase {
    private static final Path PROJECT_ROOT = Path.of(System.getProperty("user.dir"));

    @Test
    @DisplayName("should emit UTF-8 JSON for report macro")
    void shouldEmitUtf8Json_forReportMacro() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/oscarMDS/RunMacro");
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setCharacterEncoding(StandardCharsets.ISO_8859_1.name());
        addLoggedInInfo(request);

        SecurityInfoManager securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        registerMock(TicklerAttachmentService.class, mock(TicklerAttachmentService.class));
        UserPropertyDAO userPropertyDAO = createAndRegisterMock(UserPropertyDAO.class);
        UserProperty macroProperty = new UserProperty();
        macroProperty.setValue("[{\"name\":\"東京\"}]");

        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_lab"), eq("w"), isNull()))
                .thenReturn(true);
        when(userPropertyDAO.getProp(eq("999998"), eq(UserProperty.LAB_MACRO_JSON))).thenReturn(macroProperty);

        newController(ReportStatusUpdateController.class).runMacro(
                new LabMacroForm("東京", "169", "HL7", "1", null), LoggedInInfo.getLoggedInInfoFromSession(request), response);

        assertThat(response.getContentType()).isEqualTo("application/json; charset=UTF-8");
        assertThat(response.getCharacterEncoding()).isEqualTo(StandardCharsets.UTF_8.name());
        assertThat(new String(response.getContentAsByteArray(), StandardCharsets.UTF_8)).contains("\"success\":true");
    }

    private void addLoggedInInfo(MockHttpServletRequest request) {
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        loggedInInfo.setLoggedInProvider(provider);
        loggedInInfo.setIp("127.0.0.1");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
    }
}
