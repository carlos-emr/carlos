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

package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.chartspace.ChartViewRoute;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.service.MessageEncounterService.MissingMessageException;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

import java.util.Date;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Opens a patient's chart ({@code /encounter/IncomingEncounter}) and remembers that chart's entry metadata (provider,
 * appointment, reason, encounter type) for this login.
 *
 * <p>The request names its own patient ({@code demographicNo}) and, optionally, an appointment of that patient
 * ({@code appointmentNo}; {@code 0} or absent for none). The appointment is checked against its row before any chart is
 * loaded or remembered: one that does not exist, is deleted or is booked for another patient is refused (400), because
 * the later notes, forms and eForms of the chart are linked to the remembered appointment (issue #4676).</p>
 *
 * <p>Values that the program itself writes into its links (providers, the appointment, the lengths) are refused if they
 * are wrong. Descriptive values that come from records (reason, encounter type, dates) are left out if they are not in
 * their format, so that the chart still opens.</p>
 */
@Controller
public class EctIncomingEncounterController {

    private static final Logger LOG = MiscUtils.getLogger();

    private static final int MAX_TEXT_LENGTH = 255;
    private static final int MAX_USER_NAME_LENGTH = 100;
    private static final Pattern PROVIDER = Pattern.compile("[a-zA-Z0-9]{1,6}");
    private static final Pattern APPOINTMENT = Pattern.compile("\\d{1,9}");
    private static final Pattern REASON_CODE = Pattern.compile("[a-zA-Z0-9]{1,20}");
    private static final Pattern ENCOUNTER_TYPE = Pattern.compile("[a-zA-Z0-9_ ]{1,50}");
    private static final Pattern STATUS = Pattern.compile("[a-zA-Z]{1,2}");
    private static final Pattern DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
    private static final Pattern TIME = Pattern.compile("[0-9]{1,2}:[0-9]{2}(:[0-9]{2})?");
    /** Any character except the ASCII control characters: reasons and names are English or French. */
    private static final Pattern TEXT = Pattern.compile("[^\\p{Cntrl}]*");
    private static final Set<String> SOURCES = Set.of("encounter", "messenger");
    private static final String[] BOUNDED = {"reason", "reasonCode", "encType", "userName", "appointmentDate",
        "startTime", "status", "date", "source"};

    private final CaseManagementManager caseManagementManager;
    private final SecurityInfoManager securityInfoManager;
    private final OscarAppointmentDao appointmentDao;
    private final EchartDisplayPreferenceResolver displayPreferences;

    public EctIncomingEncounterController(CaseManagementManager caseManagementManager,
            SecurityInfoManager securityInfoManager, OscarAppointmentDao appointmentDao,
            EchartDisplayPreferenceResolver displayPreferences) {
        this.caseManagementManager = caseManagementManager;
        this.securityInfoManager = securityInfoManager;
        this.appointmentDao = appointmentDao;
        this.displayPreferences = displayPreferences;
    }

    @GetMapping("/encounter/IncomingEncounter")
    @RequiresPrivilege("_demographic")
    public String open(HttpServletRequest request, LoggedInInfo user) {
        String patient;
        String messageId;
        try {
            patient = EncounterPatientContext.requireDemographicNo(request);
        } catch (IllegalArgumentException _) {
            throw refused("the patient is missing, unreadable or named twice");
        }
        if (!securityInfoManager.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, patient)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        try {
            messageId = requestedMessageId(request);
        } catch (IllegalArgumentException _) {
            throw refused("the message is unreadable or named twice");
        }
        if (!"true".equals(CarlosProperties.getInstance().getProperty("program_domain.show_echart", "false"))
                && !caseManagementManager.isClientInProgramDomain(user.getLoggedInProviderNo(), patient)) {
            return "casemgmt/domain-error";
        }
        // After every check above, so ChartSpace is only offered for a chart that this provider may open.
        if (opensInChartSpace(request, user, messageId)) {
            return "redirect:" + ChartViewRoute.chartSpaceUrl("", Integer.parseInt(patient), request);
        }
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userrole") == null) {
            return "redirect:/logoutPage";
        }
        if (!securityInfoManager.hasPrivilege(user, "_eChart", SecurityInfoManager.READ, null)) {
            return "redirect:/securityError?type=_eChart";
        }
        EctSessionBean entry = entry(request, user, patient, messageId);
        try {
            entry.setUpEncounterPage(user);
        } catch (MissingMessageException _) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!securityInfoManager.isAllowedAccessToPatientRecord(user, Integer.valueOf(entry.demographicNo))) {
            return "redirect:/acctLocked.html";
        }
        String userNo = (String) session.getAttribute("user");
        if (userNo == null) {
            return "redirect:/logoutPage";
        }
        EncounterPatientContext.rememberEncounter(request, entry);
        return forwardToModernChart(request, session, userNo, entry);
    }

    /**
     * Completes the retired {@code Index2.jsp} entry boundary in Java so no redirect can fall
     * through to rendered markup (DEF-260), preserving audit logging, program context selection,
     * and URL encoding for the redirect to {@code /casemgmt/ViewForward}.
     */
    private String forwardToModernChart(HttpServletRequest request, HttpSession session, String userNo,
            EctSessionBean entry) {
        String patient = entry.demographicNo;
        LogAction.addLog(userNo, LogConst.READ, LogConst.CON_ECHART, patient, request.getRemoteAddr(), patient);
        session.setAttribute("newCaseManagement", "true");
        // Both chart variants choose their own program before redirecting. An ordinary
        // day-sheet entry must not capture a program selected in an unrelated PMM window.
        try {
            ChartProgramContext.initialize(request, new EctProgram(session), userNo, entry.providerNo);
        } catch (SecurityException _) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Unavailable chart program selection");
        }
        session.setAttribute("casemgmt_oscar_baseurl", request.getContextPath());
        LocalAddress target = LocalAddress.of("/casemgmt/ViewForward")
                .with("action", "view")
                .with("demographicNo", entry.demographicNo)
                .with("chartContext", ChartProgramContext.token(request))
                .with("providerNo", entry.providerNo)
                .with("providerName", entry.userName)
                .with("appointmentNo", entry.appointmentNo)
                .with("reason", entry.reason)
                .withOptional("msgId", entry.oscarMsgID)
                .with("reasonCode", entry.reasonCode)
                .with("appointmentDate", entry.appointmentDate)
                .with("start_time", entry.startTime)
                .with("apptProvider", entry.curProviderNo)
                .with("providerview", entry.curProviderNo);
        String noteId = request.getParameter("noteId");
        if (noteId != null) {
            target.with("noteId", noteId);
        }
        // ChartSpace's notes frame (#4349): keep asking for the notes-only page.
        if (ChartViewRoute.notesOnlyRequested(request)) {
            target.with("chartspaceNotes", "true");
        }
        String noteBody = request.getParameter("noteBody");
        if (noteBody != null) {
            target.with("noteBody", noteBody);
        }
        return "redirect:" + target;
    }

    /**
     * Whether this chart opens in ChartSpace (#4349) instead of the legacy eChart: the provider chose it in
     * Preferences &gt; eChart. An encounter opened from a message has a setup of its own (its message, no bill), and
     * {@code chartView=legacy}, ChartSpace's link back, always opens the legacy eChart.
     */
    private boolean opensInChartSpace(HttpServletRequest request, LoggedInInfo user, String messageId) {
        return !ChartViewRoute.legacyRequested(request)
                && messageId == null
                && !SOURCES.contains(Objects.toString(request.getParameter("source"), ""))
                && displayPreferences.resolve(user.getLoggedInProviderNo()).openInChartSpace();
    }

    /** What the request says about this encounter. Nothing is loaded or remembered before all of it is checked. */
    private EctSessionBean entry(HttpServletRequest request, LoggedInInfo user, String patient, String messageId) {
        EctSessionBean entry = new EctSessionBean();
        entry.demographicNo = patient;
        entry.oscarMsgID = messageId;
        entry.check = "myCheck";
        entry.currentDate = UtilDateUtilities.StringToDate(request.getParameter("curDate"));
        if (entry.currentDate == null) {
            entry.currentDate = new Date();
        }
        entry.providerNo = provider(request, "providerNo", user);
        entry.curProviderNo = provider(request, "curProviderNo", user);
        entry.appointmentNo = appointment(request.getParameter("appointmentNo"), patient);
        for (String name : BOUNDED) {
            String value = request.getParameter(name);
            if (value != null && value.length() > MAX_TEXT_LENGTH) {
                throw refused("a value is too long: " + name);
            }
        }
        entry.reason = matching(request, "reason", TEXT);
        entry.reasonCode = matching(request, "reasonCode", REASON_CODE);
        entry.encType = matching(request, "encType", ENCOUNTER_TYPE);
        entry.appointmentDate = matching(request, "appointmentDate", DATE);
        entry.startTime = matching(request, "startTime", TIME);
        entry.status = matching(request, "status", STATUS);
        entry.date = matching(request, "date", DATE);
        String source = request.getParameter("source");
        entry.source = source != null && SOURCES.contains(source) ? source : null;
        String userName = matching(request, "userName", TEXT);
        if (userName == null || userName.length() > MAX_USER_NAME_LENGTH) {
            HttpSession session = request.getSession();
            userName = session.getAttribute("userfirstname") + " " + session.getAttribute("userlastname");
        }
        entry.userName = userName;
        return entry;
    }

    /** The provider that the request names, or the user. */
    private static String provider(HttpServletRequest request, String name, LoggedInInfo user) {
        String provider = request.getParameter(name);
        if (provider == null || provider.isEmpty()) {
            return user.getLoggedInProviderNo();
        }
        if (!PROVIDER.matcher(provider).matches()) {
            throw refused("a provider number is unreadable: " + name);
        }
        return provider;
    }

    /** The patient's own appointment, {@code "0"} if the request says that there is none, or null if it says nothing. */
    private String appointment(String appointmentNo, String patient) {
        if (appointmentNo == null || appointmentNo.isEmpty() || "null".equals(appointmentNo)) {
            return null;
        }
        if (!APPOINTMENT.matcher(appointmentNo).matches()) {
            throw refused("the appointment number is unreadable");
        }
        int id = Integer.parseInt(appointmentNo);
        if (id == 0) {
            return "0";
        }
        Appointment appointment = appointmentDao.find(id);
        if (!EncounterPatientContext.isAvailableVisit(appointment, patient)) {
            throw refused("the appointment is not this patient's");
        }
        return Integer.toString(appointment.getId());
    }

    /** The value if it is in its format, or null. */
    private static String matching(HttpServletRequest request, String name, Pattern format) {
        String value = request.getParameter(name);
        return value != null && format.matcher(value).matches() ? value : null;
    }

    private static ResponseStatusException refused(String why) {
        LOG.warn("Refused encounter entry: {}", why);
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    /** Validates every handoff value before any clinical loader sees a selected message. */
    static String requestedMessageId(HttpServletRequest request) {
        String[] values = request.getParameterValues("msgId");
        if (values == null) return null;
        if (values.length == 0) throw new IllegalArgumentException("Missing message ID");
        String selected = null;
        boolean blank = false;
        for (String value : values) {
            if (value == null || value.isBlank()) {
                if (selected != null) throw new IllegalArgumentException("Conflicting message IDs");
                blank = true;
                continue;
            }
            if (blank || !value.matches("[0-9]{1,10}")) throw new IllegalArgumentException("Invalid message ID");
            int id = Integer.parseInt(value);
            if (id <= 0) throw new IllegalArgumentException("Invalid message ID");
            String canonical = Integer.toString(id);
            if (selected != null && !selected.equals(canonical)) throw new IllegalArgumentException("Conflicting message IDs");
            selected = canonical;
        }
        return selected;
    }
}
