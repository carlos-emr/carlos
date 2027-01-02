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
package io.github.carlos_emr.carlos.provider;

import java.io.IOException;
import java.net.URISyntaxException;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the Schedule provider-search result POST against losing its CSRF token.
 *
 * @since 2026-08-12
 */
@DisplayName("Schedule provider search CSRF regression")
@Tag("unit")
@Tag("provider")
@Tag("security")
class ScheduleProviderSearchCsrfRegressionTest {

    private static final Path PROVIDER_SEARCH = projectRoot().resolve(Path.of(
            "src", "main", "webapp", "WEB-INF", "jsp", "provider",
            "receptionistfindprovider.jsp"));
    private static final Path PROVIDER_SEARCH_SCRIPT = projectRoot().resolve(Path.of(
            "src", "main", "webapp", "js", "provider", "receptionistFindProvider.js"));
    private static final Path PROVIDER_SEARCH_ASSEMBLER = projectRoot().resolve(Path.of(
            "src", "main", "java", "io", "github", "carlos_emr", "carlos", "provider", "web",
            "ReceptionistFindProviderViewModelAssembler.java"));
    private static final Path SCHEDULE_BROWSER_CHECK = projectRoot().resolve(Path.of(
            "scripts", "schedule-links-playwright-checks.js"));

    @Test
    void shouldWaitForSharedScriptsBeforeAutoSubmittingAndClosingTheSearchPopup() throws IOException {
        String jsp = Files.readString(PROVIDER_SEARCH, StandardCharsets.UTF_8);
        String script = Files.readString(PROVIDER_SEARCH_SCRIPT, StandardCharsets.UTF_8);
        assertThat(jsp)
                .contains("<carlos:script src=\"/js/carlosPage.js\" defer=\"defer\"/>")
                .contains("<carlos:script src=\"/js/provider/receptionistFindProvider.js\" defer=\"defer\"/>")
                .contains("<carlos:scriptPolicy/>");
        assertThat(script)
                .containsSubsequence("carlosPage.start('provider.findProvider'", "selectProvider(id);");
        assertThat(Files.readString(PROVIDER_SEARCH.resolveSibling("providerupdatepreference.jsp"), StandardCharsets.UTF_8))
                .as("a deferred script runs when the page has been read")
                .contains("<carlos:script src=\"/js/provider/preferencesSaved.js\" defer=\"defer\"/>");
    }

