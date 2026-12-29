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
/*
 * determineNoteRole was moved here from CaseManagementEntryController:
 *
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDefaultProgramDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.ProviderDefaultProgram;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * Shared clean-room resolver for case-management note program and role assignment.
 *
 * <p>Computes the intersection between a patient's active admissions and a provider's assigned
 * programs in deterministic encounter order, then resolves either the provider's configured
 * default program or (for explicit note-save fallback) the first accessible program.</p>
 *
 * @since 2026-12-19
 */
@Service
public class CaseManagementNoteProgramResolver {

    private final AdmissionDao admissionDao;
    private final ProgramProviderDAO programProviderDao;
    private final ProviderDefaultProgramDao providerDefaultProgramDao;

    /**
     * Constructs a resolver with injected admission, program-provider, and default-program DAOs.
     *
     * @param admissionDao              AdmissionDao patient active admission lookup
     * @param programProviderDao        ProgramProviderDAO provider program/role assignment lookup
     * @param providerDefaultProgramDao ProviderDefaultProgramDao provider default program lookup
     */
    @Autowired
    public CaseManagementNoteProgramResolver(
            AdmissionDao admissionDao,
            ProgramProviderDAO programProviderDao,
            @Qualifier("providerDefaultProgramDao") ProviderDefaultProgramDao providerDefaultProgramDao) {
        this.admissionDao = admissionDao;
        this.programProviderDao = programProviderDao;
        this.providerDefaultProgramDao = providerDefaultProgramDao;
    }

    /**
     * Resolves the Spring-managed bean when registered, or falls back to constructing a resolver
     * backed by the active {@link SpringUtils} DAO beans for static callers and isolated unit tests.
     *
     * @return CaseManagementNoteProgramResolver ready for use
     */
    public static CaseManagementNoteProgramResolver resolve() {
        try {
            CaseManagementNoteProgramResolver bean = SpringUtils.getBean(CaseManagementNoteProgramResolver.class);
            if (bean != null) {
                return bean;
            }
        } catch (RuntimeException ignored) {
            // Fall back to direct DAO lookups when only DAOs are registered in a test context.
        }
        return new CaseManagementNoteProgramResolver(
                SpringUtils.getBean(AdmissionDao.class),
                SpringUtils.getBean(ProgramProviderDAO.class),
                SpringUtils.getBean(ProviderDefaultProgramDao.class));
    }

    /**
     * Returns the ordered list of programs to which the patient is currently admitted and
     * to which the provider is assigned.
     *
     * @param providerNo    String authenticated provider number
     * @param demographicNo String patient demographic number
     * @return List of accessible {@link Program} instances in deterministic admission order
     */
    public List<Program> findAccessiblePrograms(String providerNo, String demographicNo) {
        Integer demographicId = parsePositiveInt(demographicNo);
        if (demographicId == null || providerNo == null || providerNo.isBlank()) {
            return List.of();
        }

        List<Admission> activeAdmissions = admissionDao.getCurrentAdmissions(demographicId.intValue());
        if (activeAdmissions == null || activeAdmissions.isEmpty()) {
            return List.of();
        }

        List<ProgramProvider> providerAssignments = programProviderDao.getProgramProvidersByProvider(providerNo);
        if (providerAssignments == null || providerAssignments.isEmpty()) {
            return List.of();
        }

        Set<Integer> providerProgramIds = new HashSet<>();
        for (ProgramProvider assignment : providerAssignments) {
            if (assignment != null && assignment.getProgramId() != null) {
                providerProgramIds.add(assignment.getProgramId().intValue());
            }
        }
        if (providerProgramIds.isEmpty()) {
            return List.of();
        }

        Map<Integer, Program> accessible = new LinkedHashMap<>();
        for (Admission admission : activeAdmissions) {
            if (admission == null || admission.getProgramId() == null) {
                continue;
            }
            Integer programId = admission.getProgramId();
            if (!providerProgramIds.contains(programId) || accessible.containsKey(programId)) {
                continue;
            }
            Program program = admission.getProgram();
            if (program == null) {
                program = new Program();
                program.setId(programId);
            }
            accessible.put(programId, program);
        }
        return List.copyOf(accessible.values());
    }

