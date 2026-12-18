/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.cleanroom.StrutsActionDispatchTestHarness;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.eform.gate.EFormViewRoutes;
import io.github.carlos_emr.carlos.eform.web.ApCacheLookup2Action;
import io.github.carlos_emr.carlos.library.eforms.gate.ViewSignatureControl2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Regression tests for Batch 4b scriptlet-free JSPs, route migration, and
 * {@link ViewSignatureControl2Action} view-model attributes.
 *
 * @since 2026-12-18
 */
@DisplayName("Batch 4b Scriptlet-Free JSP and Signature Control Regression Tests")
@Tag("unit")
@Tag("eform")
class Batch4bJspRegressionTest extends CarlosUnitTestBase {

    private static final Pattern RAW_SCRIPTLET = Pattern.compile("<%(?![@-])");

    private SecurityInfoManager securityInfoManager;

    @BeforeEach
    void setUpMocks() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
    }

    @Test
    void shouldRouteApCacheLookupToDedicatedAction_andRemoveStaleEFormViewRoute() throws Exception {
        assertThat(EFormViewRoutes.resolve("eform/efmformapconfig_lookup")).isNull();
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(
                "struts-eform.xml", "eform/efmformapconfig_lookup"))
                .contains(ApCacheLookup2Action.class.getName());
    }

    @Test
    void shouldPopulateSignatureControlAttributes_forScriptletFreeRendering() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/library/eforms/signatureControl");
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo info = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("999998");
        info.setLoggedInProvider(provider);
        info.setLoggedInSecurity(mock(Security.class));
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", info);
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(true);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            assertThat(new ViewSignatureControl2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(request.getAttribute("eformSignatureEnabled")).isInstanceOf(Boolean.class);
            assertThat(request.getAttribute("bundleLocale")).isInstanceOf(Locale.class);
        }
    }

    @Test
    void shouldContainZeroRawScriptletsOrLegacyEncoders_acrossAllBatch4bJsps() throws Exception {
        Path[] jsps = new Path[] {
            Path.of("src/main/webapp/WEB-INF/jsp/eform/efmformapconfig_lookup.jsp"),
            Path.of("src/main/webapp/WEB-INF/jsp/library/eforms/signatureControl.jsp"),
            Path.of("src/main/webapp/WEB-INF/jsp/signature_pad/tabletSignature.jsp")
        };

        for (Path jsp : jsps) {
            String content = Files.readString(jsp);
            assertThat(RAW_SCRIPTLET.matcher(content).find())
                    .as("Raw scriptlet found in %s", jsp)
                    .isFalse();
            assertThat(content).doesNotContain("<c:out");
            assertThat(content).doesNotContain("${e:for");
            assertThat(content).contains("SPDX-License-Identifier: GPL-2.0-or-later");
        }
    }

    @Test
    void shouldPreserveExternalDomAndJsContracts_inBatch4bJsps() throws Exception {
        String lookupJsp = Files.readString(Path.of(
                "src/main/webapp/WEB-INF/jsp/eform/efmformapconfig_lookup.jsp"));
        assertThat(lookupJsp)
                .contains("name=\"oscarAPCacheLookupType\"")
                .contains("name=\"oscarAPCacheLookupFailures\"")
                .contains("apCacheLookupViewModel.entries");

        String sigControlJsp = Files.readString(Path.of(
                "src/main/webapp/WEB-INF/jsp/library/eforms/signatureControl.jsp"));
        assertThat(sigControlJsp)
                .contains("contentType=\"text/javascript; charset=UTF-8\"")
                .contains("<c:if test=\"${eformSignatureEnabled}\">")
                .contains("function signatureUrl(")
                .contains("function unescapedSignatureAddress(")
                .contains("function storedSignatureUrl(")
                .contains("function signatureImageSize(")
                .contains("var signatureControl =")
                .contains("displayEl.replaceChildren(image)")
                .doesNotContain("innerHTML");

        String tabletJsp = Files.readString(Path.of(
                "src/main/webapp/WEB-INF/jsp/signature_pad/tabletSignature.jsp"));
        assertThat(tabletJsp)
                .contains("var _in_window = ${param.inWindow eq 'true' ? 'true' : 'false'};")
                .contains("var requestIdKey =")
                .contains("var previewImageUrl =")
                .contains("var storedImageUrl =")
                .contains("var contextPath =")
                .contains("id=\"canvas\"")
                .contains("id=\"signMessage\"")
                .contains("id=\"clear\"")
                .contains("id=\"save\"")
                .contains("id=\"signatureForm\"")
                .contains("id=\"signatureImage\"")
                .contains("name=\"source\" value=\"IPAD\"")
                .contains("name=\"ModuleType\"")
                .contains("name=\"saveToDB\"");
    }
}
