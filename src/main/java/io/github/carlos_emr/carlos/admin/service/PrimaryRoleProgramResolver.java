/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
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
package io.github.carlos_emr.carlos.admin.service;

import java.util.List;

import jakarta.servlet.ServletContext;

import org.springframework.stereotype.Service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;

/** Finds the program whose membership holds the primary role of a provider. */
@Service
public class PrimaryRoleProgramResolver {

    private final ProgramDao programs;

    public PrimaryRoleProgramResolver(ProgramDao programs) {
        this.programs = programs;
    }

    /**
     * @param application holds the users of the case management screens, as the start and each login leave them
     * @return the number of the program, or {@code null} where providers have no primary role: nobody uses the case
     *     management screens, or there is no program "OSCAR"
     */
    // A setting of the clinic is compared with the constant "all"; no right depends on a letter outside ASCII.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "comparison of a setting of the clinic with an ASCII constant")
    public Long resolve(ServletContext application) {
        boolean inUse = application.getAttribute("CaseMgmtUsers") instanceof List<?> users && !users.isEmpty()
                || "all".equalsIgnoreCase(CarlosProperties.getInstance().getProperty("CASEMANAGEMENT", ""));
        Program program = inUse ? programs.getProgramByName("OSCAR") : null;
        return program == null ? null : program.getId().longValue();
    }
}
