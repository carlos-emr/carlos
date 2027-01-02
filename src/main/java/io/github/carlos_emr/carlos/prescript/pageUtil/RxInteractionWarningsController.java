/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.util.RxInteractionWarningLevelResolver;
import io.github.carlos_emr.carlos.prescript.util.RxInteractionWarningLevelResolver.Setting;
import io.github.carlos_emr.carlos.prescript.util.RxInteractionWarningService;
import io.github.carlos_emr.carlos.prescript.util.RxInteractionWarningService.CurrentDrug;
import io.github.carlos_emr.carlos.prescript.util.RxInteractionWarningService.Result;
import io.github.carlos_emr.carlos.prescript.util.RxInteractionWarningService.StagedDrug;
import io.github.carlos_emr.carlos.prescript.util.RxInteractionWarningService.Status;
import io.github.carlos_emr.carlos.prescript.util.RxInteractionWarningService.Warning;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * {@code GET rx/interactionWarnings?demographicNo=N}: the drug-drug interaction warnings for the
 * prescriptions staged on the named patient's Rx page, as JSON.
 *
 * <p>The Rx page ({@code SearchDrug3.jsp}) asks again whenever a card is staged or removed and
 * fills each card's {@code major_/moderate_/minor_/unknown_<randomId>} marker from the answer
 * ({@code share/javascript/rx-interaction-warnings.js}). Each staged drug is checked against the
 * other staged drugs and the patient's current medications through DrugRef, and only the
 * interactions the applicable warning level allows are returned
 * ({@link RxInteractionWarningLevelResolver}).</p>
 *
 * <p>The JSON gives the check status, effective warning level, its {@code levelSource} (patient,
 * prescriber or clinic) and warnings per card. {@code unchecked} lists the staged card IDs without
 * an ATC code. {@code uncheckedCurrent} names the patient's active medications without a code.
 * {@code unavailable} means DrugRef could
 * not be asked and nothing is known; the page says so instead of showing an empty, reassuring
 * result.</p>
 *
 * <p>Authorisation: global {@code _rx} read, then {@code _rx} read on the named patient and access
 * to the patient's record ({@link RxRequestedPatientAccess#requirePatient}). The patient must be
 * named; the session's active Rx patient is never used as a fallback, because the answer
 * describes one patient's medications and the page that asked may be another patient's (#3875).</p>
 *
 * @since 2026-10-15
 */
@Controller
public class RxInteractionWarningsController {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final RxInteractionWarningLevelResolver levelResolver;
    private final RxInteractionWarningService warningService;

    RxInteractionWarningsController(SecurityInfoManager securityInfoManager,
            RxInteractionWarningLevelResolver levelResolver, RxInteractionWarningService warningService) {
        this.securityInfoManager = securityInfoManager;
        this.levelResolver = levelResolver;
        this.warningService = warningService;
    }

    /**
     * The patient's active medications: not discontinued, not archived and still
     * current. {@code RxPrescriptionData.getCurrentATCCodesByPatient} is not used: it keeps every
     * long-term row and any row whose end date has not passed, so a drug discontinued minutes ago
     * would go on warning.
     */
    Collection<CurrentDrug> activeMedications(LoggedInInfo caller, int demographicNo) {
        return Arrays.stream(new RxPrescriptionData().getActivePrescriptionsForReview(caller, demographicNo))
                .filter(rx -> !rx.isCustomNote())
                .map(rx -> new CurrentDrug(rx.getAtcCode(), rx.getPrescribingName()))
                .toList();
    }

    /**
     * Writes the interaction warnings of the patient whom the request names.
     *
     * @throws SecurityException when the user may not read the prescriptions of that patient
     */
    @GetMapping({"/rx/interactionWarnings", "/carlosrx/interactionWarnings"})
    @RequiresPrivilege("_rx")
    public void check(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        // NOT_REQUESTED (0) and INVALID (-1) alike: the answer is about one named patient.
        int demographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        if (demographicNo <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        RxRequestedPatientAccess.requirePatient(securityInfoManager, user, demographicNo, "_rx", "r");
        RxSessionBean bean = RxSessionBeanResolver.resolve(request);
        if (bean == null || bean.getDemographicNo() != demographicNo) {
            // Rx is not open for this patient in this session: there is no staged card to warn on.
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        // A custom note is free text, not a drug: there is nothing to check and nothing to flag.
        List<StagedDrug> staged = Arrays.stream(bean.getStash())
                .filter(prescription -> !prescription.isCustomNote())
                .map(prescription -> new StagedDrug(prescription.getRandomId(), prescription.getAtcCode()))
                .toList();
        Setting setting = new Setting(RxInteractionWarningLevelResolver.NOT_SPECIFIED, null);
        Result result;
        try {
            setting = levelResolver.resolveWithSource(user, demographicNo);
            Collection<CurrentDrug> current = staged.isEmpty() || setting.level() == RxInteractionWarningLevelResolver.NONE
                    ? List.of() : activeMedications(user, demographicNo);
            result = warningService.check(setting.level(), staged, current);
        } catch (RuntimeException e) {
            // Reading the level or the current medications failed: the check did not run.
            logger.error("Drug interaction check unavailable: {}", LogSafe.exceptionTrace(e));
            result = new Result(Status.UNAVAILABLE, setting.level(), List.of());
        }
        writeJson(response, result, setting.source());
    }

    private static void writeJson(HttpServletResponse response, Result result, String levelSource) throws IOException {
        ObjectNode json = JsonNodeFactory.instance.objectNode();
        json.put("status", switch (result.status()) {
            case CHECKED -> "checked";
            case OFF -> "off";
            case TOO_MANY_CODES -> "too_many_codes";
            case UNAVAILABLE -> "unavailable";
        });
        json.put("level", result.level());
        json.put("levelSource", levelSource);
        if (result.maxCodes() != null) json.put("maxCodes", result.maxCodes());
        ArrayNode warnings = json.putArray("warnings");
        for (Warning warning : result.warnings()) {
            ObjectNode item = warnings.addObject();
            // A string: the page matches it against element ids, never does arithmetic with it.
            item.put("randomId", Long.toString(warning.randomId()));
            item.put("severity", warning.severity().code());
            item.put("partner", warning.partner());
            item.put("summary", warning.summary());
            item.put("evidence", warning.evidence());
            item.put("comment", warning.comment());
        }
        ArrayNode unchecked = json.putArray("unchecked");
        result.unchecked().forEach(randomId -> unchecked.add(Long.toString(randomId)));
        ArrayNode uncheckedCurrent = json.putArray("uncheckedCurrent");
        result.uncheckedCurrent().forEach(uncheckedCurrent::add);
        response.setHeader("Cache-Control", "no-store");
        JsonResponseWriter.write(response, json);
    }
}
