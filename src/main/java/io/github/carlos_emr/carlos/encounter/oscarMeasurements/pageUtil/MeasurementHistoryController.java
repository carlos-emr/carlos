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

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementHistoryPersister;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import static io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler.HISTORY_PAGE_SIZE;

/** The earlier readings of a patient: those of one kind, the list of all kinds, and the deletion of readings. */
@Controller
public class MeasurementHistoryController {

    private final SecurityInfoManager securityInfoManager;
    private final MeasurementTypeDao measurementTypeDao;
    private final MeasurementHistoryPersister persister;
    private final CarlosMeasurementHistoryViewModelAssembler viewModels;

    public MeasurementHistoryController(SecurityInfoManager securityInfoManager, MeasurementTypeDao measurementTypeDao,
            MeasurementHistoryPersister persister, CarlosMeasurementHistoryViewModelAssembler viewModels) {
        this.securityInfoManager = securityInfoManager;
        this.measurementTypeDao = measurementTypeDao;
        this.persister = persister;
        this.viewModels = viewModels;
    }

    /** @param historyPage which page of the readings, the newest first; the first is 0 */
    @GetMapping("/encounter/oscarMeasurements/SetupDisplayHistory")
    @RequiresSignIn("checks _measurement for the patient")
    public String show(HttpServletRequest request, LoggedInInfo user, Locale locale, Model model,
                       @RequestParam String type, @RequestParam(defaultValue = "0") int historyPage) {
        int patient = Integer.parseInt(patient(request, user, "r"));
        if (historyPage < 0 || historyPage >= Integer.MAX_VALUE / HISTORY_PAGE_SIZE
                || measurementTypeDao.findByType(type).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        model.addAttribute("page", viewModels.assembleHistory(
                user, patient, type, historyPage, request.getContextPath(), locale));
        return "encounter/oscarMeasurements/DisplayHistory";
    }

    /** The kinds of readings that the patient has, each with a link to its history. */
    @GetMapping("/encounter/oscarMeasurements/SetupHistoryIndex")
    @RequiresSignIn("checks _measurement for the patient")
    public String showIndex(HttpServletRequest request, LoggedInInfo user, Locale locale, Model model,
                            @RequestParam(required = false) String type) {
        int patient = Integer.parseInt(patient(request, user, "r"));
        model.addAttribute("page", viewModels.assembleIndex(
                request.getSession(false), patient, type, request.getContextPath(), locale));
        return "encounter/oscarMeasurements/HistoryIndex";
    }

    /**
     * Deletes the ticked readings.
     *
     * @param ticked the numbers of the readings; without a tick only 0, which no reading has
     * @param type   the history that the readings were ticked in; without it the page closes itself
     */
    @PostMapping("/encounter/oscarMeasurements/DeleteData")
    @RequiresPrivilege(value = "_measurement", level = SecurityInfoManager.DELETE)
    public String delete(HttpServletRequest request, LoggedInInfo user,
                         @RequestParam(name = "deleteCheckbox", defaultValue = "0") List<Integer> ticked,
                         @RequestParam(required = false) String type) {
        String patient = patient(request, user, "d");
        for (Integer reading : persister.delete(Integer.parseInt(patient), ticked)) {
            LogAction.addLog(user.getLoggedInProviderNo(), LogConst.DELETE, LogConst.CON_MEASUREMENT,
                    String.valueOf(reading), request.getRemoteAddr(), patient);
        }
        return type == null ? "encounter/oscarMeasurements/close"
                : "redirect:" + LocalAddress.of("/encounter/oscarMeasurements/SetupDisplayHistory")
                        .with("type", type).with("demographicNo", patient);
    }

    /** The patient of the request, whose readings the user may read ({@code r}) or delete ({@code d}). */
    private String patient(HttpServletRequest request, LoggedInInfo user, String right) {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        PatientRecordAccess.require(securityInfoManager, user, patient, "_measurement", right);
        return patient;
    }
}
