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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Issue #4767: the BC billing administration menu, the legacy admin page and the BC billing-code and
 * referral pages opened their pages through the addresses that save ({@code billingAddCode},
 * {@code AddReferralDoc}, {@code ProcessRemittance}, {@code billingEditCode}), which ended on an error
 * page. They now open read-only gates; only POST forms still name the writers.
 */
@Tag("unit")
@Tag("billing")
@DisplayName("BC billing administration links (#4767)")
class BcBillingAdminPageLinksRegressionTest {

    private static final Path LEFT_NAV = Path.of("src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf");
    private static final Path ADMIN_JSP = Path.of("src/main/webapp/WEB-INF/jsp/admin/admin.jsp");
    private static final Path BC_JSP_DIR = Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC");

    private static final List<String> PAGES = List.of("billingCodeAdjust.jsp", "billingPrivateCodeAdjust.jsp",
            "billingAddCode.jsp", "billingAddPrivateCode.jsp", "billingEditCode.jsp", "billingManageReferralDoc.jsp",
            "billingAddReferralDoc.jsp", "viewReconcileReports.jsp");

    /** Writer routes a GET link must not open (their only remaining callers are POST forms). */
    private static final Pattern WRITER_ROUTE =
            Pattern.compile("(?:CA/BC/|\")(billingAddCode|AddReferralDoc|ProcessRemittance|billingEditCode)(?=[\"'?])");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** Every writer-route mention that is not the action of a {@code method="post"} form. */
    private static List<String> getMentionsOfWriters(String source) {
        List<String> found = new ArrayList<>();
        Matcher matcher = WRITER_ROUTE.matcher(source);
        while (matcher.find()) {
            int lineStart = source.lastIndexOf('\n', matcher.start()) + 1;
            int lineEnd = source.indexOf('\n', matcher.end());
            String line = source.substring(lineStart, lineEnd < 0 ? source.length() : lineEnd);
            boolean postFormAction = line.contains("<form") && line.contains("action=") && line.contains("method=\"post\"");
            if (!postFormAction) {
                found.add(line.trim());
            }
        }
        return found;
    }

    @Test
    @DisplayName("should point the four BC billing menu entries at their read-only gates")
    void shouldPointMenuEntries_atGates() throws IOException {
        String nav = read(LEFT_NAV);
        assertThat(nav)
                .contains("rel=\"${ctx}/billing/CA/BC/ViewBillingPrivateCodeAdjust\"><fmt:message key=\"admin.admin.ManagePrivFrm\"/>")
                .contains("rel=\"${ctx}/billing/CA/BC/ViewBillingCodeAdjust\"><fmt:message key=\"admin.admin.ManageBillCodes\"/>")
                .contains("href=\"${ctx}/billing/CA/BC/ViewBillingManageReferralDoc\" class=\"contentLink defaultManageReferralDoc\"")
                .contains("rel=\"${ctx}/billing/CA/BC/ViewReconcileReports\"><fmt:message key=\"admin.admin.reconciliationReports\"/>");
        assertThat(getMentionsOfWriters(nav)).isEmpty();
    }

    @Test
    @DisplayName("should open the same four pages from the legacy admin page through the gates")
    void shouldPointAdminPagePopups_atGates() throws IOException {
        String admin = read(ADMIN_JSP);
        assertThat(admin)
                .contains("/billing/CA/BC/ViewBillingPrivateCodeAdjust\");return false;'><fmt:message key=\"admin.admin.ManagePrivFrm\"/>")
                .contains("/billing/CA/BC/ViewBillingCodeAdjust\");return false;'><fmt:message key=\"admin.admin.ManageBillCo")
                .contains("/billing/CA/BC/ViewBillingManageReferralDoc\");")
                .contains("/billing/CA/BC/ViewReconcileReports\");");
        assertThat(getMentionsOfWriters(admin)).isEmpty();
    }

    @Test
    @DisplayName("should leave writer routes only in the POST forms of the BC billing-code and referral pages")
    void shouldLeaveWriterRoutes_onlyInPostForms() throws IOException {
        for (String page : PAGES) {
            assertThat(getMentionsOfWriters(read(BC_JSP_DIR.resolve(page)))).as(page).isEmpty();
        }
        assertThat(read(BC_JSP_DIR.resolve("billingPrivateCodeAdjust.jsp"))).contains("<a href=\"ViewBillingEditCode?codeId=").doesNotContain("\"billingEditCode?");
    }

