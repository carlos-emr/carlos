/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.messenger.docxfer.util.MsgCommxml;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockitoAnnotations;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.lenient;

/**
 * Unit tests for {@link MsgTransferPostItemsController}.
 *
 * <p>Covers privilege enforcement, POST-only method check, xmlDoc null guard,
 * and first-use transfer staging with authenticated sender identity.
 *
 * @since 2026-04-13
 */
@DisplayName("MsgTransferPostItemsController Tests")
@Tag("integration")
@Tag("messenger")
class MsgTransferPostItemsControllerTest extends CarlosWebTestBase {

    private static final String TEST_PROVIDER = "999998";
    private MsgTransferPostItemsController action;

    @BeforeEach
    void setUp() throws Exception {
        MockitoAnnotations.openMocks(this);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);

        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(TEST_PROVIDER);
        String key = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
        setSessionAttribute(key, mockLoggedInInfo);

        ProviderManager2 providerManager = mock(ProviderManager2.class);
        Provider provider = new Provider();
        provider.setProviderNo(TEST_PROVIDER);
        provider.setFirstName("FAKE");
        provider.setLastName("Sender");
        lenient().when(providerManager.getProvider(mockLoggedInInfo, TEST_PROVIDER)).thenReturn(provider);
        replaceSpringUtilsBean(ProviderManager2.class, providerManager);

        action = new MsgTransferPostItemsController();
        java.lang.reflect.Field f = MsgTransferPostItemsController.class.getDeclaredField("securityInfoManager");
        f.setAccessible(true);
        f.set(action, mockSecurityInfoManager);
    }

    @Test
    @DisplayName("should throw SecurityException when _msg write privilege is denied")
    void shouldThrowSecurityException_whenWritePrivilegeDenied() {
        denyPrivilege("_msg", "w");
        getMockRequest().setMethod("POST");

        assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_msg");
    }

    @Test
    @DisplayName("should reject non-POST with 405 and Allow: POST header")
    void shouldReturn405_whenMethodIsNotPost() throws Exception {
        allowPrivilege("_msg", "w");
        getMockRequest().setMethod("GET");

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(getMockResponse().getHeader("Allow")).isEqualTo("POST");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "different-provider")
    @DisplayName("should stage first-use transfers using the authenticated sender")
    void shouldStageAuthenticatedTransfer_whenMessagingSessionIsMissingOrStale(String existingProvider) throws Exception {
        allowPrivilege("_msg", "w");
        getMockRequest().setMethod("POST");
        if (existingProvider != null) {
            MsgSessionBean stale = new MsgSessionBean();
            stale.setProviderNo(existingProvider);
            getMockSession().setAttribute("msgSessionBean", stale);
        }
        addRequestParameter("xmlDoc", MsgCommxml.encode64(SAMPLE_XML));
        addRequestParameter("item1", "on");
        addRequestParameter("val1", "spoofed-provider");

        assertThat(executeAction(action)).isEqualTo(PageSupport.NONE);

        String redirect = getMockResponse().getRedirectedUrl();
        assertThat(redirect).contains("/messenger/ViewCreateMessage?" + MsgAttachmentStaging.KEY_PARAMETER + "=");
        String key = redirect.substring(redirect.indexOf('=') + 1);
        assertThat(MsgAttachmentStaging.peek(getMockSession(), key).itemAttachment()).contains("itemId=\"1\"");
        MsgSessionBean sender = (MsgSessionBean) getMockSession().getAttribute("msgSessionBean");
        assertThat(sender.getProviderNo()).isEqualTo(TEST_PROVIDER);
        assertThat(sender.getUserName()).isEqualTo("FAKE Sender");
        assertThat(sender.getAttachment()).isNull();
    }

    @Test
    @DisplayName("should return 400 when xmlDoc param is missing")
    void shouldReturn400_whenXmlDocMissing() throws Exception {
        allowPrivilege("_msg", "w");
        getMockRequest().setMethod("POST");
        MsgSessionBean bean = new MsgSessionBean();
        bean.setProviderNo(TEST_PROVIDER);
        getMockSession().setAttribute("msgSessionBean", bean);

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @Test
    @DisplayName("should stage the items for a new compose window and redirect it there on valid POST")
    void shouldStageItemsForNewComposeWindow_whenPostIsValid() throws Exception {
        allowPrivilege("_msg", "w");
        getMockRequest().setMethod("POST");
        MsgSessionBean bean = new MsgSessionBean();
        bean.setProviderNo(TEST_PROVIDER);
        getMockSession().setAttribute("msgSessionBean", bean);

        String encodedDoc = MsgCommxml.encode64(SAMPLE_XML);
        addRequestParameter("xmlDoc", encodedDoc);
        addRequestParameter("item1", "on");

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.NONE);
        String redirect = getMockResponse().getRedirectedUrl();
        assertThat(redirect).contains("/messenger/ViewCreateMessage?" + MsgAttachmentStaging.KEY_PARAMETER + "=");
        String key = redirect.substring(redirect.indexOf('=') + 1);
        assertThat(MsgAttachmentStaging.isKey(key)).isTrue();
        assertThat(MsgAttachmentStaging.peek(getMockSession(), key).itemAttachment()).contains("itemId=\"1\"");
        // Issue #4673: the items used to go on the login-wide bean, where any compose window's
        // next send took them.
        assertThat(bean.getAttachment()).isNull();
    }

    @Test
    @DisplayName("should return 400 when xmlDoc decodes to malformed XML")
    void shouldReturn400_whenXmlDocIsMalformed() throws Exception {
        allowPrivilege("_msg", "w");
        getMockRequest().setMethod("POST");
        MsgSessionBean bean = new MsgSessionBean();
        bean.setProviderNo(TEST_PROVIDER);
        getMockSession().setAttribute("msgSessionBean", bean);

        addRequestParameter("xmlDoc", MsgCommxml.encode64("not xml"));

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(bean.getAttachment()).isNull();
        assertThat(getMockSession().getAttributeNames().asIterator())
                .toIterable().noneMatch(name -> name.startsWith(MsgAttachmentStaging.class.getName()));
    }

    private static final String SAMPLE_XML =
            "<root><table><item itemId=\"1\" removable=\"true\">a</item></table></root>";
}
