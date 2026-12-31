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
package io.github.carlos_emr.carlos.encounter.immunization.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSchedulePersister;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSchedulePersister.Outcome;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * The immunization schedule of a patient that is kept beside the preventions: sets of immunizations with their doses.
 *
 * <p>The pages take the patient from the request, ask for access to the record and refuse a request without one
 * patient, so the handlers that only show a page leave that to them. Never the chart that was opened last: it can be
 * the one of another patient.</p>
 */
@Controller
public class ImmunizationScheduleController {

    private static final String SCHEDULE = "encounter/immunization/Schedule";

    private final SecurityInfoManager security;
    private final ImmunizationSchedulePersister schedules;

    public ImmunizationScheduleController(SecurityInfoManager security, ImmunizationSchedulePersister schedules) {
        this.security = security;
        this.schedules = schedules;
    }

    /** Shows the schedule. The page goes on to the choice of sets for a patient who has none. */
    @GetMapping("/encounter/immunization/loadSchedule")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String show() {
        return SCHEDULE;
    }

    /** Shows the schedule together with its deleted sets. */
    @GetMapping("/encounter/immunization/showAllSets")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String showAllSets(Model model) {
        model.addAttribute("showDeleted", "true");
        return SCHEDULE;
    }

    /** Shows the sets of the clinic that can be added to the schedule. */
    @GetMapping("/encounter/immunization/loadConfig")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String showSetChoice() {
        return "encounter/immunization/ScheduleConfig";
    }

    /** @param chkSet the sets that were ticked; without one the schedule is shown unchanged */
    @PostMapping("/encounter/immunization/saveConfig")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String addSets(HttpServletRequest request, LoggedInInfo user,
            @RequestParam(required = false) List<Integer> chkSet) {
        requireTheSchedule(user);
        int patient = patient(request, user, "_demographic");
        return answer(patient, chkSet == null ? Outcome.STORED
                : schedules.addSets(patient, user.getLoggedInProviderNo(), chkSet));
    }

    /**
     * Stores the doses and the notes that were entered.
     *
     * @param scheduleVersion the version that the page shows
     */
    @PostMapping(value = "/encounter/immunization/saveSchedule", params = "!hdnAction")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String save(HttpServletRequest request, LoggedInInfo user, @RequestParam int scheduleVersion) {
        requireTheSchedule(user);
        int patient = patient(request, user, "_demographic");
        return answer(patient, schedules.save(
                patient, user.getLoggedInProviderNo(), scheduleVersion, request::getParameter));
    }

    /** @param tblSet the place of the set in the schedule, beginning with 0 and with deleted sets counted */
    @PostMapping("/encounter/immunization/deleteScheduleSet")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String deleteSet(HttpServletRequest request, LoggedInInfo user, @RequestParam int scheduleVersion,
            @RequestParam int tblSet) {
        int patient = patient(request, user, "_prevention");
        return answer(patient, schedules.markSet(
                patient, user.getLoggedInProviderNo(), scheduleVersion, tblSet, true));
    }

    @PostMapping("/encounter/immunization/restoreScheduleSet")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String restoreSet(HttpServletRequest request, LoggedInInfo user, @RequestParam int scheduleVersion,
            @RequestParam int tblSet) {
        int patient = patient(request, user, "_prevention");
        return answer(patient, schedules.markSet(
                patient, user.getLoggedInProviderNo(), scheduleVersion, tblSet, false));
    }

    /** A change is answered with the schedule. Who may not see it is refused before anything is stored. */
    private void requireTheSchedule(LoggedInInfo user) {
        if (!security.hasPrivilege(user, "_prevention", SecurityInfoManager.WRITE, (String) null)) {
            throw new SecurityException("missing required sec object (_prevention)");
        }
    }

    /** The patient of the request, whose record the user may change. */
    private int patient(HttpServletRequest request, LoggedInInfo user, String object) {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        PatientRecordAccess.require(security, user, patient, object, SecurityInfoManager.WRITE);
        return Integer.parseInt(patient);
    }

    private static String answer(int patient, Outcome outcome) {
        if (outcome != Outcome.STORED) {
            throw new ResponseStatusException(
                    outcome == Outcome.UNKNOWN_SET ? HttpStatus.BAD_REQUEST : HttpStatus.CONFLICT);
        }
        return "redirect:" + LocalAddress.of("/encounter/immunization/loadSchedule").with("demographic_no", patient);
    }
}
