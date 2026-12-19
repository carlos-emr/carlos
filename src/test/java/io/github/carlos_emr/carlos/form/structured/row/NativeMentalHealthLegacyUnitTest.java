/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.form.FrmMentalHealthRecord;
import io.github.carlos_emr.carlos.form.structured.controller.NativeFormController;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("form")
class NativeMentalHealthLegacyUnitTest {
    @Test
    void preInstallationSubmissionAndEachLegacyStageRecheckTheCurrentRestriction() {
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("42");
        var manager = mock(SecurityInfoManager.class);
        var request = mock(HttpServletRequest.class);
        var role = new Secuserrole();
        role.setRoleName("doctor");
        when(manager.getRoles(actor)).thenReturn(List.of(role));
        var exclusion = new SecObjPrivilege();
        exclusion.setId(new SecObjPrivilegePrimaryKey("doctor", "_formMentalHealth"));
        exclusion.setPrivilege("|o|");
        var permissions = mock(SecObjPrivilegeDao.class);
        when(permissions.findByObjectNames(List.of("_formMentalHealth")))
                .thenReturn(List.of()).thenReturn(List.of(exclusion));
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(manager);
            spring.when(() -> SpringUtils.getBean(SecObjPrivilegeDao.class)).thenReturn(permissions);
            NativeFormRegistry.authorizeLegacy(actor, "formmentalhealth");
            for (String view : NativeRowForm.MENTAL_HEALTH.routes()) {
                assertThrows(SecurityException.class, () -> NativeFormRegistry.authorizeLegacy(actor, view));
            }
            var mentalHealth = new FrmMentalHealthRecord();
            assertThrows(SecurityException.class,
                    () -> NativeFormController.checkLegacy(request, actor, mentalHealth));
            verifyNoInteractions(request);
            NativeFormRegistry.authorizeLegacy(actor, NativeRowForm.NEWBORN.pages().getFirst());
        }
    }

    @Test
    void anUnrecognizedRouteDoesNotAcquireAnUnrelatedFormsExclusion() {
        NativeFormRegistry.authorizeLegacy(null, null);
        NativeFormRegistry.authorizeLegacy(null, "unregistered");
        assertThrows(SecurityException.class, () -> NativeFormRegistry.authorizeLegacy(null, "formmhassessment"));
    }
}
