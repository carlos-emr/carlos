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

import java.io.IOException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.DownloadData;
import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.Faultexception;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtMessageCreator;
import io.github.carlos_emr.carlos.integration.mcedt.McedtNoticeException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;

import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.getTypeList;

/**
 * Fetches every file, of every billing number, that was not fetched yet. The page shows the progress: it asks for one
 * file after the other.
 *
 * @since 2026-12-29
 */
@Controller
@RequiresPrivilege("_admin.billing")
public class AutomaticDownloadController {

    private static final String PAGE = "mcedt/mailbox/autoDownload";
    private static final String SESSION_KEY = "mcedtAutomaticDownload";

    private final DelegateFactory delegateFactory;

    /**
     * Creates the controller with the MCEDT delegate factory.
     *
     * @param delegateFactory DelegateFactory factory supplying EDT delegates
     */
    public AutomaticDownloadController(DelegateFactory delegateFactory) {
        this.delegateFactory = delegateFactory;
    }

    /** Lists the files. The numbers that the Ministry gives them say in which order they are fetched. */
    @PostMapping(value = "/mcedt/kaiautodl", params = "!method")
    public String start(HttpServletRequest request, Model model, PageMessages messages) {
        List<MailboxFile> files = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        List<String> serviceIds = ActionUtils.getServiceIds();
        if (serviceIds.isEmpty()) {
            errors.add(messages.text("resourceAction.getResourceList.fault", "MCEDT service ID is missing"));
        }
        for (String serviceId : serviceIds) {
            try {
                files.addAll(newFiles(request, serviceId, messages));
            } catch (Exception e) {
                errors.add(messages.text("resourceAction.getResourceList.serviceFault", serviceId,
                        McedtMessageCreator.reason(messages, e)));
            }
        }
        files.sort(Comparator.comparing(MailboxFile::id));
        AutomaticDownload download = new AutomaticDownload(files, errors);
        request.getSession().setAttribute(SESSION_KEY, download); // nosemgrep: tainted-session-from-http-request -- MCEDT resource list from EDT service response
        return page(download, model, messages);
    }

    /**
     * The files of one billing number that the automatic download has not fetched yet.
     *
     * <p>The service answers one page of its list at a time and the newest files come first. All pages
     * are read before any file is fetched: a file fetched from the first page moves the checkpoint past
     * the files of a page that could not be read, and nothing would offer those again.</p>
     *
     * @throws McedtNoticeException when the Ministry refuses a page of the list or sends none
     */
    private List<MailboxFile> newFiles(HttpServletRequest request, String serviceId,
            PageMessages messages) throws IOException, Faultexception {
        EDTDelegate service = delegateFactory.getEDTDelegateInstance(serviceId);
        BigInteger newestFetched = MailboxCheckpoint.newest(serviceId);
        // By file number: a file that arrives while the pages are read moves others to the next page.
        Map<BigInteger, DetailData> files = new TreeMap<>();
        BigInteger pages = BigInteger.ONE;
        for (BigInteger page = BigInteger.ONE; page.compareTo(pages) <= 0; page = page.add(BigInteger.ONE)) {
            Detail list = service.list(null, ResourceStatus.DOWNLOADABLE, page);
            if (list == null || list.getResultSize() == null) {
                String refusal = MailboxPage.refusal(list);
                if (refusal == null && page.equals(BigInteger.ONE)) {
                    return List.of();
                }
                throw new McedtNoticeException(refusal == null
                        ? messages.text("resourceAction.getResourceList.missingPage", page.toString(), pages.toString())
                        : refusal);
            }
            pages = list.getResultSize();
            list.getData().stream().filter(file -> isNewer(file, newestFetched))
                    .forEach(file -> files.put(file.getResourceID(), file));
        }
        TypeListResult types = getTypeList(request, service, messages);
        return files.values().stream().map(file -> MailboxFile.of(file, types, serviceId)).toList();
    }

    private static boolean isNewer(DetailData file, BigInteger newestFetched) {
        return file.getResourceID() != null && file.getResourceID().compareTo(newestFetched) > 0;
    }

    @PostMapping("/mcedt/kaiautodlDownload")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String fetchNext(HttpServletRequest request, Model model, PageMessages messages) {
        AutomaticDownload download = (AutomaticDownload) request.getSession().getAttribute(SESSION_KEY);
        if (download == null) {
            messages.addError("resourceAction.download.listEnded");
            model.addAttribute("page", AutomaticDownloadViewModel.empty());
            return PAGE;
        }
        // A page that is reloaded while its step runs asks for the step again, and a file must not be saved twice.
        synchronized (download) {
            MailboxFile next = download.getCurrent();
            if (next != null) {
                fetch(next, download, messages);
            }
        }
        return page(download, model, messages);
    }

    private void fetch(MailboxFile file, AutomaticDownload download, PageMessages messages) {
        try {
            save(file, download, messages);
            // The file is in the inbox now, whatever becomes of the checkpoint.
            download.currentFetched();
            // Do NOT swallow a failure: the checkpoint is what the next run resumes from. Losing it
            // silently re-downloads files already fetched, so the run reports failure instead.
            MailboxCheckpoint.advance(file.serviceId(), file.id());
        } catch (Exception e) {
            download.stop(messages.text("resourceAction.download.fault", McedtMessageCreator.reason(messages, e)));
        }
    }

    private void save(MailboxFile file, AutomaticDownload download, PageMessages messages)
            throws IOException, Faultexception {
        DownloadResult result = delegateFactory.getEDTDelegateInstance(file.serviceId()).download(List.of(file.id()));
        boolean received = false;
        for (DownloadData content : result.getData()) {
            // Only the requested file: the checkpoint says nothing about another one, so that would be saved again later.
            if (content != null && content.getContent() != null && file.id().equals(content.getResourceID())) {
                String notice = Inbox.save(content, messages);
                if (notice != null) {
                    download.addNotice(notice);
                }
                received = true;
            }
        }
        if (!received) {
            // Not moving on is what offers the file again: the next file would move the checkpoint past it.
            throw new McedtNoticeException(messages.text("resourceAction.download.noContent",
                    file.name(), McedtMessageCreator.downloadResultToString(result)));
        }
    }

    /** Every page repeats what the pages before it had to say, because each page but the last is replaced at once. */
    private static String page(AutomaticDownload download, Model model, PageMessages messages) {
        download.errors().forEach(messages::addErrorText);
        download.notices().forEach(messages::addNoteText);
        model.addAttribute("page", AutomaticDownloadViewModel.of(download));
        return PAGE;
    }
}
