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
package io.github.carlos_emr.carlos.integration.mcedt;

import java.io.IOException;
import java.math.BigInteger;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResponseResult;
import ca.ontario.health.edt.UpdateRequest;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.WebUtils;

import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.getResourceIds;
import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.getUpdateList;
import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.isAccepted;
import static io.github.carlos_emr.carlos.integration.mcedt.McedtConstants.SESSION_KEY_MCEDT_UPDATES;
import static io.github.carlos_emr.carlos.integration.mcedt.McedtConstants.SESSION_KEY_UPLOAD_DETAILS;

/**
 * The older MCEDT interface: replaces the content of files that the Ministry has. The new contents wait in the session
 * until the user sends them together.
 */
@Controller
@RequiresPrivilege("_admin.billing")
public class UpdateController {

    private static final String RESOURCES = "forward:/mcedt/mcedt";
    private static final String SEND_IN_PROGRESS = UpdateController.class.getName() + ".sendInProgress";

    private final DelegateFactory delegateFactory;

    /**
     * Creates the controller with the MCEDT delegate factory.
     *
     * @param delegateFactory DelegateFactory factory supplying EDT delegates
     */
    public UpdateController(DelegateFactory delegateFactory) {
        this.delegateFactory = delegateFactory;
    }

    /** Lists the picked file and those whose new content waits. Without a picked file it is the last list. */
    @GetMapping(value = "/mcedt/update", params = "!method")
    public String show(HttpServletRequest request, Model model, PageMessages messages) {
        HttpSession session = request.getSession();
        List<BigInteger> picked = getResourceIds(request);
        if (!picked.isEmpty()) {
            try {
                Detail list = delegateFactory.getEDTDelegateInstance().info(picked);
                Set<BigInteger> waiting = waitingIds(session);
                listed(session).stream()
                        .filter(file -> waiting.contains(file.getResourceID()) && !picked.contains(file.getResourceID()))
                        .forEach(list.getData()::add);
                session.setAttribute(SESSION_KEY_UPLOAD_DETAILS, list); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- MCEDT resource list from EDT service response // NOSONAR java:S2441 -- its dates are of a type that is not Serializable; sessions are kept in memory only (META-INF/context.xml)
            } catch (Exception e) {
                McedtMessageCreator.addFailure(messages, "updateAction.unspecified.errorLoading", e);
            }
        }
        return list(session, model);
    }

    @GetMapping("/mcedt/openUpdateUpload")
    public String showUploadForm(@RequestParam(required = false) String resourceId, Model model) {
        model.addAttribute("page", new McedtUpdateUploadViewModel(resourceId));
        return "mcedt/updateUpload";
    }

    /** Keeps the new content of a file on the list, in place of one that waits already. */
    @PostMapping("/mcedt/updateAddRequest")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String add(HttpServletRequest request, @RequestParam(required = false) MultipartFile content, Model model,
            PageMessages messages) throws IOException {
        HttpSession session = request.getSession();
        List<BigInteger> ids = getResourceIds(request);
        if (content == null) {
            messages.addError("updateAction.addUpdateRequest.missingFile");
            return list(session, model);
        }
        var update = new UpdateRequest();
        update.setContent(content.getBytes());
        synchronized (WebUtils.getSessionMutex(session)) {
            if (ids.size() == 1 && listed(session).stream().anyMatch(file -> ids.contains(file.getResourceID()))) {
                update.setResourceID(ids.getFirst());
                List<UpdateRequest> waiting = getUpdateList(session);
                waiting.removeIf(other -> ids.contains(other.getResourceID()));
                waiting.add(update);
            } else {
                messages.addError("updateAction.addUpdateRequest.unknownResource");
            }
        }
        return list(session, model);
    }

    @ExceptionHandler
    public String refused(UploadRefusedException refused, HttpServletRequest request, Model model,
            PageMessages messages) {
        messages.addErrors(refused);
        return list(request.getSession(), model);
    }

