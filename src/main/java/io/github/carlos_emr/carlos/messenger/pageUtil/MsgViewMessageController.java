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


package io.github.carlos_emr.carlos.messenger.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.MessengerDemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.messenger.data.MsgDisplayMessage;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.Date;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action for viewing individual messages with full details and attachments.
 * 
 * <p>This is the primary action for displaying message content when a user clicks on
 * a message from their inbox, sent items, or deleted messages list. It handles the
 * complete message viewing workflow including marking messages as read and managing
 * demographic associations.</p>
 *
 * <p>Key functionality:</p>
 * <ul>
 *   <li>Retrieves and displays complete message content with metadata</li>
 *   <li>Marks messages as read (except for sent items)</li>
 *   <li>Manages demographic-message associations</li>
 *   <li>Manages attachment indicators for regular and PDF attachments</li>
 * </ul>
 *
 * <p>The action publishes display data in the current request before forwarding to its JSP.
 * A local sender or recipient may open the message from a mailbox. A shared chart reader
 * must explicitly name an accessible patient linked to that message; that view resolves
 * only the selected patient's identity and does not change the message's read state.</p>
 * 
 * @version 2.0 Struts2 migration
 * @since 2003-07-21
 * @see MessagingManager
 * @see MessengerDemographicManager
 * @see MsgDisplayMessage
 */
@PageController
public class MsgViewMessageController extends PageSupport {

    /**
     * Allowed values for the {@code orderBy} request parameter.
     * Includes the optional {@code !} prefix variant handled at runtime.
     */
    private static final Set<String> VALID_ORDER_BY_VALUES = new HashSet<>(
            Arrays.asList("status", "from", "subject", "date", "sentto", "linked"));

    /**
     * HTTP request object for accessing parameters and session.
     */
    HttpServletRequest request = CurrentRequest.getRequest();
    
    /**
     * HTTP response object used for redirecting to the view page.
     */
    HttpServletResponse response = CurrentRequest.getResponse();

    /**
     * Security manager for enforcing read permissions on messaging operations.
     */
    private final transient SecurityInfoManager securityInfoManager;
    
    /**
     * Manager for core messaging operations including message retrieval and status updates.
     */
    private final transient MessagingManager messagingManager;
    
