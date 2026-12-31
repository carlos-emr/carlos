/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Pid;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("lab")
@DisplayName("What a provider adds to a report of PathNet")
class PathNetReportServiceUnitTest {

    private final Hl7PidDao reports = mock(Hl7PidDao.class);
    private final Hl7LinkDao links = mock(Hl7LinkDao.class);
    private final ProviderLabRoutingDao reportLocks = mock(ProviderLabRoutingDao.class);
    private final PathNetReportService service = new PathNetReportService(reports, links, reportLocks);

    @Test
    void shouldSignTheRow_asItIsUnderTheLockOfTheReport() {
        Hl7Pid report = new Hl7Pid();
        report.setMessageId(77);
        Hl7Link stored = new Hl7Link();
        stored.setDemographicNo(4410);
        when(reports.find(16)).thenReturn(report);
        when(links.find(16)).thenReturn(stored);

        Hl7Link signed = service.sign(16, "999998");

        assertThat(signed).isSameAs(stored).hasNoNullFieldsOrPropertiesExcept("id");
        assertThat(signed.getStatus()).isEqualTo("S");
        assertThat(signed.getProviderNo()).isEqualTo("999998");
        assertThat(signed.getDemographicNo()).isEqualTo(4410);
        InOrder order = inOrder(reportLocks, links);
        order.verify(reportLocks).lockRoutingReport(77);
        order.verify(links).find(16);
    }
}