    private static String list(HttpSession session, Model model) {
        model.addAttribute("page", McedtUpdateViewModel.of(listed(session), waitingIds(session)));
        return "mcedt/update";
    }

    /** Sends what waits. What the Ministry does not confirm goes on waiting, and so does what is added in the meantime. */
    @PostMapping("/mcedt/updateSend")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String send(HttpServletRequest request, PageMessages messages) {
        HttpSession session = request.getSession();
        List<UpdateRequest> updates = beginSending(session, messages);
        if (!updates.isEmpty()) {
            send(updates, session, messages);
        }
        return RESOURCES;
    }

    private void send(List<UpdateRequest> updates, HttpSession session, PageMessages messages) {
        try {
            ResourceResult result = delegateFactory.getEDTDelegateInstance().update(updates);
            List<ResponseResult> answers = result == null ? List.of()
                    : result.getResponse().stream().filter(Objects::nonNull).toList();
            List<UpdateRequest> confirmed = confirmed(updates, answers);
            synchronized (WebUtils.getSessionMutex(session)) {
                // A content that was added for the same file in the meantime is another object, so it stays.
                getUpdateList(session).removeAll(confirmed);
            }
            String texts = answers.stream().map(McedtMessageCreator::responseResultToString)
                    .collect(Collectors.joining("\n"));
            if (confirmed.size() == updates.size()) {
                messages.addNote("updateAction.sendUpdateRequest.success", texts);
            } else {
                messages.addError("updateAction.sendUpdateRequest.partial", updates.size() - confirmed.size(),
                        updates.size(), texts);
            }
        } catch (Exception e) {
            McedtMessageCreator.addFailure(messages, "updateAction.sendUpdateRequest.failure", e);
        } finally {
            session.removeAttribute(SEND_IN_PROGRESS);
        }
    }

    /** @return what waits; nothing, with a message, if there is nothing to send or another window is sending it */
    private static List<UpdateRequest> beginSending(HttpSession session, PageMessages messages) {
        synchronized (WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(SEND_IN_PROGRESS) != null) {
                messages.addError("updateAction.sendUpdateRequest.inProgress");
                return List.of();
            }
            List<UpdateRequest> updates = List.copyOf(getUpdateList(session));
            if (updates.isEmpty()) {
                messages.addError("updateAction.sendUpdateRequest.emptyUpdates");
            } else {
                // Of a class that cannot be stored: in a restored session nobody would take the mark away.
                session.setAttribute(SEND_IN_PROGRESS, new Object());
            }
            return updates;
        }
    }

    /** The updates that the Ministry has done. One that it refuses, leaves out or answers in two ways is not among them. */
    private static List<UpdateRequest> confirmed(List<UpdateRequest> updates, List<ResponseResult> answers) {
        Set<BigInteger> done = new HashSet<>();
        Set<BigInteger> refused = new HashSet<>();
        answers.forEach(answer -> (isAccepted(answer) ? done : refused).add(answer.getResourceID()));
        done.removeAll(refused);
        return updates.stream().filter(update -> done.contains(update.getResourceID())).toList();
    }

    @PostMapping("/mcedt/updateCancel")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String cancel(HttpServletRequest request) {
        HttpSession session = request.getSession();
        synchronized (WebUtils.getSessionMutex(session)) {
            session.removeAttribute(SESSION_KEY_MCEDT_UPDATES);
            session.removeAttribute(SESSION_KEY_UPLOAD_DETAILS);
        }
        return RESOURCES;
    }

    private static List<DetailData> listed(HttpSession session) {
        Detail list = (Detail) session.getAttribute(SESSION_KEY_UPLOAD_DETAILS);
        return list == null ? List.of() : list.getData();
    }

    private static Set<BigInteger> waitingIds(HttpSession session) {
        synchronized (WebUtils.getSessionMutex(session)) {
            return getUpdateList(session).stream().map(UpdateRequest::getResourceID).collect(Collectors.toSet());
        }
    }
}
