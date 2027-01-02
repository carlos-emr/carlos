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
 * Modifications by CARLOS Contributors, 2026: rewritten from AddTickler2Action.java and DbTicklerAdd2Action.java.
 */

package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.Date;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentParameters;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.tickler.service.TicklerCreationCommand;
import io.github.carlos_emr.carlos.tickler.service.TicklerCreationService;
import io.github.carlos_emr.carlos.tickler.service.TicklerNoteService;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** Stores new ticklers. */
@Controller
public class AddTicklerController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String TICKLER = "_tickler";
    private static final String ACTIVE_PROVIDER = "1";

    private final ProviderDao providers;
    private final TicklerCreationService ticklers;
    private final TicklerAttachmentService attachments;
    private final TicklerNoteService notes;

    public AddTicklerController(ProviderDao providers, TicklerCreationService ticklers, TicklerAttachmentService attachments,
            TicklerNoteService notes) {
        this.providers = providers;
        this.ticklers = ticklers;
        this.attachments = attachments;
        this.notes = notes;
    }

    /**
     * Saves the form for a new tickler. The page of the form sends it into a hidden frame and reads there what happened.
     * The tickler, its attachments and the note in the chart are three steps: when one of the later ones fails, the tickler
     * stays and the user is told what is missing.
     */
    @PostMapping("/tickler/DbTicklerAdd")
    @RequiresPrivilege(value = TICKLER, level = SecurityInfoManager.WRITE)
    public String save(@ModelAttribute NewTicklerForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        if (form.demographic_no() == null || form.demographic_no() <= 0 || StringUtils.isBlank(form.task_assigned_to())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Date serviceDate = day(form.xml_appointment_date());
        Provider recipient = providers.getProvider(form.task_assigned_to());
        if (recipient == null || !ACTIVE_PROVIDER.equals(recipient.getStatus())) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "tickler/ticklerRecipientRefused";
        }

        Tickler tickler = create(user, List.of(form.demographic_no()), new TicklerCreationCommand(
                StringUtils.defaultString(form.ticklerMessage()), Tickler.STATUS.A, priority(form.priority()),
                form.task_assigned_to(), serviceDate)).getFirst();
        boolean attached = attach(user, tickler, form, request);
        // The name is stored in the language of the browser, like that of the notes that the chart writes itself.
        boolean noted = !form.writeToEncounter() || note(user, tickler,
                ResourceBundle.getBundle("oscarResources", request.getLocale()).getString("global.tickler"));

        model.addAttribute("page", new TicklerAddResultViewModel(true, !attached, !noted));
        model.addAttribute("rowsAffected", true);
        model.addAttribute("ticklerLinkFailed", !attached);
        model.addAttribute("writeToEncounterFailed", !noted);
        return "tickler/dbTicklerAdd";
    }

    /** Saves the same tickler for several patients, or for none of them, and closes the window. */
    @PostMapping("/tickler/AddTickler")
    @RequiresPrivilege(value = TICKLER, level = SecurityInfoManager.WRITE)
    public String saveForPatients(@ModelAttribute TicklersForPatientsForm form, LoggedInInfo user) {
        List<Integer> patients = form.demo() == null ? List.of() : form.demo();
        if (patients.stream().anyMatch(Objects::isNull)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        create(user, patients, new TicklerCreationCommand(form.message(), status(form.status()), priority(form.priority()),
                form.assignedTo() == null ? user.getLoggedInProviderNo() : form.assignedTo(),
                form.date() == null ? new Date() : day(form.date())));
        return "forward:/close.html";
    }

    private List<Tickler> create(LoggedInInfo user, List<Integer> patients, TicklerCreationCommand wanted) {
        try {
            return ticklers.create(user, patients, wanted);
        } catch (IllegalArgumentException incomplete) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, incomplete);
        }
    }

    /**
     * Attaches what was picked in the form and the item that the form was opened for.
     *
     * @return whether everything could be attached
     */
    private boolean attach(LoggedInInfo user, Tickler tickler, NewTicklerForm form, HttpServletRequest request) {
        Map<DocumentType, Set<String>> chosen = new EnumMap<>(DocumentType.class);
        if (TicklerAttachmentParameters.isSubmitted(request)) {
            chosen.putAll(TicklerAttachmentParameters.read(request));
        }
        DocumentType openedFor = TicklerAttachmentParameters.fromLegacyDocType(form.docType());
        boolean unknown = openedFor == null && StringUtils.isNotBlank(form.docType());
        if (unknown) {
            logger.warn("Ignored an unknown kind of attachment: ticklerNo={}", tickler.getId());
        } else if (openedFor != null && isNumberOfAnItem(form.docId())) {
            chosen.computeIfAbsent(openedFor, _ -> new LinkedHashSet<>()).add(item(openedFor, form));
        }
        boolean stored = store(user, tickler, chosen);
        return stored && !unknown;
    }

    private boolean store(LoggedInInfo user, Tickler tickler, Map<DocumentType, Set<String>> chosen) {
        if (chosen.isEmpty()) {
            return true;
        }
        try {
            attachments.syncAttachments(user, tickler, chosen);
            return true;
        } catch (RuntimeException failure) {
            logger.error("Could not store the attachments: ticklerNo={}: {}", tickler.getId(), LogSafe.exceptionTrace(failure));
            return false;
        }
    }

    /** A page that was opened for no item sends an empty number or the word "null". */
    // IMPROPER_UNICODE: compares with a word of the pages, which decides nothing about access.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "compares with a word of the pages, which decides nothing about access")
    private static boolean isNumberOfAnItem(String number) {
        return StringUtils.isNotBlank(number) && !"null".equalsIgnoreCase(number.trim());
    }

    /** The number of a lab result says nothing without its source, which the form has as its kind. */
    private static String item(DocumentType type, NewTicklerForm form) {
        String number = form.docId().trim();
        return type == DocumentType.LAB
                ? TicklerAttachmentParameters.labValue(TicklerAttachmentParameters.legacyLabSource(form.docType()), number)
                : number;
    }

    /** @return whether the note was stored */
    private boolean note(LoggedInInfo user, Tickler tickler, String encounterType) {
        try {
            notes.write(user, tickler, encounterType);
            return true;
        } catch (RuntimeException failure) {
            logger.error("Could not write the tickler into the chart: ticklerNo={}: {}", tickler.getId(),
                    LogSafe.exceptionTrace(failure));
            return false;
        }
    }

    private static Date day(String entered) {
        try {
            return TicklerFormDate.parse(entered);
        } catch (IllegalArgumentException unreadable) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, unreadable);
        }
    }

    private static Tickler.STATUS status(String letter) {
        return switch (StringUtils.defaultString(letter)) {
            case "C" -> Tickler.STATUS.C;
            case "D" -> Tickler.STATUS.D;
            default -> Tickler.STATUS.A;
        };
    }

    // IMPROPER_UNICODE: compares the name of a priority, which decides nothing about access.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "compares the name of a priority, which decides nothing about access")
    private static Tickler.PRIORITY priority(String name) {
        for (Tickler.PRIORITY priority : List.of(Tickler.PRIORITY.High, Tickler.PRIORITY.Low)) {
            if (priority.name().equalsIgnoreCase(name)) return priority;
        }
        return Tickler.PRIORITY.Normal;
    }
}