    /**
     * Decides the program and the reporter role a note is stored with: those of the note's own program when its
     * provider works in it, otherwise those of the provider's default program.
     *
     * @return true when a program was found
     */
    public boolean determineNoteRole(CaseManagementNote note, String providerNo, String demographicNo) {
        if (!CarlosProperties.getInstance().isProgramsEnabled()) {
            // Clinic notes still require a reporter role, even without a program assignment.
            note.setReporter_caisi_role("0");
            return false;
        }
        // Determines what program & role to assign the note to
        boolean programSet = false;

        if (note.getProgram_no() != null && note.getProgram_no().length() > 0 && !"null".equals(note.getProgram_no())) {
            try {
                Long programId = Long.valueOf(note.getProgram_no());
                if (programId > 0) {
                    ProgramProvider pp = programProviderDao.getProgramProvider(note.getProviderNo(), programId);
                    if (pp != null) {
                        note.setReporter_caisi_role(String.valueOf(pp.getRoleId()));
                        programSet = true;
                    }
                }
            } catch (NumberFormatException e) {
                // Invalid program number format, skip program provider lookup
            }
        }

        if (!programSet) {
            programSet = assignDefaultProgram(note, providerNo, demographicNo);
        }
        return programSet;
    }

    /**
     * Attempts to assign the provider's configured default program (and corresponding role)
     * to {@code note} when that program is present in the accessible-program intersection.
     *
     * @param note          CaseManagementNote target encounter note
     * @param providerNo    String authenticated provider number
     * @param demographicNo String patient demographic number
     * @return boolean {@code true} when a matching accessible default program was assigned, else {@code false}
     */
    public boolean assignDefaultProgram(CaseManagementNote note, String providerNo, String demographicNo) {
        if (note == null || providerNo == null || providerNo.isBlank()) {
            return false;
        }
        List<Program> accessible = findAccessiblePrograms(providerNo, demographicNo);
        if (accessible.isEmpty()) {
            return false;
        }
        Set<Integer> accessibleIds = new HashSet<>(accessible.size());
        for (Program program : accessible) {
            if (program != null && program.getId() != null) {
                accessibleIds.add(program.getId());
            }
        }

        List<ProviderDefaultProgram> defaultPrograms = providerDefaultProgramDao.getProgramByProviderNo(providerNo);
        if (defaultPrograms == null || defaultPrograms.isEmpty()) {
            return false;
        }
        for (ProviderDefaultProgram defaultProgram : defaultPrograms) {
            if (defaultProgram == null) {
                continue;
            }
            int programId = defaultProgram.getProgramId();
            if (!accessibleIds.contains(programId)) {
                continue;
            }
            ProgramProvider assignment = lookupProgramProvider(providerNo, programId);
            if (assignment != null) {
                note.setProgram_no(String.valueOf(programId));
                note.setReporter_caisi_role(String.valueOf(assignment.getRoleId()));
                return true;
            }
        }
        return false;
    }

    /**
     * Attempts {@link #assignDefaultProgram(CaseManagementNote, String, String)} first, and if no
     * accessible default program matches, falls back to the first accessible program in deterministic
     * order that has a valid {@link ProgramProvider} assignment.
     *
     * @param note          CaseManagementNote target encounter note
     * @param providerNo    String authenticated provider number
     * @param demographicNo String patient demographic number
     * @return boolean {@code true} if a program and role were assigned, else {@code false}
     */
    public boolean assignDefaultOrFirstAccessibleProgram(
            CaseManagementNote note, String providerNo, String demographicNo) {
        if (assignDefaultProgram(note, providerNo, demographicNo)) {
            return true;
        }
        if (note == null || providerNo == null || providerNo.isBlank()) {
            return false;
        }
        for (Program program : findAccessiblePrograms(providerNo, demographicNo)) {
            if (program == null || program.getId() == null) {
                continue;
            }
            int programId = program.getId().intValue();
            ProgramProvider assignment = lookupProgramProvider(providerNo, programId);
            if (assignment != null) {
                note.setProgram_no(String.valueOf(programId));
                note.setReporter_caisi_role(String.valueOf(assignment.getRoleId()));
                return true;
            }
        }
        return false;
    }

    private ProgramProvider lookupProgramProvider(String providerNo, int programId) {
        long programKey = programId;
        ProgramProvider direct = programProviderDao.getProgramProvider(providerNo, programKey);
        if (direct != null) {
            return direct;
        }
        List<ProgramProvider> matches = programProviderDao.getProgramProviderByProviderProgramId(providerNo, programKey);
        if (matches != null) {
            for (ProgramProvider candidate : matches) {
                if (candidate != null) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static Integer parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
