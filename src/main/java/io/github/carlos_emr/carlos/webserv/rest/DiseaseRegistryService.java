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
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.QuickListCodingSystem;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.QuickList;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DiagnosisTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DxQuickList;
import io.github.carlos_emr.carlos.webserv.rest.to.model.IssueTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import io.github.carlos_emr.carlos.log.LogAction;

@RequestMapping(value = "/dxRegisty", consumes = MediaType.APPLICATION_JSON_VALUE)
public class DiseaseRegistryService extends AbstractServiceImpl {

    @Autowired
    QuickListDao quickListDao;

    @Autowired
    @Qualifier("DxresearchDAO")
    protected DxresearchDAO dxresearchDao;

    @Autowired
    @Qualifier("IssueDAO")
    private IssueDAO issueDao;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    @GetMapping(value = "/quickLists", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<DxQuickList> getQuickLists() {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_newCasemgmt.DxRegistry", "r", null)) {
            throw new SecurityException("missing required sec object (_newCasemgmt.DxRegistry)");
        }

        Map<String, DxQuickList> quickListMap = new HashMap<String, DxQuickList>();

        List<QuickList> quicklists = quickListDao.findAll();

        for (QuickList item : quicklists) {
            DxQuickList dxList = quickListMap.get(item.getQuickListName());
            if (dxList == null) {
                dxList = new DxQuickList();
                dxList.setLabel(item.getQuickListName());
                quickListMap.put(item.getQuickListName(), dxList);
            }

            // A row stored under an older name of its coding system (the seeded lists' "ichppc") reads as that coding system (#4989).
            String codingSystem = QuickListCodingSystem.canonical(item.getCodingSystem());
            String desc = dxresearchDao.getDescription(codingSystem, item.getDxResearchCode());
            if (desc != null) {
                DiagnosisTo1 dx = new DiagnosisTo1();
                dx.setCode(item.getDxResearchCode());
                dx.setCodingSystem(codingSystem);
                dx.setDescription(desc);
                dxList.getDxList().add(dx);
            }
        }


        List<DxQuickList> returnQuickLists = new ArrayList<DxQuickList>(quickListMap.values());
        return returnQuickLists;
    }

    @PostMapping(value = "/findLikeIssue",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<IssueTo1> findLikeIssues(@RequestBody(required = false) DiagnosisTo1 dx) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_newCasemgmt.DxRegistry", "r", null)) {
            throw new SecurityException("missing required sec object (_newCasemgmt.DxRegistry)");
        }
        Issue issue = issueDao.findIssueByTypeAndCode(dx.getCodingSystem(), dx.getCode());
        IssueTo1 returnIssue = new IssueTo1();
        returnIssue.setCode(issue.getCode());
        returnIssue.setDescription(issue.getDescription());
        returnIssue.setId(issue.getId());
        returnIssue.setType(issue.getType());
        returnIssue.setPriority(issue.getPriority());
        returnIssue.setRole(issue.getRole());
        returnIssue.setUpdate_date(issue.getUpdate_date());
        returnIssue.setSortOrderId(issue.getSortOrderId());
        return ResponseEntity.ok(returnIssue);
    }

    @PostMapping(value = "/{demographicNo}/add",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> addToDiseaseRegistry(@PathVariable("demographicNo") Integer demographicNo,
            @RequestBody(required = false) IssueTo1 issue) {
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.require(getLoggedInInfo(), securityInfoManager, "_newCasemgmt.DxRegistry", "w", demographicNo);
        boolean activeEntryExists = dxresearchDao.activeEntryExists(demographicNo, issue.getType(), issue.getCode());

        if (!activeEntryExists) {
            Dxresearch dx = new Dxresearch();
            dx.setStartDate(new Date());
            dx.setCodingSystem(issue.getType());
            dx.setDemographicNo(demographicNo);
            dx.setDxresearchCode(issue.getCode());
            dx.setStatus('A');
            dx.setProviderNo(getCurrentProvider().getProviderNo());
            dxresearchDao.persist(dx);
            LogAction.addLog(getLoggedInInfo(), "Dxresearch.add", "dxresearch", "" + dx.getId(), "" + demographicNo,
                    "dxresearchId=" + dx.getId() + ";codingSystem="
                            + io.github.carlos_emr.carlos.utility.LogSafe.sanitize(dx.getCodingSystem()));
        }

        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/getDiseaseRegistry",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<Dxresearch>> getDiseaseRegistry(
            @RequestParam(value = "demographicNo", required = false) Integer demographicNo) {
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.require(getLoggedInInfo(), securityInfoManager, "_newCasemgmt.DxRegistry", "r", demographicNo);
        List<Dxresearch> dxresearchList = dxresearchDao.getByDemographicNo(demographicNo);
        return ResponseEntity.ok(dxresearchList);
    }

}
