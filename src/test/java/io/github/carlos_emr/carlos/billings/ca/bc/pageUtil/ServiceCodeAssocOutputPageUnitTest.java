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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The service/diagnostic association codes come from tables an administrator edits; the association list and the BC
 * bill form's association script write them out in the context each place needs.
 *
 * @since 2026-10-18
 */
@DisplayName("BC service/diagnostic association codes on the list and the bill form")
@Tag("unit")
@Tag("billing")
class ServiceCodeAssocOutputPageUnitTest {

    private static final Path LIST = Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC/manageSVCDXAssoc.jsp");
    private static final Path BILL_FORM = Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingBC.jsp");

    private static String read(Path page) throws IOException {
        return Files.readString(page, StandardCharsets.UTF_8);
    }

    @Test
    void shouldWriteTheServiceCode_inEachContextOfTheList() throws IOException {
        assertThat(read(LIST))
                .contains("<td><carlos:encode value=\"${assoc.serviceCode()}\"/></td>")
                .contains("svcCode=${carlos:forUriComponent(assoc.serviceCode())}")
                .contains("name=\"svcCode\" value=\"${carlos:forHtmlAttribute(assoc.serviceCode())}\"")
                .doesNotContain("<%=assoc.serviceCode()%>");
    }

    @Test
    void shouldWriteEachDiagnosisAsText_onTheList() throws IOException {
        assertThat(read(LIST))
                .contains("<carlos:encode value=\"${dxCode}\"/><br/>")
                .doesNotContain("out.print(s + \"<br>\");");
    }

    @Test
    void shouldWriteTheCodesAsScriptStrings_inTheBillFormsAssociationArrays() throws Exception {
        String assembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BillingBcFormViewModelAssembler.java"),
                StandardCharsets.UTF_8);
        assertThat(read(BILL_FORM))
                .contains("data-assoc-codes=\"${carlos:forHtmlAttribute(bcForm.jsAssocCodesJson)}\"")
                .contains("data-tray-assoc-codes=\"${carlos:forHtmlAttribute(bcForm.trayAssocCodesJson)}\"")
                .doesNotContain("[0]='\" + key + \"'; \"");
        assertThat(assembler)
                .contains("JSON.writeValueAsString(pairs)")
                .doesNotContain("createAssociationJS");
    }
}
