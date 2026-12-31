/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;


import java.io.File;
import java.io.IOException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtMessageCreator;
import io.github.carlos_emr.carlos.integration.mcedt.McedtSecurity;
import io.github.carlos_emr.carlos.integration.mcedt.ResourceForm;

import io.github.carlos_emr.CarlosProperties;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.DownloadData;
import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListData;
import ca.ontario.health.edt.TypeListResult;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
@RequiresPrivilege("_admin.billing")
public class DownloadController extends PageSupport {

    private static final String DOWNLOAD_OPERATION = "download";
    private static final String USER_DOWNLOAD_OPERATION = "userDownload";
    private static final String SESSION_KEY_TYPES = "resourceTypeList";
    private static final String LIST_FAULT_KEY = "resourceAction.getResourceList.fault";
    private static final String SESSION_KEY_RESOURCE_ID = "resourceID";

    /**
     * What the pages of one automatic download have to say. Each page sends the next step as soon as it
     * is shown, so only the last one can be read.
     */
    private static final String SESSION_KEY_AUTO_ERRORS = "mcedtAutoDownloadErrors";
    private static final String SESSION_KEY_AUTO_NOTICES = "mcedtAutoDownloadNotices";
    private static final String DOWNLOAD_COMPLETED = "Download Completed";
    private static final Set<String> DOWNLOAD_OPERATIONS = Set.of(USER_DOWNLOAD_OPERATION, "changeDisplay");

    private static Logger logger = MiscUtils.getLogger();

    @GetOrPostMapping("/mcedt/kaiautodl")
    @Outcome(view = "/WEB-INF/jsp/mcedt/mailbox/autoDownload.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/mcedt/mailbox/autoDownload.jsp")
    @Outcome(name = "cancel", forward = "/mcedt/kaimcedt")
    public String kaiautodl(HttpServletRequest request, @ModelAttribute DownloadForm form,
            PageMessages messages) throws Exception {
        return execute(request, form, messages);
    }

