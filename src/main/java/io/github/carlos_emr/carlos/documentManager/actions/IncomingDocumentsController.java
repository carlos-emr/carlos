/**
 * Copyright (c) 2012- Centre de Medecine Integree
 * <p>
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
 * This software was written for
 * Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.IncomingDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentPreferencesService;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentPreferencesService.Preferences;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentsViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentsViewModelAssembler.Selection;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The page for documents that have come in by fax, by mail or as a file and are not filed yet: it shows them one after
 * the other, and turns, removes or takes out their pages.
 *
 * <p>A change is made only to the content that the user has seen, and is answered with the page again.
 * {@link IncomingDocumentPreviewController} sends the content of the frame.</p>
 */
@Controller
public class IncomingDocumentsController {

    /**
     * The fields of the page.
     *
     * @param queueId the queue of this window; without it the one that the user opens first
     * @param pdfNo the place of the document in its folder, from 1
     * @param sourceRevision the content that the user has seen
     * @param imageType how this window shows a document
     * @param defaultQueue the queue that the user has just chosen, for this window and the next ones;
     *         {@code defaultImageType} and {@code defaultEntryMode} are the same for the two other lists
     */
    public record Form(String queueId, String pdfDir, String pdfNo, String pdfName, String pdfPageNumber,
            String pdfExtractPageNumber, String sourceRevision, String lastdemographic_no, String imageType,
            String entryMode, String defaultQueue, String defaultImageType, String defaultEntryMode) {
    }

    /** Who asks, and where the answer goes. */
    private record Exchange(LoggedInInfo user, Model model, HttpServletRequest request, HttpServletResponse response) {
    }

    /**
     * One change of the open document.
     *
     * @param address where the page sends it, for the next try when all places are taken
     * @param refusal the message if it cannot be made, and the page it names, if any
     */
    private record Change(String address, String refusal, String page, IncomingDocUtil.PageEdit edit) {
    }

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String LAST_PATIENTS = "LastPatientsBean";
    private static final int PATIENTS_KEPT = 3;
    private static final Set<Integer> TURNS = Set.of(90, 180, -90);

    private final IncomingDocumentsViewModelAssembler documents;
    private final IncomingDocumentPreferencesService preferences;
    private final SecurityInfoManager securityInfoManager;

    public IncomingDocumentsController(IncomingDocumentsViewModelAssembler documents,
            IncomingDocumentPreferencesService preferences, SecurityInfoManager securityInfoManager) {
        this.documents = documents;
        this.preferences = preferences;
        this.securityInfoManager = securityInfoManager;
    }

    @GetMapping(path = "/documentManager/ViewIncomingDocs", params = "!pdfAction")
    @RequiresPrivilege("_edoc")
    public String show(@ModelAttribute Form form, LoggedInInfo user, Model model, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        return page(form, "", new Exchange(user, model, request, response));
    }

    /** Another document, or another choice in one of the three lists of the page, which is kept for the next time. */
    @PostMapping(path = "/documentManager/ViewIncomingDocs", params = "!pdfAction")
    @RequiresPrivilege("_edoc")
    public String choose(@ModelAttribute Form form, LoggedInInfo user, Model model, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        String providerNo = user.getLoggedInProviderNo();
        String queue = form.defaultQueue();
        String viewAs = form.defaultImageType();
        String entryMode = form.defaultEntryMode();
        if (viewAs != null && !IncomingDocumentPreferencesService.isView(viewAs)
                || entryMode != null && !IncomingDocumentPreferencesService.isEntryMode(entryMode)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (queue != null) {
            IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, user, queue);
            preferences.chooseQueue(providerNo, queue);
        }
        if (viewAs != null) {
            preferences.chooseView(providerNo, viewAs);
        }
        if (entryMode != null) {
            preferences.chooseEntryMode(providerNo, entryMode);
        }
        return page(form, "", new Exchange(user, model, request, response));
    }

    // --- changes of the open document -------------------------------------------------------------------------------

    @PostMapping("/documentManager/IncomingDocsRotatePage")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public String rotatePage(@ModelAttribute Form form, @RequestParam int degrees, LoggedInInfo user, Model model,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        requireTurn(degrees);
        return change(form, new Change("IncomingDocsRotatePage", "dms.incomingDocs.cannotRotatePage", form.pdfPageNumber(),
                () -> IncomingDocUtil.rotatePage(form.queueId(), form.pdfDir(), form.pdfName(), form.pdfPageNumber(), degrees)),
                new Exchange(user, model, request, response));
    }

    @PostMapping("/documentManager/IncomingDocsRotateAllPages")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public String rotateAllPages(@ModelAttribute Form form, @RequestParam int degrees, LoggedInInfo user, Model model,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        requireTurn(degrees);
        return change(form, new Change("IncomingDocsRotateAllPages", "dms.incomingDocs.cannotRotateAllPages", "",
                () -> IncomingDocUtil.rotateAlPages(form.queueId(), form.pdfDir(), form.pdfName(), degrees)),
                new Exchange(user, model, request, response));
    }

    @PostMapping("/documentManager/IncomingDocsDeletePage")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public String deletePage(@ModelAttribute Form form, LoggedInInfo user, Model model, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        return change(form, new Change("IncomingDocsDeletePage", "dms.incomingDocs.cannotDeletePage", form.pdfPageNumber(),
                () -> IncomingDocUtil.deletePage(form.queueId(), form.pdfDir(), form.pdfName(), form.pdfPageNumber())),
                new Exchange(user, model, request, response));
    }

