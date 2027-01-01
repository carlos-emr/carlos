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
package io.github.carlos_emr.carlos.admin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards admin login-record form provider scoping after moving scriptlet assembly into
 * {@code SecurityAddFormViewModelAssembler}.
 *
 * @since 2026-05-30
 */
@DisplayName("Security add record asset regressions")
@Tag("unit")
@Tag("admin")
class SecurityAddRecordAssetRegressionTest {

    private static final Path SECURITY_ADD_RECORD_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "admin", "securityaddarecord.jsp");
    private static final Path SECURITY_ADD_ASSEMBLER = Path.of("src", "main", "java", "io", "github",
            "carlos_emr", "carlos", "admin", "web", "SecurityAddFormViewModelAssembler.java");

    @Test
    @DisplayName("should offer same-site providers without login records only when site access privacy and multisites are enabled")
    void shouldOfferSameSiteProviders_whenSiteAccessPrivacyAndMultisitesEnabled() throws IOException {
        String jsp = Files.readString(SECURITY_ADD_RECORD_JSP, StandardCharsets.UTF_8);
        String stripped = jsp.replaceAll("(?s)<%--.*?--%>", "")
                .replaceAll("(?s)<%@\\s*(?:page|taglib|include)\\b[^%]*%>", "");
        String assembler = Files.readString(SECURITY_ADD_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(stripped).doesNotContain("<%");
        assertThat(jsp).doesNotContain("SpringUtils.getBean");
        assertThat(assembler)
                .contains("securityDao.findAllOrderBy(\"userName\")")
                .contains("siteAccessPrivacy && IsPropertiesOn.isMultisitesEnable()")
                .contains("providerSiteDao.findActiveProvidersBySharedSites(user.getLoggedInProviderNo())")
                .contains("targetValidator.mayAdministerProvider(user, provider.getProviderNo())")
                .doesNotContain("securityDao.findByProviderNo(")
                .doesNotContain("providerSiteDao.findActiveProvidersWithSites(");
    }

    @Test
    @DisplayName("should offer active manageable providers without logins when site filtering does not apply")
    void shouldKeepAllActiveProviders_whenSiteFilteringDoesNotApply() throws IOException {
        String assembler = Files.readString(SECURITY_ADD_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(assembler)
                .contains(": providerDao.getActiveProviders();")
                .contains("!providerNosWithLogin.contains(provider.getProviderNo())")
                .contains("targetValidator.mayAdministerProvider(user, provider.getProviderNo())");
    }
}