    @GetOrPostMapping("/mcedt/download")
    @Outcome(view = "/WEB-INF/jsp/mcedt/mailbox/index.jsp?tab=download")
    @Outcome(name = "error", view = "/WEB-INF/jsp/mcedt/mailbox/index.jsp?tab=download")
    public String mcedtDownload(HttpServletRequest request, @ModelAttribute DownloadForm form,
            Model model, PageMessages messages) throws Exception {
        String[] operations = request.getParameterValues("method");
        if (operations == null || operations.length != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (DOWNLOAD_OPERATION.equals(operations[0])) {
            // Keep the verb, right and malformed ID responses without advancing or ending an automatic run.
            McedtSecurity.requireWrite(request);
            McedtSecurity.requirePost(request);
            getResourceIds(request);
        }
        if (!DOWNLOAD_OPERATIONS.contains(operations[0])) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String outcome = execute(request, form, messages);
        showFilter(form, model);
        return outcome;
    }

    /** What the lists of the page are filtered by. */
    private void showFilter(DownloadForm form, Model model) {
        model.addAttribute("pageNo", form.getPageNo());
        model.addAttribute("resourceStatusValues", getResourceStatusValues());
        model.addAttribute("resourceType", form.getResourceType());
        model.addAttribute("serviceId", form.getServiceId());
        model.addAttribute("status", form.getStatus());
    }

    public String execute(HttpServletRequest request, DownloadForm form, PageMessages messages) throws Exception {
        String method = request.getParameter("method");
        if (DOWNLOAD_OPERATION.equals(method) || USER_DOWNLOAD_OPERATION.equals(method)) {
            McedtSecurity.requireWrite(request);
            McedtSecurity.requirePost(request);
        }
        if (DOWNLOAD_OPERATION.equals(method)) {
            return download(request, messages);
        } else if ("cancel".equals(method)) {
            return cancel(request);
        } else if (USER_DOWNLOAD_OPERATION.equals(method)) {
            return userDownload(request, form, messages);
        } else if ("changeDisplay".equals(method)) {
            return changeDisplay(request, form, messages);
        }

        try {
            if (request.getSession().getAttribute(SESSION_KEY_TYPES) == null) {
                EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance();
                this.setTypeListResult(getTypeList(request, messages, delegate));
                request.getSession().setAttribute(SESSION_KEY_TYPES, this.getTypeListResult()); // nosemgrep: tainted-session-from-http-request -- MCEDT type list from EDT service response
            } else {
                this.setTypeListResult((TypeListResult) request.getSession().getAttribute(SESSION_KEY_TYPES));
            }
            listNewFiles(request, messages);
        } catch (Exception e) {
            logger.error("Unable to load resource list ", e);
            String errorMessage = McedtMessageCreator.exceptionToString(e);
            messages.addError(LIST_FAULT_KEY, errorMessage);
            return SUCCESS;
        }

        return SUCCESS;
    }

    /** Starts an automatic download of every file, of every billing number, that it has not fetched yet. */
    private void listNewFiles(HttpServletRequest request, PageMessages messages) {
        endAutomaticDownload(request);
        List<DetailDataCustom> files = new ArrayList<>();
        for (String serviceId : ActionUtils.getServiceIds()) {
            try {
                files.addAll(newFiles(messages, serviceId));
            } catch (Exception e) {
                logger.error("Unable to list the MCEDT files of billing number {}", LogSafe.sanitize(serviceId), e);
                String error = messages.text("resourceAction.getResourceList.serviceFault",
                        serviceId, McedtMessageCreator.exceptionToString(e));
                messages.addErrorText(error);
                showUntilFinished(request, SESSION_KEY_AUTO_ERRORS, error);
            }
        }
        this.setData(files);
        if (files.isEmpty()) {
            endAutomaticDownload(request);
            return;
        }
        files.sort(DetailDataCustom.ResourceIdComparator);
        //setting the first element to downloading to view on the jsp
        files.getFirst().setDownloadStatus("Downloading");
        request.getSession().setAttribute("resourceList", files); // nosemgrep: tainted-session-from-http-request -- MCEDT resource list from EDT service response
        request.getSession().setAttribute(SESSION_KEY_RESOURCE_ID, files.getFirst().getResourceID()); // nosemgrep: tainted-session-from-http-request -- resource ID from EDT service response object
    }

    /**
     * The files of one billing number that the automatic download has not fetched yet.
     *
     * <p>The service answers one page of its list at a time and the newest files come first. All pages
     * are read before any file is fetched: a file fetched from the first page moves the checkpoint past
     * the files of a page that could not be read, and nothing would offer those again.</p>
     *
     * @throws Exception when any page of the list could not be read
     */
    private Collection<DetailDataCustom> newFiles(PageMessages messages, String serviceId) throws Exception {
        EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(serviceId);
        BigInteger newestFetched = MailboxCheckpoint.newest(serviceId);
        // By file number: a file that arrives while the pages are read moves others to the next page.
        Map<BigInteger, DetailDataCustom> files = new TreeMap<>();
        BigInteger pages = BigInteger.ONE;
        for (BigInteger page = BigInteger.ONE; page.compareTo(pages) <= 0; page = page.add(BigInteger.ONE)) {
            Detail list = delegate.list(null, ResourceStatus.DOWNLOADABLE, page);
            if (list == null || list.getResultSize() == null) {
                String refusal = ministryMessage(list);
                if (refusal == null && page.equals(BigInteger.ONE)) {
                    return files.values();
                }
                throw new IllegalStateException(refusal == null
                        ? messages.text("resourceAction.getResourceList.missingPage", page.toString(), pages.toString())
                        : refusal);
            }
            pages = list.getResultSize();
            for (DetailData file : list.getData()) {
                if (file.getResourceID() != null && file.getResourceID().compareTo(newestFetched) > 0) {
                    files.put(file.getResourceID(), waitingFile(serviceId, file));
                }
            }
        }
        return files.values();
    }

    /** What the ministry said instead of sending a list: a refusal comes as the result of the first row. */
    private static String ministryMessage(Detail list) {
        if (list == null || list.getData().isEmpty() || list.getData().getFirst().getResult() == null) {
            return null;
        }
        return list.getData().getFirst().getResult().getMsg();
    }

    private DetailDataCustom waitingFile(String serviceId, DetailData file) {
        DetailDataCustom waiting = new DetailDataCustom();
        waiting.setCreateTimestamp(file.getCreateTimestamp());
        waiting.setDescription(file.getDescription());
        waiting.setModifyTimestamp(file.getModifyTimestamp());
        waiting.setResourceID(file.getResourceID());
        waiting.setResourceType(getTypeDescription(file.getResourceType()));
        waiting.setResult(file.getResult());
        waiting.setStatus(file.getStatus());
        waiting.setDownloadStatus("Waiting");
        waiting.setServiceId(serviceId);
        return waiting;
    }

    /** Shows a text again on every later page of this automatic download. */
    private void showUntilFinished(HttpServletRequest request, String key, String text) {
        ArrayList<String> texts = shownUntilFinished(request, key);
        texts.add(text);
        request.getSession().setAttribute(key, texts); // nosemgrep: tainted-session-from-http-request -- text from the message bundle and the EDT service response
    }

    private ArrayList<String> shownUntilFinished(HttpServletRequest request, String key) {
        ArrayList<String> texts = new ArrayList<>();
        if (request.getSession().getAttribute(key) instanceof List<?> kept) { // NOSONAR javabugs:S2259 - getSession() never returns null
            kept.forEach(text -> texts.add((String) text));
        }
        return texts;
    }

    /**
     * Count each row once, even if its page was posted twice. The current file may have been saved
     * before a checkpoint failure. Keep the totals only on the response that ends this run.
     */
    private void reportAndEndAutomaticDownload(HttpServletRequest request, List<DetailDataCustom> files,
            DetailDataCustom savedThisStep) {
        long saved = files.stream()
                .filter(file -> file == savedThisStep || DOWNLOAD_COMPLETED.equals(file.getDownloadStatus()))
                .count();
        request.setAttribute("mcedtSavedCount", saved);
        request.setAttribute("mcedtRemainingCount", files.size() - saved);
        endAutomaticDownload(request);
    }

    /** Leaves no file for the page to ask for and nothing for a later page to show again. */
    private void endAutomaticDownload(HttpServletRequest request) {
        ActionUtils.removeResourceList(request);
        request.getSession().removeAttribute(SESSION_KEY_RESOURCE_ID);
        request.getSession().removeAttribute(SESSION_KEY_AUTO_ERRORS);
        request.getSession().removeAttribute(SESSION_KEY_AUTO_NOTICES);
    }

    private TypeListResult getTypeList(HttpServletRequest request, PageMessages messages, EDTDelegate delegate) {
        TypeListResult result = ActionUtils.getTypeList(request);
        if (result == null) {
            try {
                result = delegate.getTypeList();
                ActionUtils.setTypeList(request, result);
            } catch (Exception e) {
                logger.error("Unable to load type list", e);
                String errorMessage = McedtMessageCreator.exceptionToString(e);
                messages.addError("resourceAction.getTypeList.fault", errorMessage);
            }
        }
        return result;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String getTypeDescription(String typeCode) {
        String typeDesc = "";
        // Without the list of types the files can still be fetched; the table shows their codes.
        if (typeCode == null || this.getTypeListResult() == null) return typeCode;
        for (TypeListData typeListData : this.getTypeListResult().getData()) {
            if (typeListData.getResourceType().trim().equalsIgnoreCase(typeCode.trim())) {
                typeDesc = typeListData.getDescriptionEn();
                break;
            }
        }
        return typeDesc;
    }

    public String download(HttpServletRequest request, PageMessages messages) throws Exception {
        List<BigInteger> ids = getResourceIds(request);
        shownUntilFinished(request, SESSION_KEY_AUTO_ERRORS).forEach(messages::addErrorText);
        shownUntilFinished(request, SESSION_KEY_AUTO_NOTICES).forEach(messages::addNoteText);
        List<DetailDataCustom> resourceList = ActionUtils.getResourceList(request);
        // The automatic page posts one file per checkpoint. Only userDownload supports a selection.
        DetailDataCustom requested = resourceList == null || ids.size() != 1 ? null : resourceList.stream()
                .filter(resource -> resource.getResourceID().equals(ids.getFirst())).findFirst().orElse(null);
        if (requested == null) {
            if (resourceList == null) {
                endAutomaticDownload(request);
            } else {
                reportAndEndAutomaticDownload(request, resourceList, null);
            }
            messages.addError("resourceAction.download.listEnded");
            return ERROR;
        }

        DetailDataCustom savedThisStep = null;
        try {
            EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(requested.getServiceId());

            DownloadResult downloadResult = delegate.download(ids);

            //----------start to save file
            for (DownloadData d : downloadResult.getData()) {
                if (d == null || d.getContent() == null || !requested.getResourceID().equals(d.getResourceID())) {
                    continue;
                }
                String notice = saveInInbox(messages, d);
                savedThisStep = requested;
                if (notice != null) {
                    messages.addNoteText(notice);
                    showUntilFinished(request, SESSION_KEY_AUTO_NOTICES, notice);
                }
            }
            //----------end of saving file
            if (savedThisStep == null) {
                // Not moving on is what offers the file again: the next file would move the checkpoint past it.
                throw new IllegalStateException(messages.text("resourceAction.download.noContent",
                        requested.getDescription(), McedtMessageCreator.downloadResultToString(downloadResult)));
            }
            // Do NOT swallow a failure: the checkpoint is what the next run resumes from. Losing it
            // silently re-downloads files already fetched, so the run reports failure instead.
            MailboxCheckpoint.advance(requested.getServiceId(), requested.getResourceID());
            requested.setDownloadStatus(DOWNLOAD_COMPLETED);

            // The first file still to fetch, not the next one "Waiting": a page sent twice has already
            // marked a file as "Downloading", and a newer file would move the checkpoint past it.
            DetailDataCustom next = resourceList.stream()
                    .filter(resource -> !DOWNLOAD_COMPLETED.equals(resource.getDownloadStatus())).findFirst().orElse(null);
            if (next == null) {
                reportAndEndAutomaticDownload(request, resourceList, savedThisStep);
            } else {
                next.setDownloadStatus("Downloading");
                request.getSession().setAttribute(SESSION_KEY_RESOURCE_ID, next.getResourceID()); // nosemgrep: tainted-session-from-http-request -- resource ID from EDT service response object
            }
        } catch (Exception e) {
            reportAndEndAutomaticDownload(request, resourceList, savedThisStep);
            logger.error("Unable to load resource list ", e);
            String errorMessage = McedtMessageCreator.exceptionToString(e);
            messages.addError(LIST_FAULT_KEY, errorMessage);
            // Return ERROR, not SUCCESS: a failed download must not resolve to the success result
            // (which reads as a completed download). The error result renders the same download tab
            // so the action error is shown to the user.
            return ERROR;
        }

        //return null;
        return SUCCESS;
    }

    /**
     * Saves a ministry file in the inbox. Returns what the user has to know when the inbox already held
     * a different file of that name, otherwise {@code null}.
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private String saveInInbox(PageMessages messages, DownloadData file) throws IOException {
        File inboxDir = PathValidationUtils.validateConfiguredDirectory(
                CarlosProperties.getInstance().getProperty("ONEDT_INBOX"), "ONEDT_INBOX");
        // Keep the ministry filename as delivered (bare description). Ontario MOH consumers parse it
        // positionally — OnMohLReportController selects its stylesheet on substring(2,4)=="OU",
        // MohReportImportService dispatches on startsWith("L") — so a <resourceID>_
        // prefix silently breaks both. validatePath re-confines the name to inboxDir and strips traversal.
        String name = PathValidationUtils.validatePath(file.getDescription(), inboxDir).getName();
        String saved = MohFileStore.storeDownload(file.getContent(), name, inboxDir);
        return saved.equals(name) ? null
                : messages.text("resourceAction.download.nameTaken", name, saved);
    }

    static List<BigInteger> getResourceIds(HttpServletRequest request) {
        return io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.getResourceIds(request);
    }

    public String cancel(HttpServletRequest request) throws Exception {
        endAutomaticDownload(request);
        return "cancel";
    }

    public String userDownload(HttpServletRequest request, DownloadForm form, PageMessages messages) throws Exception {
        List<BigInteger> ids = getResourceIds(request);
        Collections.sort(ids);
        if (ids.isEmpty()) {
            messages.addError(LIST_FAULT_KEY, "No resource selected for download.");
            return "error";
        }
        DownloadResult downloadResult = null;

        try {
            EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(form.getServiceId() == null ? ActionUtils.getDefaultServiceId() : form.getServiceId());

            downloadResult = delegate.download(ids);

            //----------start to save file
            for (DownloadData d : downloadResult.getData()) {
                if (d == null || d.getContent() == null) {
                    continue;
                }
                String notice = saveInInbox(messages, d);
                if (notice != null) {
                    messages.addNoteText(notice);
                }
            }
            //----------end of saving file
            messages.addNote("resourceAction.submit.success", McedtMessageCreator.downloadResultToString(downloadResult));

        } catch (Exception e) {
            logger.error("Unable to load resource list ", e);
            String errorMessage = McedtMessageCreator.exceptionToString(e);
            messages.addError(LIST_FAULT_KEY, errorMessage);
            return "error";
        }

        return SUCCESS;
    }

    public String changeDisplay(HttpServletRequest request, DownloadForm form, PageMessages messages) {
        var resourceList = getResourceList(request, form, messages);

        request.getSession().setAttribute("resourceListDL", resourceList); // nosemgrep: tainted-session-from-http-request -- MCEDT resource list from EDT service response

        return SUCCESS;
    }

    private ArrayList<DetailDataCustom> getResourceList(HttpServletRequest request, DownloadForm downloadForm,
            PageMessages messages) {
        Detail result = ActionUtils.getDetails(request);
        var resourceList = new ArrayList<DetailDataCustom>();

        if (result == null) {
            try {
                String resourceType = downloadForm.getResourceType();
                if (resourceType != null && resourceType.trim().isEmpty()) {
                    resourceType = null;
                }

                EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(downloadForm.getServiceId());
                result = delegate.list(resourceType, ResourceStatus.DOWNLOADABLE, downloadForm.getPageNoAsBigInt());

                if (request.getSession().getAttribute(SESSION_KEY_TYPES) == null) {
                    this.setTypeListResult(ActionUtils.getTypeList(request, delegate));
                    request.getSession().setAttribute(SESSION_KEY_TYPES, this.getTypeListResult()); // nosemgrep: tainted-session-from-http-request -- MCEDT type list from EDT service response
                } else {
                    this.setTypeListResult((TypeListResult) request.getSession().getAttribute(SESSION_KEY_TYPES));
                }

                request.getSession().setAttribute("resultSize", result == null ? null : result.getResultSize());
                if (result == null) return resourceList;
                if (result.getResultSize() == null) {
                    // A denied list can contain a ministry message in the first row.
                    if (!result.getData().isEmpty() && result.getData().getFirst().getResult() != null) {
                        String message = result.getData().getFirst().getResult().getMsg();
                        messages.addError(LIST_FAULT_KEY, message);
                    }
                    return resourceList;
                }
                var form = new ResourceForm();
                form.setTypeListResult(getTypeListResult());
                form.setServiceIdSent(downloadForm.getServiceId());
                for (DetailData row : result.getData()) {
                    resourceList.add(ActionUtils.mapDetailData(form, new DetailDataCustom(), row));
                }
            } catch (Exception e) {
                logger.error("Unable to load resource list ", e);
                resourceList.clear();
                request.getSession().removeAttribute("resultSize");
                messages.addError(LIST_FAULT_KEY, McedtMessageCreator.exceptionToString(e));
            }
        }
        return resourceList;
    }

    private TypeListResult typeListResult;
    private Detail detail;

    private List<DetailDataCustom> data = new ArrayList<DetailDataCustom>();

    public TypeListResult getTypeListResult() {
        return typeListResult;
    }

    public void setTypeListResult(TypeListResult typeListResult) {
        this.typeListResult = typeListResult;
    }

    public Detail getDetail() {
        return detail;
    }

    public void setDetail(Detail detail) {
        this.detail = detail;
    }

    public List<DetailDataCustom> getData() {
        return data;
    }

    public void setData(List<DetailDataCustom> data) {
        this.data = data;
    }

    public List<String> getResourceStatusValues() {
        List<String> result = new ArrayList<String>();
        for (ResourceStatus r : ResourceStatus.values()) {
            char[] name = r.name().toCharArray();
            name[0] = Character.toUpperCase(name[0]);
            result.add(new String(name));
        }
        return result;
    }
}
