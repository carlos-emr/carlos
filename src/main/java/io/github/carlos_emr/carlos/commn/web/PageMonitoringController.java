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
package io.github.carlos_emr.carlos.commn.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.util.DateUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import io.github.carlos_emr.carlos.commn.dao.PageMonitorDao;
import io.github.carlos_emr.carlos.commn.model.PageMonitor;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Slot-lock and viewer-count endpoint ({@code /PageMonitoringService}) used by
 * {@code addappointment.jsp} when {@code appointment_locking_timeout} is above 0.
 *
 * <p>Every user who can open Add Appointment calls this on each lock refresh, so it is gated by the
 * same {@code _appointment w} right as that page ({@code ViewAppointmentWriteController}) and not by
 * {@code _admin}, which only the administrator role holds (issue #4917). Requiring {@code _admin}
 * made every refresh from a booker fail with a 403, which left the viewer notice at "N/A", let a
 * second booker take the same slot, and left the patient Search button disabled after a time change.
 */
@PageController
public class PageMonitoringController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final PageMonitorDao pageMonitorDao;

    
    private static final ObjectMapper objectMapper = new ObjectMapper();

    // Struts creates an action per request, so an instance monitor cannot protect the read-then-write
    // lock acquisition from a second request in this application JVM.
    private static final Object PAGE_MONITOR_LOCK = new Object();

    public PageMonitoringController(SecurityInfoManager securityInfoManager, PageMonitorDao pageMonitorDao) {
        this.securityInfoManager = securityInfoManager;
        this.pageMonitorDao = pageMonitorDao;
    }

    /** The only per-viewer fields the Add Appointment lock notice uses. */
    private record MonitorView(boolean locked, boolean self, String providerName) {
    }

    /**
     * Dispatches a slot-lock request: {@code method=update} refreshes or takes the lock and replies with
     * the overlapping viewers as JSON; anything else releases the caller's monitor for the page.
     *
     * @return {@code NONE} after refusing any method other than POST, otherwise the result of the dispatched operation
     * @throws SecurityException when there is no session or the caller lacks {@code _appointment} w
     */
    @RequestMapping(path = "/PageMonitoringService", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws Exception{
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        // Same right as the Add Appointment page that drives this endpoint; see the class Javadoc.
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "w", null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }

        // Both actions mutate PageMonitor rows (update persists, the default path deletes the caller's),
        // and addappointment.jsp only ever POSTs. Refuse every other method before any side effect.
        // HTTP method names are case-sensitive, so an exact match is the correct comparison.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        if ("update".equals(request.getParameter("method"))) {
            return update();
        }
        return cancel();
    }


    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String update() throws IOException {
        String pageName = request.getParameter("page");
        String pageId = request.getParameter("pageId");
        String sessionId = request.getSession().getId();
        String ip = request.getRemoteAddr();

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        String cleanupExisting = request.getParameter("cleanupExisting");
        boolean cleanupPriorPageAccess = false;

        if (cleanupExisting != null) {
            cleanupPriorPageAccess = Boolean.parseBoolean(cleanupExisting);
        }

        String reqLock = request.getParameter("lock");

        List<PageMonitor> otherMonitors = new ArrayList<PageMonitor>();

        synchronized (PAGE_MONITOR_LOCK) {
            //get rid of stale ones
            if (cleanupPriorPageAccess) {
                //they've already opened another appointment window, meaning they already destroyed the last one
                //and should therefore also destroy any lock/views on previous instances of the page
                pageMonitorDao.removePageNameKeepPageIdForProvider(pageName, pageId, providerNo);
            }

            pageMonitorDao.updatePage(pageName, pageId);

            //see what's left
            boolean locked = false;
            PageMonitor monitorToUpdate = null;

            List<PageMonitor> existing = null;

            if (pageName.equals("addappointment")) {
                List<PageMonitor> existingParsed = pageMonitorDao.findByPageName(pageName);
                try {
                    existing = findByPageName(existingParsed, pageId, request.getLocale());
                } catch (java.text.ParseException e) {
                    MiscUtils.getLogger().error("Invalid dates", e);
                }
            } else {
                existing = pageMonitorDao.findByPage(pageName, pageId);
            }

            if (existing != null && existing.size() > 0) {
                for (PageMonitor pm : existing) {

                    if (!request.getSession().getId().equals(pm.getSession()) && pm.isLocked()) {
                        locked = true;
                    }

                    if (request.getSession().getId().equals(pm.getSession())) {
                        monitorToUpdate = pm;
                        pm.setSelf(true);
                        otherMonitors.add(pm);
                    } else {
                        otherMonitors.add(pm);
                    }
                }
            }
            String timeoutStr = request.getParameter("timeout");
            int timeout = 60;
            if (timeoutStr != null) {
                try {
                    timeout = Integer.parseInt(timeoutStr);
                } catch (NumberFormatException e) {
                }
            }

            boolean toLock = false;

            if (reqLock != null && reqLock.equals("true") && !locked) {
                toLock = true;
            }

            //if existing is null, likely an invalid date was passed, and we shouldn't be updating.
            if (existing != null) {
                if (monitorToUpdate == null) {
                    PageMonitor pm = new PageMonitor();
                    pm.setPageName(pageName);
                    pm.setPageId(pageId);
                    pm.setSession(sessionId);
                    pm.setRemoteAddr(ip);
                    if (reqLock != null)
                        pm.setLocked(toLock);
                    pm.setTimeout(timeout);
                    pm.setUpdateDate(new Date());
                    pm.setProviderNo(providerNo);
                    pm.setProviderName(loggedInInfo.getLoggedInProvider().getFormattedName());
                    pageMonitorDao.persist(pm);
                } else {
                    monitorToUpdate.setTimeout(timeout);
                    monitorToUpdate.setUpdateDate(new Date());
                    monitorToUpdate.setLocked(toLock);
                    pageMonitorDao.merge(monitorToUpdate);
                }
            }

        } //end of synchronized block

        // Every booker now reaches this endpoint, so reply with only what addappointment.jsp renders.
        // Serializing PageMonitor itself would hand each caller the other viewers' HTTP session ids
        // (a bearer credential), remote addresses and provider numbers.
        List<MonitorView> views = new ArrayList<MonitorView>();
        for (PageMonitor pm : otherMonitors) {
            views.add(new MonitorView(pm.isLocked(), pm.isSelf(), pm.getProviderName()));
        }
        ArrayNode jsonArray = objectMapper.valueToTree(views);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().print(jsonArray);
        // The JSON is the whole answer: NONE stops Struts from forwarding to a result after it.
        return NONE;
    }

    public String cancel() {
        String pageName = request.getParameter("page");
        String pageId = request.getParameter("pageId");

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        //User hit cancel, so they actively want to release their (potential) lock on the page
        pageMonitorDao.cancelPageIdForProvider(pageName, pageId, providerNo);

        // The page ignores the answer to its cancel request: NONE ends it with no result.
        return NONE;
    }

    private List<PageMonitor> findByPageName(List<PageMonitor> existingParsed, String pageId, Locale locale) throws ParseException {

        List<PageMonitor> existing = new ArrayList<PageMonitor>();

        String[] pageIdElements = pageId.split("\\|");
        String apptProviderNo = pageIdElements[0];
        String apptDate = pageIdElements[1];
        String startTime = pageIdElements[2];
        String endTime = pageIdElements[3];

        if (existingParsed.size() > 0) {
            for (PageMonitor pm : existingParsed) {

                String[] existingPageIdElements = pm.getPageId().split("\\|");
                String existingApptProviderNo = existingPageIdElements[0];

                if (apptProviderNo.equals(existingApptProviderNo)) {

                    String existingApptDate = existingPageIdElements[1];
                    String existingStartTime = existingPageIdElements[2];
                    String existingEndTime = existingPageIdElements[3];

                    Date startDT = null;
                    Date existingStartDT = null;
                    Date endDT = null;
                    Date existingEndDT = null;

                    startDT = DateUtils.parseDateTime(apptDate + " " + startTime + ":00", locale);
                    existingStartDT = DateUtils.parseDateTime(existingApptDate + " " + existingStartTime + ":00", locale);
                    endDT = DateUtils.parseDateTime(apptDate + " " + endTime + ":00", locale);
                    existingEndDT = DateUtils.parseDateTime(existingApptDate + " " + existingEndTime + ":00", locale);

                    if (startDT.before(existingEndDT) && existingStartDT.before(endDT)) {
                        //overlapping date ranges
                        existing.add(pm);
                    }
                }
            }
        }

        return existing;
    }
}
