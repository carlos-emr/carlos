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

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.demographic.pageUtil.RourkeExport2Action;
import io.github.carlos_emr.carlos.form.service.FormXmlImportService;
import io.github.carlos_emr.carlos.form.structured.persistence.NativePartition;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.JDBCUtil.XmlImportException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** A partial legacy record must never be treated as an exact replay of a partitioned visit. */
@Tag("unit")
@Tag("form")
class NativeWideVisitLegacyGuardUnitTest {
    @Test
    void rejectsLegacyImportBeforeLookingUpAProjectionOrWritingAnyCells() throws Exception {
        var partition = NativePartition.FOUR_VISITS;
        var protectedNames = new ArrayList<>(partition.tables());
        protectedNames.add(partition.projection());
        protectedNames.add(partition.archive());
        var dao = mock(EncounterFormDao.class);
        var service = new FormXmlImportService(dao);
        byte[] body = "<Results><Row><notes>History</notes></Row></Results>".getBytes(StandardCharsets.UTF_8);
        var registrations = mock(EncounterFormDao.class);
        when(registrations.findByFormTable(anyString())).thenReturn(List.of(new EncounterForm()));
        try (var beans = mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(EncounterFormDao.class)).thenReturn(registrations);
            for (String name : protectedNames) {
                var xml = name.toUpperCase(Locale.ROOT) + "_555005_20250212140000.xml";
                var error = assertThrows(XmlImportException.class, () -> service.importEntry(new ByteArrayInputStream(body), xml));
                assertTrue(error.getMessage().contains("Partitioned form history"));
            }
        }
        verifyNoInteractions(dao);
        assertFalse(partition.owns("formRourke2017"));
    }

    @Test
    void rejectsPartialXmlExportBeforePatientSetEnumeration() throws Exception {
        var request = mock(HttpServletRequest.class);
        var response = mock(HttpServletResponse.class);
        var actor = mock(LoggedInInfo.class);
        var access = mock(SecurityInfoManager.class);
        when(request.getMethod()).thenReturn("POST");
        when(access.hasPrivilege(actor, "_demographic", "r", null)).thenReturn(true);
        when(access.hasPrivilege(actor, "_admin", "r", null)).thenReturn(true);
        try (var beans = mockStatic(SpringUtils.class); var login = mockStatic(LoggedInInfo.class);
             var servlet = mockStatic(ServletActionContext.class)) {
            beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(access);
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            var action = new RourkeExport2Action();
            action.setPatientSet("synthetic");
            action.execute();
            verify(response).sendError(eq(503), contains("complete partitioned history"));
        }
    }
}
