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
 * Modifications by CARLOS Contributors, 2026: rewritten from WLSetupDisplayWaitingList2Action.java, WLSetupDisplayPatientWaitingList2Action.java,
 * WLAdd2WaitingList2Action.java and WLRemoveFromWaitingList2Action.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.pageUtil.PatientWaitingListsViewModel.Entry;
import io.github.carlos_emr.carlos.waitinglist.pageUtil.WaitingListViewModel.Refused;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListService;

/**
 * The patients on a waiting list, and the waiting lists of a patient.
 *
 * @since 2026-12-31
 */
@Controller
public class WaitingListController {

    private static final String LIST_PAGE = "waitinglist/DisplayWaitingList";
    private static final String INVALID_DATE = "oscarwaitinglist.displayWaitingList.invalidDate";

    private final WaitingListService waitingLists;
    private final WaitingListViewModelAssembler pages;
    private final WaitingListDao entries;
    private final DemographicManager patients;
    private final ReportCohortAccessResolver cohortAccessResolver;

    public WaitingListController(WaitingListService waitingLists, WaitingListViewModelAssembler pages,
            WaitingListDao entries, DemographicManager patients, ReportCohortAccessResolver cohortAccessResolver) {
        this.waitingLists = waitingLists;
        this.pages = pages;
        this.entries = entries;
        this.patients = patients;
        this.cohortAccessResolver = cohortAccessResolver;
    }

    /** @param waitingListId without it the page only offers the lists of the user's group */
    @GetMapping(value = "/waitinglist/SetupDisplayWaitingList", params = "update!=Y")
    @RequiresPrivilege("_demographic")
    public String showList(@RequestParam(required = false) Integer waitingListId, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        return listPage(user, request, waitingListId == null ? 0 : Math.max(0, waitingListId), null, model);
    }

    /**
     * Saves note and date of one row. Without a changed row the places are only numbered again.
     *
     * <p>What cannot be saved is shown in its row again: 400 if the note is too long or the date is none, 409 if the
     * patient has been taken off the list in the meantime.</p>
     */
    @PostMapping("/waitinglist/WaitingListEntryUpdate")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String saveRow(@RequestParam int waitingListId, LoggedInInfo user, PageMessages texts,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        if (waitingListId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Optional<WaitingListRowForm> changed = WaitingListRowForm.read(request);
        if (changed.isEmpty()) {
            waitingLists.putInOrder(waitingListId);
        } else {
            WaitingListRowForm row = changed.get();
            requireWritable(user, row.patient());
            Refused refused = save(waitingListId, row, texts);
            if (refused != null) {
                response.setStatus(refused.entryGone() ? HttpServletResponse.SC_CONFLICT : HttpServletResponse.SC_BAD_REQUEST);
                return listPage(user, request, waitingListId, refused, model);
            }
        }
        return "redirect:" + LocalAddress.of("/waitinglist/SetupDisplayWaitingList").with("waitingListId", waitingListId);
    }

    /** @return why the row was not saved, or {@code null} if it was */
    private Refused save(int listId, WaitingListRowForm row, PageMessages texts) {
        List<String> problems = new ArrayList<>(WaitingList.validateNoteLength(row.note()));
        boolean noDate = !WaitingListService.isUsableDate(row.since());
        if (noDate) {
            problems.add(texts.text(INVALID_DATE));
        }
        if (problems.isEmpty() && waitingLists.change(listId, row.patient(), row.note(), row.since())) {
            return null;
        }
        return new Refused(problems, noDate, problems.isEmpty(), row.index(), row.patient(), row.note(), row.since());
    }

    private String listPage(LoggedInInfo user, HttpServletRequest request, int listId, Refused refused, Model model) {
        model.addAttribute("page", pages.assemble(user, ScheduleGroup.of(request), listId, refused));
        return LIST_PAGE;
    }

    @GetMapping("/waitinglist/SetupDisplayPatientWaitingList")
    @RequiresPrivilege("_demographic")
    public String showListsOfPatient(@RequestParam("demographic_no") int demographicNo, LoggedInInfo user, Model model) {
        Demographic patient;
        try {
            patient = demographicNo > 0 ? patients.getDemographic(user, demographicNo) : null;
        } catch (PatientDirectiveException refused) {
            throw new SecurityException("missing required sec object (_demographic)", refused);
        }
        if (patient == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("page", new PatientWaitingListsViewModel(demographicNo,
                patient.getLastName() + ", " + patient.getFirstName() + " " + patient.getSex() + " " + patient.getAge(),
                entries.findByDemographic(demographicNo).stream()
                        .map(found -> entry((WaitingListName) found[0], (WaitingList) found[1])).toList()));
        return "waitinglist/DisplayPatientWaitingList";
    }

    private static Entry entry(WaitingListName list, WaitingList entry) {
        return new Entry(list.getId(), list.getName(), entry.getPosition(), entry.getNote(),
                ConversionUtils.toDateString(entry.getOnListSince()));
    }

    /**
     * Adds a patient to a list, the second half of saving the patient's record. A list that was offered when the record was
     * opened may be gone by now: 409.
     */
    @PostMapping("/waitinglist/Add2WaitingList")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String add(@Valid @ModelAttribute WaitingListEntryForm form, LoggedInInfo user, PageMessages texts,
            HttpServletRequest request, HttpServletResponse response) throws Exception {
        requireWritable(user, form.demographicNo());
        List<String> problems = new ArrayList<>(WaitingList.validateNoteLength(form.waitingListNote()));
        if (!WaitingListService.isUsableDate(form.onListSince())) {
            problems.add(texts.text(INVALID_DATE));
        }
        if (!problems.isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, String.join(" ", problems));
            return null;
        }
        if (!waitingLists.addIfOffered(preferenceOf(request), form.listId(), form.demographicNo(), form.waitingListNote(),
                form.onListSince())) {
            response.sendError(HttpServletResponse.SC_CONFLICT,
                    "The selected waiting list is no longer available. Reload the patient record and choose a current list.");
            return null;
        }
        return "redirect:" + LocalAddress.of("/demographic/DemographicEdit").with("demographic_no", form.demographicNo());
    }

    /**
     * Takes a patient off a list, and shows a small window that closes itself. Every list that the page of the patient shows
     * can be left, also one of another group or a retired one.
     */
    @PostMapping("/waitinglist/RemoveFromWaitingList")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String remove(@RequestParam int listId, @RequestParam int demographicNo, LoggedInInfo user) {
        if (listId <= 0 || demographicNo <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        requireWritable(user, demographicNo);
        if (!waitingLists.remove(listId, demographicNo)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        return "waitinglist/removeFromWaitingListResult";
    }

    private void requireWritable(LoggedInInfo user, int patient) {
        if (cohortAccessResolver
                .filterAllowedDemographics(user, List.of(patient), "_demographic", SecurityInfoManager.WRITE).isEmpty()) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }

    private static ProviderPreference preferenceOf(HttpServletRequest request) {
        return (ProviderPreference) request.getSession().getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
    }
}
