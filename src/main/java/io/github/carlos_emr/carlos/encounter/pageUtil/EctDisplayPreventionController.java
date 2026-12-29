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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.CVCMapping;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.prevention.Prevention;
import io.github.carlos_emr.carlos.prevention.PreventionDS;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.util.StringUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.*;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Populates the Preventions box in the eChart left navigation.
 *
 * <p>The heading and right-hand link open the patient's full prevention list. Each row opens that
 * prevention directly for providers who can write preventions: the newest record when one exists,
 * otherwise a blank add form (or the CVC disambiguation page) built with the same parameters as the
 * list page. Providers with {@code _prevention} read-only rights keep the list link on every row,
 * because the add/edit gate routes require {@code _prevention w}.</p>
 *
 * <p>Row-level links ported from openo-beta/Open-O PR #2508 (Deval Italiya); the Integrator
 * remote-prevention branch of that change is omitted because CARLOS has no remote prevention page.</p>
 */
@PageController
public class EctDisplayPreventionController extends EctDisplayController {
    private static final String cmd = "preventions";

    /**
     * One popup per patient for the add/edit form, so repeated clicks reuse it. The name must be the
     * first single-quoted token of the handler: LeftNavBarDisplay.jsp's {@code trackWindowString}
     * registers it in {@code reloadWindows}, which refreshes this box when the popup closes.
     */
    static final String FORM_WINDOW_PREFIX = "addPreventionData";
    static final int FORM_HEIGHT = 600;
    static final int FORM_WIDTH = 900;

    // Unicode status prefix characters for the prevention sidebar
    private static final String PREFIX_CHECK = "\u2713 ";      // ✓ up-to-date / completed externally
    private static final String PREFIX_X = "\u2717 ";           // ✗ declined
    private static final String PREFIX_DASH = "\u2013 ";        // – ineligible
    private static final String PREFIX_HOURGLASS = "\u23F3 ";   // ⏳ pending
    private static final String PREFIX_CIRCLE = "\u25CB ";      // ○ not documented
    private static final String PREFIX_WARNING = "\u26A0 ";     // ⚠ due/overdue

    // Colour constants for prevention status indicators
    private static final String COLOUR_HIGHLIGHT = "#FF0000";
    private static final String COLOUR_INELIGIBLE = "#FF6600";
    private static final String COLOUR_PENDING = "#FF00FF";
    private static final String COLOUR_UP_TO_DATE = "#009900";
    private static final String COLOUR_NOT_DOCUMENTED = "#999999";

    private final CVCMappingDao cvcMappingDao;
    private final PreventionDS preventionDS;
    private final DemographicManager demoManager;
    private final PreventionManager preventionManager;

