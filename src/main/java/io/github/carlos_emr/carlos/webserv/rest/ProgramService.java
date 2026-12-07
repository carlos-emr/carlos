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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import org.apache.commons.lang3.time.DateFormatUtils;
import io.github.carlos_emr.carlos.utility.IsoDates;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramFacilityScopeResolver;
import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.webserv.rest.conversion.AdmissionConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ProgramConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.AbstractSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AdmissionTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ProgramTo1;
import org.springframework.beans.factory.annotation.Autowired;

@Path("/program")
@Consumes(MediaType.APPLICATION_JSON)
public class ProgramService extends AbstractServiceImpl {

    /** Security object guarding program-management data, matching the PMmodule actions. */
    private static final String SECURITY_OBJECT = "_pmm_management";

    private final ProgramManager2 programManager;

    private final AdmissionManager admissionManager;

    private final SecurityInfoManager securityInfoManager;

    @Autowired
    public ProgramService(ProgramManager2 programManager, AdmissionManager admissionManager, SecurityInfoManager securityInfoManager) {
        this.programManager = programManager;
        this.admissionManager = admissionManager;
        this.securityInfoManager = securityInfoManager;
    }

    private Set<Integer> resolveAuthorizedFacilityProgramIds(LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null
                || loggedInInfo.getLoggedInProviderNo() == null
                || loggedInInfo.getCurrentFacility() == null
                || loggedInInfo.getCurrentFacility().getId() == null) {
            throw new AccessDeniedException(SECURITY_OBJECT, "r");
        }
        Integer currentFacilityId = loggedInInfo.getCurrentFacility().getId();
        List<ProgramProvider> domain = programManager.getProgramDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
        if (domain == null || domain.isEmpty()) {
            return Set.of();
        }
        Set<Integer> allowed = new LinkedHashSet<>();
        for (ProgramProvider pp : domain) {
            if (pp == null || pp.getProgramId() == null) {
                continue;
            }
            int programId = pp.getProgramId().intValue();
            Program program = pp.getProgram();
            if (program == null) {
                program = programManager.getProgram(loggedInInfo, programId);
            }
            if (ProgramFacilityScopeResolver.isProgramInFacility(program, currentFacilityId)) {
                allowed.add(programId);
            }
        }
        return allowed;
    }

    @GET
    @Path("/patientList")
    @Produces("application/json")
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class,
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public AbstractSearchResponse<AdmissionTo1> getPatientList(@QueryParam("programNo") String programNo, @QueryParam("day") String day, @QueryParam("startIndex") Integer startIndex, @QueryParam("numToReturn") Integer numToReturn) throws Exception {

        LoggedInInfo loggedInInfo = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(loggedInInfo, SECURITY_OBJECT, "r", null)) {
            throw new AccessDeniedException(SECURITY_OBJECT, "r");
        }

        AbstractSearchResponse<AdmissionTo1> response = new AbstractSearchResponse<AdmissionTo1>();

        if (day == null) {
            day = DateFormatUtils.format(Calendar.getInstance(), IsoDates.ISO8601_DATE_PATTERN);
        }

        Date d = new SimpleDateFormat(IsoDates.ISO8601_DATE_PATTERN).parse(day);

        Set<Integer> authorizedProgramIds = resolveAuthorizedFacilityProgramIds(loggedInInfo);

        int program;
        if (programNo == null) {
            // Pick the provider's current or first domain program within the current facility.
            Integer resolved = null;
            ProgramProvider pp = programManager.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
            if (pp != null && pp.getProgramId() != null && authorizedProgramIds.contains(pp.getProgramId().intValue())) {
                resolved = pp.getProgramId().intValue();
            } else if (!authorizedProgramIds.isEmpty()) {
                resolved = authorizedProgramIds.iterator().next();
            }
            if (resolved == null) {
                throw new Exception("Can't get a program for this provider to use as default");
            }
            program = resolved;
        } else {
            try {
                program = Integer.parseInt(programNo);
            } catch (NumberFormatException invalid) {
                throw new BadRequestException("Invalid program identifier");
            }
            if (!authorizedProgramIds.contains(program)) {
                throw new AccessDeniedException(SECURITY_OBJECT, "r");
            }
        }

        int offset = startIndex == null ? 0 : startIndex;
        int limit = numToReturn == null ? 50 : numToReturn;
        if (limit < 0) throw new BadRequestException("Invalid page size");
        var permitted = io.github.carlos_emr.carlos.webserv.rest.util.PatientApiPages.read(
                loggedInInfo, securityInfoManager, SECURITY_OBJECT, offset, limit == 0 ? 1 : limit,
                (rawOffset, batch) -> admissionManager.findAdmissionsByProgramAndDate(
                        loggedInInfo, program, d, rawOffset, batch),
                io.github.carlos_emr.carlos.commn.model.Admission::getClientId,
                io.github.carlos_emr.carlos.commn.model.Admission::getId, "_demographic");
        List<AdmissionTo1> transfers = new AdmissionConverter().includeDemographic(true).getAllAsTransferObjects(
                loggedInInfo, limit == 0 ? java.util.List.of() : permitted.rows());
        response.setContent(transfers);
        response.setTotal(permitted.total());

        return response;
    }

    @GET
    @Path("/programList")
    @Produces("application/json")
    public AbstractSearchResponse<ProgramTo1> getProgramList() throws Exception {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(loggedInInfo, SECURITY_OBJECT, "r", null)) {
            throw new AccessDeniedException(SECURITY_OBJECT, "r");
        }

        AbstractSearchResponse<ProgramTo1> response = new AbstractSearchResponse<ProgramTo1>();
        Integer currentFacilityId = loggedInInfo != null && loggedInInfo.getCurrentFacility() != null
                ? loggedInInfo.getCurrentFacility().getId() : null;

        List<ProgramProvider> programProviders = programManager.getProgramDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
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
                if (currentFacilityId != null && !Objects.equals(program.getFacilityId(), currentFacilityId)) {
                    continue;
                }
                listProgramTo1.add(converter.getAsTransferObject(loggedInInfo, program));
            }
            response.setContent(listProgramTo1);
            response.setTotal(listProgramTo1.size());
        }

        return response;
    }
}
