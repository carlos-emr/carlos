/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Derived from ManageDocument2Action.java.
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.DocumentListAccess;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * What pages ask about documents while they are open: who has seen one, what is known about it, which descriptions there
 * are already, and the name of a patient.
 *
 * @since 2026-12-31
 */
@Controller
public class DocumentInformationController {

    private static final int SUGGESTIONS = 20;
    /** The most that {@link DocumentDao#findDocumentDescriptionCandidates} reads at once. */
    private static final int CANDIDATES = 100;
    /** How often a search reads more candidates. It runs with every key that is pressed. */
    static final int CANDIDATE_PAGES = 10;

    private final DocumentDao documents;
    private final SecurityInfoManager rights;

    public DocumentInformationController(@Qualifier("documentDao") DocumentDao documents, SecurityInfoManager rights) {
        this.documents = documents;
        this.rights = rights;
    }

    /** Notes, ticklers and signatures of a document, and below them its details. */
    @GetMapping("/documentManager/ManageDocumentViewInformation")
    @RequiresPrivilege("_edoc")
    public void viewInformation(@RequestParam("doc_no") int documentNo, LoggedInInfo user, Locale language,
            HttpServletResponse response) throws IOException {
        requireReadable(documentNo, user, response);
        write(annotations(documentNo, user, language) + description(documentNo, language), response);
    }

    /** The details of a document: dates, type, people. */
    @GetMapping("/documentManager/ManageDocumentViewDescription")
    @RequiresPrivilege("_edoc")
    public void viewDescription(@RequestParam("doc_no") int documentNo, LoggedInInfo user, Locale language,
            HttpServletResponse response) throws IOException {
        requireReadable(documentNo, user, response);
        write(description(documentNo, language), response);
    }

    /** Notes, ticklers and signatures of a document. */
    @GetMapping("/documentManager/ManageDocumentViewAnnotations")
    @RequiresPrivilege("_edoc")
    public void viewAnnotations(@RequestParam("doc_no") int documentNo, LoggedInInfo user, Locale language,
            HttpServletResponse response) throws IOException {
        requireReadable(documentNo, user, response);
        write(annotations(documentNo, user, language), response);
    }

    /**
     * Descriptions for the field in which one is typed, those of the newest documents first. Each comes from a document
     * that the user may read.
     *
     * @param term a part of the description, or nothing for all
     */
    @GetMapping("/documentManager/ManageDocumentSearchDescriptions")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public void searchDescriptions(@RequestParam(defaultValue = "") String term, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!rights.hasPrivilege(user, "_edoc", SecurityInfoManager.READ, (String) null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        Set<String> found = descriptions(term.isBlank() ? "%" : "%" + term.trim() + "%", user);
        LogAction.addLogSynchronous(user.getLoggedInProviderNo(), LogConst.READ, LogConst.CON_DOCUMENT,
                "document_description_lookup", request.getRemoteAddr());
        JsonResponseWriter.write(response, found.stream().map(text -> Map.of("label", text)).toList());
    }

    /** The name of the patient whom somebody has chosen for a document or a laboratory report. */
    @GetOrPostMapping("/documentManager/PatientName")
    @RequiresSignIn("checks _demographic for the patient")
    public void patientName(@RequestParam("demo_no") int demographicNo, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        String patient = String.valueOf(demographicNo);
        if (!rights.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, patient)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        JsonResponseWriter.write(response, Map.of("demoName", EDocUtil.getDemographicName(user, patient)));
    }

    private void requireReadable(int documentNo, LoggedInInfo user, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(rights, user, documentNo);
    }

    private static String annotations(int documentNo, LoggedInInfo user, Locale language) {
        String document = String.valueOf(documentNo);
        String ticklers = EDocUtil.getHtmlTicklers(user, document);
        String signatures = Objects.toString(EDocUtil.getHtmlAcknowledgement(language, document), "");
        return EDocUtil.getHtmlAnnotation(document)
                + (ticklers.isEmpty() ? "" : ticklers + "<br>")
                + (signatures.isEmpty() ? "" : signatures + "<br>");
    }

    private static String description(int documentNo, Locale language) {
        EDoc document = EDocUtil.getDoc(String.valueOf(documentNo));
        return line("DocumentUpdated", document.getDateTimeStamp(), language)
                + line("ContentUpdated", document.getContentDateTimeDisplay(), language)
                + line("ObservationDate", document.getObservationDate(), language)
                + line("Type", document.getType(), language)
                + line("Class", document.getDocClass(), language)
                + line("Subclass", document.getDocSubClass(), language)
                + line("Description", document.getDescription(), language)
                + line("Creator", document.getCreatorName(), language)
                + line("Responsible", document.getResponsibleName(), language)
                + line("Reviewer", document.getReviewerName(), language)
                + line("Source", document.getSource(), language);
    }

    /** @param value nothing is shown for one that is missing */
    private static String line(String label, Object value, Locale language) {
        return "<br>" + LocaleUtils.getMessage(language, "dms.documentBrowser." + label) + ": "
                + SafeEncode.forHtmlContent(Objects.toString(value, "")) + "\n";
    }

    // FindSecBugs XSS_SERVLET: every value in the lines and in the parts from EDocUtil is encoded
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "every value in the lines and in the parts from EDocUtil is encoded")
    private static void write(String information, HttpServletResponse response) throws IOException {
        response.setContentType("text/html;charset=UTF-8");
        response.getWriter().print("<!DOCTYPE html><html><head><meta charset=\"UTF-8\"></head><body>\n" + information
                + "</body></html>\n");
    }

    /**
     * Whether the user may read a document is asked for one after the other, newest first. A description that is there
     * already is not asked for again.
     */
    private Set<String> descriptions(String pattern, LoggedInInfo user) {
        Set<String> found = new LinkedHashSet<>();
        Integer before = null;
        for (int page = 0; page < CANDIDATE_PAGES; page++) {
            List<Document> candidates = documents.findDocumentDescriptionCandidates(pattern, before, CANDIDATES);
            for (Document candidate : candidates) {
                before = next(before, candidate);
                String text = candidate.getDocdesc();
                if (text != null && !text.isEmpty() && !found.contains(text)
                        && DocumentListAccess.mayReadDocument(user, rights, candidate.getDocumentNo())) {
                    found.add(text);
                    if (found.size() == SUGGESTIONS) {
                        return found;
                    }
                }
            }
            if (candidates.size() < CANDIDATES) {
                return found;
            }
        }
        return found;
    }

    /** @return the number of the candidate, with which the next search goes on; it has to be smaller each time */
    private static Integer next(Integer before, Document candidate) {
        Integer number = candidate.getDocumentNo();
        if (number == null || number <= 0 || before != null && number >= before) {
            throw new IllegalStateException("Invalid document description page order");
        }
        return number;
    }
}