    @Test
    @DisplayName("should send the browser back to a gate, not a writer, after deleting a private code")
    void shouldRedirectToGate_afterDeletingPrivateCode() {
        assertThat(PageRoutes.of("/billing/CA/BC/DeletePrivateCode").outcomes())
                .containsEntry("success", "redirect:/billing/CA/BC/ViewBillingPrivateCodeAdjust");
        // The browser follows a redirect with GET, which a writer refuses.
        assertThat(PageRoutes.all()).flatExtracting(route -> route.outcomes().values())
                .contains("redirect:/billing/CA/BC/ViewBillingPrivateCodeAdjust")
                .noneMatch(target -> target.startsWith("redirect:") && WRITER_ROUTE.matcher(target + '"').find());
        assertThat(WRITER_ROUTE.matcher("redirect:/billing/CA/BC/billingEditCode\"").find()).isTrue();
    }

    @Test
    @DisplayName("should render browser sort headers without navigation in the private code list")
    void shouldRenderBrowserSortHeaders_inPrivateCodeList() throws IOException {
        assertThat(read(BC_JSP_DIR.resolve("billingPrivateCodeAdjust.jsp")))
                .contains("data-table-sort")
                .contains("data-carlos-table")
                .doesNotContain("<display:table");
    }

    @Test
    @DisplayName("should keep the billing code search on the code list's sort link")
    void shouldKeepSearch_onCodeListSortLink() throws IOException {
        // The code list shows only the codes matching bCode; a sort link without it opens an empty list.
        assertThat(read(BC_JSP_DIR.resolve("billingCodeAdjust.jsp"))).contains(
                "/billing/CA/BC/ViewBillingCodeAdjust?sortOrder=<%=newOrder%>&bCode=<carlos:encode value='<%= bCode %>' context=\"uriComponent\"/>");
    }

    @Test
    @DisplayName("should label each Teleplan File2 menu item for what its route does")
    void shouldLabelTeleplanFile2Items_forTheirRoutes() throws IOException {
        // #4439 D4: the generation item read "Simulate Submission File2" and the simulation "Generate Teleplan File2".
        assertThat(read(LEFT_NAV))
                .contains("rel=\"${ctx}/billing/CA/BC/GenerateTeleplanFile\"><fmt:message key=\"admin.admin.genTeleplanFile2\"/>")
                .contains("rel=\"${ctx}/billing/CA/BC/SimulateTeleplanFile\"><fmt:message key=\"admin.admin.simulateSubFile2\"/>");
        assertThat(read(ADMIN_JSP))
                .contains("/billing/CA/BC/GenerateTeleplanFile\");return false;'><fmt:message key=\"admin.admin.genTeleplanFile2\"/>")
                .contains("/billing/CA/BC/SimulateTeleplanFile\");return false;'><fmt:message key=\"admin.admin.simulateSubFile2\"/>");
    }

    @Test
    @DisplayName("should map each gate to its page")
    void shouldMapEachGate_toItsPage() {
        Map<String, String> gates = Map.of(
                "ViewBillingCodeAdjust", "billingCodeAdjust", "ViewBillingPrivateCodeAdjust", "billingPrivateCodeAdjust",
                "ViewBillingAddCode", "billingAddCode", "ViewBillingAddPrivateCode", "billingAddPrivateCode",
                "ViewBillingEditCode", "billingEditCode", "ViewBillingManageReferralDoc", "billingManageReferralDoc",
                "ViewBillingAddReferralDoc", "billingAddReferralDoc", "ViewReconcileReports", "viewReconcileReports");
        gates.forEach((gate, page) -> {
            PageRoutes.Route route = PageRoutes.of("/billing/CA/BC/" + gate);
            assertThat(route.controller())
                    .isEqualTo("io.github.carlos_emr.carlos.billings.ca.bc.pageUtil." + gate + "Controller");
            assertThat(route.page("success")).isEqualTo("/WEB-INF/jsp/billing/CA/BC/" + page + ".jsp");
        });
    }
}
