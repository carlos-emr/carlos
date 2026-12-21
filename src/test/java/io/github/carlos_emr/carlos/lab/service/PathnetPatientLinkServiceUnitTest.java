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
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Pid;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import java.util.List;

@Tag("unit")
@Tag("lab")
class PathnetPatientLinkServiceUnitTest extends CarlosUnitTestBase {
    private Hl7PidDao pids;
    private Hl7LinkDao links;
    private MrpRoutingService routing;
    private Hl7Pid pid;
    private PathnetPatientLinkService service;
    private final io.github.carlos_emr.carlos.utility.LoggedInInfo actor = mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);

    @BeforeEach
    void prepareService() {
        pids = mock(Hl7PidDao.class);
        links = mock(Hl7LinkDao.class);
        routing = mock(MrpRoutingService.class);
        pid = new Hl7Pid();
        pid.setId(3);
        pid.setMessageId(7);
        when(pids.find(3)).thenReturn(pid);
        service = new PathnetPatientLinkService(pids, links, routing, mock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class));
    }

    private void select(Integer destination) {
        service.linkAll(List.of(new PathnetPatientLinkService.Selection(3, destination, "visible-revision")), actor);
    }

    @Test
    void shouldApplySelectionsInOneBatch_whenExplicitAndConfirmedPatientsAreSubmitted() {
        Hl7Link link = new Hl7Link();
        link.setDemographicNo(72);
        when(links.find(3)).thenReturn(link);
        Hl7Pid second = new Hl7Pid();
        second.setId(4);
        second.setMessageId(8);
        when(pids.find(4)).thenReturn(second);
        var reportLocks = mock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class);
        service = new PathnetPatientLinkService(pids, links, routing, reportLocks);
        service.linkAll(List.of(new PathnetPatientLinkService.Selection(4, 42, "second"),
                new PathnetPatientLinkService.Selection(3, null, "first")), actor);
        var order = inOrder(reportLocks, routing);
        order.verify(reportLocks).lockRoutingReport(7);
        order.verify(reportLocks).lockRoutingReport(8);
        order.verify(routing).matchSelectedPatientLab("8", "BCP", 42, "second", actor);
        order.verify(routing).matchSelectedPatientLab("7", "BCP", 72, "first", actor);
    }

    @Test
    void shouldMatchMessageRatherThanPid_whenPatientExplicitlySelected() {
        select(42);
        verify(routing).matchSelectedPatientLab("7", "BCP", 42, "visible-revision", actor);
        verifyNoInteractions(links);
    }

    @Test
    void shouldConfirmPersistedPatient_whenNoReplacementSelected() {
        Hl7Link link = new Hl7Link();
        link.setDemographicNo(42);
        when(links.find(3)).thenReturn(link);
        select(null);
        verify(routing).matchSelectedPatientLab("7", "BCP", 42, "visible-revision", actor);
    }

    @Test
    void shouldRefuseConfirmation_whenNoLegacyLinkExists() {
        assertThatThrownBy(() -> select(null)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(routing);
    }

    @Test
    void shouldRefuseConfirmation_whenPatientIsStillUnmatched() {
        when(links.find(3)).thenReturn(new Hl7Link());
        assertThatThrownBy(() -> select(null)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(routing);
    }

    @Test
    void shouldRejectUnknownLab_whenPidDoesNotExist() {
        when(pids.find(3)).thenReturn(null);
        assertThatThrownBy(() -> select(42)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(links, routing);
    }

    @Test
    void shouldRejectDisconnectedLab_whenMessageKeyIsMissing() {
        pid.setMessageId(0);
        assertThatThrownBy(() -> select(42)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(links, routing);
    }

    @Test
    void shouldPropagateDatabaseFailure_whenTransactionalMatchingFails() {
        doThrow(new PersistenceException("injected routing failure")).when(routing)
                .matchSelectedPatientLab("7", "BCP", 42, "visible-revision", actor);
        assertThatThrownBy(() -> select(42)).isInstanceOf(PersistenceException.class);
    }
}
