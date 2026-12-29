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
import java.util.TreeMap;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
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
public class DownloadController extends PageSupport {
    /**
     * What the pages of one automatic download have to say. Each page sends the next step as soon as it
     * is shown, so only the last one can be read.
     */
    private static final String SESSION_KEY_AUTO_ERRORS = "mcedtAutoDownloadErrors";
    private static final String SESSION_KEY_AUTO_NOTICES = "mcedtAutoDownloadNotices";

    private static Logger logger = MiscUtils.getLogger();

    @RequestMapping(path = "/mcedt/kaiautodl", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/mcedt/mailbox/autoDownload.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/mcedt/mailbox/autoDownload.jsp")
    @Outcome(name = "cancel", forward = "/mcedt/kaimcedt")
    public String kaiautodl(HttpServletRequest request, PageMessages messages) throws Exception {
        return execute(request, messages);
    }

    @RequestMapping(path = "/mcedt/download", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/mcedt/mailbox/index.jsp?tab=download")
    @Outcome(name = "error", view = "/WEB-INF/jsp/mcedt/mailbox/index.jsp?tab=download")
    public String mcedtDownload(HttpServletRequest request, Model model, PageMessages messages) throws Exception {
        String outcome = execute(request, messages);
        showFilter(model);
        return outcome;
    }

    /** What the lists of the page are filtered by. */
    private void showFilter(Model model) {
        model.addAttribute("pageNo", pageNo);
        model.addAttribute("resourceStatusValues", getResourceStatusValues());
        model.addAttribute("resourceType", resourceType);
        model.addAttribute("serviceId", serviceId);
        model.addAttribute("status", status);
    }

    public String execute(HttpServletRequest request, PageMessages messages) throws Exception {
        McedtSecurity.requireRead(request);
        String method = request.getParameter("method");
        if ("download".equals(method) || "userDownload".equals(method)) {
            McedtSecurity.requireWrite(request);
            McedtSecurity.requirePost(request);
        }
        if ("download".equals(method)) {
            return download(request, messages);
        } else if ("cancel".equals(method)) {
            return cancel(request);
        } else if ("userDownload".equals(method)) {
            return userDownload(request, messages);
        } else if ("changeDisplay".equals(method)) {
            return changeDisplay(request, messages);
        }

        try {
            if (request.getSession().getAttribute("resourceTypeList") == null) {
                EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance();
                this.setTypeListResult(getTypeList(request, messages, delegate));
                request.getSession().setAttribute("resourceTypeList", this.getTypeListResult()); // nosemgrep: tainted-session-from-http-request -- MCEDT type list from EDT service response
            } else {
                this.setTypeListResult((TypeListResult) request.getSession().getAttribute("resourceTypeList"));
            }
            listNewFiles(request, messages);
        } catch (Exception e) {
            logger.error("Unable to load resource list ", e);
            String errorMessage = McedtMessageCreator.exceptionToString(e);
            messages.addError("resourceAction.getResourceList.fault", errorMessage);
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
        request.getSession().setAttribute("resourceID", files.getFirst().getResourceID()); // nosemgrep: tainted-session-from-http-request -- resource ID from EDT service response object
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

    /** Leaves no file for the page to ask for and nothing for a later page to show again. */
    private void endAutomaticDownload(HttpServletRequest request) {
        ActionUtils.removeResourceList(request);
        request.getSession().removeAttribute("resourceID");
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
        Collections.sort(ids);
        if (ids.isEmpty()) {
            messages.addError("resourceAction.getResourceList.fault", "No resource selected for download.");
            return SUCCESS;
        }

        shownUntilFinished(request, SESSION_KEY_AUTO_ERRORS).forEach(messages::addErrorText);
        shownUntilFinished(request, SESSION_KEY_AUTO_NOTICES).forEach(messages::addNoteText);
        List<DetailDataCustom> resourceList = ActionUtils.getResourceList(request);
        DetailDataCustom requested = resourceList == null ? null : resourceList.stream()
                .filter(resource -> resource.getResourceID().equals(ids.getFirst())).findFirst().orElse(null);
        if (requested == null) {
            // The list ended with its last file, an error or the session. Without it nothing says for
            // which billing number the file is.
            endAutomaticDownload(request);
            messages.addError("resourceAction.download.listEnded");
            return ERROR;
        }

        try {
            EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(requested.getServiceId());

            DownloadResult downloadResult = delegate.download(ids);

            //----------start to save file
            boolean received = false;
            for (DownloadData d : downloadResult.getData()) {
                if (d == null || d.getContent() == null) continue;
                String notice = saveInInbox(messages, d);
                if (notice != null) {
                    messages.addNoteText(notice);
                    showUntilFinished(request, SESSION_KEY_AUTO_NOTICES, notice);
                }
                received |= requested.getResourceID().equals(d.getResourceID());
            }
            //----------end of saving file
            if (!received) {
                // Not moving on is what offers the file again: the next file would move the checkpoint past it.
                throw new IllegalStateException(messages.text("resourceAction.download.noContent",
                        requested.getDescription(), McedtMessageCreator.downloadResultToString(downloadResult)));
            }
            // Do NOT swallow a failure: the checkpoint is what the next run resumes from. Losing it
            // silently re-downloads files already fetched, so the run reports failure instead.
            MailboxCheckpoint.advance(requested.getServiceId(), requested.getResourceID());
            requested.setDownloadStatus("Download Completed");

            // The first file still to fetch, not the next one "Waiting": a page sent twice has already
            // marked a file as "Downloading", and a newer file would move the checkpoint past it.
            DetailDataCustom next = resourceList.stream()
                    .filter(resource -> !"Download Completed".equals(resource.getDownloadStatus())).findFirst().orElse(null);
            if (next == null) {
                endAutomaticDownload(request);
            } else {
                next.setDownloadStatus("Downloading");
                request.getSession().setAttribute("resourceID", next.getResourceID()); // nosemgrep: tainted-session-from-http-request -- resource ID from EDT service response object
            }
        } catch (Exception e) {
            endAutomaticDownload(request);
            logger.error("Unable to load resource list ", e);
            String errorMessage = McedtMessageCreator.exceptionToString(e);
            messages.addError("resourceAction.getResourceList.fault", errorMessage);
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
        // BillingDocumentErrorReportUploadController dispatches on startsWith("L") — so a <resourceID>_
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

    public String userDownload(HttpServletRequest request, PageMessages messages) throws Exception {
        List<BigInteger> ids = getResourceIds(request);
        Collections.sort(ids);
        if (ids.isEmpty()) {
            messages.addError("resourceAction.getResourceList.fault", "No resource selected for download.");
            return "error";
        }
        DownloadResult downloadResult = null;

        try {
            EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(this.getServiceId() == null ? ActionUtils.getDefaultServiceId() : this.getServiceId());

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
            messages.addError("resourceAction.getResourceList.fault", errorMessage);
            return "error";
        }

        return SUCCESS;
    }

    public String changeDisplay(HttpServletRequest request, PageMessages messages) throws Exception {
        var resourceList = getResourceList(request, messages);

        request.getSession().setAttribute("resourceListDL", resourceList); // nosemgrep: tainted-session-from-http-request -- MCEDT resource list from EDT service response

        return SUCCESS;
    }

    private ArrayList<DetailDataCustom> getResourceList(HttpServletRequest request, PageMessages messages) {
        Detail result = ActionUtils.getDetails(request);
        var resourceList = new ArrayList<DetailDataCustom>();

        if (result == null) {
            try {
                String resourceType = this.getResourceType();
                if (resourceType != null && resourceType.trim().isEmpty()) {
                    resourceType = null;
                }

                EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(this.getServiceId());
                result = delegate.list(resourceType, ResourceStatus.DOWNLOADABLE, this.getPageNoAsBigInt());

                if (request.getSession().getAttribute("resourceTypeList") == null) {
                    this.setTypeListResult(ActionUtils.getTypeList(request, delegate));
                    request.getSession().setAttribute("resourceTypeList", this.getTypeListResult()); // nosemgrep: tainted-session-from-http-request -- MCEDT type list from EDT service response
                } else {
                    this.setTypeListResult((TypeListResult) request.getSession().getAttribute("resourceTypeList"));
                }

                request.getSession().setAttribute("resultSize", result == null ? null : result.getResultSize());
                if (result == null) return resourceList;
                if (result.getResultSize() == null) {
                    // A denied list can contain a ministry message in the first row.
                    if (!result.getData().isEmpty() && result.getData().getFirst().getResult() != null) {
                        String message = result.getData().getFirst().getResult().getMsg();
                        messages.addError("resourceAction.getResourceList.fault", message);
                    }
                    return resourceList;
                }
                var form = new ResourceForm();
                form.setTypeListResult(getTypeListResult());
                form.setServiceIdSent(getServiceId());
                for (DetailData row : result.getData()) {
                    resourceList.add(ActionUtils.mapDetailData(form, new DetailDataCustom(), row));
                }
            } catch (Exception e) {
                logger.error("Unable to load resource list ", e);
                resourceList.clear();
                request.getSession().removeAttribute("resultSize");
                messages.addError("resourceAction.getResourceList.fault", McedtMessageCreator.exceptionToString(e));
            }
        }
        return resourceList;
    }

    @FormField
    private String resourceType;
    @FormField
    private String status;
    @FormField
    private Integer pageNo;
    @FormField
    private String serviceId;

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

    public String getResourceType() {
        return resourceType;
    }

    public void setResourceType(String resourceType) {
        this.resourceType = resourceType;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getPageNo() {
        return pageNo;
    }

    public void setPageNo(Integer pageNo) {
        this.pageNo = pageNo;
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

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public ResourceStatus getStatusAsResourceStatus() {
        if (getStatus() == null) {
            return null;
        }

        for (ResourceStatus r : ResourceStatus.values()) {
            if (r.name().equalsIgnoreCase(getStatus())) {
                return r;
            }
        }

        return null;
    }

    public BigInteger getPageNoAsBigInt() {
        if (getPageNo() == null) {
            return null;
        }
        return BigInteger.valueOf(getPageNo().longValue());
    }

    public String getServiceId() {
        return serviceId;
    }

    public void setServiceId(String serviceId) {
        this.serviceId = serviceId;
    }

}
