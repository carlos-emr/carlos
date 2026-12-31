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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.utility.SafeEncode;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The professional contact form (demographic/addEditProfessionalContact.jsp) hands a saved contact back to the Health
 * Care Team panel, with its name and specialty, through a linked script (#4986). A contact named O'Brien has to reach the
 * panel like any other, so each data value passes through the HTML attribute encoder. Unit tests have no EL
 * implementation, so this reads the page.
 *
 * @since 2026-10-18
 */
@DisplayName("Professional contact form script values")
@Tag("unit")
@Tag("demographic")
class ProfessionalContactFormJspUnitTest {

    private static final Path PAGE = Path.of("src/main/webapp/WEB-INF/jsp/demographic/addEditProfessionalContact.jsp");

    /** Values supplied to the linked script through its data attributes. */
    private static List<String> scriptInputs() throws IOException {
        String page = Files.readString(PAGE, StandardCharsets.UTF_8);
        int start = page.indexOf("/js/demographic/professional-contact-editor.js");
        assertThat(start).as("linked professional contact editor").isNotNegative();
        String attributes = page.substring(start, page.indexOf("></script>", start));
        Matcher value = Pattern.compile("data-[a-z-]+=\"(\\$\\{[^}]+})\"").matcher(attributes);
        List<String> values = new ArrayList<>();
        while (value.find()) {
            values.add(value.group(1));
        }
        return values;
    }

    @Test
    void shouldHandBackTheSavedNameAndSpecialty_throughTheHtmlAttributeEncoder() throws IOException {
        assertThat(scriptInputs()).contains(
                "${carlos:forHtmlAttribute(contact.formattedName)}",
                "${carlos:forHtmlAttribute(contactRole)}",
                "${carlos:forHtmlAttribute(contactType)}",
                // Only a saved contact is handed back.
                "${carlos:forHtmlAttribute(saved ? contact.id : '')}");
    }

    @Test
    void shouldEncodeEveryDynamicAttribute_onTheLinkedEditorScript() throws IOException {
        List<String> values = scriptInputs();
        assertThat(values).as("data attributes on the editor script").hasSize(8)
                .allSatisfy(value -> assertThat(value).startsWith("${carlos:forHtmlAttribute("));
    }

    @Test
    void shouldHandTheContactToTheContactsEditorRow_throughTheEncodedParentFields() throws IOException {
        // #4987: the Contacts editor has no popUpData, so the form fills the row the search was opened for.
        assertThat(scriptInputs()).contains(
                "${carlos:forHtmlAttribute(param.parentForm)}",
                "${carlos:forHtmlAttribute(param.parentElementId)}",
                "${carlos:forHtmlAttribute(param.parentElementName)}");
        String page = Files.readString(PAGE, StandardCharsets.UTF_8);
        assertThat(Files.readString(Path.of("src/main/webapp/js/demographic/professional-contact-editor.js")))
                .contains("typeof opener.popUpData === 'function'", "fillParentFields(contactId, contactName, contactType)");
        assertThat(page).contains(
                "name=\"parentForm\" value=\"${carlos:forHtmlAttribute(param.parentForm)}\"",
                "name=\"parentElementId\" value=\"${carlos:forHtmlAttribute(param.parentElementId)}\"",
                "name=\"parentElementName\" value=\"${carlos:forHtmlAttribute(param.parentElementName)}\"");
    }

    @Test
    void shouldKeepANameWithAnApostrophe_inOneAttribute() {
        assertThat(SafeEncode.forHtmlAttribute("O'Brien, Team"))
                .doesNotContain("'").contains("Brien, Team");
    }
}
