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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementEntryController;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDefaultProgramDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.ProviderDefaultProgram;
import io.github.carlos_emr.carlos.daos.security.SecroleDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.webserv.rest.NotesService;
import java.lang.reflect.Method;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Clean-room unit tests for {@link CaseManagementNoteProgramResolver} and its wiring in
 * {@link CaseManagementEntryController} and {@link NotesService}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Isolated
@DisplayName("Batch 8b1 CaseManagementNoteProgramResolver clean-room tests")
class CaseManagementNoteProgramResolverCleanRoomUnitTest extends CarlosUnitTestBase {

    private AdmissionDao admissionDao;
    private ProgramProviderDAO programProviderDao;
    private ProviderDefaultProgramDao defaultProgramDao;
    private ProgramAccessDAO unusedProgramAccessDao;
    private SecroleDao unusedSecroleDao;
    private CaseManagementNoteProgramResolver resolver;

    @BeforeEach
    void setUp() {
        admissionDao = createAndRegisterMock(AdmissionDao.class);
        programProviderDao = createAndRegisterMock(ProgramProviderDAO.class);
        defaultProgramDao = createAndRegisterMock(ProviderDefaultProgramDao.class);
        unusedProgramAccessDao = createAndRegisterMock(ProgramAccessDAO.class);
        unusedSecroleDao = createAndRegisterMock(SecroleDao.class);
        resolver = new CaseManagementNoteProgramResolver(admissionDao, programProviderDao, defaultProgramDao);
    }

    @Test
    @DisplayName("intersects active patient admissions with provider programs in deterministic order without dead role DAOs")
    void shouldIntersectAdmissionsAndProviderProgramsDeterministically() {
        Admission adm10 = admission(10);
        Admission adm20 = admission(20);
        Admission adm30 = admission(30);
        when(admissionDao.getCurrentAdmissions(42)).thenReturn(List.of(adm10, adm20, adm30));
        when(programProviderDao.getProgramProvidersByProvider("999998"))
                .thenReturn(List.of(providerIn(30L, 9L), providerIn(10L, 5L)));

        List<Program> accessible = resolver.findAccessiblePrograms("999998", "42");
        assertThat(accessible).extracting(Program::getId).containsExactly(10, 30);

        // Non-numeric or blank demographic returns empty safely
        assertThat(resolver.findAccessiblePrograms("999998", "not-a-number")).isEmpty();
        assertThat(resolver.findAccessiblePrograms("", "42")).isEmpty();

        verifyNoInteractions(unusedProgramAccessDao, unusedSecroleDao);
    }

    @Test
    @DisplayName("assignDefaultProgram sets program_no and roleId only when default program is accessible")
    void shouldAssignOnlyAccessibleDefaultProgram() {
        when(admissionDao.getCurrentAdmissions(42)).thenReturn(List.of(admission(10), admission(30)));
        ProgramProvider pp30 = providerIn(30L, 9L);
        when(programProviderDao.getProgramProvidersByProvider("999998")).thenReturn(List.of(pp30));
        when(programProviderDao.getProgramProvider("999998", 30L)).thenReturn(pp30);

        // Default 99 is NOT in accessible set; default 30 IS
        when(defaultProgramDao.getProgramByProviderNo("999998"))
                .thenReturn(List.of(defaultProgram(99), defaultProgram(30)));

        CaseManagementNote note = new CaseManagementNote();
        assertThat(resolver.assignDefaultProgram(note, "999998", "42")).isTrue();
        assertThat(note.getProgram_no()).isEqualTo("30");
        assertThat(note.getReporter_caisi_role()).isEqualTo("9");

        // Inaccessible default only -> returns false and leaves note untouched
        when(defaultProgramDao.getProgramByProviderNo("999998")).thenReturn(List.of(defaultProgram(99)));
        CaseManagementNote untouched = new CaseManagementNote();
        assertThat(resolver.assignDefaultProgram(untouched, "999998", "42")).isFalse();
        assertThat(untouched.getProgram_no()).isNull();
        assertThat(untouched.getReporter_caisi_role()).isNull();
    }

    @Test
    @DisplayName("saveNote fallback selects first accessible program only when default program resolution fails")
    void shouldFallbackToFirstAccessibleProgramOnlyForSaveNotePath() {
        when(admissionDao.getCurrentAdmissions(42)).thenReturn(List.of(admission(10), admission(30)));
        ProgramProvider pp10 = providerIn(10L, 5L);
        ProgramProvider pp30 = providerIn(30L, 9L);
        when(programProviderDao.getProgramProvidersByProvider("999998")).thenReturn(List.of(pp10, pp30));
        when(programProviderDao.getProgramProvider("999998", 10L)).thenReturn(pp10);
        when(programProviderDao.getProgramProvider("999998", 30L)).thenReturn(pp30);
        when(defaultProgramDao.getProgramByProviderNo("999998")).thenReturn(List.of(defaultProgram(999)));

        CaseManagementNote fallbackNote = new CaseManagementNote();
        assertThat(resolver.assignDefaultOrFirstAccessibleProgram(fallbackNote, "999998", "42")).isTrue();
        assertThat(fallbackNote.getProgram_no()).isEqualTo("10");
        assertThat(fallbackNote.getReporter_caisi_role()).isEqualTo("5");
    }

