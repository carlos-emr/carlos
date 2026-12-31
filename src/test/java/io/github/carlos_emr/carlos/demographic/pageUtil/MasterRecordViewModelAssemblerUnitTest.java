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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.dao.DataAccessResourceFailureException;

import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.demographic.cdsexport.assembler.CdsExportViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Pin the authorization, graph and error contracts separately from the markup. */
@Tag("unit")
@Tag("demographic")
class MasterRecordViewModelAssemblerUnitTest extends CarlosUnitTestBase {
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final AppointmentManager appointments = mock(AppointmentManager.class);
    private final ProgramManager2 programs = mock(ProgramManager2.class);
    private final UserPropertyDAO properties = mock(UserPropertyDAO.class);
    private final DemographicMergedDao merges = mock(DemographicMergedDao.class);
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private final CdsExportViewModelAssembler exports = mock(CdsExportViewModelAssembler.class);
    private final MasterRecordViewModelAssembler assembler = new MasterRecordViewModelAssembler(
            new DemographicMergeResolver(merges), security, appointments, programs, properties, exports);

    private static DemographicMerged source(int id, int head) {
        var row = new DemographicMerged();
        row.setDemographicNo(id);
        row.setMergedTo(head);
        return row;
    }

    private MasterRecordViewModel render(int id) {
        return render(id, false, "");
    }

    private MasterRecordViewModel render(int id, boolean enabled, String allowed) {
        var patient = new Demographic();
        patient.setDemographicNo(id);
        patient.setFirstName("Synthetic");
        patient.setLastName("A < B");
        patient.setSex("F");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("03");
        patient.setDateOfBirth("21");
        when(login.getLoggedInProviderNo()).thenReturn("99");
        return assembler.assemble(login, patient, Locale.CANADA, "1980-03-21", enabled, allowed);
    }

    @Test
    void shouldResolveNewActionPerRequest_whenSpringBuildsTheAction() {
        try (var beans = new AnnotationConfigApplicationContext()) {
            beans.registerBean(SecurityInfoManager.class, () -> security);
            beans.registerBean(AppointmentManager.class, () -> appointments);
            beans.registerBean(ProgramManager2.class, () -> programs);
            beans.registerBean(UserPropertyDAO.class, () -> properties);
            beans.registerBean(DemographicMergedDao.class, () -> merges);
            beans.registerBean(CdsExportViewModelAssembler.class, () -> exports);
            beans.register(DemographicMergeResolver.class, MasterRecordViewModelAssembler.class, DemographicEditController.class);
            Set<Class<?>> present = Set.of(SecurityInfoManager.class, ProgramManager2.class, UserPropertyDAO.class,
                    MasterRecordViewModelAssembler.class);
            for (Class<?> collaborator : DemographicEditController.class.getConstructors()[0].getParameterTypes()) {
                if (!present.contains(collaborator)) {
                    beans.getBeanFactory().registerSingleton(collaborator.getName(), mock(collaborator));
                }
            }
            beans.refresh();
            assertThat(beans.getBean(DemographicEditController.class))
                    .isInstanceOf(DemographicEditController.class).isNotSameAs(beans.getBean(DemographicEditController.class));
        }
    }

    @Test
    void shouldNotReadClinicSettings_whenTheOperatorCannotExport() {
        assertThat(render(1).cdsExportVisible()).isFalse();
        when(security.hasPrivilege(login, "_demographic", "r", (String) null)).thenReturn(true);
        assertThat(render(1).cdsExportVisible()).isFalse();
        verifyNoInteractions(exports);
    }

    @Test
    void shouldCheckExportAvailabilityOncePerRecord_whenTheOperatorHasExportRights() {
        when(security.hasPrivilege(login, "_demographic", "r", (String) null)).thenReturn(true);
        when(security.hasPrivilege(login, "_cds_export", "w", (String) null)).thenReturn(true);
        when(exports.submissionEnabled()).thenReturn(true, false).thenThrow(new IllegalStateException("FAKE unavailable"));

        assertThat(render(1).cdsExportVisible()).isTrue();
        assertThat(render(1).cdsExportVisible()).isFalse();
        var unavailable = render(1);
        assertThat(unavailable.cdsExportVisible()).isFalse();
        assertThat(unavailable.head()).isTrue();
        verify(exports, times(3)).submissionEnabled();
    }

