/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral.web;

import org.springframework.beans.factory.annotation.Autowired;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@code GET /ereferral/viewWorkqueue}: read-only clinician eReferral and eConsult workqueue
 * displaying outbound/inbound requests and Task statuses ({@code _con r}).
 *
 * <p>Lists every open referral of the patients the clinician may open, the last changed first, a
 * page at a time. {@code includeClosed=true} adds the completed referrals and the tombstones of
 * revoked ones after the open ones.</p>
 *
 * @since 2026-12-21
 */
@PageController
public class ViewEReferralWorkqueueController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final int PAGE_SIZE = 50;

    /** The place of the last row of a page: its section, its last change and its id. */
    private static final Pattern POSITION =
            Pattern.compile("(open|closed)_([0-9T:.-]{16,29})_([1-9][0-9]{0,17})");

    private transient CaseManagementManager caseManagementManager;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralRequestDao requestDao;
    private final transient EReferralCommunicationDao communicationDao;
    private final transient DemographicDao demographicDao;

    @FormField
    private String demographicNo;
    @FormField
    private boolean includeClosed;
    @FormField
    private String after;

    public ViewEReferralWorkqueueController() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(SmartFeatureAvailability.class),
                SpringUtils.getBean(EReferralRequestDao.class),
                SpringUtils.getBean(EReferralCommunicationDao.class),
                SpringUtils.getBean(DemographicDao.class));
        this.caseManagementManager = resolveOptionalBean(CaseManagementManager.class);
    }

    public ViewEReferralWorkqueueController(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            EReferralRequestDao requestDao,
            EReferralCommunicationDao communicationDao,
            DemographicDao demographicDao) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.communicationDao = Objects.requireNonNull(communicationDao, "communicationDao");
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }

    public boolean isIncludeClosed() {
        return includeClosed;
    }

    public void setIncludeClosed(boolean includeClosed) {
        this.includeClosed = includeClosed;
    }

    public String getAfter() {
        return after;
    }

    public void setAfter(String after) {
        this.after = after;
    }

    @RequestMapping(path = "/ereferral/viewWorkqueue", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/integration/ereferral/workqueue.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        boolean hasGlobalRead = securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.CON, SecurityInfoManager.READ, null)
                || securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL, SecurityInfoManager.READ, null);
        if (!hasGlobalRead) {
            EReferralAccessAudit.noRight(loggedInInfo, null, EReferralAccessAudit.WORKQUEUE, "_con/_ereferral");
            throw new SecurityException("missing required sec object (_con/_ereferral)");
        }
        if (!availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        Position start = null;
        if (after != null && !after.isBlank()) {
            start = Position.parse(after);
            if (start == null || (start.closed() && !includeClosed)) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        }

        int demoId = -1;
        if (demographicNo != null && !demographicNo.isBlank()) {
            demoId = parsePositiveInt(demographicNo);
            if (demoId <= 0) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            if (!SmartPrivileges.hasPatientChartAccess(securityInfoManager, loggedInInfo, demoId)
                    || !SmartPrivileges.isInProgramDomain(caseManagementManager, loggedInInfo.getLoggedInProviderNo(), demoId)) {
                EReferralAccessAudit.chartClosed(loggedInInfo, null, demoId, EReferralAccessAudit.WORKQUEUE);
                throw new SecurityException("missing required sec object (_demographic)");
            }
            if (!SmartPrivileges.hasEReferralReadAccess(securityInfoManager, loggedInInfo, demoId)) {
                EReferralAccessAudit.noRight(loggedInInfo, null, EReferralAccessAudit.WORKQUEUE, "_con");
                throw new SecurityException("missing required sec object (_con)");
            }
        }

        Page page = readPage(loggedInInfo, demoId > 0 ? demoId : null, start);

        request.setAttribute("ereferralLocale", LocaleUtils.resolveBundleLocale(request));
        request.setAttribute("ereferralRequests", page.rows());
        request.setAttribute("ereferralNeedsToBeSeenIds", communicationDao.findNeedsToBeSeen(
                page.rows().stream().filter(row -> !row.isRevoked()).map(EReferralRequest::getId).toList()));
        request.setAttribute("ereferralPatients", patientsOf(page.rows()));
        request.setAttribute("ereferralDemographicNo", demoId > 0 ? demoId : null);
        request.setAttribute("ereferralIncludeClosed", includeClosed);
        request.setAttribute("ereferralContinued", start != null);
        request.setAttribute("ereferralNextAfter", page.next() != null ? page.next().toString() : null);
        request.setAttribute("ereferralCanWrite", Boolean.valueOf(securityInfoManager.hasPrivilege(
                loggedInInfo, SmartPrivileges.CON, SecurityInfoManager.WRITE, demoId > 0 ? String.valueOf(demoId) : null)
                || securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL,
                        SecurityInfoManager.WRITE, demoId > 0 ? String.valueOf(demoId) : null)));
        EReferralAccessAudit.listed(loggedInInfo, demoId > 0 ? demoId : null, page.rows());
        return SUCCESS;
    }

    /** Maximum batches scanned per workqueue request so heavily restricted clinics cannot exhaust CPU/DB. */
    static final int MAX_SCAN_BATCHES = 20;

    /**
     * Reads on until the page is full of rows the clinician may see and one more shows that
     * another page follows, bounded by {@link #MAX_SCAN_BATCHES} batches per request. Access is
     * decided per patient in code, so a limit in the query alone would leave rows out unnoticed.
     */
    private Page readPage(LoggedInInfo loggedInInfo, Integer patient, Position start) {
        List<EReferralRequest> rows = new ArrayList<>();
        Position last = null;
        Position read = start;
        boolean closed = start != null && start.closed();
        Position lastScanned = null;
        for (int batches = 0; batches < MAX_SCAN_BATCHES; batches++) {
            List<EReferralRequest> batch = requestDao.findForWorkqueue(patient, closed,
                    read != null ? read.changed() : null, read != null ? read.id() : null, PAGE_SIZE + 1);
            if (!batch.isEmpty()) {
                lastScanned = Position.of(batch.getLast(), closed);
            }
            for (EReferralRequest row : readable(loggedInInfo, batch)) {
                if (rows.size() == PAGE_SIZE) {
                    return new Page(rows, last);
                }
                rows.add(row);
                last = Position.of(row, closed);
            }
            if (batch.size() > PAGE_SIZE) {
                read = Position.of(batch.getLast(), closed);
            } else if (includeClosed && !closed) {
                closed = true;
                read = null;
            } else {
                return new Page(rows, null);
            }
        }
        return new Page(rows, read != null ? read : (last != null ? last : lastScanned));
    }

    /** The rows whose patient's chart and consultations the clinician may open, from one read of the privileges. */
    private List<EReferralRequest> readable(LoggedInInfo loggedInInfo, List<EReferralRequest> batch) {
        List<EReferralRequest> rows = batch.stream()
                .filter(row -> row.getDemographicNo() != null && row.getDemographicNo() > 0)
                .toList();
        List<String> objects = new ArrayList<>();
        objects.add(SmartPrivileges.DEMOGRAPHIC);
        objects.add(SmartPrivileges.CON);
        objects.add(SmartPrivileges.EREFERRAL);
        for (EReferralRequest row : rows) {
            objects.add(SmartPrivileges.DEMOGRAPHIC + "$" + row.getDemographicNo());
            objects.add("_con$" + row.getDemographicNo());
            objects.add("_ereferral$" + row.getDemographicNo());
            objects.add("_eChart$" + row.getDemographicNo());
        }
        SecurityInfoManager.PrivilegeSnapshot access =
                securityInfoManager.readOnlySnapshot(loggedInInfo, objects);
        // A failed read is thrown: leaving the rows out would look like there are no referrals.
        return rows.stream()
                .filter(row -> access.hasPrivilegeOrThrow(SmartPrivileges.DEMOGRAPHIC,
                                SecurityInfoManager.READ, String.valueOf(row.getDemographicNo()))
                        && (access.hasPrivilegeOrThrow(SmartPrivileges.CON,
                                SecurityInfoManager.READ, String.valueOf(row.getDemographicNo()))
                            || access.hasPrivilegeOrThrow(SmartPrivileges.EREFERRAL,
                                SecurityInfoManager.READ, String.valueOf(row.getDemographicNo())))
                        && SmartPrivileges.isInProgramDomain(caseManagementManager,
                                loggedInInfo.getLoggedInProviderNo(), row.getDemographicNo())
                        && access.isAllowedAccessToPatientRecord(row.getDemographicNo()))
                .toList();
    }

    /** The patients of the rows to show, all of them already found readable, by demographic number. */
    private Map<Integer, EReferralPatientDto> patientsOf(List<EReferralRequest> rows) {
        List<Integer> ids = rows.stream().map(EReferralRequest::getDemographicNo).distinct().toList();
        Map<Integer, EReferralPatientDto> patients = new HashMap<>();
        for (Demographic patient : demographicDao.getDemographics(ids)) {
            patients.put(patient.getDemographicNo(), EReferralPatientDto.of(patient));
        }
        return patients;
    }

    private static int parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank() || !raw.trim().matches("^[0-9]{1,10}$")) {
            return -1;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    /** The rows of one page, and where it ended when more follow. */
    private record Page(List<EReferralRequest> rows, Position next) {
    }

    /**
     * The place of a row in the queue. The next page starts after that of the last row shown, so a
     * referral that did not change is never skipped when others change or close in the meantime.
     */
    private record Position(boolean closed, LocalDateTime changed, long id) {

        static Position of(EReferralRequest row, boolean closed) {
            return new Position(closed, row.getLastUpdateDate(), row.getId());
        }

        static Position parse(String text) {
            Matcher matcher = POSITION.matcher(text);
            if (!matcher.matches()) {
                return null;
            }
            try {
                return new Position("closed".equals(matcher.group(1)),
                        LocalDateTime.parse(matcher.group(2)), Long.parseLong(matcher.group(3)));
            } catch (DateTimeParseException malformed) {
                return null;
            }
        }

        @Override
        public String toString() {
            return (closed ? "closed_" : "open_") + changed + "_" + id;
        }
    }

    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }

    private static <T> T resolveOptionalBean(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