    @Test
    @DisplayName("determineNoteRole of the note editor and of NotesService agree and have no fallback")
    void shouldDelegateConsistently_fromBothEntryPageAndNotesService() throws Exception {
        when(admissionDao.getCurrentAdmissions(42)).thenReturn(List.of(admission(10)));
        ProgramProvider pp10 = providerIn(10L, 5L);
        when(programProviderDao.getProgramProvidersByProvider("999998")).thenReturn(List.of(pp10));
        when(programProviderDao.getProgramProvider("999998", 10L)).thenReturn(pp10);
        when(defaultProgramDao.getProgramByProviderNo("999998")).thenReturn(List.of());

        CarlosProperties mockProps = mock(CarlosProperties.class);
        try (var propsMock = org.mockito.Mockito.mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);

            // 1. Programs disabled -> reporter_caisi_role "0" and returns false
            when(mockProps.isProgramsEnabled()).thenReturn(false);
            CaseManagementNote disabledNote = new CaseManagementNote();
            disabledNote.setProviderNo("999998");
            assertThat(resolver.determineNoteRole(disabledNote, "999998", "42")).isFalse();
            assertThat(disabledNote.getReporter_caisi_role()).isEqualTo("0");

            // 2. Programs enabled, no matching default -> returns false with NO fallback
            when(mockProps.isProgramsEnabled()).thenReturn(true);
            CaseManagementNote pageNoDefault = new CaseManagementNote();
            pageNoDefault.setProviderNo("999998");
            assertThat(resolver.determineNoteRole(pageNoDefault, "999998", "42")).isFalse();
            assertThat(pageNoDefault.getProgram_no()).isNull();

            // 3. Programs enabled, accessible default -> assigns program_no & roleId and returns true
            when(defaultProgramDao.getProgramByProviderNo("999998")).thenReturn(List.of(defaultProgram(10)));
            CaseManagementNote pageMatched = new CaseManagementNote();
            pageMatched.setProviderNo("999998");
            assertThat(resolver.determineNoteRole(pageMatched, "999998", "42")).isTrue();
            assertThat(pageMatched.getProgram_no()).isEqualTo("10");
            assertThat(pageMatched.getReporter_caisi_role()).isEqualTo("5");

            // 4. NotesService.determineNoteRole delegates identically
            NotesService restService = new NotesService();
            ReflectionTestUtils.setField(restService, "noteProgramResolver", resolver);
            Method determineNoteRole = NotesService.class.getDeclaredMethod(
                    "determineNoteRole", CaseManagementNote.class, String.class, String.class);
            determineNoteRole.setAccessible(true);

            when(defaultProgramDao.getProgramByProviderNo("999998")).thenReturn(List.of());
            CaseManagementNote restNoDefault = new CaseManagementNote();
            restNoDefault.setProviderNo("999998");
            assertThat((Boolean) determineNoteRole.invoke(restService, restNoDefault, "999998", "42")).isFalse();
            assertThat(restNoDefault.getProgram_no()).isNull();

            when(defaultProgramDao.getProgramByProviderNo("999998")).thenReturn(List.of(defaultProgram(10)));
            CaseManagementNote restMatched = new CaseManagementNote();
            restMatched.setProviderNo("999998");
            assertThat((Boolean) determineNoteRole.invoke(restService, restMatched, "999998", "42")).isTrue();
            assertThat(restMatched.getProgram_no()).isEqualTo("10");
            assertThat(restMatched.getReporter_caisi_role()).isEqualTo("5");
        }
    }

    private static Admission admission(int programId) {
        Program program = new Program();
        program.setId(programId);
        Admission adm = new Admission();
        adm.setProgramId(programId);
        adm.setProgram(program);
        return adm;
    }

    private static ProgramProvider providerIn(long programId, long roleId) {
        ProgramProvider pp = new ProgramProvider();
        pp.setProviderNo("999998");
        pp.setProgramId(programId);
        pp.setRoleId(roleId);
        return pp;
    }

    private static ProviderDefaultProgram defaultProgram(int programId) {
        ProviderDefaultProgram def = new ProviderDefaultProgram();
        def.setProviderNo("999998");
        def.setProgramId(programId);
        return def;
    }
}
