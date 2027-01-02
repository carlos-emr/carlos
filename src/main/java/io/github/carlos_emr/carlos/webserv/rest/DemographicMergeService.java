/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.webserv.rest;

import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.webserv.rest.conversion.DemographicMergedConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.OscarSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicMergedTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.RestConflictException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Defines a service contract for main operations on demographic.
 */
@Component("demographicMergeService")
// XML stays first so a request without an explicit Accept keeps the representation the
// XML-only AbstractServiceImpl contract gave legacy callers; JSON is negotiated, not default.
@RequestMapping(value = "/demographics/merge",
        consumes = MediaType.APPLICATION_JSON_VALUE,
        produces = {MediaType.APPLICATION_XML_VALUE, MediaType.APPLICATION_JSON_VALUE})
public class DemographicMergeService extends AbstractServiceImpl {


    @Autowired
    private DemographicManager demographicManager;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    /**
     * Gets child records IDs for the specified parent record
     *
     * @param parentId Parent demographic record ID to merge children to
     */
    @GetMapping("/{parentId}")
    public OscarSearchResponse<DemographicMergedTo1> getMergedDemographicIds(
            @PathVariable("parentId") Integer parentId) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        io.github.carlos_emr.carlos.utility.PatientRecordAccess.require(
                securityInfoManager, getLoggedInInfo(), String.valueOf(parentId), "_demographic", "r");
        DemographicMergedConverter converter = new DemographicMergedConverter();
        List<DemographicMerged> children = demographicManager.getMergedDemographics(getLoggedInInfo(), parentId);
        OscarSearchResponse<DemographicMergedTo1> response = new OscarSearchResponse<DemographicMergedTo1>();
        for (DemographicMerged dm : children) {
            io.github.carlos_emr.carlos.utility.PatientRecordAccess.require(
                    securityInfoManager, getLoggedInInfo(), String.valueOf(dm.getDemographicNo()), "_demographic", "r");
            response.getContent().add(converter.getAsTransferObject(getLoggedInInfo(), dm));
        }
        return response;
    }

    /**
     * Merges demographic records with the specified children IDs to the
     * demographic record with the provided parent id.
     *
     * @param parentId Parent demographic record ID to merge children to
     * @param childId  Id of the demographic record to be merged to the parent.
     */
    @PutMapping
    public void mergeDemographic(@RequestParam(value = "parentId", required = false) Integer parentId,
                                 @RequestParam(value = "childId", required = false) Integer childId) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        List<Integer> children = new ArrayList<Integer>();
        children.add(childId);
        demographicManager.mergeDemographics(getLoggedInInfo(), parentId, children);
    }

    /**
     * Unmerges demographic records with the specified children IDs from the
     * demographic record with the provided parent id.
     *
     * @param parentId Parent demographic record ID to unmerge children from
     * @param childId  Id of the demographic record to be unmerged from the parent.
     */
    @DeleteMapping
    public void unmergeDemographic(@RequestParam(value = "parentId", required = false) Integer parentId,
                                   @RequestParam(value = "childsId", required = false) Integer childId) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        List<Integer> children = new ArrayList<Integer>();
        children.add(childId);
        try {
            demographicManager.unmergeDemographics(getLoggedInInfo(), parentId, children);
        } catch (io.github.carlos_emr.carlos.managers.DemographicMergeConflictException conflict) {
            throw new RestConflictException("No active demographic merge link exists");
        }
    }

}
