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
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Removing an eForm from a group must end on a GET of the group page, not on a forward of
 * the POST: the groups page gate refuses POST, so a successful removal used to land the
 * operator on "CARLOS Error: 405" (issue #4130). It redirects to
 * {@link RemoveFromGroupController#redirectTarget}.
 *
 * @since 2026-10-01
 */
@DisplayName("RemoveFromGroupController")
@Tag("integration")
@Tag("eform")
@Tag("delete")
class RemoveFromGroupControllerIntegrationTest extends CarlosWebTestBase {

    private RemoveFromGroupController action;

    @BeforeEach
    void setUp() {
        mockRequest.setMethod("POST");
        mockRequest.setParameter("fid", "7");
        action = newController(RemoveFromGroupController.class);
    }

    @Test
    @DisplayName("should remove the form from the group when the provider may write eForms")
    void shouldRemoveFormFromGroup_whenProviderHasLibraryWrite() {
        allowPrivilege("_admin.eform", "w");
        mockRequest.setParameter("groupName", "Intake");

        try (MockedStatic<EFormUtil> eformUtil = mockStatic(EFormUtil.class)) {
            assertThat(action.execute(mockRequest)).isEqualTo("redirect:/eform/efmmanageformgroups?group_view=Intake");
            eformUtil.verify(() -> EFormUtil.remEFormFromGroup("Intake", "7"));
        }
    }

    @Test
    @DisplayName("should refuse and leave the group unchanged when the provider may not write eForms")
    void shouldThrowSecurityException_whenProviderLacksLibraryWrite() {
        denyPrivilege("_admin.eform", "w");
        denyPrivilege("_admin", "w");
        mockRequest.setParameter("groupName", "Intake");

        try (MockedStatic<EFormUtil> eformUtil = mockStatic(EFormUtil.class)) {
            assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.eform)");
            eformUtil.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should redirect to the group the form was removed from, URL-encoded")
    void shouldRedirectToEncodedGroup_whenGroupNameHasReservedCharacters() {
        mockRequest.setParameter("groupName", "Intake & ${x}?a=b");

        assertThat(action.redirectTarget(mockRequest))
                .isEqualTo("/eform/efmmanageformgroups?group_view=Intake+%26+%24%7Bx%7D%3Fa%3Db");
    }

    @Test
    @DisplayName("should redirect to the group list when no group name was posted")
    void shouldRedirectToGroupList_whenGroupNameIsMissing() {
        assertThat(action.redirectTarget(mockRequest)).isEqualTo("/eform/efmmanageformgroups");
    }
}
