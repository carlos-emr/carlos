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

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Pattern;
import io.github.carlos_emr.carlos.utility.LogSafe;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;


/**
 * Base action class for populating left navbar of encounter
 *
 * @author rjonasz
 */
public class EctDisplayController extends PageSupport {
    private static Logger logger = MiscUtils.getLogger();

    private static final String PANEL_PAGE = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp";
    protected static final String ELLIPSES = "...";
    protected static final int MAX_LEN_TITLE = 48;
    protected static final int CROP_LEN_TITLE = 45;
    protected static final int MAX_LEN_KEY = 12;
    protected static final int CROP_LEN_KEY = 9;

    // CWE-501 trust boundary validation patterns
    private static final Pattern SAFE_STATUS = Pattern.compile("[a-zA-Z]{1,2}");
    private static final Pattern SAFE_DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
    private static final Pattern SAFE_TIME = Pattern.compile("[0-9]{1,2}:[0-9]{2}(:[0-9]{2})?");
    // Any character except ASCII control chars (allows Unicode for bilingual Canadian EMR)
    private static final Pattern SAFE_TEXT = Pattern.compile("[^\\p{Cntrl}]*");
    private static final Set<String> VALID_SOURCES = Set.of("encounter", "messenger");

    /**
     * Parameters the navbar reload URL must not carry. The first three are re-added by the
     * caller on every refresh (see {@code popColumn()} in newEncounterLayout.jsp and
     * encounter.js); the CSRF token has no business in a URL at all.
     */
    private static final Set<String> RELOAD_URL_SUPPRESSED_PARAMS =
            Set.of("reloadURL", "cmd", "numToDisplay", "CSRF-TOKEN");
    private static final Set<String> RELOAD_CONTEXT_PARAMS =
            Set.of("demographicNo", "demographic_no", "appointmentNo", "curProviderNo", "providerNo",
                    // Posted in the body by every refresh as well as carried in the URL (#5250).
                    "chartContext");

    private boolean enabled;
    private LoggedInInfo moduleLogin;
    private String moduleRoleNames;

    protected final SecurityInfoManager securityInfoManager;
    private final OscarAppointmentDao oscarAppointmentDao;

    /**
     * Constructs an {@code EctDisplayController} with an explicit {@link SecurityInfoManager}.
     *
     * @param securityInfoManager SecurityInfoManager used for patient and privilege checks
     */
    public EctDisplayController(SecurityInfoManager securityInfoManager, OscarAppointmentDao oscarAppointmentDao) {
        super();
        this.securityInfoManager = securityInfoManager;
        this.oscarAppointmentDao = oscarAppointmentDao;
    }

