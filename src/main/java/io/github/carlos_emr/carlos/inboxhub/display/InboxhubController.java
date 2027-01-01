/*
 *Copyright (c) 2023. Magenta Health Inc. All Rights Reserved.
 *
 *This software is published under the GPL GNU General Public License.
 *
 *This program is free software; you can redistribute it and/or
 *modify it under the terms of the GNU General Public License
 *as published by the Free Software Foundation; either version 3
 *of the License, or (at your option) any later version.
 *This program is distributed in the hope that it will be useful,
 *but WITHOUT ANY WARRANTY; without even the implied warranty of
 *MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 *GNU General Public License for more details.
 *
 *You should have received a copy of the GNU General Public License
 *along with this program; if not, write to the Free Software
 *Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA
 */
package io.github.carlos_emr.carlos.inboxhub.display;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxViewModelAssembler;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxResultsLoader;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxResultsLoader.InboxCounts;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxResultsLoader.InboxPage;
import io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmPageNoticeLoader;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The inbox: the page with its search, and the parts that its script loads into it.
 *
 * <p>All of them take the same search. A list or a preview comes in pages; the patients beside it
 * have pages of their own.</p>
 *
 * @since 2026-01-24
 */
@Controller
@RequiresPrivilege("_appointment.doctorLink")
public class InboxhubController {
    private static final int PATIENTS_PER_PAGE = 25;

    private final InboxResultsLoader inbox;
    private final SecurityInfoManager rights;
    private final InboxViewModelAssembler viewModelAssembler;
    private final ObjectProvider<HrmAlertEventDao> hrmAlerts;
    private final ObjectProvider<HrmSftpConfigDao> hrmSettings;

    public InboxhubController(InboxResultsLoader inbox, SecurityInfoManager rights,
            InboxViewModelAssembler viewModelAssembler,
            ObjectProvider<HrmAlertEventDao> hrmAlerts,
            ObjectProvider<HrmSftpConfigDao> hrmSettings) {
        this.inbox = inbox;
        this.rights = rights;
        this.viewModelAssembler = viewModelAssembler;
        this.hrmAlerts = hrmAlerts;
        this.hrmSettings = hrmSettings;
    }

    /**
     * Shows the page. Links that are stored outside CARLOS add {@code method=displayInboxForm}, which changes nothing.
     *
     * @param unclaimed 1 for new reports that no provider has, whatever the search says
     */
    @GetOrPostMapping(value = "/web/inboxhub/Inboxhub",
            params = {"method!=displayInboxList", "method!=displayInboxView", "method!=displayInboxPatients"})
    public String show(@ModelAttribute InboxhubSearchForm form, @RequestParam(required = false) String unclaimed,
                       LoggedInInfo user, HttpServletRequest request, Model model) {
        InboxhubQuery query = "1".equals(unclaimed) ? InboxhubQuery.unclaimed() : form.toQuery();
        inbox.complete(user, query, null, null);
        CategoryData categories = inbox.loadTotals(user, query);
        InboxCounts counts = inbox.countsOf(query, categories);
        model.addAttribute("query", query);
        model.addAttribute("categoryData", categories);
        model.addAttribute("totalDocsCount", counts.documents());
        model.addAttribute("totalLabsCount", counts.labs());
        model.addAttribute("totalHRMCount", counts.hospitalReports());
        model.addAttribute("totalResultsCount", counts.total());
        model.addAttribute("currentUser", user.getLoggedInProviderNo());
        model.addAttribute("legacyDocumentUpload",
                CarlosProperties.getInstance().getBooleanProperty("legacy_document_upload_enabled", "true"));
        addRegionFlags(model);
        HrmPageNoticeLoader notices = new HrmPageNoticeLoader(
                rights, hrmAlerts.getIfAvailable(), hrmSettings.getIfAvailable());
        notices.loadOpenAlerts(request, user);
        notices.loadFetchLink(request, user);
        return "web/inboxhub/Inboxhub";
    }

