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
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pins how the classic note editor decides whether to offer "add billing" (#7425).
 *
 * <p>The row used to sit inside {@code <caisirole:SecurityAccess accessName="billing">}, a CAISI
 * program-role check that has rendered nothing since #7199. A user who may bill never saw the
 * button. The row is now gated on the {@code _billing} security object at read level, which is
 * what the billing route itself requires.</p>
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("casemgmt")
class CaseManagementEntryBillingGateUnitTest {

    private static final Path JSP = Path.of("src/main/webapp/WEB-INF/jsp/casemgmt/CaseManagementEntry.jsp");

    @Test
    @DisplayName("should gate add billing on the _billing privilege for the classic note editor")
    void shouldGateAddBillingOnBillingPrivilege_forClassicNoteEditor() throws IOException {
        String page = Files.readString(JSP, StandardCharsets.UTF_8);

        assertThat(page).doesNotContain("caisirole:SecurityAccess accessName=\"billing\"");

        int button = page.indexOf("value=\"add billing\"");
        assertThat(button).as("add billing button").isPositive();
        int gate = page.lastIndexOf("<security:oscarSec", button);
        assertThat(gate).as("security:oscarSec opening before the button").isNotNegative();
        int gateEnd = page.indexOf("</security:oscarSec>", gate);
        assertThat(gateEnd).as("security:oscarSec closing after the button").isGreaterThan(button);

        // Attributes are quoted, so the opening tag ends at the first "> (the %> of the scriptlet does not).
        String opening = page.substring(gate, page.indexOf("\">", gate) + 2);
        assertThat(opening)
                .contains("objectName=\"_billing\"")
                .contains("rights=\"r\"")
                .contains("roleName=\"<%=roleName$%>\"");
        assertThat(page.substring(gate, gateEnd)).doesNotContain("</security:oscarSec>");
    }
}