    private static final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Loads a navbar module with one login identity for patient authorization and provider context.
     *
     * @return String the outcome, or {@link #NONE} when the response was written directly or stays empty
     * @throws IOException if writing the response fails
     * @throws ServletException if including the navbar view fails
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        String cmd = getCmd();
        request.setAttribute("navbarName", cmd);
        // The page asks for write access to the module's own security object, named after this.
        request.setAttribute("cmd", cmd);

        boolean isJsonRequest = isJsonRequest(request);
        request.setAttribute("isJsonRequest", isJsonRequest);

        // A concurrent logout can invalidate the session after the privilege check. Keep the
        // authorized login for this request instead of dereferencing a second session lookup.
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        EctSessionBean bean;
        try {
            bean = prepareEncounterSessionBean(request, login);
        } catch (IllegalArgumentException invalidPatient) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, invalidPatient.getMessage());
            return NONE;
        }

        String outcome = loadModule(request, response, messages, bean, cmd, isJsonRequest, login);
        if (ERROR.equals(outcome)) {
            logger.error("The chart module {} could not be loaded", LogSafe.sanitize(cmd));
        }
        // Use include() for XHR requests only. The container closes the response at the end of a
        // forward, which truncated AJAX responses at the 8KB buffer boundary on Tomcat 11;
        // include() leaves the stream open. Other requests get the page by a FORWARD dispatch, on
        // which CsrfGuardScriptInjectionFilter runs.
        // RequestNegotiation.isAjax, not an exact header match: CSRFGuard's client script
        // appends its own marker to X-Requested-With, so a jQuery $.ajax call arrives as
        // "XMLHttpRequest, OWASP CSRFGuard Project" and an equals check would take the
        // forward path that truncates the very response this branch exists to protect.
        if (SUCCESS.equals(outcome) && RequestNegotiation.isAjax(request)) {
            request.getRequestDispatcher(PANEL_PAGE).include(request, response);
            return NONE;
        }
        return outcome;
    }

    private boolean isJsonRequest(HttpServletRequest request) {
        return isAsciiTrue(request.getParameter("json"));
    }

    private boolean isAsciiTrue(String value) {
        return value != null
                && value.length() == 4
                && ((value.charAt(0) | 0x20) == 't')
                && ((value.charAt(1) | 0x20) == 'r')
                && ((value.charAt(2) | 0x20) == 'u')
                && ((value.charAt(3) | 0x20) == 'e');
    }

    private EctSessionBean prepareEncounterSessionBean(HttpServletRequest request, LoggedInInfo login) {
        String demographicNo = EncounterPatientContext.requireDemographicNo(request);
        ensureChartReadPrivilege(demographicNo, login);
        return rebuildEncounterSessionBean(request, demographicNo, login);
    }

    private void ensureChartReadPrivilege(String demographicNo, LoggedInInfo login) {
        PatientRecordAccess.require(securityInfoManager, login, demographicNo, "_eChart", "r");
    }

    /** Builds request-only chart context, dropping appointments belonging to another patient. */
    private EctSessionBean rebuildEncounterSessionBean(HttpServletRequest request,
            String demographicNo, LoggedInInfo login) {
        EctSessionBean bean = new EctSessionBean();
        bean.currentDate = resolveCurrentDate(request);
        bean.providerNo = resolveProviderNo(request, login);
        bean.demographicNo = demographicNo;
        String appointmentNo = resolveNumericParameter(request, "appointmentNo", "Invalid non-numeric appointmentNo");
        Appointment appointment = findOwnedAppointment(demographicNo, appointmentNo);
        if (appointment == null && appointmentNo != null && !"0".equals(appointmentNo)) {
            // A chart window keeps the appointment it was opened with, but the visit can be deleted
            // or moved by cut and paste while the chart is open, and a request can name another
            // patient's visit. Continue as a chart without an appointment rather than failing every
            // module, and never borrow that appointment's provider or link new work to it.
            logger.debug("Navbar appointment context is not an appointment of the requested patient; continuing without it");
            appointmentNo = "0";
        }
        bean.appointmentNo = appointmentNo;
        bean.curProviderNo = resolveCurrentProviderNo(request, demographicNo, appointmentNo, appointment, login);
        populateEncounterRequestFields(request, bean, login);
        exposeEncounterRequestBean(request, bean);
        return bean;
    }

    private Date resolveCurrentDate(HttpServletRequest request) {
        Date currentDate = UtilDateUtilities.StringToDate(request.getParameter("curDate"));
        return currentDate == null ? new Date() : currentDate;
    }

    /** Uses a valid explicit provider, otherwise the provider whose login passed authorization. */
    private String resolveProviderNo(HttpServletRequest request, LoggedInInfo login) {
        String providerNo = request.getParameter("providerNo");
        if (providerNo != null && !providerNo.matches("[a-zA-Z0-9]{1,6}")) {
            logger.warn("Invalid providerNo rejected at trust boundary, falling back to session user: {}", LogSafe.sanitize(providerNo)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            providerNo = null;
        }
        if (providerNo == null) {
            providerNo = login.getLoggedInProvider().getProviderNo();
        }
        return providerNo;
    }

    /**
     * The requested appointment when it still exists and belongs to the requested patient, else null.
     * This is the only appointment lookup a navbar request needs; do not initialize the full chart.
     *
     * @throws IllegalArgumentException (as NumberFormatException) for a blank or out-of-range number
     */
    private Appointment findOwnedAppointment(String demographicNo, String appointmentNo) {
        if (appointmentNo == null || "0".equals(appointmentNo)) {
            return null;
        }
        Appointment appointment = oscarAppointmentDao.find(Integer.valueOf(appointmentNo));
        return appointment != null && demographicNo.equals(String.valueOf(appointment.getDemographicNo()))
                ? appointment : null;
    }

    /**
     * Prefers an owned appointment, then an explicit or matching saved provider, and finally the
     * authorized login. A concurrent logout must not turn that final fallback into a session read.
     */
    private String resolveCurrentProviderNo(HttpServletRequest request,
            String demographicNo, String appointmentNo, Appointment ownedAppointment,
                                           LoggedInInfo login) {
        // Only an appointment the requested patient owns may supply the provider; an entry snapshot
        // or explicit provider must not legitimize a foreign appointment (it was dropped above).
        if (ownedAppointment != null && ownedAppointment.getProviderNo() != null
                && ownedAppointment.getProviderNo().matches("[a-zA-Z0-9]{1,6}")) {
            return ownedAppointment.getProviderNo();
        }
        String currentProviderNo = request.getParameter("curProviderNo");
        if (currentProviderNo != null && !currentProviderNo.isEmpty() && !currentProviderNo.matches("[a-zA-Z0-9]{1,6}")) {
            logger.warn("Invalid curProviderNo rejected, falling back to logged-in provider: {}", LogSafe.sanitize(currentProviderNo)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            currentProviderNo = null;
        }
        if (currentProviderNo == null || currentProviderNo.trim().isEmpty()) {
            EctSessionBean saved = EncounterPatientContext.findEncounter(request, demographicNo);
            if (saved != null && java.util.Objects.equals(appointmentNo, saved.appointmentNo)
                    && saved.curProviderNo != null && saved.curProviderNo.matches("[a-zA-Z0-9]{1,6}")) {
                return saved.curProviderNo;
            }
            currentProviderNo = login.getLoggedInProvider().getProviderNo();
        }
        return currentProviderNo;
    }

    private void populateEncounterRequestFields(HttpServletRequest request, EctSessionBean bean, LoggedInInfo login) {
        bean.reason = resolveReason(request);
        bean.encType = resolveEncounterType(request);
        bean.userName = resolveUserName(request, login);
        bean.appointmentDate = resolveDateParameter(request,
                "appointmentDate", "Rejected invalid appointmentDate at trust boundary: {}");
        bean.startTime = resolveTimeParameter(request, "startTime");
        bean.status = resolveStatusParameter(request, "status");
        bean.date = resolveDateParameter(request, "date", "Rejected invalid date at trust boundary: {}");
        bean.check = "myCheck";
        bean.oscarMsgID = resolveMsgId(request);
        bean.source = resolveSource(request);
    }

    private String resolveReason(HttpServletRequest request) {
        String reason = request.getParameter("reason");
        if (reason != null && (!SAFE_TEXT.matcher(reason).matches() || reason.length() > 255)) {
            logger.warn("Rejected invalid reason at trust boundary");
            return null;
        }
        return reason;
    }

    private String resolveEncounterType(HttpServletRequest request) {
        String encounterType = request.getParameter("encType");
        if (encounterType != null && !encounterType.matches("[a-zA-Z0-9_ ]{1,50}")) {
            logger.warn("Rejected invalid encType at trust boundary: {}", LogSafe.sanitize(encounterType)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return null;
        }
        return encounterType;
    }

    /** Falls back to the authorized provider's name when the requested display name is absent or invalid. */
    private String resolveUserName(HttpServletRequest request, LoggedInInfo login) {
        String userName = request.getParameter("userName");
        if (userName == null) {
            return login.getLoggedInProvider().getFullName();
        }
        if (!SAFE_TEXT.matcher(userName).matches() || userName.length() > 100) {
            logger.warn("Rejected invalid userName at trust boundary, falling back to session-derived name");
            return login.getLoggedInProvider().getFullName();
        }
        return userName;
    }

    private String resolveDateParameter(HttpServletRequest request, String parameterName, String invalidMessage) {
        String value = request.getParameter(parameterName);
        if (value != null && !SAFE_DATE.matcher(value).matches()) {
            logger.warn(invalidMessage, LogSafe.sanitize(value)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return null;
        }
        return value;
    }

    private String resolveTimeParameter(HttpServletRequest request, String parameterName) {
        String value = request.getParameter(parameterName);
        if (value != null && !SAFE_TIME.matcher(value).matches()) {
            logger.warn("Rejected invalid startTime at trust boundary: {}", LogSafe.sanitize(value)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return null;
        }
        return value;
    }

    private String resolveStatusParameter(HttpServletRequest request, String parameterName) {
        String value = request.getParameter(parameterName);
        if (value != null && !SAFE_STATUS.matcher(value).matches()) {
            logger.warn("Rejected invalid status at trust boundary: {}", LogSafe.sanitize(value)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return null;
        }
        return value;
    }

    private String resolveMsgId(HttpServletRequest request) {
        String msgId = request.getParameter("msgId");
        if (msgId != null && !msgId.matches("\\d+")) {
            logger.warn("Invalid msgId: {}", LogSafe.sanitize(msgId)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return null;
        }
        return msgId;
    }

    private String resolveSource(HttpServletRequest request) {
        String source = request.getParameter("source");
        return source != null && VALID_SOURCES.contains(source) ? source : null;
    }

    private String resolveNumericParameter(HttpServletRequest request, String parameterName, String invalidMessage) {
        String value = request.getParameter(parameterName);
        if (value != null && !value.isEmpty() && !value.matches("\\d+")) {
            throw new SecurityException(invalidMessage);
        }
        return value;
    }

    private void exposeEncounterRequestBean(HttpServletRequest request, EctSessionBean bean) {
        // Navbar requests run concurrently for multiple chart windows. Never publish their
        // patient or appointment into the login's shared encounter state.
        request.setAttribute("EctSessionBean", bean);
    }

    /** Checks the module's roles before loading its data and selecting its HTML or JSON response. */
    private String loadModule(HttpServletRequest request, HttpServletResponse response,
            PageMessages messages, EctSessionBean bean, String cmd, boolean isJsonRequest, LoggedInInfo login)
            throws IOException {
        NavBarDisplayDAO dao = createDisplayDao(request, cmd);
        String roleNames = resolveRoleNames(login);
        if (!hasReadAccessForDisplayCommand(login, cmd, bean.demographicNo)) {
            return NONE;
        }
        // Module loaders must use the same identity even if logout invalidates the session
        // while the appointment or module data is being read. Never put it back in the session.
        moduleLogin = login;
        moduleRoleNames = roleNames;
        try {
            if (!getInfo(bean, request, messages, dao)) {
                return isLeftOutWhenUnused() ? NONE : ERROR;
            }
        } finally {
            moduleLogin = null;
            moduleRoleNames = null;
        }

        request.setAttribute("DAO", dao);
        if (isJsonRequest) {
            writeJson(response, dao);
            return NONE;
        }
        boolean unused = isLeftOutWhenUnused() && dao.numItems() == 0 && dao.getLeftPopup() == null;
        return unused ? NONE : SUCCESS;
    }

    private void writeJson(HttpServletResponse response, NavBarDisplayDAO dao) throws IOException {
        ObjectNode json = objectMapper.valueToTree(dao.getMap());
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write(json.toString().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Whether the chart goes without this module when it holds nothing for the reader: no access, or
     * neither an item nor a heading link. The answer is then an empty body, which leaves its place in
     * the column empty, instead of an error box or an empty heading. For a module that most clinics
     * have no use for.
     *
     * @return boolean {@code false} unless a module overrides it
     */
    protected boolean isLeftOutWhenUnused() {
        return false;
    }

    /**
     * Returns the authorized login while a navbar module is loading. Direct callers of
     * {@link #getInfo} retain the normal session lookup; no identity survives the module call.
     */
    protected LoggedInInfo getLoggedInInfo(HttpServletRequest moduleRequest) {
        return moduleLogin != null ? moduleLogin : LoggedInInfo.getLoggedInInfoFromSession(moduleRequest);
    }

    /** Returns the authorized module's active roles and provider, resolving live active DB roles when called directly. */
    protected String getRoleNames(HttpServletRequest moduleRequest) {
        if (moduleRoleNames != null) {
            return moduleRoleNames;
        }
        LoggedInInfo directLogin = getLoggedInInfo(moduleRequest);
        if (directLogin != null && securityInfoManager != null && directLogin.getLoggedInProvider() != null) {
            return resolveRoleNames(directLogin);
        }
        return moduleRequest.getSession().getAttribute("userrole") + "," + moduleRequest.getSession().getAttribute("user");
    }

    /** Returns the authorized module provider, preserving session lookup for direct module callers. */
    protected String getProviderNo(HttpServletRequest moduleRequest) {
        return moduleLogin != null ? moduleLogin.getLoggedInProvider().getProviderNo()
                : (String) moduleRequest.getSession().getAttribute("user");
    }

    /** A raw three- or six-digit RGB value, before adding the CSS hash. */
    public static boolean validHeadingColour(String value) {
        return value != null && value.matches("[0-9a-fA-F]{3}(?:[0-9a-fA-F]{3})?");
    }

    private NavBarDisplayDAO createDisplayDao(HttpServletRequest request, String cmd) {
        NavBarDisplayDAO dao = new NavBarDisplayDAO();
        String headingColour = request.getParameter("hC");
        if (validHeadingColour(headingColour)) {
            dao.setHeadingColour(headingColour);
        }

        dao.setReloadUrl(buildReloadUrl(request.getRequestURI(), request.getParameterMap()));
        dao.setDivId(cmd);
        return dao;
    }

    /**
     * Builds the URL the left navbar posts back to when a single module is refreshed in
     * place (the hidden {@code reloadUrl} input rendered by LeftNavBarDisplay.jsp, read by
     * {@code reloadNav()} after a popup such as Add Tickler saves).
     *
     * <p>Two properties of the result are load-bearing:</p>
     *
     * <ul>
     *   <li><strong>Root-relative, never absolute.</strong> This used to return
     *   {@code request.getRequestURL()}, so the reload posted the server's own
     *   {@code scheme://host/...} back as the {@code reloadURL} argument. On a packaged
     *   deployment reached by IP address that value trips OWASP CRS rule 931100 ("URL
     *   Parameter using IP Address", CRITICAL) on top of the standing 3 points from 920350
     *   ("Host header is a numeric IP address"), so the WAF answered every navbar refresh
     *   with 403 and the module box rendered "&lt;module&gt; Error: 403" until the user
     *   reloaded the whole chart. Only the refresh was affected: the first render posts the
     *   relative URL from encounterConfig.urls.leftNavbar, which matches nothing.</li>
     *   <li><strong>The reload plumbing is not carried forward.</strong> The caller appends
     *   {@code reloadURL}, {@code cmd} and {@code numToDisplay} on every post, so echoing
     *   the incoming copies back nested the previous URL inside the next one and the value
     *   grew with each refresh. {@code CSRF-TOKEN} is dropped for its own reason: CarlosAjax
     *   posts it as a body parameter, and reflecting it into a URL would write the session's
     *   CSRF token into page markup and into any log or referrer that records the URL.</li>
     * </ul>
     *
     * <p>Every other parameter is preserved (notably {@code hC}, the module's heading
     * colour). Identical context values merged from the URL and POST body appear only once,
     * so repeated refreshes retain a stable URL without growing patient/appointment copies.</p>
     *
     * @param requestUri   the already-encoded request URI of the display action, including
     *                     the context path (e.g. {@code /carlos/encounter/displayTickler})
     * @param parameterMap the request's parameter map; query-string and POST-body parameters
     *                     are merged by the container and both are honoured here
     * @return a root-relative URL suitable for a same-origin XHR from the encounter page
     */
    static String buildReloadUrl(String requestUri, Map<String, String[]> parameterMap) {
        String encodedQuery = buildEncodedQueryString(parameterMap);
        return encodedQuery.isEmpty() ? requestUri : requestUri + "?" + encodedQuery;
    }

    private static String buildEncodedQueryString(Map<String, String[]> parameterMap) {
        if (parameterMap == null) {
            return "";
        }
        StringJoiner joiner = new StringJoiner("&");
        for (Map.Entry<String, String[]> entry : parameterMap.entrySet()) {
            if (RELOAD_URL_SUPPRESSED_PARAMS.contains(entry.getKey())) {
                continue;
            }
            appendEncodedParameter(joiner, entry.getKey(), entry.getValue());
        }
        return joiner.toString();
    }

    /**
     * Appends one request parameter to the query string, repeating the key once per value so a
     * multi-valued parameter survives the round trip. Identical patient/provider/appointment
     * context values are emitted once because the caller also posts its window's context.
     *
     * <p>A null or empty {@code values} array is emitted as a bare key. That is defensive rather
     * than a shape the container produces: a servlet parameter map surfaces even {@code ?flag}
     * as a single empty-string value, so this branch exists for a caller that hands over a map
     * built some other way, not to reproduce how the parameter arrived over HTTP.</p>
     */
    private static void appendEncodedParameter(StringJoiner joiner, String name, String[] values) {
        String encodedKey = URLEncoder.encode(name, StandardCharsets.UTF_8);
        if (values == null || values.length == 0) {
            joiner.add(encodedKey);
            return;
        }
        Set<String> emittedContext = RELOAD_CONTEXT_PARAMS.contains(name) ? new java.util.HashSet<>() : null;
        for (String value : values) {
            if (emittedContext != null && !emittedContext.add(value == null ? "" : value)) continue;
            String encodedValue = value == null ? "" : URLEncoder.encode(value, StandardCharsets.UTF_8);
            joiner.add(encodedKey + "=" + encodedValue);
        }
    }

    /**
     * Must be implemented by subclasses to populate DAO object
     *
     * @param bean     Current session information
     * @param request  Current request
     * @param Dao      View DAO responsible for rendering encounter
     * @return Returns true if the content was loaded successfully and false otherwise. Please note that returning false will case
     * an error message rendered for this action.
     */
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO Dao) {
        return true;
    }

    /** Builds the role identity once for the legacy module gate and the module's own role filters. */
    private String resolveRoleNames(LoggedInInfo login) {
        StringJoiner roles = new StringJoiner(",");
        securityInfoManager.getRoles(login).forEach(role -> roles.add(role.getRoleName()));
        roles.add(login.getLoggedInProvider().getProviderNo());
        return roles.toString();
    }

    /**
     * Enforces module-level read access through {@link SecurityInfoManager} using live active DB roles:
     * {@code _eChart} read was already verified by {@link #ensureChartReadPrivilege}; if a module-specific
     * security object ({@code "_" + cmd}) has general or patient-specific privilege rows,
     * it is enforced fail-closed.
     */
    private boolean hasReadAccessForDisplayCommand(LoggedInInfo login, String cmd, String demographicNo) {
        if (cmd.isBlank()) {
            return true;
        }
        return canReadModuleObject(securityInfoManager, login,
                "_" + OscarRoleObjectPrivilege.asciiLowerCase(cmd), demographicNo);
    }

    /**
     * The module gate of {@link #hasReadAccessForDisplayCommand} for a module object already built
     * from its command ({@code "_" + command} in lower case). ChartSpace's block endpoint (#4349)
     * applies it to the same boxes, so a box is hidden from a login there exactly when it is hidden
     * on this page.
     *
     * @param securityInfoManager SecurityInfoManager resolving live active roles and privileges
     * @param login               LoggedInInfo the signed-in user
     * @param moduleObject        String the module's security object, such as {@code _allergies}
     * @param demographicNo       String the patient
     * @return boolean {@code true} when the module may be shown for this patient
     */
    public static boolean canReadModuleObject(SecurityInfoManager securityInfoManager, LoggedInInfo login,
                                              String moduleObject, String demographicNo) {
        if (OscarRoleObjectPrivilege.getPrivilegeRows(moduleObject).isEmpty()) {
            // An unconfigured module is shown unless a row for this patient applies to this
            // login. Patient rows that name only other roles or providers do not hide it, and an
            // _all read-only cap (e.g. a merged chart's |or|) still leaves the module readable.
            List<OscarRoleObjectPrivilege.PrivilegeRow> applicable = OscarRoleObjectPrivilege.rowsAppliedToCaller(
                    OscarRoleObjectPrivilege.getPrivilegeRows(moduleObject + "$" + demographicNo),
                    OscarRoleObjectPrivilege.resolveCallerTokens(securityInfoManager, login));
            if (applicable.isEmpty() || OscarRoleObjectPrivilege.isOnlyEveryoneReadOnlyCap(applicable)) {
                return true;
            }
        }
        return securityInfoManager.hasPrivilege(login, moduleObject, SecurityInfoManager.READ, demographicNo);
    }

    public String getCmd() {
        return "";
    }

    /**
     * Creates a new display item with the specified title and
     * a link that cannot be clicked at.
     *
     * @param title Title to be displayed for the item
     * @return Returns the new item.
     */
    protected NavBarDisplayDAO.Item newItem(String title) {
        return newItem(title, null);
    }

    /**
     * Creates a new display item with the specified title and color and
     * a link that cannot be clicked at.
     *
     * @param title Title to be displayed for the item
     * @param color Color of the link to be displayed in the item (e.g. "red", or "green")
     * @return Returns the new item.
     */
    protected NavBarDisplayDAO.Item newItem(String title, String color) {
        return newItem(title, "return false;", color);
    }

    /**
     * Creates a new display item with the specified title and color and
     * link.
     *
     * @param title Title to be displayed for the item
     * @param url url
     * @param color Color of the link to be displayed in the item (e.g. "red", or "green")
     * @return Returns the new item.
     */
    protected NavBarDisplayDAO.Item newItem(String title, String url, String color) {
        NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
        item.setTitle(title);
        if (color != null) {
            item.setColour(color);
        }

        if (url != null) {
            item.setURL(url);
        } else {
            // for all null urls, make sure we don't allow clicking them
            item.setURL("return false;");
        }
        item.setURLJavaScript(true);

        return item;
    }

    /**
     * Checks if the action is enabled. Non-enabled actions should not render the encounter
     * screen widget (i.e. return true in {@link #getInfo(EctSessionBean, HttpServletRequest, PageMessages, NavBarDisplayDAO)}
     * and must not modify the nav bar daos).
     *
     * @return Returns true of the actions is enabled and false otherwise.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Sets if the action is enabled. Non-enabled actions should not render the encounter
     * screen widget (i.e. return true in {@link #getInfo(EctSessionBean, HttpServletRequest, PageMessages, NavBarDisplayDAO)}
     * and must not modify the nav bar daos).
     *
     * @param enabled Boolean flag that indicates if the actions is enabled.
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

}
