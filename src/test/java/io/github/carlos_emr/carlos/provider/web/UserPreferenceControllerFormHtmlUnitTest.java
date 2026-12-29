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
package io.github.carlos_emr.carlos.provider.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Pins the encoding contract of the form/eForm preference checkbox builders:
 * form names come from admin-editable DB rows and render into both an HTML
 * attribute (value) and HTML body content (label).
 */
@DisplayName("Form checkboxes and selects of the preferences page")
@Tag("unit")
class UserPreferenceControllerFormHtmlUnitTest extends CarlosUnitTestBase {

    private static final String HOSTILE_NAME = "\"><script>alert(1)</script>";
    private static final String PUNCTUATED_LABEL = "O'Brien & Sons <North>";
    private static final String EFORM_GROUP_KEY = "pref." + UserProperty.EFORM_FAVOURITE_GROUP;

    @Test
    void shouldEncodeFormName_whenRenderingEncounterFormCheckboxes() {
        EncounterFormDao encounterFormDao = mock(EncounterFormDao.class);
        EncounterForm form = new EncounterForm();
        form.setFormName(HOSTILE_NAME);
        when(encounterFormDao.findAll()).thenReturn(new ArrayList<>(List.of(form)));

        String html = composer(encounterFormDao).getEncounterFormHTML(Map.of(), "encounterFormName");

        assertThat(html)
                .contains("value=\"" + SafeEncode.forHtmlAttribute(HOSTILE_NAME) + "\"")
                .contains(SafeEncode.forHtmlContent(HOSTILE_NAME))
                .doesNotContain(HOSTILE_NAME);
    }

    @Test
    void shouldEncodeFormName_whenRenderingEformCheckboxes() {
        EFormDao eFormDao = mock(EFormDao.class);
        EForm eform = new EForm();
        eform.setFormName(HOSTILE_NAME);
        ReflectionTestUtils.setField(eform, "id", 7);
        when(eFormDao.findAll(true)).thenReturn(new ArrayList<>(List.of(eform)));

        String html = composer(eFormDao).getEformHTML(Map.of(), "eformName");

        assertThat(html)
                .contains("value=\"7\"")
                .contains(SafeEncode.forHtmlContent(HOSTILE_NAME))
                .doesNotContain(HOSTILE_NAME);
    }

    @Test
    void shouldKeepOptionSelected_whenStoredValueNeedsEncoding() {
        EFormGroupDao dao = mock(EFormGroupDao.class);
        when(dao.getGroupNames()).thenReturn(List.of(PUNCTUATED_LABEL));

        assertThat(composer(dao).getSelect(Map.of(EFORM_GROUP_KEY, PUNCTUATED_LABEL), EFORM_GROUP_KEY))
                .contains("value=\"" + SafeEncode.forHtmlAttribute(PUNCTUATED_LABEL) + "\" selected=\"selected\"")
                .contains(">" + SafeEncode.forHtmlContent(PUNCTUATED_LABEL) + "</option>")
                .doesNotContain("&amp;amp;");
    }

    @Test
    void shouldEncodeGroupName_whenRenderingMyGroupSelect() {
        MyGroupDao dao = mock(MyGroupDao.class);
        when(dao.getGroups()).thenReturn(List.of(PUNCTUATED_LABEL));

        assertEncodesOption(dao, "pref." + UserProperty.MYGROUP_NO);
    }

    @Test
    void shouldEncodeTeamName_whenRenderingConsultationTeamSelect() {
        ProviderDao dao = mock(ProviderDao.class);
        when(dao.getUniqueTeams()).thenReturn(List.of(PUNCTUATED_LABEL));

        assertEncodesOption(dao, "pref." + UserProperty.CONSULTATION_TEAM_WARNING);
    }

    @Test
    @DisplayName("should skip providers with no team instead of failing the preferences page")
    void shouldSkipNullAndBlankTeams_whenBuildingTeamList() {
        ProviderDao dao = mock(ProviderDao.class);
        when(dao.getUniqueTeams()).thenReturn(java.util.Arrays.asList(null, "", "  ", "A"));

        assertThat(composer(dao).constructProviderTeamList())
                .extracting(bean -> bean.getValue())
                .containsExactly("A");
    }

    @Test
    void shouldRenderEmptyOption_whenOptionValueIsNull() {
        EFormGroupDao dao = mock(EFormGroupDao.class);
        when(dao.getGroupNames()).thenReturn(Collections.singletonList(null));

        assertThat(composer(dao).getSelect(Map.of(), EFORM_GROUP_KEY))
                .contains("<option value=\"\" ></option>")
                .doesNotContain("null");
    }

    @Test
    void shouldEncodeSelectName_forAnyKey() {
        String key = "pref.\"x";

        assertThat(composer().getSelect(Map.of(), key))
                .startsWith("<select name=\"" + SafeEncode.forHtmlAttribute(key) + "\">");
    }

    /** The composer with the one DAO that the test is about. */
    private static UserPreferenceFieldComposer composer(Object... dao) {
        return newController(UserPreferenceFieldComposer.class, dao);
    }

    private void assertEncodesOption(Object dao, String key) {
        assertThat(composer(dao).getSelect(Map.of(), key))
                .contains("value=\"" + SafeEncode.forHtmlAttribute(PUNCTUATED_LABEL) + "\"")
                .contains(">" + SafeEncode.forHtmlContent(PUNCTUATED_LABEL) + "</option>")
                .doesNotContain(PUNCTUATED_LABEL);
    }
}