    @Test
    @DisplayName("should include server-rendered CSRF token in provider selection POST")
    void shouldIncludeServerRenderedCsrfToken_inProviderSelectionPost() throws IOException {
        String jsp = Files.readString(PROVIDER_SEARCH, StandardCharsets.UTF_8);
        String script = Files.readString(PROVIDER_SEARCH_SCRIPT, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("prefix=\"csrf\"")
                .contains("id=\"providerSelectionCsrfToken\"")
                .contains("name=\"<csrf:tokenname/>\" value=\"<csrf:tokenvalue/>\"")
                .contains("data-on-click=\"provider.selectFound\"")
                .contains("data-config=\"${carlos:forJsonAttribute(page.config)}\"");
        assertThat(script)
                .contains("document.getElementById('providerSelectionCsrfToken')")
                .contains("fields[csrfToken.name] = csrfToken.value");
    }

    @Test
    @DisplayName("should stop provider selection when CSRF token is unavailable")
    void shouldStopProviderSelection_whenCsrfTokenIsUnavailable() throws IOException {
        String script = Files.readString(PROVIDER_SEARCH_SCRIPT, StandardCharsets.UTF_8);
        String assembler = Files.readString(PROVIDER_SEARCH_ASSEMBLER, StandardCharsets.UTF_8);
        int tokenLookup = requiredIndex(script,
                "var csrfToken = document.getElementById('providerSelectionCsrfToken');");
        int missingTokenGuard = requiredIndex(script, "if (!csrfToken || !csrfToken.value)");
        int formCreation = requiredIndex(script, "var form = document.createElement('form');");

        assertThat(missingTokenGuard).isGreaterThan(tokenLookup).isLessThan(formCreation);
        assertThat(script.substring(missingTokenGuard, formCreation))
                .as("failing closed must be visible to the user, not console-only")
                .contains("alert(config.missingSecurityTokenMessage || '');")
                .contains("return false;");
        assertThat(assembler)
                .contains("receptionist.receptionistfindprovider.msgMissingSecurityToken");
    }

    @Test
    @DisplayName("should route every provider selection call site through the guarded contract")
    void shouldRouteEveryCallSite_throughGuardedContract() throws IOException {
        String script = Files.readString(PROVIDER_SEARCH_SCRIPT, StandardCharsets.UTF_8);
        Matcher matcher = Pattern.compile("selectProvider\\((.*?)\\)").matcher(script);

        List<String> callSites = new ArrayList<>();
        while (matcher.find()) {
            callSites.add(matcher.group(1));
        }

        // One declaration site (`p`) plus the auto-select and click callers.
        assertThat(callSites).as("provider selection call sites").hasSizeGreaterThanOrEqualTo(3);
        assertThat(callSites)
                .as("the guarded signature takes only the provider/group id; a stale second "
                        + "argument means a call site was missed when the contract changed")
                .allSatisfy(arguments -> assertThat(arguments).doesNotContain(","));
        assertThat(Files.readString(PROVIDER_SEARCH, StandardCharsets.UTF_8))
                .as("JSP must not carry inline onclick handlers")
                .doesNotContainPattern("(?i)\\son[a-z]+\\s*=");
    }

    @Test
    @DisplayName("should encode every provider identity rendered by the result table")
    void shouldEncodeEveryProviderIdentity_inResultTable() throws IOException {
        String jsp = Files.readString(PROVIDER_SEARCH, StandardCharsets.UTF_8);

        assertThat(jsp)
                .as("provider number, last name and first name are operator-authored free text")
                .doesNotContain("<%=")
                .contains("data-provider-id=\"${carlos:forHtmlAttribute(row.id)}\"")
                .contains("data-provider-name=\"${carlos:forHtmlAttribute(row.displayName)}\"")
                .contains("<carlos:encode value=\"${row.lastName}\"/>")
                .contains("<carlos:encode value=\"${row.firstName}\"/>");
    }

    @Test
    @DisplayName("should populate group-search rows without dereferencing the absent provider")
    void shouldPopulateGroupSearchRows_withoutDereferencingAbsentProvider() throws IOException {
        String assembler = Files.readString(PROVIDER_SEARCH_ASSEMBLER, StandardCharsets.UTF_8);
        int groupBranch = requiredIndex(assembler, "if (isGroupSearch)");
        int providerBranch = requiredIndex(assembler, "} else {", groupBranch);

        assertThat(groupBranch).isLessThan(providerBranch);
        assertThat(assembler.substring(groupBranch, providerBranch))
                .doesNotContain("provider.getLastName()")
                .doesNotContain("provider.getFirstName()");
    }

    @Test
    @DisplayName("should capture provider POST before search can auto-select its only result")
    void shouldCaptureProviderPost_beforeSearchCanAutoSelectOnlyResult() throws IOException {
        String browserCheck = Files.readString(SCHEDULE_BROWSER_CHECK, StandardCharsets.UTF_8);
        int requestListener = requiredIndex(browserCheck,
                "const requestPromise = context.waitForEvent('request'");
        int providerResponseListener = requiredIndex(browserCheck,
                "const providerResponsePromise = context.waitForEvent('response'");
        int tokenNameResponseListener = requiredIndex(browserCheck,
                "const tokenNamePromise = context.waitForEvent('response'");
        int searchSubmit = requiredIndex(browserCheck, "await searchInput.press('Enter');");

        assertThat(requestListener).isLessThan(searchSubmit);
        assertThat(providerResponseListener).isLessThan(searchSubmit);
        assertThat(tokenNameResponseListener).isLessThan(searchSubmit);
        assertThat(browserCheck)
                .contains("const testProviderLastName = process.env.TEST_PROVIDER_LAST_NAME || '';")
                .contains("const testProviderSearchOnly = process.env.TEST_PROVIDER_SEARCH_ONLY "
                        + "=== 'true';")
                .contains("await searchInput.fill(testProviderLastName);")
                .doesNotContain("await searchInput.fill('test');")
                .contains("context.waitForEvent('page', { timeout: 10000 }).catch(() => null)")
                .contains("if (!resultPage)")
                .contains("type: 'missing-search-popup'")
                .contains("const resultLoadedPromise = resultPage.waitForURL(url => url.pathname === providerSearchPath,")
                .contains("waitUntil: 'domcontentloaded'")
                .contains("type: 'search-popup-load-failure'")
                .contains("let providerRequest = await Promise.race(")
                .contains("resultLoadedPromise.then(() => null)")
                .contains("providerRequest = await requestPromise;")
                .contains("const response = await providerResponsePromise;")
                .contains("response.request() !== providerRequest")
                .as("the token name is configurable, so it must be read from the rendered "
                        + "page; the auto-select path navigates away, so capture it from "
                        + "the document response rather than the live DOM")
                .contains("context.waitForEvent('response'")
                .contains("resourceType() === 'document'")
                .contains("new URL(response.url()).pathname === providerSearchPath")
                .contains("id=\"providerSelectionCsrfToken\"[^>]*\\sname=\"([^\"]+)\"")
                .contains(".then((response) => response.text())")
                .contains("const capturedTokenName = await tokenNamePromise")
                .contains("const observedTokenName = capturedTokenName")
                .contains("type: 'csrf-token-name-unresolved'")
                .contains("new URLSearchParams(requestBody).get(tokenName)")
                .contains("type: 'missing-csrf-token'")
                .contains("response.status() >= 400")
                .contains("finding.type === 'http'");
    }

    private static int requiredIndex(String source, String token) {
        return requiredIndex(source, token, 0);
    }

    private static int requiredIndex(String source, String token, int fromIndex) {
        int index = source.indexOf(token, fromIndex);
        assertThat(index).as("required contract: %s", token).isGreaterThanOrEqualTo(0);
        return index;
    }

    private static Path projectRoot() {
        try {
            Path location = Path.of(ScheduleProviderSearchCsrfRegressionTest.class
                    .getProtectionDomain()
                    .getCodeSource()
                    .getLocation()
                    .toURI());
            Path current = Files.isRegularFile(location) ? location.getParent() : location;
            while (current != null) {
                if (Files.isRegularFile(current.resolve(
                        "src/main/webapp/WEB-INF/jsp/provider/receptionistfindprovider.jsp"))) {
                    return current;
                }
                current = current.getParent();
            }
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Unable to resolve test class location", e);
        }
        throw new IllegalStateException("Unable to locate CARLOS EMR project root from test classpath");
    }
}
