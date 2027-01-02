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
package io.github.carlos_emr.carlos.webserv.rest.conversion.summary;

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.prevention.PreventionDateService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.sql.Date;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class PreventionsSummaryPrecisionUnitTest {
    @Test
    void shouldRefuseDateOnlySummary_whenHistoryHasPartialTiming() {
        PreventionManager manager = mock(PreventionManager.class);
        PartialDateDao dates = mock(PartialDateDao.class);
        LoggedInInfo actor = new LoggedInInfo();
        Prevention prevention = new Prevention();
        var provenance = new io.github.carlos_emr.carlos.commn.model.PreventionExt();
        provenance.setKeyval("cdsDatePrecision");
        prevention.addPreventionExt(provenance);
        ReflectionTestUtils.setField(prevention, "id", 41);
        prevention.setPreventionDate(Date.valueOf("2019-01-01"));
        when(manager.getPreventionsByDemographicNo(actor, 7)).thenReturn(List.of(prevention));
        when(dates.getFormat(4, 41, 7)).thenReturn("YYYY");
        var summary = new PreventionsSummary(manager, new PreventionDateService(dates),
                mock(io.github.carlos_emr.carlos.prevention.PreventionDS.class));
        RestHttpException error = catchThrowableOfType(
                () -> summary.getSummary(actor, 7, "preventions"), RestHttpException.class);
        assertThat(error).isNotNull();
        assertThat(error.getStatus()).isEqualTo(409);
        assertThat(error.getResponse().getBody().toString()).contains("/preventions/active/precision");
    }
}