    /**
     * Manager for demographic-message associations.
     */
    private final transient MessengerDemographicManager messengerDemographicManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public MsgViewMessageController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(MessagingManager.class),
                SpringUtils.getBean(MessengerDemographicManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     * @param messagingManager MessagingManager the injected collaborator
     * @param messengerDemographicManager MessengerDemographicManager the injected collaborator
     */
    public MsgViewMessageController(SecurityInfoManager securityInfoManager,
            MessagingManager messagingManager,
            MessengerDemographicManager messengerDemographicManager) {
        this.securityInfoManager = securityInfoManager;
        this.messagingManager = messagingManager;
        this.messengerDemographicManager = messengerDemographicManager;
    }

    /**
     * Executes the message viewing workflow with demographic integration support.
     * 
     * <p>This method performs a complex series of operations:</p>
     * <ol>
     *   <li>Validates user has read permissions for messaging</li>
     *   <li>Retrieves the message using the provided message ID</li>
     *   <li>Processes attached demographics</li>
     *   <li>Handles special message types and their associated links</li>
     *   <li>Stores all message data in session for display</li>
     *   <li>Marks the message as read (unless viewing sent items)</li>
     *   <li>Optionally links demographics to the message</li>
     *   <li>Redirects to the message viewing JSP page</li>
     * </ol>
     * 
     * <p>Parameters processed:</p>
     * <ul>
     *   <li>messageID - The message to view (must be a positive integer)</li>
     *   <li>messagePosition - Position in message list for navigation (parsed as non-negative integer; invalid values default to 0)</li>
     *   <li>linkMsgDemo - Flag to link message to demographic</li>
     *   <li>demographic_no - Demographic to link</li>
     *   <li>orderBy - Ordering for message list (whitelisted to: status, from, subject, date, sentto, linked; optional "!" prefix for descending)</li>
     *   <li>from - Source page, whitelisted to "messenger" (default) or "encounter"</li>
     *   <li>boxType - Type of message box (inbox/sent/deleted)</li>
     * </ul>
     * 
     * @return {@link #SUCCESS} on the happy path (forwards to the ViewMessage JSP
     *         via the Struts result mapping); {@link #NONE} when an invalid
     *         {@code messageID} triggers an early redirect to {@code DisplayMessages},
     *         or after a 404 for a missing or unauthorized saved message
     * @throws IOException if the early-return redirect cannot be written
     * @throws ServletException if there's a servlet processing error
     * @throws SecurityException if the session is missing or the user lacks
     *         {@code _msg} read privilege
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @RequestMapping(path = "/messenger/ViewMessage", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/messenger/ViewMessage.jsp")
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "UNVALIDATED_REDIRECT"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute() throws IOException, ServletException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            throw new SecurityException("No valid session found");
        }

        // Verify user has read permission for messages
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        // Always use the logged-in provider's identity — never override from session bean
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        // Extract request parameters
        String messageNo = request.getParameter("messageID");
        String linkMsgDemo = request.getParameter("linkMsgDemo");
        String demographic_no = request.getParameter("demographic_no");
        String boxType = request.getParameter("boxType") == null ? "" : request.getParameter("boxType");

        // Linking a patient writes a msgDemoMap row, so it is POST-only: CSRFGuard does not
        // validate GET, and a crafted ViewMessage link must not attach a patient to a message.
        // Viewing a message stays a GET.
        boolean linkRequested = linkMsgDemo != null && demographic_no != null
                && linkMsgDemo.equalsIgnoreCase("true");
        if (linkRequested && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        // Validate messagePosition as a non-negative integer to prevent trust boundary violation
        int parsedPosition = 0;
        String rawPosition = request.getParameter("messagePosition");
        if (rawPosition != null) {
            try {
                parsedPosition = Integer.parseInt(rawPosition);
                if (parsedPosition < 0) {
                    parsedPosition = 0;
                }
            } catch (NumberFormatException e) {
                parsedPosition = 0;
            }
        }
        String messagePosition = String.valueOf(parsedPosition);

        // Whitelist 'from' to known source pages to prevent trust boundary violation
        String rawFrom = request.getParameter("from");
        String from;
        if ("encounter".equals(rawFrom)) {
            from = "encounter";
        } else {
            from = "messenger";
        }
        // This request's own view mode and, when it was opened from a patient's message list, that
        // patient. The page offers Write to Encounter for that patient among the message's linked
        // patients; it compared them with a demographic_no attribute nothing set, so the button never
        // showed, and it read the mode from the session, which another window's view could change.
        request.setAttribute("from", from);
        int listedPatient = ConversionUtils.fromIntString(demographic_no);
        if ("encounter".equals(from) && listedPatient > 0) {
            request.setAttribute("demographic_no", Integer.toString(listedPatient));
        }

        // Whitelist 'orderBy' to allowed column names to prevent trust boundary violation
        String rawOrderBy = request.getParameter("orderBy");
        String orderBy = null;
        if (rawOrderBy != null) {
            String candidate = rawOrderBy.startsWith("!") ? rawOrderBy.substring(1) : rawOrderBy;
            if (VALID_ORDER_BY_VALUES.contains(candidate)) {
                orderBy = rawOrderBy;
            }
        }

        // Validate messageNo before use.
        // ConversionUtils.fromIntString() returns 0 for null/invalid input, never null.
        Integer parsedMessageNo = ConversionUtils.fromIntString(messageNo);
        if (parsedMessageNo <= 0) {
            MiscUtils.getLogger().warn("Invalid or missing messageID parameter");
            response.sendRedirect(request.getContextPath() + "/messenger/DisplayMessages");
            return NONE;
        }

        // A message ID is not permission to read or relink that message. Apply the same
        // sender/recipient boundary as its saved attachments before loading any view data.
        MessageTbl authorizedMessage = MsgAttachmentAccess.find(loggedInInfo, parsedMessageNo);
        boolean sharedChart = authorizedMessage == null;
        String chartPatient = "encounter".equals(from) ? demographic_no : request.getParameter("chartPatientNo");
        if (sharedChart && !linkRequested) {
            authorizedMessage = MsgAttachmentAccess.find(loggedInInfo, parsedMessageNo, chartPatient);
        }
        if (authorizedMessage == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (sharedChart) {
            chartPatient = Integer.toString(ConversionUtils.fromIntString(chartPatient));
            request.setAttribute("chartPatientNo", chartPatient);
            request.setAttribute("demographic_no", chartPatient);
            request.setAttribute("from", "encounter");
        }

        // Retrieve the message and process its content
        MsgDisplayMessage msgDisplayMessage = sharedChart ? sharedChartMessage(authorizedMessage)
                : messagingManager.getInboxMessage(loggedInInfo, parsedMessageNo);

        // Early return if message not found
        if (msgDisplayMessage == null) {
            MiscUtils.getLogger().warn("Message not found: ID=" + parsedMessageNo);
            response.sendRedirect(request.getContextPath() + "/messenger/DisplayMessages");
            return NONE;
        }

        // Handle demographic linking if requested. Done before the attached-patient list below is
        // read, so the page shown after Link to Patient already lists the patient just linked.
        if (linkRequested) {
            Integer parsedDemoNo = ConversionUtils.fromIntString(demographic_no);
            if (parsedDemoNo > 0) {
                messengerDemographicManager.attachDemographicToMessage(loggedInInfo, parsedMessageNo, parsedDemoNo);
            }
        }

        // Get demographics already attached to this message
        Integer msgId = ConversionUtils.fromIntString(msgDisplayMessage.getMessageId());
        Map<Integer, String> attachedDemographics;
        if (sharedChart) {
            Integer selectedPatient = Integer.valueOf(chartPatient);
            var selected = SpringUtils.getBean(DemographicManager.class).getDemographic(loggedInInfo, selectedPatient);
            attachedDemographics = selected == null ? Map.of() : Map.of(selectedPatient, selected.getFormattedName());
        } else {
            attachedDemographics = msgId > 0
                    ? messengerDemographicManager.getAttachedDemographicNameMap(loggedInInfo, msgId) : new HashMap<>();
        }

        // The message shown, for ViewMessage.jsp, which this request forwards to. Request
        // attributes: in the session, a second window opening another message at the same time
        // could replace them between this action and the page, which then showed that message
        // (with its linked patients) under this one's id (issue #4673). All values below are
        // either validated (parseInt/whitelist) or sourced from the database via authenticated
        // DAO lookup. Output encoding is in ViewMessage.jsp.
        request.setAttribute("attachedDemographics", attachedDemographics);
        request.setAttribute("viewMessageMessage", msgDisplayMessage.getMessageBody());
        request.setAttribute("viewMessageSubject", msgDisplayMessage.getThesubject());
        request.setAttribute("viewMessageSentby", msgDisplayMessage.getSentby());
        request.setAttribute("viewMessageSentto", msgDisplayMessage.getSentto());
        request.setAttribute("viewMessageTime", msgDisplayMessage.getThetime());
        request.setAttribute("viewMessageDate", msgDisplayMessage.getThedate());
        request.setAttribute("viewMessageAttach", msgDisplayMessage.getAttach());
        request.setAttribute("viewMessagePDFAttach", msgDisplayMessage.getPdfAttach());
        String canonicalMessageNo = String.valueOf(parsedMessageNo);
        request.setAttribute("viewMessageId", canonicalMessageNo);
        request.setAttribute("viewMessageNo", canonicalMessageNo);
        request.setAttribute("viewMessagePosition", messagePosition);
        request.setAttribute("providerNo", providerNo); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- authenticated provider number from LoggedInInfo session

        if (orderBy != null) {
            request.setAttribute("orderBy", orderBy); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
        }

        MiscUtils.getLogger().debug("viewMessagePosition: " + messagePosition + "IsLastMsg: " + request.getAttribute("viewMessageIsLastMsg"));

        // Mark message as read unless viewing sent items (boxType 1)
        if (!sharedChart && !"1".equals(boxType)) {
            Long msgIdLong = ConversionUtils.fromLongString(msgDisplayMessage.getMessageId());
            if (msgIdLong > 0L) {
                messagingManager.setMessageRead(loggedInInfo, msgIdLong, providerNo);
            }
        }

        // Set today's date for display
        SimpleDateFormat simpleDateFormat = new SimpleDateFormat("dd-MMM-yyyy");
        request.getSession().setAttribute("today", simpleDateFormat.format(new Date(System.currentTimeMillis()))); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- server-generated formatted date from system clock

        // Forward to the secured JSP via the Struts "success" result mapping;
        // a self-redirect to ViewMessage would drop messageID and bounce the
        // user back to DisplayMessages. Request params (messageID, boxType,
        // linkMsgDemo) remain available to the JSP on the forwarded request.
        return SUCCESS;
    }

    /** Builds the authorized chart view without resolving names of unrelated linked patients. */
    private static MsgDisplayMessage sharedChartMessage(MessageTbl message) {
        MsgDisplayMessage shown = new MsgDisplayMessage();
        shown.setMessageId(message.getId().toString());
        shown.setStatus(message.getActionStatus());
        shown.setMessageBody(message.getMessage());
        shown.setThesubject(message.getSubject());
        shown.setSentby(message.getSentBy());
        shown.setSentto(message.getSentTo());
        shown.setThedate(message.getDate() == null ? "" : new SimpleDateFormat("dd-MM-yyyy").format(message.getDate()));
        shown.setThetime(message.getTime() == null ? "" : message.getTime().toString());
        shown.setAttach(message.getAttachment() == null || message.getAttachment().isEmpty() ? "0" : "1");
        shown.setPdfAttach(message.getPdfAttachment() == null ? "0" : "1");
        shown.setType(message.getType() == null ? 0 : message.getType());
        shown.setTypeLink(message.getType_link());
        return shown;
    }
}