    /**
     * Shows the patients that have results. The page is cut only after the reports that the user may
     * not see are gone and all kinds of report are joined: a limit on one kind could leave out
     * patients, or split their counts between two pages.
     */
    @GetOrPostMapping("/web/inboxhub/InboxhubPatients")
    public String showPatients(@ModelAttribute InboxhubSearchForm form, @RequestParam(defaultValue = "1") int patientPage,
                               LoggedInInfo user, Model model) {
        InboxhubQuery query = form.toQuery();
        inbox.complete(user, query, null, null);
        boolean withoutPatients = query.getUnmatched();
        CategoryData categories = withoutPatients ? inbox.loadTotals(user, query) : inbox.loadPatients(user, query);
        int page = Math.max(1, patientPage);
        List<PatientInfo> found = withoutPatients ? List.of() : categories.getPatientList().stream()
                .filter(patient -> hasResults(query, patient))
                .skip((page - 1L) * PATIENTS_PER_PAGE)
                .limit(PATIENTS_PER_PAGE + 1L)
                .toList();
        model.addAttribute("query", query);
        model.addAttribute("categoryData", categories);
        model.addAttribute("patientPage", page);
        model.addAttribute("morePatients", found.size() > PATIENTS_PER_PAGE);
        model.addAttribute("patientRows", found.subList(0, Math.min(found.size(), PATIENTS_PER_PAGE)));
        addRegionFlags(model);
        return "web/inboxhub/InboxhubPatients";
    }

    /** Hospital reports are counted among the documents of a patient. */
    private static boolean hasResults(InboxhubQuery query, PatientInfo patient) {
        return !query.getDoc() && !query.getLab() && !query.getHrm()
                || query.getDoc() && patient.getDocCount() > patient.getHrmCount()
                || query.getLab() && patient.getLabCount() > 0
                || query.getHrm() && patient.getHrmCount() > 0;
    }

    /** Shows one page of the list, with a mark at what the user has not read. */
    @GetOrPostMapping("/web/inboxhub/InboxhubList")
    public String showList(@ModelAttribute InboxhubSearchForm form, @ModelAttribute InboxhubPageForm part,
                           LoggedInInfo user, HttpServletRequest request, Model model) {
        InboxhubQuery query = form.toQuery();
        // The search on the page stays when its status is changed in the toolbar, so its totals come with
        // the first page of the list, before the choice of one patient narrows the search.
        if (part.page() == 1 && Boolean.TRUE.equals(part.refreshTotals())) {
            inbox.complete(user, query, null, null);
            InboxCounts counts = inbox.countsOf(query, inbox.loadTotals(user, query));
            model.addAttribute("inboxListTotals", counts.documents() + "," + counts.labs() + ","
                    + counts.hospitalReports() + "," + counts.total());
        }
        List<LabResultData> results = loadResults(query, part, user, request, model);
        viewModelAssembler.preloadListFlags(results);
        model.addAttribute("unreadMarkers", viewModelAssembler.unreadMarkers(results, user.getLoggedInProviderNo()));
        model.addAttribute("currentUser", user.getLoggedInProviderNo());
        addRegionFlags(model);
        return "web/inboxhub/InboxhubListMode";
    }

    private static void addRegionFlags(Model model) {
        model.addAttribute("bcBillingRegion", CarlosProperties.getInstance().isBritishColumbiaBillingRegion());
    }

    /** Shows one page of the preview: the reports themselves, one below the other. */
    @GetOrPostMapping("/web/inboxhub/InboxhubView")
    public String showPreview(@ModelAttribute InboxhubSearchForm form, @ModelAttribute InboxhubPageForm part,
                              LoggedInInfo user, HttpServletRequest request, Model model) {
        loadResults(form.toQuery(), part, user, request, model);
        return "web/inboxhub/InboxhubViewMode";
    }

    private List<LabResultData> loadResults(InboxhubQuery query, InboxhubPageForm part, LoggedInInfo user,
                                            HttpServletRequest request, Model model) {
        query.setPage(part.page());
        query.setPageSize(part.pageSize());
        inbox.complete(user, query, part.demographicFilter(), part.typeFilter());
        InboxPage page = inbox.loadPage(user, query);
        model.addAttribute("query", query);
        model.addAttribute("page", part.page());
        model.addAttribute("labDocs", page.results());
        model.addAttribute("labLinks", inbox.linksOf(page.results(), query, request.getContextPath(),
                user.getLoggedInProviderNo()));
        model.addAttribute("inboxDocumentsIncomplete", page.incomplete());
        model.addAttribute("hasMoreData", page.mayHaveMore());
        return page.results();
    }
}
