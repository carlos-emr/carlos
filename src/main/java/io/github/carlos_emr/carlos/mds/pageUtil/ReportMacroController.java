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
package io.github.carlos_emr.carlos.mds.pageUtil;

import java.io.IOException;
import java.util.Set;
import java.util.Map;
import java.util.EnumMap;
import java.util.Calendar;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentParameters;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;


import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class ReportMacroController extends PageSupport {
    private static final String JSON_CONTENT_TYPE = "application/json; charset=UTF-8";

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private static Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final TicklerDao ticklerDao;
    private final TicklerAttachmentService ticklerAttachmentService;

    
    private static final ObjectMapper objectMapper = new ObjectMapper();
    private final UserPropertyDAO userPropertyDAO;
    private final CtlDocumentDao ctlDocumentDao;
    private final PatientLabRoutingDao patientLabRoutingDao;

    public ReportMacroController(SecurityInfoManager securityInfoManager, TicklerDao ticklerDao,
            TicklerAttachmentService ticklerAttachmentService, UserPropertyDAO userPropertyDAO,
            CtlDocumentDao ctlDocumentDao, PatientLabRoutingDao patientLabRoutingDao) {
        this.securityInfoManager = securityInfoManager;
        this.ticklerDao = ticklerDao;
        this.ticklerAttachmentService = ticklerAttachmentService;
        this.userPropertyDAO = userPropertyDAO;
        this.ctlDocumentDao = ctlDocumentDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @RequestMapping(path = "/oscarMDS/RunMacro", method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String execute() throws ServletException, IOException {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        ObjectNode result = objectMapper.createObjectNode();

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }
        response.setContentType(JSON_CONTENT_TYPE);

        String name = request.getParameter("name");

        logger.info("RunMacro called with name = {}", LogSafe.sanitize(name)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        if (name == null) {
            result.put("success", false);
            result.put("error", "No macro name provided");
            response.getWriter().write(result.toString());
            return NONE;
        }

        UserProperty up = userPropertyDAO.getProp(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), UserProperty.LAB_MACRO_JSON);

        MacroOutcome outcome = MacroOutcome.notRun();

        //find and run specific macro
        if (up != null && !StringUtils.isEmpty(up.getValue())) {
            ArrayNode macros = (ArrayNode) objectMapper.readTree(up.getValue());
            if (macros != null) {
                for (int x = 0; x < macros.size(); x++) {
                    ObjectNode macro = (ObjectNode) macros.get(x);
                    if (name.equals(macro.get("name").asText())) {
                        // Nothing stops a provider defining two macros with the same name, and
                        // every match runs. Combining the outcomes rather than keeping the last
                        // one means an acknowledgement by an earlier entry is still reported —
                        // otherwise a later non-acknowledging entry would hide it and the inbox
                        // would keep showing a lab that had been acknowledged.
                        outcome = outcome.combinedWith(runMacroOutcome(macro, request));
                    }
                }
            }
        } else {
            result.put("success", false);
            result.put("error", "No macros defined in provider preferences");
            response.getWriter().write(result.toString());
            return NONE;
        }


        result.put("success", outcome.success());
        // Reported separately from success because a macro need not acknowledge anything: one
        // that only files a tickler runs perfectly and leaves the lab NEW. The inbox uses this
        // flag, not success, to decide whether to drop the item from its list and counters.
        result.put("acknowledged", outcome.acknowledged());
        result.put("clearedCount", outcome.clearedCount());
        result.set("affectedVersionIds", objectMapper.valueToTree(outcome.affectedVersionIds()));
        // Empty wire alias keeps cached pre-upgrade scripts working; no versions are retained.
        result.set("retainedVersionIds", objectMapper.createArrayNode());
        response.getWriter().write(result.toString());
        return NONE;
    }

    /**
     * What running one macro did.
     *
     * @param success      the macro ran to completion
     * @param acknowledged it contained an acknowledge action AND that action was applied
     * @param clearedCount how many routing rows the acknowledgement took out of the NEW state —
     *                     the reviewed lab plus each older version filed with it. The inbox
     *                     counters count routing rows, so the browser needs this number rather
     *                     than assuming one per acknowledged item.
     */
    protected record MacroOutcome(boolean success, boolean acknowledged, int clearedCount,
            java.util.List<Integer> affectedVersionIds) {
        protected MacroOutcome(boolean success, boolean acknowledged, int clearedCount) {
            this(success, acknowledged, clearedCount, java.util.List.of());
        }
        static MacroOutcome ran(boolean acknowledged, int clearedCount, CommonLabResultData.ReportChainUpdate chain) {
            return chain == null ? ran(acknowledged, clearedCount)
                    : new MacroOutcome(true, acknowledged, clearedCount, chain.affectedVersionIds());
        }
        static MacroOutcome notRun() {
            return new MacroOutcome(false, false, 0);
        }

        static MacroOutcome failed() {
            return new MacroOutcome(false, false, 0);
        }

        static MacroOutcome ran(boolean acknowledged, int clearedCount) {
            return new MacroOutcome(true, acknowledged, clearedCount);
        }

        /**
         * Folds in another entry that ran under the same macro name in the same request.
         *
         * clearedCount takes the larger rather than the sum: every entry acts on the one
         * segmentID this request named, so two acknowledging entries clear the SAME routing
         * rows and the second only re-stamps what the first already took out of NEW. Adding
         * them would tell the browser to move the badge twice for one chain.
         */
        MacroOutcome combinedWith(MacroOutcome other) {
            return new MacroOutcome(success || other.success(), acknowledged || other.acknowledged(),
                    Math.max(clearedCount, other.clearedCount()),
                    java.util.stream.Stream.concat(affectedVersionIds.stream(), other.affectedVersionIds().stream()).distinct().toList());
        }
    }

    /**
     * Retained for callers that only care whether the macro ran.
     *
     * @deprecated use {@link #runMacroOutcome(ObjectNode, HttpServletRequest)}; the inbox needs
     *             to know whether the macro ACKNOWLEDGED, which a bare success cannot say.
     */
    @Deprecated
    protected boolean runMacro(ObjectNode macro, HttpServletRequest request) {
        return runMacroOutcome(macro, request).success();
    }

    /**
     * Executes the configured macro effects for the session provider, including optional
     * acknowledgement of the trusted report chain and creation of linked patient ticklers.
     * The caller must have passed the POST and lab-write authorization checks.
     * @param macro parsed macro configuration
     * @param request authorized request containing the report and demographic identifiers
     * @return success, acknowledgement flag, and actual cleared routing-row count
     * @throws RuntimeException if malformed configuration or an underlying mutation fails
     */
    protected MacroOutcome runMacroOutcome(ObjectNode macro, HttpServletRequest request) {
        logger.info("running macro {}", LogSafe.sanitize(macro.get("name").asText("")));
        String segmentID = request.getParameter("segmentID");
        String labType = request.getParameter("labType");
        String demographicNo = request.getParameter("demographicNo");

        // Use session-derived provider ID for security (prevent impersonation)
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        boolean acknowledged = false;
        int clearedCount = 0;
        CommonLabResultData.ReportChainUpdate chainUpdate = null;

        // The tickler's lab attachment is validated first, before the acknowledgement mutates
        // the routing rows: segmentID, labType and demographicNo are all request values, and a
        // macro whose attachment would be refused must not acknowledge anything either.
        Tickler pendingTickler = null;
        Map<DocumentType, Set<String>> pendingAttachment = null;
        if (macro.has("tickler") && !StringUtils.isEmpty(demographicNo)) {
            ObjectNode jTickler = (ObjectNode) macro.get("tickler");

            if (jTickler.has("taskAssignedTo") && jTickler.has("message")) {
                // The reviewed item is attached through the attachment service (#3984), which
                // requires _tickler write on the patient, read on the item's type, and proves the
                // item belongs to that patient. The checks run before any side effect so a refused
                // attachment leaves neither an empty tickler nor an acknowledged item.
                boolean reviewedIsDocument = LabResultData.DOCUMENT.equals(StringUtils.trimToEmpty(labType));
                if (reviewedIsDocument && StringUtils.isBlank(segmentID)) {
                    // A blank id would parse to an empty attachment set, which the service
                    // accepts and attaches nothing: the tickler would be filed unlinked.
                    logger.warn("Document macro not run: missing segmentID");
                    return MacroOutcome.failed();
                }
                pendingAttachment = new EnumMap<>(DocumentType.class);
                if (reviewedIsDocument) {
                    // The document viewer posts labType=DOC. The service refuses a document
                    // submitted as a lab source, so a document is attached as a document.
                    pendingAttachment.put(DocumentType.DOC, Set.of(segmentID.trim()));
                } else {
                    pendingAttachment.put(DocumentType.LAB, Set.of(TicklerAttachmentParameters.labValue(labType, segmentID)));
                }
                try {
                    pendingTickler = buildTickler(jTickler, Integer.parseInt(demographicNo), providerNo);
                    ticklerAttachmentService.requireAttachable(loggedInInfo, pendingTickler.getDemographicNo(), pendingAttachment);
                } catch (SecurityException | IllegalArgumentException refused) {
                    logger.warn("Lab macro not run: lab attachment refused ({})",
                            refused.getClass().getSimpleName());
                    return MacroOutcome.failed();
                }
            } else {
                logger.info("Cannot sent tickler. Not enough information in macro definition. providers taskAssignedTo and message");
            }
        }

        if (macro.has("acknowledge")) {
            String comment = macro.path("acknowledge").path("comment").asText("");
            if (StringUtils.isBlank(segmentID)) {
                logger.error("Cannot acknowledge lab: missing or empty segmentID for labType={}", LogSafe.sanitize(labType)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                return MacroOutcome.failed();
            }
            final int segmentInt;
            try {
                segmentInt = Integer.parseInt(segmentID);
            } catch (NumberFormatException e) {
                logger.error("Cannot acknowledge lab: invalid segment identifier ({})", e.getClass().getSimpleName());
                return MacroOutcome.failed();
            }
            logger.info("Acknowledging lab from reviewed macro");
            // Acknowledge the reviewed version AND file the older versions of the same lab.
            // Filing the older versions is what removes the collapsed row from the inbox: the
            // inbox shows one row per accession chain, so a macro that only stamped the newest
            // version left the row behind pointing at the previous version, and the lab looked
            // like the macro had done nothing. Same routine as the Acknowledge button.
            chainUpdate = CommonLabResultData.updateReviewedReportStatus(segmentInt, loggedInInfo, 'A',
                    comment, labType, skipComment(providerNo), request.getParameter("multiID"));
            clearedCount = chainUpdate.clearedCount();

            // The routing transaction has already completed. A separate audit failure
            // must not hide the committed outcome or invite a duplicate macro retry.
            try {
                logAcknowledgement(loggedInInfo, segmentInt, labType);
            } catch (RuntimeException auditFailure) {
                logger.error("Lab macro acknowledgement completed but audit logging failed ({})",
                        auditFailure.getClass().getSimpleName());
            }
            acknowledged = true;
        }
        if (pendingTickler != null) {
            logger.info("Sending Tickler");
            Tickler t = pendingTickler;
            ticklerDao.persist(t);

            // The tickler exists already; audit availability must not prevent its
            // link from being created or mask the preceding acknowledgement.
            try {
                LogAction.addLogSynchronous(loggedInInfo, LogConst.ADD, LogConst.CON_TICKLER,
                    String.valueOf(t.getId()), String.valueOf(t.getDemographicNo()), null);
            } catch (RuntimeException auditFailure) {
                logger.error("Lab macro tickler created but audit logging failed ({})",
                        auditFailure.getClass().getSimpleName());
            }

            ticklerAttachmentService.syncAttachments(loggedInInfo, t, pendingAttachment);
        }

        return MacroOutcome.ran(acknowledged, clearedCount, chainUpdate);
    }

    /**
     * Files the audit row under the patient the acknowledged item belongs to, not the one the request
     * names, so that it appears in that patient's audit trail. An unmatched item has no patient.
     */
    private void logAcknowledgement(LoggedInInfo loggedInInfo, int itemNo, String labType) {
        boolean document = LabResultData.DOCUMENT.equals(StringUtils.trimToEmpty(labType));
        String patient = null;
        if (document) {
            CtlDocument link = ctlDocumentDao.getCtrlDocument(itemNo);
            if (link != null && link.isDemographicDocument() && link.getId().getModuleId() > 0) {
                patient = link.getId().getModuleId().toString();
            }
        } else {
            patient = LabPatientAccess.auditPatient(patientLabRoutingDao, itemNo, labType);
        }
        LogAction.addLogSynchronous(loggedInInfo, LogConst.ACK, document ? LogConst.CON_DOCUMENT : LogConst.CON_MDS_LAB,
                Integer.toString(itemNo), patient, "labType=" + labType);
    }

    /**
     * Builds the macro's tickler from its definition: assignee, message, creator and, when the
     * macro carries a valid quantity and time unit, a future service date. Nothing is persisted.
     */
    private static Tickler buildTickler(ObjectNode jTickler, int demographicNo, String providerNo) {
        Tickler t = new Tickler();
        t.setTaskAssignedTo(jTickler.get("taskAssignedTo").asText());
        t.setDemographicNo(demographicNo);
        t.setMessage(jTickler.get("message").asText());
        t.setCreator(providerNo);

            // Set future service date if quantity and timeUnits are provided
            if (jTickler.has("quantity") && jTickler.has("timeUnits")) {
                // Validate that quantity and timeUnits are not null
                if (!jTickler.get("quantity").isNull() && !jTickler.get("timeUnits").isNull()) {
                    try {
                        Calendar cal = Calendar.getInstance();
                        int qty = Integer.parseInt(jTickler.get("quantity").asText());
                        int code = Integer.parseInt(jTickler.get("timeUnits").asText());

                        // Validate that quantity is positive (negative values would create past-dated ticklers)
                        if (qty <= 0) {
                            logger.warn("Tickler quantity must be positive. Received: {}. Skipping date calculation.", qty);
                        } else {
                            // Time unit codes: 1=days, 7=weeks, 30=months, 365=years
                            boolean validCode = false;
                            switch (code) {
                                case 1:  // days
                                    cal.add(Calendar.DATE, qty);
                                    validCode = true;
                                    break;
                                case 7:  // weeks
                                    cal.add(Calendar.WEEK_OF_YEAR, qty);
                                    validCode = true;
                                    break;
                                case 30:  // months
                                    cal.add(Calendar.MONTH, qty);
                                    validCode = true;
                                    break;
                                case 365:  // years
                                    cal.add(Calendar.YEAR, qty);
                                    validCode = true;
                                    break;
                                default:
                                    logger.warn("Invalid timeUnits code. Valid values are 1 (days), 7 (weeks), 30 (months), 365 (years). Received: {}", code);
                                    break;
                            }
                            // Only set service date if code was valid
                            if (validCode) {
                                t.setServiceDate(cal.getTime());
                            }
                        }
                    } catch (NumberFormatException e) {
                        logger.warn("Invalid numeric value for quantity or timeUnits in tickler macro ({})", e.getClass().getSimpleName());
                    }
                } else {
                    logger.warn("Tickler has null quantity or timeUnits - skipping date calculation");
                }
            }
        return t;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private boolean skipComment(String providerNo) {
        UserProperty uProp = userPropertyDAO.getProp(providerNo, UserProperty.LAB_ACK_COMMENT);
        boolean skipComment = false;
        if (uProp != null && uProp.getValue().equalsIgnoreCase("yes")) {
            skipComment = true;
        }
        return skipComment;
    }
}