    EctDisplayPreventionController(CVCMappingDao cvcMappingDao, PreventionDS preventionDS,
            DemographicManager demoManager, PreventionManager preventionManager,
            SecurityInfoManager securityInfoManager, OscarAppointmentDao oscarAppointmentDao) {
        super(securityInfoManager, oscarAppointmentDao);
        this.cvcMappingDao = cvcMappingDao;
        this.preventionDS = preventionDS;
        this.demoManager = demoManager;
        this.preventionManager = preventionManager;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO Dao) {
        LoggedInInfo loggedInInfo = getLoggedInInfo(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_prevention", "r", null)) {
            return true; //Prevention link won't show up on new CME screen.
        } else {

            //set lefthand module heading and link
            String winName = "prevention" + bean.demographicNo;
            int demographicNumber = Integer.valueOf(bean.demographicNo);
            String preventionPath = request.getContextPath() + "/prevention/ViewPreventionIndex?demographic_no=" + bean.demographicNo;
            Dao.setLeftHeading(messages.text("encounter.LeftNavBar.Prevent"));
            Dao.setLeftPopup(700, 960, winName, preventionPath);
            Dao.setTrackHeadingPopups(true);

            //set righthand link to same as left so we have visual consistency with other modules
            Dao.setRightPopup(700, 960, winName, preventionPath);
            Dao.setRightHeadingID(cmd);  //no menu so set div id to unique id for this action

            //list warnings first as module items
            Prevention p = PreventionData.getPrevention(loggedInInfo, Integer.valueOf(bean.demographicNo));

            try {
                preventionDS.getMessages(p);
            } catch (Exception dsException) {
                return false;
            }

            //now we list prevention modules as items
            PreventionDisplayConfig pdc = PreventionDisplayConfig.getInstance();
            ArrayList<HashMap<String, String>> prevList = pdc.getPreventions();
            Map warningTable = p.getWarningMsgs();

            String url = "popupPage(700, 960,'" + winName + "','" + preventionPath + "');return false;";
            // The add/edit gate routes require _prevention w (checked with no demographic, like the
            // gate). Read-only providers keep the list link rather than landing on an error page.
            boolean canWritePrevention = securityInfoManager.hasPrivilege(loggedInInfo, "_prevention", "w", null);
            ArrayList<NavBarDisplayDAO.Item> warnings = new ArrayList<NavBarDisplayDAO.Item>();
            ArrayList<NavBarDisplayDAO.Item> items = new ArrayList<NavBarDisplayDAO.Item>();
            String result;

            try {
                // Read all patient preventions once instead of ~77 per-type queries (mirrors ChartSpace PreventionBlockLoader).
                List<Map<String, Object>> allPreventions = PreventionData.getPreventionData(loggedInInfo, null, demographicNumber);
                Map<String, List<Map<String, Object>>> recordsByStoredType = new HashMap<>();
                if (allPreventions != null) {
                    for (Map<String, Object> record : allPreventions) {
                        Object storedType = record.get("type");
                        if (storedType instanceof String typeName) {
                            recordsByStoredType.computeIfAbsent(typeName, ignored -> new ArrayList<>()).add(record);
                        }
                    }
                }

                // Read patient demographic and hidden-prevention configuration once for the whole panel.
                io.github.carlos_emr.carlos.commn.model.Demographic patientDemo =
                        demoManager.getDemographic(loggedInInfo, bean.demographicNo);
                java.util.Set<String> hiddenNames = parseHiddenPreventionNames(
                        preventionManager.getCustomPreventionItems());
                java.util.function.Predicate<String> hiddenPredicate = hiddenNames::contains;

                for (int i = 0; i < prevList.size(); i++) {
                    NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                    HashMap<String, String> h = prevList.get(i);
                    String prevName = h.get("name");
                    List<Map<String, Object>> alist = recordsForType(prevName, recordsByStoredType);

                    boolean show = patientDemo != null
                            ? pdc.display(h, patientDemo, alist.size(), hiddenPredicate)
                            : pdc.display(loggedInInfo, h, bean.demographicNo, alist.size());
                    if (show) {
                        String prefix;
                        String colour;
                        String newestRecordId = null;

                        boolean timingReview = hasUncertainTiming(alist);
                        if (timingReview) {
                            item.setDate(null);
                            prefix = PREFIX_WARNING;
                            colour = COLOUR_HIGHLIGHT;
                        } else if (alist.size() > 0) {
                            // Newest record: the same one whose date and status this row shows.
                            Map<String, Object> hdata = newestPrevention(alist);
                            newestRecordId = (String) hdata.get("id");
                            Map<String, String> hExt = PreventionData.getPreventionKeyValues((String) hdata.get("id"));
                            result = hExt.get("result");
                            String refused = (String) hdata.get("refused");

                            item.setDate(preventionDate(hdata));

                            // Default for items with records: up-to-date
                            prefix = PREFIX_CHECK;
                            colour = COLOUR_UP_TO_DATE;

                            if ("1".equals(refused)) {
                                prefix = PREFIX_X;
                                colour = COLOUR_INELIGIBLE;
                            } else if ("2".equals(refused)) {
                                prefix = PREFIX_DASH;
                                colour = COLOUR_INELIGIBLE;
                            } else if (result != null && result.equalsIgnoreCase("pending")) {
                                prefix = PREFIX_HOURGLASS;
                                colour = COLOUR_PENDING;
                            }

                        } else {
                            item.setDate(null);
                            prefix = PREFIX_CIRCLE;
                            colour = COLOUR_NOT_DOCUMENTED;
                        }

                        boolean isWarning = timingReview || Boolean.parseBoolean(h.get("catalogueUncertain"))
                                || warningTable.containsKey(prevName);
                        if (isWarning) {
                            prefix = PREFIX_WARNING;
                            colour = COLOUR_HIGHLIGHT;
                        }

                        String title = StringUtils.maxLenString(h.get("name"), MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
                        item.setTitle(prefix + SafeEncode.forHtmlContent(title));
                        item.setColour(colour);
                        item.setLinkTitle(timingReview ? h.get("desc") + " — Timing requires review" : h.get("desc"));
                        item.setURL(canWritePrevention && !timingReview ? buildItemHandler(request.getContextPath(), bean.demographicNo, h, newestRecordId) : url);

                        if (isWarning) {
                            warnings.add(item);
                        } else {
                            items.add(item);
                        }
                    }
                }
            } catch (io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException unavailable) {
                // A prevention read failed (logged by PreventionData). Say so in the panel rather
                // than list the rows that happened to be read as if they were the whole history,
                // or leave the panel blank.
                NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                item.setTitle(PREFIX_WARNING + messages.text("encounter.LeftNavBar.PreventionUnavailable"));
                item.setColour(COLOUR_HIGHLIGHT);
                item.setLinkTitle(messages.text("encounter.LeftNavBar.PreventionUnavailable"));
                item.setURL(url);
                Dao.addItem(item);
                PreventionData.logUnreadable("encounter prevention panel", demographicNumber);
                return true;
            }

            //sort items without warnings chronologically
            Dao.sortItems(items, NavBarDisplayDAO.DATESORT_ASC);

            //add warnings to Dao array first so they will be at top of list
            for (int idx = 0; idx < warnings.size(); ++idx) {
                Dao.addItem(warnings.get(idx));
            }

            //now copy remaining sorted items
            for (int idx = 0; idx < items.size(); ++idx) {
                Dao.addItem(items.get(idx));
            }

            return true;
        }
    }

    /**
     * Selects the newest clinical date across primary and merged histories, breaking ties by ID.
     * Undated records sort before dated records; an undated row never borrows another row's date.
     *
     * @param records the combined prevention history
     * @return the newest record, or null for an empty history
     */
    public static Map<String, Object> newestPrevention(List<Map<String, Object>> records) {
        if (hasUncertainTiming(records)) {
            throw new io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException();
        }
        Comparator<Map<String, Object>> order = Comparator.comparing(
                EctDisplayPreventionController::preventionDate, Comparator.nullsFirst(Comparator.naturalOrder()));
        return records.stream().max(order.thenComparingLong(record -> Long.parseLong(record.get("id").toString())))
                .orElse(null);
    }

    /**
     * Whether any record is a CDS import whose date is not exact, so no row may show a date or
     * status for it. Shared with the ChartSpace Preventions block, which must apply the same rule.
     *
     * @param records the combined prevention history
     * @return {@code true} when the history's timing needs review
     */
    public static boolean hasUncertainTiming(List<Map<String, Object>> records) {
        return records.stream().anyMatch(row -> Boolean.TRUE.equals(row.get("cds_imported")) && row.get("prevention_date_info")
                instanceof io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO date && !date.isExact());
    }

    /** Returns the clinical date from either legacy date representation, or null if it is absent. */
    public static Date preventionDate(Map<String, Object> record) {
        Object value = record.get("prevention_date_asDate");
        if (value instanceof Date date) {
            return date;
        }
        if (value instanceof Calendar calendar) {
            return calendar.getTime();
        }
        return null;
    }

    /**
     * Builds the row handler that opens one prevention directly. The CVC lookup runs only for rows
     * without a record, because an existing record is edited by id and needs no disambiguation.
     */
    private String buildItemHandler(String contextPath, String demographicNo, Map<String, String> prevention,
                                    String newestRecordId) {
        String prevName = prevention.getOrDefault("addType", prevention.get("name"));
        boolean needsDisambiguation = false;
        if (newestRecordId == null) {
            List<CVCMapping> mappings = cvcMappingDao.findMultipleByOscarName(prevName);
            needsDisambiguation = mappings != null && mappings.size() > 1;
        }
        String formUrl = buildPreventionItemUrl(contextPath, demographicNo, prevName, prevention.get("resultDesc"),
                prevention.get("snomedConceptCode"), newestRecordId, needsDisambiguation);
        if (newestRecordId == null && !Objects.equals(prevName, prevention.get("name"))) {
            formUrl += "&vaccineLabel=" + SafeEncode.forUriComponent(prevention.get("name"));
        }
        return buildPopupHandler(FORM_WINDOW_PREFIX + demographicNo, formUrl);
    }

    /**
     * Builds the form URL for one prevention row, using the same routes and parameters as the
     * prevention list page ({@code WEB-INF/jsp/prevention/index.jsp}).
     *
     * @param contextPath         the web application context path
     * @param demographicNo       the patient's demographic number
     * @param preventionName      the prevention type name from the display configuration
     * @param resultDesc          the configured result description; {@code null} is sent as empty
     * @param snomedConceptCode   the SNOMED code, which puts a blank form into immunization mode;
     *                            omitted when {@code null}
     * @param newestRecordId      the id of the patient's newest record, or {@code null} if there is none
     * @param needsDisambiguation whether the prevention maps to more than one CVC vaccine; ignored
     *                            when a record exists
     * @return the edit URL for an existing record, otherwise the add or disambiguation URL, with every
     *         query value URI-component encoded
     */
    static String buildPreventionItemUrl(String contextPath, String demographicNo, String preventionName,
                                         String resultDesc, String snomedConceptCode, String newestRecordId,
                                         boolean needsDisambiguation) {
        String demographicParam = "demographic_no=" + SafeEncode.forUriComponent(demographicNo);
        if (newestRecordId != null) {
            return contextPath + "/prevention/ViewAddPreventionData?id=" + SafeEncode.forUriComponent(newestRecordId)
                    + "&" + demographicParam;
        }
        String route = needsDisambiguation ? "/prevention/ViewAddPreventionDataDisambiguate" : "/prevention/ViewAddPreventionData";
        StringBuilder url = new StringBuilder(contextPath).append(route).append('?');
        if (snomedConceptCode != null) {
            url.append("snomedId=").append(SafeEncode.forUriComponent(snomedConceptCode)).append('&');
        }
        url.append("prevention=").append(SafeEncode.forUriComponent(preventionName))
                .append('&').append(demographicParam)
                .append("&prevResultDesc=").append(SafeEncode.forUriComponent(resultDesc));
        return url.toString();
    }

    /**
     * Wraps a form URL in the navbar's popup handler. LeftNavBarDisplay.jsp writes the handler into
     * a double-quoted {@code onclick} attribute without further encoding, so both quoted strings are
     * JavaScript-encoded; OWASP's JavaScript encoding also escapes quotes and {@code &} for the
     * surrounding HTML attribute.
     */
    static String buildPopupHandler(String windowName, String formUrl) {
        return "popupPage(" + FORM_HEIGHT + "," + FORM_WIDTH + ",'" + SafeEncode.forJavaScript(windowName) + "','"
                + SafeEncode.forJavaScript(formUrl) + "');return false;";
    }

    public String getCmd() {
        return cmd;
    }

    static List<Map<String, Object>> recordsForType(String prevName,
                                                    Map<String, List<Map<String, Object>>> recordsByStoredType) {
        if (prevName == null || recordsByStoredType.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        List<String> storedNames = io.github.carlos_emr.carlos.prevention.PreventionTypeAliases.storedNames(prevName);
        if (storedNames.size() == 1) {
            return recordsByStoredType.getOrDefault(storedNames.get(0), java.util.Collections.emptyList());
        }
        List<Map<String, Object>> combined = null;
        for (String storedName : storedNames) {
            List<Map<String, Object>> matches = recordsByStoredType.get(storedName);
            if (matches != null && !matches.isEmpty()) {
                if (combined == null) {
                    combined = new ArrayList<>(matches);
                } else {
                    combined.addAll(matches);
                }
            }
        }
        return combined == null ? java.util.Collections.emptyList() : combined;
    }

    /** Shared with ChartSpace. Strip only whitespace next to commas, as PreventionManager.hideItem does. */
    public static java.util.Set<String> parseHiddenPreventionNames(String stored) {
        java.util.Set<String> names = new java.util.HashSet<>();
        if (stored == null || stored.isEmpty()) {
            return names;
        }
        String[] parts = stored.split(",", -1);
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            int start = 0;
            int end = part.length();
            if (i > 0) {
                while (start < end && isPatternSpace(part.charAt(start))) {
                    start++;
                }
            }
            if (i < parts.length - 1) {
                while (end > start && isPatternSpace(part.charAt(end - 1))) {
                    end--;
                }
            }
            if (end > start) {
                names.add(part.substring(start, end));
            }
        }
        return names;
    }

    private static boolean isPatternSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r';
    }

    @GetOrPostMapping("/encounter/displayPrevention")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayPrevention(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
