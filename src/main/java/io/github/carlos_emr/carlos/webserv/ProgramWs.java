/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.webserv;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.jws.WebService;

import org.apache.cxf.annotations.GZIP;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ProgramProviderTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ProgramTransfer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@WebService(targetNamespace = "http://ws.oscarehr.org/")
@Component
@GZIP(threshold = AbstractWs.GZIP_THRESHOLD)
public class ProgramWs extends AbstractWs {

    /**
     * Program-list and staff-list reads are gated on the same objects the PMmodule UI uses for the
     * equivalent screens. Both are granted {@code x} to the {@code admin} and {@code doctor} roles
     * in the Ontario and BC migration sets, so these endpoints stay reachable on a stock install --
     * unlike {@code _pmm_management}, which several PMmodule actions reference but no migration
     * ever grants to any role.
     */
    private static final String PROGRAM_LIST_OBJECT = "_pmm.programList";
    private static final String STAFF_LIST_OBJECT = "_pmm.staffList";

    @Autowired
    private ProgramManager2 programManager;

    public ProgramTransfer[] getAllPrograms() {
        requirePrivilege(PROGRAM_LIST_OBJECT, "r");
        LoggedInInfo caller = getLoggedInInfo();
        List<Program> programs = programManager.getAllPrograms(caller);
        if (!hasPrivilege("_admin", "r", (String) null)) {
            Set<Long> domain = programDomain(caller);
            programs = programs.stream().filter(program -> program.getId() != null
                    && domain.contains(program.getId().longValue())).toList();
        }
        return ProgramTransfer.toTransfers(programs);
    }

    public ProgramProviderTransfer[] getAllProgramProviders() {
        requirePrivilege(STAFF_LIST_OBJECT, "r");
        LoggedInInfo caller = getLoggedInInfo();
        List<ProgramProvider> providers = programManager.getAllProgramProviders(caller);
        if (!hasPrivilege("_admin", "r", (String) null)) {
            Set<Long> domain = programDomain(caller);
            providers = providers.stream().filter(provider -> domain.contains(provider.getProgramId())).toList();
        }
        return ProgramProviderTransfer.toTransfers(providers);
    }

    private Set<Long> programDomain(LoggedInInfo caller) {
        return programManager.getProgramDomain(caller, caller.getLoggedInProviderNo()).stream()
                .map(ProgramProvider::getProgramId).filter(Objects::nonNull).collect(Collectors.toSet());
    }
}
