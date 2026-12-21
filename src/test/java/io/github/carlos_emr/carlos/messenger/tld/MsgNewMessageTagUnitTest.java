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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.messenger.tld;

import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.PageContext;
import jakarta.servlet.jsp.tagext.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link MsgNewMessageTag} verifying constructor injection and lazy SpringUtils
 * collaborator resolution without static field shims.
 *
 * @since 2026-12-04
 */
@DisplayName("MsgNewMessageTag constructor injection unit tests")
@org.junit.jupiter.api.Tag("unit")
@org.junit.jupiter.api.Tag("messenger")
class MsgNewMessageTagUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldRenderAlertBadge_whenConstructedWithInjectedManagersAndMessagesExist() throws Exception {
        MessagingManager messagingManager = mock(MessagingManager.class);
        ProviderManager providerManager = mock(ProviderManager.class);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        when(providerManager.getProvider("999998")).thenReturn(provider);
        when(messagingManager.getMyInboxMessageCount(any(), eq("999998"), eq(false))).thenReturn(3);
        when(messagingManager.getMyInboxMessageCount(any(), eq("999998"), eq(true))).thenReturn(1);

        PageContext pageContext = mock(PageContext.class);
        JspWriter writer = mock(JspWriter.class);
        when(pageContext.getOut()).thenReturn(writer);

        MsgNewMessageTag tag = new MsgNewMessageTag(messagingManager, providerManager);
        tag.setPageContext(pageContext);
        tag.setProviderNo("999998");

        assertThat(tag.doStartTag()).isEqualTo(Tag.EVAL_BODY_INCLUDE);
        assertThat(tag.doEndTag()).isEqualTo(Tag.EVAL_PAGE);

        verify(writer).print("<span class='tabalert'>");
        ArgumentCaptor<Object> badgeCaptor = ArgumentCaptor.forClass(Object.class);
        verify(writer).print(badgeCaptor.capture());
        assertThat(badgeCaptor.getValue().toString()).isEqualTo(
                "<sup><span id='demographicMessageCount' title='New Demographic Messages'>1</span>"
                        + "/<span id='totalMessageCount' title='Total New Messages'>3</span></sup></span>  ");
        springUtilsMock.verifyNoInteractions();
    }

    @Test
    void shouldRenderPlainSpan_whenConstructedWithInjectedManagersAndInboxEmpty() throws Exception {
        MessagingManager messagingManager = mock(MessagingManager.class);
        ProviderManager providerManager = mock(ProviderManager.class);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        when(providerManager.getProvider("999998")).thenReturn(provider);
        when(messagingManager.getMyInboxMessageCount(any(), eq("999998"), eq(false))).thenReturn(0);
        when(messagingManager.getMyInboxMessageCount(any(), eq("999998"), eq(true))).thenReturn(0);

        PageContext pageContext = mock(PageContext.class);
        JspWriter writer = mock(JspWriter.class);
        when(pageContext.getOut()).thenReturn(writer);

        MsgNewMessageTag tag = new MsgNewMessageTag(messagingManager, providerManager);
        tag.setPageContext(pageContext);
        tag.setProviderNo("999998");

        assertThat(tag.doStartTag()).isEqualTo(Tag.EVAL_BODY_INCLUDE);
        assertThat(tag.doEndTag()).isEqualTo(Tag.EVAL_PAGE);

        verify(writer).print("<span>");
        verify(writer).print("</span>  ");
        springUtilsMock.verifyNoInteractions();
    }

    @Test
    void shouldResolveManagersFromSpringUtils_whenUsingDefaultTagConstructor() throws Exception {
        MessagingManager messagingManager = createAndRegisterMock(MessagingManager.class);
        ProviderManager providerManager = createAndRegisterMock(ProviderManager.class);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        when(providerManager.getProvider("999998")).thenReturn(provider);
        when(messagingManager.getMyInboxMessageCount(any(), eq("999998"), eq(false))).thenReturn(2);
        when(messagingManager.getMyInboxMessageCount(any(), eq("999998"), eq(true))).thenReturn(0);

        PageContext pageContext = mock(PageContext.class);
        JspWriter writer = mock(JspWriter.class);
        when(pageContext.getOut()).thenReturn(writer);

        MsgNewMessageTag tag = new MsgNewMessageTag();
        springUtilsMock.verifyNoInteractions();

        tag.setPageContext(pageContext);
        tag.setProviderNo("999998");
        assertThat(tag.doStartTag()).isEqualTo(Tag.EVAL_BODY_INCLUDE);
        assertThat(tag.doEndTag()).isEqualTo(Tag.EVAL_PAGE);
        verify(providerManager).getProvider("999998");
        verify(messagingManager).getMyInboxMessageCount(any(), eq("999998"), eq(false));
        verify(writer).print("<span class='tabalert'>");
    }
}
