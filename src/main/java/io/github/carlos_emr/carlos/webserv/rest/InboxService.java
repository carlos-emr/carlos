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
package io.github.carlos_emr.carlos.webserv.rest;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.inbox.InboxManagerQuery;
import io.github.carlos_emr.carlos.inbox.InboxManagerResponse;
import io.github.carlos_emr.carlos.managers.InboxManager;
import io.github.carlos_emr.carlos.lab.service.InboxReportAccessService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.InboxResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.InboxTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;

@Path("/inbox")
@Component("inboxService")
@Consumes(MediaType.APPLICATION_JSON)
public class InboxService extends AbstractServiceImpl {

    @Autowired
    private InboxManager inboxManager;

    @Autowired
    private InboxReportAccessService access;

    /**
     * Lists the logged-in provider's new (unacknowledged) inbox items: up to 20 readable labs
     * and documents, mixed, as the Inbox's "all" view selects them.
     *
     * <p>Each item's {@code discipline} is a document's type, in full, or a lab's discipline
     * display string; it is empty for a document saved without a type (#5685). The response's
     * {@code total} counts every new item routed to the provider, not just this page.</p>
     *
     * @param limit requested page size, with a default and maximum of 20
     * @return the page of items with the provider's total count of new items
     */
    @GET
    @Path("/mine")
    @Produces("application/json")
    public InboxResponse getMyUnacknowlegedReports(@QueryParam("limit") int limit) {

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
        List<InboxTo1> responseItems = new ArrayList<>();
        var seen = new java.util.HashSet<String>();
        // InboxManager uses one-based page numbers after the initial page (0 and 1 both mean first).
        for (int page = 0; responseItems.size() < maximum; page++) {
            query.setPage(page == 0 ? 0 : page + 1);
            InboxManagerResponse response = inboxManager.getInboxResults(loggedInInfo, query);
            List<LabResultData> labDocs = response.getLabdocs();
            int seenBefore = seen.size();
            for (LabResultData result : labDocs) {
                Integer id = io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess.number(result.getSegmentID());
                Integer patient = io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess.number(result.getLabPatientId());
                String type = result.isDocument() ? LabResultData.DOCUMENT : result.getLabType();
                if (!seen.add(type + ":" + id) || !access.canRead(loggedInInfo, id, type, patient)) continue;
                responseItems.add(toInboxItem(result, id, patient));
                if (responseItems.size() == maximum) break;
            }
            // Accessions are collapsed after the DAO's limit. A short page can still have a successor.
            // An empty or repeated page gives us no new report IDs and ends the search.
            if (seen.size() == seenBefore) break;
        }

        InboxResponse resp = new InboxResponse();
        resp.setContent(responseItems);
        resp.setLimit(maximum);
        resp.setOffset(0);
        resp.setTimestamp(new Date());
        resp.setTotal(getMyUnacknowlegedReportsCount());

        return resp;
    }

    @GET
    @Path("/mine/count")
    public int getMyUnacknowlegedReportsCount() {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        access.requireInbox(loggedInInfo);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        ProviderLabRoutingDao dao = SpringUtils.getBean(ProviderLabRoutingDao.class);
        return access.countVisible(loggedInInfo, dao.findByProviderNo(providerNo, "N"));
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
