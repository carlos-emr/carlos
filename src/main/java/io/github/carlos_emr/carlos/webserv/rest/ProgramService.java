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
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import java.util.ArrayList;
import java.util.List;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.MediaType;

import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ProgramConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.AbstractSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ProgramTo1;
import org.springframework.beans.factory.annotation.Autowired;

@Path("/program")
@Consumes(MediaType.APPLICATION_JSON)
public class ProgramService extends AbstractServiceImpl {

    /** Security object guarding program-management data, matching the PMmodule actions. */
    private static final String SECURITY_OBJECT = "_pmm_management";

    private final ProgramManager2 programManager;

    private final SecurityInfoManager securityInfoManager;

    @Autowired
    public ProgramService(ProgramManager2 programManager, SecurityInfoManager securityInfoManager) {
        this.programManager = programManager;
        this.securityInfoManager = securityInfoManager;
    }


    /** Returns an explicit removal status for integrations using the retired CAISI roster. */
    @GET
    @Path("/patientList")
    public void retiredPatientList() {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECURITY_OBJECT, "r", null)) {
            throw new AccessDeniedException(SECURITY_OBJECT, "r");
        }
        throw new WebApplicationException("Legacy CAISI admissions have been retired", Response.Status.GONE);
    }

    @GET
    @Path("/programList")
    @Produces("application/json")
    public AbstractSearchResponse<ProgramTo1> getProgramList() throws Exception {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECURITY_OBJECT, "r", null)) {
            throw new AccessDeniedException(SECURITY_OBJECT, "r");
        }

        AbstractSearchResponse<ProgramTo1> response = new AbstractSearchResponse<ProgramTo1>();

        List<ProgramProvider> programProviders = programManager.getProgramDomain(getLoggedInInfo(), getLoggedInInfo().getLoggedInProviderNo());
        if (programProviders != null) {
            List<ProgramTo1> listProgramTo1 = new ArrayList<ProgramTo1>();
            ProgramConverter converter = new ProgramConverter();

            for (ProgramProvider programProvider : programProviders) {
                // program_provider.program_id is nullable and the association is not optional=false,
                // so a membership row can carry no program. Skipping it keeps one orphaned row from
                // turning the whole program list into a 500 for the provider.
                Program program = programProvider.getProgram();
                if (program == null) {
                    continue;
                }
                listProgramTo1.add(converter.getAsTransferObject(getLoggedInInfo(), program));
            }
            response.setContent(listProgramTo1);
            response.setTotal(listProgramTo1.size());
        }

        return response;
    }
}
