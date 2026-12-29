/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin;

import io.github.carlos_emr.carlos.admin.gate.ViewLabForwardingRulesController;
import io.github.carlos_emr.carlos.admin.lookUpLists.LookupListManagerController;
import io.github.carlos_emr.carlos.admin.web.SecurityAddSecurityController;
import io.github.carlos_emr.carlos.admin.web.SecurityDeleteController;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Guards admin routes that show JSPs relocated behind
 * {@code /WEB-INF/jsp/}. They must stay aligned with the migrated
 * JSP locations so existing admin links keep rendering CARLOS EMR UI instead
 * of returning 404 responses.
 *
 * @since 2026-05-03
 */
@DisplayName("Admin routes")
@Tag("unit")
@Tag("fast")
@Tag("admin")
class AdminRoutesTest {

    private static final Path LOOKUP_LIST_INDEX_JSP = Path.of(
            "src", "main", "webapp", "WEB-INF", "jsp", "admin", "lookUpLists", "index.jsp");
    private static final Path LOOKUP_LIST_MANAGER_JSP = Path.of(
            "src", "main", "webapp", "WEB-INF", "jsp", "admin", "lookUpLists", "manageLookUpLists.jsp");
    private static final Path SECURITY_DELETE_JSP = Path.of(
            "src", "main", "webapp", "WEB-INF", "jsp", "admin", "securitydelete.jsp");
    private static final String LOOKUP_LIST_MANAGER_FRAGMENT =
            "/WEB-INF/jsp/admin/lookUpLists/manageLookUpLists.jsp";
    private static final String LOOKUP_LIST_ITEM_FRAGMENT = "/WEB-INF/jsp/admin/lookUpLists/lookupList.jsp";
    private static final String LAB_FORWARDING_RULES_JSP = "/WEB-INF/jsp/admin/labforwardingrules.jsp";
    private static final Pattern C_IMPORT_URL_PATTERN = Pattern.compile(
            "<c:import\\b[^>]*\\burl\\s*=\\s*\"([^\"]+)\"",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final int MAX_PARENT_SEARCH_DEPTH = 8;

    @Test
    @DisplayName("lookup list manager should render the migrated WEB-INF JSP")
    void shouldRenderMigratedWebInfJsp_forLookupListManagerAction() {
        PageRoutes.Route route = PageRoutes.of("/lookupListManagerAction");

        assertThat(route.controllerType()).isEqualTo(LookupListManagerController.class);
        assertThat(route.page("success"))
                .as("/lookupListManagerAction?method=manage should render the lookup list manager UI")
                .isEqualTo("/WEB-INF/jsp/admin/lookUpLists/index.jsp");
    }

    @Test
    @DisplayName("lookup list JSP fragments should import protected JSPs without action dispatch")
    void shouldImportProtectedJspFragments_forLookupListFragments() throws Exception {
        String indexJsp = readProjectFile(LOOKUP_LIST_INDEX_JSP);
        String managerJsp = readProjectFile(LOOKUP_LIST_MANAGER_JSP);

        assertThat(extractImportUrls(indexJsp))
                .as("lookupListManagerAction forwards to WEB-INF; nested fragments must use absolute "
                        + "protected JSP imports, not relative paths or extra action dispatches")
                .containsExactly(LOOKUP_LIST_MANAGER_FRAGMENT);
        assertThat(extractImportUrls(managerJsp))
                .as("both lookupLists and manageSingle branches must include lookupList.jsp directly")
                .containsExactly(LOOKUP_LIST_ITEM_FRAGMENT, LOOKUP_LIST_ITEM_FRAGMENT);
    }

    @Test
    @DisplayName("SecurityDelete should lead to the controller that checks the admin privilege")
    void shouldLeadToTheCheckingController_forSecurityDelete() {
        PageRoutes.Route route = PageRoutes.of("/admin/SecurityDelete");

        // SecurityDeleteControllerTest shows what this controller refuses when the page servlet builds it.
        assertThat(route.controllerType()).isEqualTo(SecurityDeleteController.class);
        assertThat(route.page("success")).isEqualTo("/WEB-INF/jsp/admin/securitydelete.jsp");
    }

    @Test
    @DisplayName("admin security exceptions should render the existing security error page")
    void shouldShowTheSecurityErrorPage_forAdminSecurityExceptions() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), nullable(String.class)))
                // Neither _admin nor _admin.userAdmin.
                .thenReturn(false, false)
                .thenThrow(new AccessDeniedException("denied"))
                .thenThrow(new IllegalStateException("not a refusal"));

        try (PageServletFixture pages = PageServletFixture.with(rights, SecurityAddSecurityController.class,
                () -> new SecurityAddSecurityController())) {
            MockHttpServletResponse refused = pages.send(pages.signedIn("POST", "/admin/SecurityAddSecurity"));
            assertThat(refused.getForwardedUrl())
                    .as("admin should reuse the legacy CARLOS security-error page")
                    .isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
            assertThat(refused.getStatus()).isEqualTo(403);

            MockHttpServletResponse denied = pages.send(pages.signedIn("POST", "/admin/SecurityAddSecurity"));
            assertThat(denied.getForwardedUrl())
                    .as("Spring method-security denials should render like legacy security denials")
                    .isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
            assertThat(denied.getStatus()).isEqualTo(403);

            MockHttpServletResponse failed = pages.send(pages.signedIn("POST", "/admin/SecurityAddSecurity"));
            assertThat(failed.getForwardedUrl())
                    .as("another failure should not look like a missing privilege")
                    .isEqualTo("/WEB-INF/jsp/error/errorpage.jsp");
            assertThat(failed.getStatus()).isEqualTo(500);
        }
    }

    @Test
    @DisplayName("SecurityDelete result JSP should stay aligned with action security")
    void shouldAlignSecurityDeleteJsp_withActionSecurity() throws Exception {
        String jsp = readProjectFile(SECURITY_DELETE_JSP);

        assertThat(jsp)
                .as("SecurityDeleteController requires admin write access before forwarding to this JSP")
                .contains("objectName=\"_admin,_admin.userAdmin\" rights=\"w\"")
                .as("result-only JSP should not load unused global JavaScript helpers")
                .doesNotContain("/js/global.js");
    }

    @Test
    @DisplayName("lab forwarding rules admin link should render the migrated WEB-INF JSP")
    void shouldRenderMigratedWebInfJsp_forLabForwardingRulesAction() {
        PageRoutes.Route route = PageRoutes.of("/admin/labForwardingRules");

        assertThat(route.controllerType()).isEqualTo(ViewLabForwardingRulesController.class);
        assertThat(route.page("success"))
                .as("/admin/labForwardingRules should render the admin lab forwarding UI")
                .isEqualTo(LAB_FORWARDING_RULES_JSP);
    }

    private static String readProjectFile(Path relativePath) throws Exception {
        return Files.readString(resolveProjectPath(relativePath), StandardCharsets.UTF_8);
    }

    private static List<String> extractImportUrls(String jspSource) {
        Matcher matcher = C_IMPORT_URL_PATTERN.matcher(jspSource);
        List<String> urls = new ArrayList<>();
        while (matcher.find()) {
            urls.add(matcher.group(1));
        }
        return urls;
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        int checkedParents = 0;
        while (current != null && checkedParents < MAX_PARENT_SEARCH_DEPTH) {
            Path candidate = current.resolve(relativePath);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            current = current.getParent();
            checkedParents++;
        }
        throw new IllegalStateException("Unable to locate " + relativePath
                + " within " + MAX_PARENT_SEARCH_DEPTH + " parent directories from "
                + System.getProperty("user.dir"));
    }
}
