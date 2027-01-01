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

import java.util.LinkedHashMap;
import java.util.Set;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;

import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.inbox.InboxManagerQuery;
import io.github.carlos_emr.carlos.inbox.InboxManagerResponse;
import io.github.carlos_emr.carlos.managers.InboxManager;
import io.github.carlos_emr.carlos.lab.service.InboxReportAccessService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.InboxResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.InboxTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;

@Component("inboxService")
@RequestMapping(value = "/inbox",
        consumes = MediaType.APPLICATION_JSON_VALUE,
        produces = MediaType.APPLICATION_XML_VALUE)
public class InboxService extends AbstractServiceImpl {

    private final InboxManager inboxManager;
    private final InboxReportAccessService access;
    private final ProviderLabRoutingDao providerLabRoutingDao;

    /**
     * Creates the inbox REST service with its query manager, report access service, and routing DAO.
     *
     * @param inboxManager InboxManager manager used to query inbox pages
     * @param access InboxReportAccessService stored-owner access checker for inbox items
     * @param providerLabRoutingDao ProviderLabRoutingDao lab routing lookup DAO
     */
    @Autowired
    public InboxService(InboxManager inboxManager, InboxReportAccessService access,
                        ProviderLabRoutingDao providerLabRoutingDao) {
        this.inboxManager = inboxManager;
        this.access = access;
        this.providerLabRoutingDao = providerLabRoutingDao;
    }

    private enum Source { DOCUMENT, LAB, HRM }

    private record Candidate(LabResultData report, Integer id, Integer patient) {}

    /**
     * Lists the logged-in provider's new (unacknowledged) inbox items: up to 20 readable labs,
     * documents and hospital reports, mixed, as the Inbox's "all" view selects them.
     *
     * <p>Each item's {@code discipline} is a document's type, in full, or a lab's discipline
     * display string; it is empty for a document saved without a type (#5685). The response's
     * {@code total} counts readable new items across pages.</p>
     *
     * @param limit requested page size, with a default and maximum of 20
     * @return the page of items with the provider's total count of new items
     */
    @GetMapping(value = "/mine", produces = MediaType.APPLICATION_JSON_VALUE)
    public InboxResponse getMyUnacknowlegedReports(@RequestParam(value = "limit", defaultValue = "0") int limit) {

        LoggedInInfo loggedInInfo = getLoggedInInfo();
        access.requireInbox(loggedInInfo);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        InboxManagerQuery query = new InboxManagerQuery();
        query.setProviderNo(providerNo);
        query.setSearchProviderNo(providerNo);
        query.setStatus("N");
        query.setScannedDocStatus("I");
        query.setPageSize(20);
        query.setView("all");
        query.setPatientFirstName("");
        query.setPatientLastName("");
        query.setPatientHIN("");


        int maximum = limit <= 0 ? 20 : Math.min(limit, 20);
        // Documents, labs and HRM reports have independent offsets. Filling a page with
        // documents says nothing about the next readable lab after a filtered batch.
        var candidates = new ArrayList<Candidate>();
        var counts = new EnumMap<Source, Integer>(Source.class);
        var seen = new java.util.HashSet<String>();
        for (int page = 0; ; page++) {
            // The manager treats both 0 and 1 as its first page.
            query.setPage(page == 0 ? 0 : page + 1);
            InboxManagerResponse response = inboxManager.getInboxResults(loggedInInfo, query);
            var advancing = EnumSet.noneOf(Source.class);
            var results = response.getLabdocs().stream().sorted().toList();
            var displayed = new LinkedHashMap<Integer, Integer>();
            if (counts.getOrDefault(Source.DOCUMENT, 0) < maximum) {
                for (var result : results) {
                    if (!result.isDocument()) continue;
                    Integer id = HRMReportAccess.number(result.getSegmentID());
                    if (id != null && !displayed.containsKey(id) && !seen.contains(LabResultData.DOCUMENT + ":" + id)) {
                        displayed.put(id, HRMReportAccess.number(result.getLabPatientId()));
                    }
                }
            }
            Set<Integer> documents = displayed.isEmpty() ? Set.of() : access.readableDisplayedDocuments(loggedInInfo, displayed);
            for (LabResultData result : results) {
                String type = result.isDocument() ? LabResultData.DOCUMENT : result.getLabType();
                Source source = result.isDocument() ? Source.DOCUMENT
                        : LabResultData.HRM.equals(type) ? Source.HRM : Source.LAB;
                if (counts.getOrDefault(source, 0) >= maximum) continue;
                Integer id = HRMReportAccess.number(result.getSegmentID());
                if (!seen.add(type + ":" + id)) continue;
                advancing.add(source);
                Integer patient = HRMReportAccess.number(result.getLabPatientId());
                if (source == Source.DOCUMENT ? id != null && documents.contains(id)
                        : access.canRead(loggedInInfo, id, type, patient)) {
                    candidates.add(new Candidate(result, id, patient));
                    counts.merge(source, 1, Integer::sum);
                }
            }
            // A page of hospital reports the user may not see is not the last one.
            if (response.isHospitalReportPageOccupied()) advancing.add(Source.HRM);
            // A short batch may reflect accession collapsing. Only an empty or repeated
            // source page, or a full quota for that source, lets us stop looking.
            if (advancing.stream().allMatch(source -> counts.getOrDefault(source, 0) >= maximum)) break;
        }
        List<InboxTo1> responseItems = candidates.stream()
                .sorted(Comparator.comparing(Candidate::report))
                .limit(maximum)
                .map(item -> toInboxItem(item.report(), item.id(), item.patient()))
                .toList();

        InboxResponse resp = new InboxResponse();
        resp.setContent(responseItems);
        resp.setLimit(maximum);
        resp.setOffset(0);
        resp.setTimestamp(new Date());
        resp.setTotal(getMyUnacknowlegedReportsCount());

        return resp;
    }

    @GetMapping("/mine/count")
    public int getMyUnacknowlegedReportsCount() {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        access.requireInbox(loggedInInfo);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        // Hospital reports have routes of their own; a lab route of that type is a leftover the inbox does not list.
        return access.countVisible(loggedInInfo, providerLabRoutingDao.findByProviderNo(providerNo, "N").stream()
                        .filter(route -> !LabResultData.HRM.equals(route.getLabType())).toList())
                + inboxManager.countUnsignedHospitalReports(loggedInInfo);
    }

    private static InboxTo1 toInboxItem(LabResultData result, Integer id, Integer patient) {
        InboxTo1 inboxItem = new InboxTo1();
        // A document's discipline is its type, shown in full (#5685); a lab's is its display string.
        String discipline = result.isDocument() ? Objects.toString(result.getDiscipline(), "") : result.getDisciplineDisplayString();
        String status = ((result.isReportCancelled()) ? "Cancelled" : result.isFinal() ? "Final" : "Partial");

        inboxItem.setId(id);
        inboxItem.setDemographicName(result.getPatientName());
        inboxItem.setDemographicNo(patient);
        inboxItem.setDiscipline(discipline);
        inboxItem.setDateReceived(result.getDateTime() + (result.isDocument() ? " / " + result.lastUpdateDate : ""));
        inboxItem.setPriority(result.getPriority());
        inboxItem.setStatus(status);
        // Part of the published inbox item: clients match a result to its patient by health card number.
        inboxItem.setHin(result.getHealthNumber());

        return inboxItem;
    }
}
