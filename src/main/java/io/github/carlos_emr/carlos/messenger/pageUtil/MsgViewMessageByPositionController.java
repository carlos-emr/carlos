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

import java.io.IOException;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.persistence.NoResultException;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action for viewing messages by their position in a demographic-specific message list.
 *
 * <p>This action allows navigation through messages associated with a specific
 * patient demographic based on message position (e.g., first, next, previous, last).</p>
 *
 * <p>Functionality:</p>
 * <ul>
 *   <li>Validates read permissions for messaging.</li>
 *   <li>Ensures a message session bean exists.</li>
 *   <li>Queries for a message ID based on its ordered position within a demographic's message list.</li>
 *   <li>Sets action properties to be forwarded to the message viewing action ({@link MsgViewMessageController}).</li>
 * </ul>
 *
 * <p>This action is configured in Struts to redirect to {@code MsgViewMessageController},
 * passing the retrieved {@code messageID} and other relevant parameters.</p>
 *
 * @version 2.1
 * @since 2025
 * @see MsgViewMessageController
 * @see MsgDisplayMessagesBean
 * @deprecated This action is deprecated and may be removed in a future release.
 */
@PageController
@Deprecated
public class MsgViewMessageByPositionController extends PageSupport {

    @FormField
    private String messageID;
    @FormField
    private String from;
    @FormField
    private String demographic_no;
    @FormField
    private String messagePosition;

    /**
     * Security manager for enforcing read permissions on messaging operations.
     */
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators.
     */
    public MsgViewMessageByPositionController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public MsgViewMessageByPositionController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Executes the message-by-position viewing workflow.
     *
     * <p>This method performs session initialization, permission checks, and then
     * retrieves a specific message ID by its position in an ordered list for a given
     * demographic, and sends the browser to the message page.</p>
     *
     * <p>Request Parameters:</p>
     * <ul>
     *   <li>{@code orderBy} - How to order the messages (default "date").</li>
     *   <li>{@code messagePosition} - The 0-indexed position of the message to retrieve.</li>
     *   <li>{@code demographic_no} - The patient demographic number.</li>
     * </ul>
     *
     * @return the redirect to the message; {@code NONE} after a 404 for an inaccessible
     *         chart or missing position, or a 500 for a database failure
     * @throws IOException if there's an I/O error
     * @throws ServletException if there's a servlet processing error
     * @throws SecurityException if user lacks read permissions for messaging
     */
    @RequestMapping(path = "/messenger/ViewMessageByPosition", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException, ServletException {
        this.messageID = null;
        HttpServletRequest request = CurrentRequest.getRequest();

        // Verify user has read permission for messages
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_msg", "r", null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }
        this.demographic_no = request.getParameter("demographic_no");
        if (!MsgAttachmentAccess.canReadChart(LoggedInInfo.getLoggedInInfoFromSession(request), demographic_no)) {
            CurrentRequest.getResponse().sendError(404);
            return NONE;
        }

        // Get provider number from session
        String provNo = (String) request.getSession().getAttribute("user");

        // Ensure message session bean exists
        if (request.getSession().getAttribute("msgSessionBean") == null) {
            MsgSessionBean bean = new MsgSessionBean();
            bean.setProviderNo(provNo);

            // Look up provider name for session bean
            ProviderDataDao dao = SpringUtils.getBean(ProviderDataDao.class);
            ProviderData pd = dao.findByProviderNo(provNo);
            if (pd != null) {
                bean.setUserName(pd.getFirstName() + " " + pd.getLastName());
            }
            request.getSession().setAttribute("msgSessionBean", bean); // nosemgrep: tainted-session-from-http-request -- session bean built from authenticated providerNo and DAO-loaded provider name
        }

        // Extract parameters for position-based navigation
        String orderBy = request.getParameter("orderBy") == null ? "date" : request.getParameter("orderBy");
        this.messagePosition = request.getParameter("messagePosition");
        this.demographic_no = request.getParameter("demographic_no");
        this.from = "encounter"; // Set 'from' parameter as in the original action

        MsgDisplayMessagesBean displayMsgBean = new MsgDisplayMessagesBean();

        // Resolve the ORDER BY clause through the allowlist in MsgDisplayMessagesBean.
        // The returned value is always a safe, hard-coded SQL fragment (never the raw user input).
        String safeOrderBy = displayMsgBean.getOrderBy(orderBy);

        // nosemgrep: formatted-sql-string -- safeOrderBy is resolved from an allowlist in MsgDisplayMessagesBean.getOrderBy(), never raw user input
        String sql = "select m.messageid "
                + "from messagetbl m, msgDemoMap mapp where mapp.demographic_no = :demographic_no "
                + "and m.messageid = mapp.messageID order by " + safeOrderBy;

        FormsDao dao = SpringUtils.getBean(FormsDao.class);
        EntityManager em = dao.getEntityManager();

        try {
            Query query = em.createNativeQuery(sql); // nosemgrep: jpa-sqli, formatted-sql-string // codeql[java/sql-injection] — demographic_no bound via setParameter; orderBy from MsgDisplayMessagesBean allowlist
            query.setParameter("demographic_no", this.demographic_no);
            int firstResult = 0;
            try {
                if (this.messagePosition != null) {
                    firstResult = Integer.parseInt(this.messagePosition);
                    if (firstResult < 0) firstResult = 0;
                }
            } catch (NumberFormatException ignored) {
                // Invalid position value; default to first result
            }
            query.setFirstResult(firstResult);
            query.setMaxResults(1);
            Number messageIdResult = (Number) query.getSingleResult();

            if (messageIdResult != null) {
                this.messageID = messageIdResult.toString();
            }
        } catch (NoResultException emptyPosition) {
            // An empty or exhausted patient message list is an ordinary 404, not a server error.
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error retrieving message by position", e);
            CurrentRequest.getResponse().sendError(500);
            return NONE;
        }

        if (messageID == null) {
            CurrentRequest.getResponse().sendError(404);
            return NONE;
        }
        return REDIRECT + LocalAddress.of("/messenger/ViewMessage")
                .with("messageID", messageID)
                .with("from", from)
                .with("demographic_no", demographic_no)
                .with("messagePosition", messagePosition);
    }

    public String getMessageID() {
        return messageID;
    }

    public void setMessageID(String messageID) {
        this.messageID = messageID;
    }

    public String getFrom() {
        return from;
    }

    public void setFrom(String from) {
        this.from = from;
    }

    public String getDemographic_no() {
        return demographic_no;
    }

    public void setDemographic_no(String demographic_no) {
        this.demographic_no = demographic_no;
    }

    public String getMessagePosition() {
        return messagePosition;
    }

    public void setMessagePosition(String messagePosition) {
        this.messagePosition = messagePosition;
    }
}
