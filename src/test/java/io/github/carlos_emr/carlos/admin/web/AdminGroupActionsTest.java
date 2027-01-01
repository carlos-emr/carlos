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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * How the administration opens the form of a new group, and where the Delete of Search/Edit/Delete Groups is posted
 * (issue #4515). {@code ScheduleGroupController} answers both.
 *
 * @since 2026-05-21
 */
@DisplayName("The pages for groups in the administration")
@Tag("unit")
@Tag("admin")
@Tag("security")
class AdminGroupActionsTest {

    private static final Path LEGACY_ADMIN_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/admin/admin.jsp");
    private static final Path NEW_GROUP_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/admin/adminnewgroup.jsp");
    private static final Path NEW_GROUP_JS =
            Path.of("src/main/webapp/js/admin/newGroup.js");
    private static final Path ADMINISTRATION_LEFT_NAV =
            Path.of("src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf");
    private static final Pattern RESIZE_HELPER_FUNCTION_GUARD = Pattern.compile(
            "typeof\\s+parent\\.parent\\.resizeIframe\\s*={2,3}\\s*(['\"])function\\1");
    private static final Path GROUP_LIST_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/admin/admindisplaymygroup.jsp");

    @Test
    @DisplayName("should navigate to group create form without mutation parameters")
    void shouldNavigateWithoutMutationParameters_toGroupCreateForm() throws IOException {
        String legacyAdmin = Files.readString(LEGACY_ADMIN_JSP, StandardCharsets.UTF_8);
        String administrationLeftNav =
                Files.readString(ADMINISTRATION_LEFT_NAV, StandardCharsets.UTF_8);

        assertThat(legacyAdmin)
                .contains("${pageContext.request.contextPath}/admin/AdminNewGroup")
                .doesNotContain("AdminNewGroup?submit=");
        assertThat(administrationLeftNav)
                .contains("${ctx}/admin/AdminNewGroup")
                .doesNotContain("AdminNewGroup?submit=");
    }

    @Test
    @DisplayName("should tolerate administration shells without legacy resize helper")
    void shouldTolerateMissingResizeHelper_whenGroupCreateFormLoads() throws IOException {
        String newGroupJs = Files.readString(NEW_GROUP_JS, StandardCharsets.UTF_8);

        assertThat(newGroupJs).containsPattern(RESIZE_HELPER_FUNCTION_GUARD);
    }

    @Test
    @DisplayName("should leave reading members out of the JSP and post the list's Delete to the action")
    void shouldKeepDeleteOutOfJsp_forGroupPages() throws IOException {
        String newGroup = Files.readString(NEW_GROUP_JSP, StandardCharsets.UTF_8);
        String newGroupJs = Files.readString(NEW_GROUP_JS, StandardCharsets.UTF_8);
        String groupList = Files.readString(GROUP_LIST_JSP, StandardCharsets.UTF_8);

        // The scriptlet that cut every parameter name at its value's length is gone (#4515).
        assertThat(newGroup)
                .doesNotContain("getParameterNames")
                .doesNotContain("deleteGroupMember")
                .contains("${membersDeleted}");
        // The deletion notice has no group name field; startup focus must not throw on it.
        assertThat(newGroupJs)
                .contains("var groupName = document.UPDATEPRE && document.UPDATEPRE.mygroup_no;");
        assertThat(groupList)
                .contains("ACTION=\"${pageContext.request.contextPath}/admin/AdminNewGroupDeleteMembers\"")
                .contains("TYPE=\"submit\"");
    }
}
