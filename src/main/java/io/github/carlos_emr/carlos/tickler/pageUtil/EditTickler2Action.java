/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.tickler.pageUtil;

import org.apache.struts2.ActionSupport;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerComment;
import io.github.carlos_emr.carlos.commn.model.TicklerTextSuggest;
import io.github.carlos_emr.carlos.commn.model.TicklerUpdate;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentParameters;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.commons.lang3.time.DateUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Date;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;


/**
 * Edits an existing tickler (status, priority, assignee, service date, a new comment and the
 * picker attachments) or maintains the suggested-text list. Both routes mutate, so every verb
 * except POST is rejected with 405 before any privilege check or side effect.
 *
 * <p>Attachments are synchronised only when the form carries the picker marker
 * ({@link TicklerAttachmentParameters#SUBMITTED_MARKER}); an edit that never opened the picker
 * leaves the stored set untouched. The form also echoes the stored rows it rendered
 * ({@link TicklerAttachmentParameters#RENDERED_MARKER}), and only those can be detached.</p>
 *
 * <p>The form carries the version of the tickler it was rendered from
 * ({@link TicklerEditVersion}). A form opened before another user changed the task is refused
 * with HTTP 409 and the {@code staleRefused} result, and nothing is written.</p>
 */
public class EditTickler2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private static final Logger logger = MiscUtils.getLogger();
    private static final String CLOSE_RESULT = "close";
    /** HTTP 409: the form was rendered from an older version of the tickler ({@link TicklerEditVersion}). */
    static final String STALE_RESULT = "staleRefused";
    private final transient TicklerManager ticklerManager;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient TicklerAttachmentService ticklerAttachmentService;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public EditTickler2Action() {
        this(SpringUtils.getBean(TicklerManager.class),
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(TicklerAttachmentService.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param ticklerManager TicklerManager the injected collaborator
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     * @param ticklerAttachmentService TicklerAttachmentService the injected collaborator
     */
    public EditTickler2Action(TicklerManager ticklerManager,
            SecurityInfoManager securityInfoManager,
            TicklerAttachmentService ticklerAttachmentService) {
        this.ticklerManager = ticklerManager;
        this.securityInfoManager = securityInfoManager;
        this.ticklerAttachmentService = ticklerAttachmentService;
    }

    /**
     * Dispatches POST submissions to the tickler editor or suggested-text updater.
     * Rejects every other HTTP method with status 405 and an {@code Allow: POST} header
     * before dispatching or changing data.
     *
     * @return String result: {@link #NONE} for a rejected method; otherwise the selected handler's
     *         result ({@code close} on success, {@code attachmentsRefused} for a refused
     *         selection, {@code staleRefused} for a form another user's change has overtaken, or
     *         {@code failure}/{@code error} on other failures)
     */
    @Override
    public String execute() {
        // Both dispatch targets mutate; refuse GET/HEAD (and every other verb) before dispatch so
        // a link or image tag can never update a tickler or its suggested texts.
        if (!"POST".equals(request.getMethod())) {
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            response.setHeader("Allow", "POST");
            return NONE;
        }
        String method = request.getParameter("method");
        if (suggestedTextRoute() && (method == null || "updateTextSuggest".equals(method))) return updateTextSuggest();
        if (!suggestedTextRoute() && (method == null || "editTickler".equals(method))) return editTickler();
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return NONE;
    }

    /** Route identity comes from the mapped class, never from a request parameter. */
    protected boolean suggestedTextRoute() { return false; }

    public String editTickler() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "u", null)) {
            throw new SecurityException("missing required sec object (_tickler)");
        }

        if (!requirePost()) return NONE;
        int[] completion = {TransactionSynchronization.STATUS_UNKNOWN};
        try {
            TransactionTemplate template = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
            template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            String result = template.execute(transaction -> {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override public void afterCompletion(int status) { completion[0] = status; }
                });
                String outcome = editTicklerInTransaction(loggedInInfo);
                if (!"close".equals(outcome)) transaction.setRollbackOnly();
                return outcome;
            });
            if ("close".equals(result) && completion[0] != TransactionSynchronization.STATUS_COMMITTED) {
                throw new IllegalStateException("Tickler edit did not confirm a commit");
            }
            return result;
        } catch (RuntimeException e) {
            logger.error("Failed to confirm tickler edit: {}", e.getClass().getSimpleName());
            return refuseEdit(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "tickler.ticklerEdit.msgUnconfirmed");
        }
    }

    private String editTicklerInTransaction(LoggedInInfo loggedInInfo) {
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        String ticklerNoStr = request.getParameter("ticklerNo");
        if (ticklerNoStr == null || ticklerNoStr.trim().isEmpty()) {
            addActionError(getText("tickler.ticklerEdit.arg.error"));
            return "failure";
        }
        Integer ticklerNo;
        try {
            ticklerNo = Integer.parseInt(ticklerNoStr.trim());
        } catch (NumberFormatException e) {
            logger.warn("Tickler edit rejected: invalid identifier");
            addActionError(getText("tickler.ticklerEdit.arg.error"));
            return "failure";
        }

        String status = request.getParameter("status");
        String priority = request.getParameter("priority");
        String assignedTo = request.getParameter("assignedToProviders");
        String serviceDate = request.getParameter("xml_appointment_date");
        String parentAjaxId = request.getParameter("parentAjaxId");

        if ((status == null)
                || (priority == null)
                || (serviceDate == null)
                || (assignedTo == null)) {
            addActionError(getText("tickler.ticklerEdit.arg.error"));
            return "failure";
        }

        Date parsedServiceDate;
        Tickler.STATUS parsedStatus;
        Tickler.PRIORITY parsedPriority;
        try {
            parsedServiceDate = TicklerFormDate.parse(serviceDate);
            parsedStatus = Tickler.STATUS.valueOf(status);
            parsedPriority = Tickler.PRIORITY.valueOf(priority);
            if (assignedTo.isBlank()) {
                throw new IllegalArgumentException("Missing assignee");
            }
        } catch (IllegalArgumentException e) {
            addActionError(getText("tickler.ticklerEdit.arg.error"));
            return "failure";
        }

        Tickler t = ticklerManager.getTicklerForUpdate(loggedInInfo, ticklerNo);
        if (t == null) {
            return refuseEdit(HttpServletResponse.SC_NOT_FOUND, "tickler.ticklerEdit.msgMissing");
        }
        if (t.getCreator() == null || t.getCreator().isBlank()
                || t.getDemographicNo() == null || t.getDemographicNo() <= 0) {
            addActionError(getText("tickler.ticklerEdit.arg.error"));
            return "failure";
        }

        PatientRecordAccess.require(securityInfoManager, loggedInInfo, t.getDemographicNo().toString(), "_tickler", "u");
        if (!TicklerEditVersion.of(t).equals(request.getParameter(TicklerEditVersion.PARAMETER))) {
            // Someone else completed, deleted, reassigned or commented on the task after this
            // popup was opened. Its fields would overwrite that change (a completed task went back
            // to Active), so nothing is written: no attachment, comment, field or history row.
            logger.info("Refused a stale tickler edit: ticklerNo={}", LogSafe.sanitize(String.valueOf(ticklerNo)));
            addActionError(getText("tickler.ticklerEdit.stale.error"));
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.setHeader("Cache-Control", "no-store");
            return STALE_RESULT;
        }

        // A user may change only the attachments. Keep field, comment, history and attachment
        // writes in one transaction, and synchronise only an explicitly submitted selection.
        // Attachments are synchronised first, before the tickler is mutated or updateTickler
        // runs: an attachment refusal (patient, program, queue, deleted document) then returns
        // before any field, comment or history write is attempted, rather than relying only on
        // the rollback below. syncAttachments needs only the tickler's id and patient, which
        // this edit does not change, and it takes the tickler row lock for the whole edit.
        if (TicklerAttachmentParameters.isSubmitted(request)) {
            try {
                // The rendered list (null from a page opened before it existed) limits removals
                // to rows the form actually showed, so a row hidden at render survives a
                // permission change made while the page was open.
                ticklerAttachmentService.syncAttachments(loggedInInfo, t, TicklerAttachmentParameters.read(request),
                        TicklerAttachmentParameters.readRendered(request));
            } catch (SecurityException | IllegalArgumentException e) {
                logger.warn("Refused tickler attachments: ticklerNo={}: {}",
                        LogSafe.sanitize(String.valueOf(ticklerNo)), LogSafe.sanitize(e.getMessage()));
                addActionError(getText("tickler.ticklerEdit.attachments.error"));
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return "attachmentsRefused";
            } catch (Exception e) {
                logger.error("Failed to store tickler attachments: ticklerNo={}",
                        LogSafe.sanitize(String.valueOf(ticklerNo)), e);
                addActionError(getText("tickler.ticklerEdit.attachments.error"));
                return "error";
            }
        }

        Date now = new Date();

        boolean isComment = false;
        String newMessage = request.getParameter("newMessage");

        /*
         * Create a new TicklerUpdate
         */
        //back fill the original state of the tickler so we don't lose it  
        TicklerUpdate tuOriginal = new TicklerUpdate();

        if (t.getUpdates().isEmpty()) {
            tuOriginal.setTicklerNo(t.getId());
            tuOriginal.setProviderNo(t.getCreator());
            tuOriginal.setUpdateDate(t.getUpdateDate());

            tuOriginal.setStatus(t.getStatus());
            tuOriginal.setPriority(t.getPriority().toString());
            tuOriginal.setAssignedTo(t.getTaskAssignedTo());
            tuOriginal.setServiceDate(t.getServiceDate());
        }

        /*
         * Create a new TicklerComment
         */
        if (newMessage != null && !newMessage.isEmpty()) {

            TicklerComment tc = new TicklerComment();
            tc.setMessage(newMessage);
            tc.setTicklerNo(ticklerNo);
            tc.setUpdateDate(now);
            tc.setProviderNo(providerNo);

            t.getComments().add(tc);
            t.setUpdateDate(now); //set this explicitly to ensure this value is consistently updated if a comment is added (this might not otherwise happen if no other tickler fields are being updated when a comment is added)
            isComment = true;
        }

        TicklerUpdate tu = new TicklerUpdate();
        tu.setTicklerNo(t.getId());
        tu.setUpdateDate(now);
        tu.setProviderNo(providerNo);

        boolean isUpdate = false;

        if (parsedStatus != t.getStatus()) {
            tu.setStatusAsChar(parsedStatus.name().charAt(0));
            t.setStatus(parsedStatus);
            isUpdate = true;
        }

        if (parsedPriority != t.getPriority()) {
            tu.setPriority(parsedPriority.name());
            t.setPriority(parsedPriority);
            isUpdate = true;
        }


        if (!assignedTo.equals(t.getTaskAssignedTo())) {
            tu.setAssignedTo(assignedTo);
            t.setTaskAssignedTo(assignedTo);
            isUpdate = true;
        }

        if (t.getServiceDate() == null || !DateUtils.isSameDay(parsedServiceDate, t.getServiceDate())) {
            tu.setServiceDate(parsedServiceDate);
            t.setServiceDate(parsedServiceDate);
            isUpdate = true;
        }

        if ((isComment || isUpdate) && t.getUpdates().isEmpty()) {
            t.getUpdates().add(tuOriginal);
        }

        if (isUpdate) {
            t.getUpdates().add(tu);
        }

        if (isComment || isUpdate) {
            try {
                if (!ticklerManager.updateTickler(loggedInInfo, t)) {
                    addActionError(getText("tickler.ticklerEdit.arg.error"));
                    return "error";
                }
            } catch (SecurityException denied) {
                throw denied;
            } catch (Exception e) {
                logger.error("Tickler update failed: {}", e.getClass().getSimpleName());
                return refuseEdit(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "tickler.ticklerEdit.msgUnconfirmed");
            }
        }

        if (parentAjaxId != null) {
            request.setAttribute("parentAjaxId", parentAjaxId);
        }

        return CLOSE_RESULT;

    }

    private String refuseEdit(int status, String messageKey) {
        response.setStatus(status);
        request.setAttribute("ticklerEditErrorKey", messageKey);
        request.setAttribute("ticklerReviewAvailable", status != HttpServletResponse.SC_NOT_FOUND);
        return "conflict";
    }

    public String updateTextSuggest() {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "u", null)) {
            throw new SecurityException("missing required sec object (_tickler)");
        }

        if (!requirePost()) {
            return NONE;
        }

        String providerNo = loggedInInfo.getLoggedInProviderNo();

        if (activeText == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            addActionError(getText("tickler.ticklerEdit.arg.error"));
            return "failure";
        }

        if (inactiveText == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            addActionError(getText("tickler.ticklerEdit.arg.error"));

            return "failure";
        }

        TicklerTextSuggestDao ticklerTextSuggestDao = (TicklerTextSuggestDao) SpringUtils.getBean(TicklerTextSuggestDao.class);
        // New editors distinguish literal text (including numeric text) from existing row IDs.
        // Editors already open before an upgrade retain the legacy unprefixed format.
        boolean prefixedTextValues = "prefixed".equals(request.getParameter("suggestionValueFormat"));


        for (String activeTextStr : activeText) {
            boolean newText = prefixedTextValues && activeTextStr != null && activeTextStr.startsWith("text:");
            String text = newText ? activeTextStr.substring(5) : activeTextStr;
            // Accept legacy empty-list markers while preserving prefixed literal "0" text.
            if (text == null || text.isBlank() || (!newText && "0".equals(text))) {
                continue;
            }
            Integer textSuggestId = null;
            if (!newText) {
                try {
                    textSuggestId = Integer.parseInt(text);
                } catch (NumberFormatException e) {
                    // Legacy nonnumeric values are new suggestions. Never log clinical text.
                }
            }

            TicklerTextSuggest ts = null;
            if (textSuggestId != null) {
                ts = ticklerTextSuggestDao.find(textSuggestId);
            }
            if (ts == null) {
                ts = new TicklerTextSuggest();
                ts.setActive(true);
                ts.setCreateDate(new Date());
                ts.setCreator(providerNo);
                ts.setSuggestedText(text);
                ticklerTextSuggestDao.persist(ts);
            } else {
                ts.setActive(true);
                ticklerTextSuggestDao.merge(ts);
            }
        }


        for (String inactiveTextStr : inactiveText) {
            boolean newText = prefixedTextValues && inactiveTextStr != null && inactiveTextStr.startsWith("text:");
            String text = newText ? inactiveTextStr.substring(5) : inactiveTextStr;
            // Accept legacy empty-list markers while preserving prefixed literal "0" text.
            if (text == null || text.isBlank() || (!newText && "0".equals(text))) {
                continue;
            }
            Integer textSuggestId = null;
            if (!newText) {
                try {
                    textSuggestId = Integer.parseInt(text);
                } catch (NumberFormatException e) {
                    // Legacy nonnumeric values are new suggestions. Never log clinical text.
                }
            }

            TicklerTextSuggest ts = null;
            if (textSuggestId != null) {
                ts = ticklerTextSuggestDao.find(textSuggestId);
            }
            if (ts == null) {
                ts = new TicklerTextSuggest();
                ts.setActive(false);
                ts.setCreateDate(new Date());
                ts.setCreator(providerNo);
                ts.setSuggestedText(text);
                ticklerTextSuggestDao.persist(ts);
            } else {
                ts.setActive(false);
                ticklerTextSuggestDao.merge(ts);
            }

        }

        return CLOSE_RESULT;
    }

    /** Reject safe-method requests before changing ticklers or suggested text. */
    private boolean requirePost() {
        // HTTP method tokens are case-sensitive (RFC 9110 §9.1): a plain equals is the correct
        // guard, as in the other guarded actions, and keeps FindSecBugs IMPROPER_UNICODE out.
        if ("POST".equals(request.getMethod())) {
            return true;
        }
        response.setHeader("Allow", "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return false;
    }

    private String[] activeText;
    private String[] inactiveText;

    public String[] getActiveText() {
        return activeText;
    }

    @StrutsParameter
    public void setActiveText(String[] activeText) {
        this.activeText = activeText;
    }

    public String[] getInactiveText() {
        return inactiveText;
    }

    @StrutsParameter
    public void setInactiveText(String[] inactiveText) {
        this.inactiveText = inactiveText;
    }
}