    @Test
    void shouldKeepSiblingRestrictionsAndSourceReadOnly_whenOpeningLinkedChart() {
        var source = source(2, 1);
        when(merges.findCurrentByDemographicNo(2)).thenReturn(List.of(source));
        when(merges.findCurrentByMergedTo(1)).thenReturn(List.of(source, source(3, 1), source(4, 1), source));
        when(security.hasPrivilegeReadOnly(login, "_demographic", "r", "1")).thenReturn(true);
        when(security.hasPrivilegeReadOnly(login, "_demographic", "r", "3")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 1)).thenReturn(true);
        when(appointments.getNextAppointmentDate(2)).thenReturn("");
        var page = render(2);
        assertThat(page.head()).isFalse();
        assertThat(page.appointmentUnavailable()).isFalse();
        assertThat(page.nextAppointment()).isEmpty();
        assertThat(page.charts()).containsExactly(new MasterRecordViewModel.Chart(1, true),
                new MasterRecordViewModel.Chart(2, false));
        assertThatThrownBy(() -> page.charts().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldDistinguishFailureFromNoAppointment_whenCalendarUnavailable() {
        when(appointments.getNextAppointmentDate(1)).thenThrow(new DataAccessResourceFailureException("test"));
        var preference = new UserProperty();
        preference.setValue("yes");
        when(properties.getProp("99", UserProperty.EDOC_BROWSER_IN_MASTER_FILE)).thenReturn(preference);
        var page = render(1);
        assertThat(page.appointmentUnavailable()).isTrue();
        assertThat(page.head()).isTrue();
        assertThat(page.documentBrowser()).isTrue();
        assertThat(page.lastName()).isEqualTo("A < B");
        assertThat(page.birthDate()).isEqualTo("1980-03-21");
        preference.setValue("no");
        assertThat(render(1).documentBrowser()).isFalse();
    }

    @Test
    void shouldKeepTheRecordWithoutBrowserLink_whenPreferenceStorageFails() {
        when(properties.getProp("99", UserProperty.EDOC_BROWSER_IN_MASTER_FILE))
                .thenThrow(new DataAccessResourceFailureException("test"));
        var page = render(1);
        assertThat(page.documentBrowser()).isFalse();
        assertThat(page.head()).isTrue();
    }

    @Test
    void shouldOmitOnlyUnverifiedChart_whenLinkedRecordLookupFails() {
        when(merges.findCurrentByDemographicNo(2)).thenReturn(List.of(source(2, 1), source(2, 1)));
        when(merges.findCurrentByMergedTo(1)).thenReturn(List.of(source(2, 1), source(3, 1)));
        when(security.hasPrivilegeReadOnly(login, "_demographic", "r", "1")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 1)).thenThrow(new DataAccessResourceFailureException("test"));
        when(security.hasPrivilegeReadOnly(login, "_demographic", "r", "3")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 3)).thenReturn(true);

        var page = render(2);
        assertThat(page.head()).isFalse();
        assertThat(page.charts()).containsExactly(new MasterRecordViewModel.Chart(2, false),
                new MasterRecordViewModel.Chart(3, true));
    }

    @Test
    void shouldPreservePatientDirectiveHandling_whenCheckingLinkedChart() {
        when(merges.findCurrentByMergedTo(1)).thenReturn(List.of(source(2, 1)));
        when(security.hasPrivilegeReadOnly(login, "_demographic", "r", "2")).thenThrow(new PatientDirectiveException());
        assertThatThrownBy(() -> render(1)).isInstanceOf(PatientDirectiveException.class);
    }

    @Test
    void shouldRejectAmbiguousOrInvalidMergeTargets_withoutChoosingAnArbitraryParent() {
        when(merges.findCurrentByDemographicNo(1)).thenReturn(List.of(source(1, 2), source(1, 3)));
        when(merges.findCurrentByDemographicNo(4)).thenReturn(List.of(source(4, 0)));
        assertThatThrownBy(() -> render(1)).isInstanceOf(MasterRecordViewModelAssembler.UnresolvedChartException.class);
        assertThatThrownBy(() -> render(4)).isInstanceOf(MasterRecordViewModelAssembler.UnresolvedChartException.class);
        verifyNoInteractions(appointments);
    }

    @Test
    void shouldOnlyOfferProgramFields_whenEnabledForTheCurrentProgram() {
        assertThat(render(1, false, "42").programConsent()).isFalse();
        assertThat(render(1, true, "").programConsent()).isFalse();
        verifyNoInteractions(programs);
        assertThat(render(1, true, "42").programConsent()).isFalse();

        var current = new ProgramProvider();
        when(programs.getCurrentProgramInDomain(login, "99")).thenReturn(current);
        assertThat(render(1, true, "42").programConsent()).isFalse();
        current.setProgramId(42L);
        assertThat(render(1, true, "142").programConsent()).isFalse();
        assertThat(render(1, true, "1,42").programConsent()).isTrue();
    }

    @Test
    void shouldStopBeforeCalendarRead_whenMergeHasNoHead() {
        when(merges.findCurrentByDemographicNo(1)).thenReturn(List.of(source(1, 1)));
        assertThatThrownBy(() -> render(1)).isInstanceOf(MasterRecordViewModelAssembler.UnresolvedChartException.class);
        verifyNoInteractions(appointments, exports);
    }
}
