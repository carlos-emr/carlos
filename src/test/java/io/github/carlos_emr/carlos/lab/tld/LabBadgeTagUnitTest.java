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
package io.github.carlos_emr.carlos.lab.tld;

import java.io.StringWriter;

import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.PageContext;

import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies {@link LabTag} and {@link UnclaimedLabTag} use aggregate count/existence queries
 * instead of hydrating full {@code ProviderLabRoutingModel} entity lists.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("lab")
@DisplayName("LabTag and UnclaimedLabTag aggregate queries")
class LabBadgeTagUnitTest extends CarlosUnitTestBase {

    private ProviderLabRoutingDao routingDao;
    private PageContext pageContext;
    private StringWriter rendered;

    @BeforeEach
    void setUpMocks() throws Exception {
        routingDao = createAndRegisterMock(ProviderLabRoutingDao.class);
        pageContext = mock(PageContext.class);
        rendered = new StringWriter();
        JspWriter writer = mock(JspWriter.class);
        doAnswer(inv -> {
            rendered.write(inv.<String>getArgument(0));
            return null;
        }).when(writer).print(anyString());
        when(pageContext.getOut()).thenReturn(writer);
    }

    @Test
    @DisplayName("should render lab count badge via COUNT query without hydrating entity list")
    void shouldRenderBadgeCount_usingAggregateCountQuery() throws Exception {
        when(routingDao.countByProviderNoAndStatus("999998", "N")).thenReturn(4L);

        LabTag tag = new LabTag();
        tag.setPageContext(pageContext);
        tag.setProviderNo("999998");

        int startResult = tag.doStartTag();
        int endResult = tag.doEndTag();

        assertThat(startResult).isEqualTo(jakarta.servlet.jsp.tagext.Tag.EVAL_BODY_INCLUDE);
        assertThat(endResult).isEqualTo(jakarta.servlet.jsp.tagext.Tag.EVAL_PAGE);
        assertThat(rendered.toString()).isEqualTo("<span class='tabalert'>  <sup>4</sup></span>");
        verify(routingDao).countByProviderNoAndStatus("999998", "N");
        verify(routingDao, never()).findByProviderNo(anyString(), anyString());
    }

    @Test
    @DisplayName("should evaluate body when unclaimed labs exist using LIMIT 1 existence query")
    void shouldIncludeBody_whenUnclaimedLabsExist() throws Exception {
        when(routingDao.existsByProviderNoAndStatus(ProviderLabRoutingDao.UNCLAIMED_PROVIDER, "N")).thenReturn(true);

        UnclaimedLabTag tag = new UnclaimedLabTag();
        tag.setPageContext(pageContext);

        int startResult = tag.doStartTag();
        int endResult = tag.doEndTag();

        assertThat(startResult).isEqualTo(jakarta.servlet.jsp.tagext.Tag.EVAL_BODY_INCLUDE);
        assertThat(endResult).isEqualTo(jakarta.servlet.jsp.tagext.Tag.EVAL_PAGE);
        verify(routingDao).existsByProviderNoAndStatus(ProviderLabRoutingDao.UNCLAIMED_PROVIDER, "N");
        verify(routingDao, never()).findByProviderNo(anyString(), anyString());
    }

    @Test
    @DisplayName("should skip body when no unclaimed labs exist")
    void shouldSkipBody_whenNoUnclaimedLabsExist() throws Exception {
        when(routingDao.existsByProviderNoAndStatus(ProviderLabRoutingDao.UNCLAIMED_PROVIDER, "N")).thenReturn(false);

        UnclaimedLabTag tag = new UnclaimedLabTag();
        tag.setPageContext(pageContext);

        int result = tag.doStartTag();

        assertThat(result).isEqualTo(jakarta.servlet.jsp.tagext.Tag.SKIP_BODY);
        assertThat(rendered.toString()).isEmpty();
    }
}
