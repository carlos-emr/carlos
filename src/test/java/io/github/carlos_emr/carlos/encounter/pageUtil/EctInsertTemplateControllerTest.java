/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EncounterTemplateDao;
import io.github.carlos_emr.carlos.commn.model.EncounterTemplate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The text of an encounter template for the chart and, at its OSCAR 19 address, for the Ocean toolbar: the right,
 * a missing name, a template without text, and the form of the answer that {@code version} chooses.
 *
 * @since 2026-04-01
 */
@DisplayName("Insert an encounter template")
@Tag("unit")
@Tag("fast")
@Tag("encounter")
@Tag("security")
class EctInsertTemplateControllerTest {
    private static final String ADDRESS = "/encounter/InsertTemplate";
    private static final String POPUP = "/WEB-INF/jsp/encounter/InsertTemplate.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final EncounterTemplateDao templates = mock(EncounterTemplateDao.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void open() {
        when(rights.hasPrivilege(any(), eq("_newCasemgmt.templates"), eq("r"), isNull())).thenReturn(true);
        pages = PageServletFixture.with(rights, EctInsertTemplateController.class,
                () -> new EctInsertTemplateController(templates));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private MockHttpServletResponse send(String method, String address, String name, String version) throws Exception {
        request = pages.signedIn(method, address);
        if (name != null) {
            request.setParameter("templateName", name);
        }
        if (version != null) {
            request.setParameter("version", version);
        }
        return pages.send(request);
    }

    private void store(String name, String text) {
        EncounterTemplate template = new EncounterTemplate();
        template.setEncounterTemplateValue(text);
        when(templates.find(name)).thenReturn(template);
    }

    @Test
    @DisplayName("should refuse a user who may not read the templates")
    void shouldRefuse_withoutTheRightForTemplates() throws Exception {
        when(rights.hasPrivilege(any(), eq("_newCasemgmt.templates"), eq("r"), isNull())).thenReturn(false);
        assertThat(send("GET", ADDRESS, "SOAP", null).getStatus()).isEqualTo(403);
        verifyNoInteractions(templates);
    }

    @ParameterizedTest(name = "templateName={0}")
    @NullSource
    @ValueSource(strings = {"", "   "})
    @DisplayName("should show the page without a text when no template is named")
    void shouldShowThePageWithoutAText_whenNoTemplateIsNamed(String name) throws Exception {
        assertThat(send("GET", ADDRESS, name, "2").getForwardedUrl()).isEqualTo(POPUP);
        assertThat(request.getAttribute("templateValue")).isNull();
        verifyNoInteractions(templates);
    }

    // The script of the Ocean toolbar asks the .do address; its HTTP method is not known, so both stay.
    @ParameterizedTest(name = "{0} {1} version={2}")
    @CsvSource({"GET,/encounter/InsertTemplate,2,true", "POST,/encounter/InsertTemplate,2,true",
        "GET,/encounter/InsertTemplate,1,false", "GET,/encounter/InsertTemplate,,false",
        "GET,/oscarEncounter/InsertTemplate.do,2,true", "POST,/oscarEncounter/InsertTemplate.do,2,true",
        "GET,/oscarEncounter/InsertTemplate.do,,false"})
    @DisplayName("should hand over the text in the form that the version asks for")
    void shouldHandOverTheText_inTheFormOfTheVersion(String method, String address, String version, boolean plainText)
            throws Exception {
        store("SOAP", "S:\nO:\nA:\nP:");
        MockHttpServletResponse response = send(method, address, "SOAP", version);
        if (plainText) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getForwardedUrl()).isNull();
            assertThat(response.getContentType()).isEqualTo("text/plain; charset=UTF-8");
            assertThat(response.getContentAsString()).isEqualTo("S:\nO:\nA:\nP:");
        } else {
            assertThat(response.getForwardedUrl()).isEqualTo(POPUP);
            assertThat(request.getAttribute("templateValue")).isEqualTo("S:\nO:\nA:\nP:");
        }
    }

    @Test
    @DisplayName("should write special characters unencoded as text/plain for version 2")
    void shouldHandOverSpecialCharactersAsTheyAre_forThePageToEncode() throws Exception {
        String text = "<script>alert('xss')</script> & \"quotes\"";
        store("htmlTemplate", text);
        MockHttpServletResponse response = send("GET", ADDRESS, "htmlTemplate", "2");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("text/plain; charset=UTF-8");
        assertThat(response.getContentAsString()).isEqualTo(text);
    }

    @Test
    @DisplayName("should hand over an empty text for a template that has none")
    void shouldHandOverAnEmptyText_whenTheTemplateHasNone() throws Exception {
        store("emptyTemplate", null);
        send("GET", ADDRESS, "emptyTemplate", null);
        assertThat(request.getAttribute("templateValue")).isEqualTo("");
    }

    @Test
    @DisplayName("should hand over no text for an unknown template")
    void shouldHandOverNoText_whenTheTemplateIsUnknown() throws Exception {
        MockHttpServletResponse response = send("GET", ADDRESS, "nonexistent", "2");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(response.getContentType()).isEqualTo("text/plain; charset=UTF-8");
        assertThat(response.getContentAsString()).isEmpty();
    }
}