    @PostMapping("/documentManager/IncomingDocsDeletePdf")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public String deletePdf(@ModelAttribute Form form, LoggedInInfo user, Model model, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        return change(form, new Change("IncomingDocsDeletePdf", "dms.incomingDocs.cannotDelete", "",
                () -> IncomingDocUtil.DeletePDF(form.queueId(), form.pdfDir(), form.pdfName())),
                new Exchange(user, model, request, response));
    }

    /** Takes pages out of the document and leaves them in the same folder as a document of their own. */
    @PostMapping("/documentManager/IncomingDocsExtractPages")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public String extractPages(@ModelAttribute Form form, LoggedInInfo user, Model model, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        return change(form, new Change("IncomingDocsExtractPages", "dms.incomingDocs.cannotExtractPage", "",
                () -> IncomingDocUtil.extractPage(form.queueId(), form.pdfDir(), form.pdfName(), form.pdfExtractPageNumber())),
                new Exchange(user, model, request, response));
    }

    private static void requireTurn(int degrees) {
        if (!TURNS.contains(degrees)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    /** The rights and the names are checked before the file is touched. */
    private String change(Form form, Change change, Exchange exchange) throws IOException {
        if (!securityInfoManager.hasPrivilege(exchange.user(), "_edoc", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, exchange.user(), form.queueId());
        if (!IncomingDocUtil.isFolder(form.pdfDir()) || form.pdfName() == null || form.pdfName().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        ResourceBundle messages = ResourceBundle.getBundle("oscarResources", exchange.request().getLocale());
        String error = "";
        try {
            IncomingDocUtil.editViewed(form.queueId(), form.pdfDir(), form.pdfName(), form.sourceRevision(), change.edit());
        } catch (StoredDocumentRevision.ConflictException | NoSuchFileException _) {
            IncomingDocumentCapacityResponse.pageSourceChanged(exchange.request(), exchange.response(),
                    exchange.response().getWriter(), form.queueId(), form.pdfDir(), form.pdfNo());
            return null;
        } catch (IncomingDocUtil.PageEditAdmissionBusyException _) {
            IncomingDocumentCapacityResponse.pageEditBusy(exchange.request(), exchange.response(), change.address(),
                    form.queueId(), form.pdfDir(), form.pdfNo());
            return null;
        } catch (BoundedPdfTask.BusyException _) {
            error = messages.getString("dms.incomingDocs.editNotApplied");
        } catch (SecurityException refused) {
            throw refused;
        } catch (IncomingDocUtil.ExtractNameTakenException taken) {
            error = taken.getMessage();
        } catch (Exception failure) {
            LOGGER.error("An incoming document could not be changed: {}", LogSafe.exceptionTrace(failure));
            error = form.pdfName() + " : " + messages.getString(change.refusal()) + change.page();
        }
        return page(form, error, exchange);
    }

    // --- the page ---------------------------------------------------------------------------------------------------

    private String page(Form form, String error, Exchange exchange) throws IOException {
        Preferences stored = preferences.of(exchange.user().getLoggedInProviderNo());
        String queue = firstThat(Objects::nonNull, form.defaultQueue(), form.queueId(), stored.queue());
        IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, exchange.user(), queue);
        String folder = IncomingDocUtil.isFolder(form.pdfDir()) ? form.pdfDir() : "Fax";
        Selection wanted = new Selection(queue, folder, numberOr1(form.pdfNo()), numberOr1(form.pdfPageNumber()),
                firstThat(IncomingDocumentPreferencesService::isView,
                        form.defaultImageType(), form.imageType(), stored.viewAs()),
                firstThat(IncomingDocumentPreferencesService::isEntryMode,
                        form.defaultEntryMode(), form.entryMode(), stored.entryMode()),
                lastPatients(exchange.request().getSession(), form.lastdemographic_no()));
        try {
            exchange.model().addAttribute("incoming",
                    documents.assemble(exchange.user().getLoggedInProviderNo(), wanted, error));
            return "documentManager/incomingDocs";
        } catch (BoundedPdfTask.BusyException _) {
            // The next try is a GET, so that no change is made twice.
            IncomingDocumentCapacityResponse.pageCountBusy(exchange.request(), exchange.response(),
                    exchange.response().getWriter(), queue, folder, form.pdfNo(), form.pdfPageNumber(), error);
        } catch (IOException unreadable) {
            LOGGER.warn("An incoming document cannot be read: {}", LogSafe.exceptionTrace(unreadable));
            IncomingDocumentCapacityResponse.pageCountFailed(exchange.request(), exchange.response(),
                    exchange.response().getWriter(), queue, folder, form.pdfNo(), form.pdfPageNumber(), error);
        }
        return null;
    }

    /** What was chosen just now goes before what this window shows, and that before what is stored. */
    private static String firstThat(Predicate<String> fits, String... values) {
        return Stream.of(values).filter(fits).findFirst().orElse(null);
    }

    private static int numberOr1(String value) {
        return IncomingDocumentCapacityResponse.positiveId(value) ? Integer.parseInt(value) : 1;
    }

    /** The patients of the last documents that were filed in this session, the latest at the end. */
    private static List<Integer> lastPatients(HttpSession session, String justFiled) {
        List<Integer> patients = new ArrayList<>();
        if (session.getAttribute(LAST_PATIENTS) instanceof List<?> kept) {
            kept.forEach(patient -> patients.add((Integer) patient));
        }
        if (IncomingDocumentCapacityResponse.positiveId(justFiled)) {
            Integer patient = Integer.valueOf(justFiled);
            patients.remove(patient);
            patients.add(patient);
            while (patients.size() > PATIENTS_KEPT) {
                patients.removeFirst();
            }
            session.setAttribute(LAST_PATIENTS, List.copyOf(patients));
        }
        return patients;
    }
}
