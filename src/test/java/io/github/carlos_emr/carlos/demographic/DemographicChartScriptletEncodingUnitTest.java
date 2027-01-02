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
package io.github.carlos_emr.carlos.demographic;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.commons.lang3.StringUtils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the output encoding of stored values the patient chart prints from scriptlets, in line with
 * the OWASP encoding rules the other chart fields already follow: the read-only view encodes the
 * stored values it shows as HTML text, and the edit form encodes the stored values it places in
 * field values, option values and option text, including the hidden "original value" fields and
 * configured custom fields, and the referral doctor values it writes into its script.
 *
 * @since 2026-10-05
 */
@DisplayName("demographic chart scriptlet output encoding")
@Tag("unit")
@Tag("demographic")
class DemographicChartScriptletEncodingUnitTest {
    private static final Path EDIT_VIEW_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/demographic/edit-view.jsp");
    private static final Path EDIT_FORM_CLINICAL_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/demographic/edit-form-clinical.jsp");

    @Test
    @DisplayName("should encode the stored values the view prints as text")
    void shouldEncodeStoredValues_onReadOnlyView() throws Exception {
        String jsp = Files.readString(EDIT_VIEW_JSP);

        for (String value : List.of("readView.paperChartArchivedDate", "readView.paperChartArchivedProgram",
                "readView.privacyConsent", "readView.informedConsent", "readView.usSigned",
                "readView.refDoc", "readView.refDocNo")) {
            assertThat(jsp).as(value)
                    .doesNotContain("<%=")
                    .contains("<carlos:encode value=\"${" + value + "}\" context=\"html\"/>");
        }
    }

    @Test
    @DisplayName("should encode the stored values the edit form places in field values")
    void shouldEncodeStoredValues_inEditFormFieldValues() throws Exception {
        String jsp = Files.readString(EDIT_FORM_CLINICAL_JSP);

        assertThat(jsp).doesNotContain("<%=");
        for (String expression : List.of("editPage.privacyConsent", "editPage.informedConsent",
                "editPage.rd", "editPage.rdohip", "editPage.paperChartArchivedDate",
                "editPage.paperChartArchivedProgram", "editPage.chartNo",
                "editPage.warningLevelOrig", "editPage.usSignedOrig")) {
            assertThat(jsp).as(expression)
                    .contains("value=\"${carlos:forHtmlAttribute(" + expression + ")}\"");
        }
        assertThat(StringUtils.countMatches(jsp, "value=\"${carlos:forHtmlAttribute(editPage.meditechId)}\""))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("should encode custom-field values and match configured snippets literally")
    void shouldEncodeCustomFieldValues_inEditFormAttributes() throws Exception {
        String jsp = Files.readString(EDIT_FORM_CLINICAL_JSP);
        String fieldFragment = Files.readString(Path.of(
                "src/main/webapp/WEB-INF/jsp/demographic/record-custom-field.jspf"));
        String support = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/DemographicFormSupport.java"));

        assertThat(support)
                .contains("DemographicCustomFieldSelect.containsSelect(template)")
                .contains("DemographicCustomFieldSelect.markSaved(template, rawSaved)")
                .doesNotContain(".replaceAll(");
        assertThat(fieldFragment)
                .doesNotContain("<%=")
                .contains("value=\"${carlos:forHtmlAttribute(ctrl.value)}\"")
                .contains("<carlos:encode value=\"${opt.label}\"/>");
        assertThat(jsp)
                .contains("name=\"${carlos:forHtmlAttribute(row.first.key)}Orig\"")
                .contains("value=\"${carlos:forHtmlAttribute(row.first.savedValue)}\"")
                .contains("name=\"${carlos:forHtmlAttribute(row.second.key)}Orig\"")
                .contains("value=\"${carlos:forHtmlAttribute(row.second.savedValue)}\"");
    }

    @Test
    @DisplayName("should encode provider, status and list names on both chart pages")
    void shouldEncodeNamesAndStatuses_onBothChartPages() throws Exception {
        String form = Files.readString(EDIT_FORM_CLINICAL_JSP);
        String view = Files.readString(EDIT_VIEW_JSP);

        assertThat(StringUtils.countMatches(form,
                "<option value=\"${carlos:forHtmlAttribute(option.providerNo)}\"")).isEqualTo(5);
        assertThat(StringUtils.countMatches(form,
                "<carlos:encode value=\"${option.name}\"/>")).isEqualTo(5);
        assertThat(StringUtils.countMatches(form,
                "<carlos:encode value=\"${status}\"/>")).isEqualTo(2);
        assertThat(form)
                .doesNotContain("<%=")
                .contains("value=\"${carlos:forHtmlAttribute(editPage.rosterStatus)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(editPage.patientStatus)}\"")
                .contains("<option value=\"${carlos:forHtmlAttribute(item.value)}\" ${item.selected ? 'selected=\"selected\"' : ''}><carlos:encode value=\"${item.label}\"/>")
                .contains("<carlos:encode value=\"${wln.name}\" context=\"html\"/>")
                .contains("value=\"${carlos:forHtmlAttribute(editPage.waitingListNote)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(editPage.waitingListReferralDate)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(consentClearLabel)}\"")
                .doesNotContain("value=\"<fmt:message key='demographic.demographiceditdemographic.clear'/>\"");

        assertThat(view)
                .doesNotContain("<%=")
                .contains("<input type=\"hidden\" name=\"${carlos:forHtmlAttribute(extId.name)}\"")
                .contains("<carlos:encode value=\"${readView.enrolledToName}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${readView.hasPrimaryCarePhysician}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${readView.employmentStatus}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${qb.displayName}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${readView.mrpName}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${readView.nurseName}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${readView.midwifeName}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${readView.residentName}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${programName}\" context=\"html\"/>");
    }

    @Test
    @DisplayName("should encode each referral number on its own option and read the selected option")
    void shouldEncodeReferralDoctorValues_forOptionAttributes() throws Exception {
        String form = Files.readString(EDIT_FORM_CLINICAL_JSP);

        assertThat(Files.readString(Path.of("src/main/webapp/js/demographic/record-actions.js")))
                .contains("this.form.elements.r_doctor_ohip.value = this.selectedOptions[0]?.dataset.referralNo || ''");
        assertThat(form)
                .contains("data-referral-no=\"${carlos:forHtmlAttribute(option.referralNo)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(option.value)}\"")
                .contains("<carlos:encode value=\"${option.label}\"/>");
    }
}
