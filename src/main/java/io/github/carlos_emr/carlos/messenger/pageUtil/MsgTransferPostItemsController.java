/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.ArrayList;
import java.util.Enumeration;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.messenger.docxfer.send.MsgSendDocument;
import io.github.carlos_emr.carlos.messenger.docxfer.util.MsgCommxml;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Mutation gate for the final document-transfer POST step. Replaces the
 * scriptlet previously in Transfer/PostItems.jsp.
 * <p>
 * Parses {@code item*} checkbox parameters and the Base64-encoded
 * {@code xmlDoc}, builds the attachment XML, stages it for a new compose window
 * ({@link MsgAttachmentStaging}) and redirects to the compose-message view gate
 * with that window's key. It used to write the XML onto the login-wide
 * {@link MsgSessionBean}, where whichever compose window sent next took it, for
 * whatever patient that message was about (issue #4673).
 * <p>
 * POST-only: mutates session state.
 *
 * @since 2026-04-13
 */
@PageController
public final class MsgTransferPostItemsController extends PageSupport {

    private static final Logger logger = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public MsgTransferPostItemsController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public MsgTransferPostItemsController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Parses checkbox selections and the Base64-encoded {@code xmlDoc},
     * builds the attachment XML, stages it under a new compose key, and
     * redirects to the compose-message view gate with that key.
     *
     * @return {@link #NONE} — the action always redirects or sends an HTTP status code
     * @throws Exception if {@code MsgCommxml} / {@code MsgSendDocument} parsing
     *         fails after the request has passed validation
     * @throws SecurityException if the current user lacks {@code _msg} write privilege
     * @since 2026-04-13
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @RequestMapping(path = "/messenger/Transfer/PostItems", method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "UNVALIDATED_REDIRECT"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "w", null)) {
            logger.warn("MsgTransferPostItemsController denied: provider={} lacks _msg write",
                    providerNoOf(loggedInInfo));
            throw new SecurityException("missing required sec object (_msg)");
        }

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            logger.warn("MsgTransferPostItemsController method not allowed: provider={} method={}",
                    providerNoOf(loggedInInfo), request.getMethod());
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        String xmlDocRaw = request.getParameter("xmlDoc");
        if (xmlDocRaw == null || xmlDocRaw.isEmpty()) {
            logger.warn("MsgTransferPostItemsController: missing xmlDoc param for provider={}",
                    providerNoOf(loggedInInfo));
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing xmlDoc");
            return NONE;
        }

        // Only accept numeric suffixes on item* parameters; anything else is
        // silently dropped so a crafted "itemfoo=on" cannot reach the parser.
        StringBuilder checks = new StringBuilder();
        Enumeration<String> names = request.getParameterNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (name.startsWith("item") && "on".equalsIgnoreCase(request.getParameter(name))) {
                String itemId = name.substring(4);
                if (isDigits(itemId)) {
                    checks.append(itemId).append(',');
                }
            }
        }

        // Decode + parse inside a single try so malformed Base64 or malformed
        // XML returns a clean 400 instead of falling through to a 500.
        String sXML;
        try {
            String xmlDoc = MsgCommxml.decode64(xmlDocRaw);
            @SuppressWarnings("rawtypes")
            ArrayList aList = new ArrayList();
            sXML = MsgCommxml.toXML(
                    new MsgSendDocument().parseChecks2(xmlDoc, checks.toString(), aList));
        } catch (RuntimeException e) {
            logger.warn("MsgTransferPostItemsController: malformed xmlDoc for provider={}; rejecting as 400",
                    providerNoOf(loggedInInfo));
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Malformed xmlDoc");
            return NONE;
        }
        // MsgCommxml.toXML() returns empty (never null) on serialization failure.
        if (sXML == null || sXML.isEmpty()) {
            logger.warn("MsgTransferPostItemsController: xmlDoc serialized empty for provider={}; rejecting as 400",
                    providerNoOf(loggedInInfo));
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Malformed xmlDoc");
            return NONE;
        }

        // A transfer can be the first messaging operation after login. Initialize the
        // compose identity from the authenticated provider, never the chooser's val1.
        String providerNo = providerNoOf(loggedInInfo);
        if (loggedInInfo == null || providerNo == null || providerNo.isEmpty()) {
            throw new SecurityException("Unable to initialize messaging session: missing provider");
        }
        HttpSession session = request.getSession();
        MsgSessionBean bean = (MsgSessionBean) session.getAttribute("msgSessionBean");
        if (bean == null || !providerNo.equals(bean.getProviderNo())) {
            Provider provider = SpringUtils.getBean(ProviderManager2.class).getProvider(loggedInInfo, providerNo);
            if (provider == null) {
                throw new SecurityException("Unable to initialize messaging session: provider record not found");
            }
            bean = new MsgSessionBean();
            bean.setProviderNo(providerNo);
            bean.setUserName(provider.getFirstName() + " " + provider.getLastName());
            session.setAttribute("msgSessionBean", bean); // nosemgrep: tainted-session-from-http-request -- authenticated provider identity and DAO-loaded name
        }

        // A new compose window of its own: the redirect hands it the key the items are staged under.
        String attachmentKey = MsgAttachmentStaging.newKey();
        MsgAttachmentStaging.stageItems(session, attachmentKey, sXML);

        response.sendRedirect(request.getContextPath() + "/messenger/ViewCreateMessage?"
                + MsgAttachmentStaging.KEY_PARAMETER + "=" + attachmentKey);
        return NONE;
    }

    private static String providerNoOf(LoggedInInfo info) {
        return info == null ? "anon" : info.getLoggedInProviderNo();
    }

    private static boolean isDigits(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
