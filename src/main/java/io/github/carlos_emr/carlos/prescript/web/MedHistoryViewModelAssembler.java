/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.prescript.web;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Assembles {@link MedHistoryViewModel} for {@code /rx/ViewDisplayMedHistory} and
 * {@code /carlosrx/ViewDisplayMedHistory}.
 *
 * @since 2027-01-01
 */
@Service
public class MedHistoryViewModelAssembler {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates a new assembler.
     *
     * @param securityInfoManager SecurityInfoManager for patient-scoped {@code _rx} checks
     */
    public MedHistoryViewModelAssembler(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Builds the previous-instructions view model for a staged prescription card.
     *
     * @param user LoggedInInfo authenticated user
     * @param request HttpServletRequest carrying {@code randomId} and optional revision parameters
     * @param carlosRx boolean true for the CARLOS Rx workspace
     * @return MedHistoryViewModel prepared instruction history or unavailable state
     */
    @SuppressWarnings("unchecked")
    public MedHistoryViewModel assemble(LoggedInInfo user, HttpServletRequest request, boolean carlosRx) {
        try {
            RxSessionBean bean = RxSessionBeanResolver.resolve(request);
            if (bean == null || user == null
                    || !RxRequestedPatientAccess.mayAccessPatient(
                            securityInfoManager, user, bean.getDemographicNo(), "_rx", SecurityInfoManager.READ)) {
                return unavailable(false);
            }
            String randomId = request.getParameter("randomId");
            randomId = randomId != null ? randomId.trim() : null;
            if (randomId == null || !randomId.matches("\\d+")) {
                return unavailable(false);
            }
            int parsedRandomId;
            try {
                parsedRandomId = Integer.parseInt(randomId);
            } catch (NumberFormatException ignored) {
                return unavailable(false);
            }

            RxPrescriptionData.Prescription rx;
            List<HashMap<String, String>> listMedHistory;
            if (carlosRx) {
                synchronized (bean) {
                    RxPrescriptionData.Prescription current = bean.getStashItem2(parsedRandomId);
                    rx = current == null ? null : current.copyForCalculation();
                }
                String revision = request.getParameter("draftRevision");
                if (rx == null || revision == null || !revision.equals(rx.getDraftRevision())
                        || !Integer.toString(rx.getCalculationSequence())
                                .equals(request.getParameter("calculationAck"))) {
                    return unavailable(false);
                }
                listMedHistory = RxUtil.getPreviousInstructions(
                        rx, bean.getDemographicNo(), user.getLoggedInProviderNo());
            } else {
                rx = bean.getStashItem2(parsedRandomId);
                if (rx == null) {
                    return unavailable(false);
                }
                listMedHistory = (List<HashMap<String, String>>) bean.getListMedHistory();
            }

            if (listMedHistory == null) {
                listMedHistory = List.of();
            }

            List<MedHistoryViewModel.InstructionRow> rows = new ArrayList<>();
            boolean hasVisibleRows = false;
            int index = 0;
            for (HashMap<String, String> entry : listMedHistory) {
                String instruction = entry.get("instruction");
                String specialInstruction = entry.get("special_instruction");
                boolean hasInstruction = hasText(instruction);
                boolean hasSpecialInstruction = hasText(specialInstruction);
                if (hasInstruction || hasSpecialInstruction) {
                    hasVisibleRows = true;
                    rows.add(new MedHistoryViewModel.InstructionRow(
                            index, instruction, specialInstruction, hasInstruction, hasSpecialInstruction));
                }
                index++;
            }
            return new MedHistoryViewModel(true, false, randomId, rx.getPrescribingName(), hasVisibleRows, rows);
        } catch (RuntimeException e) {
            logger.error("Medication history unavailable: {}", LogSafe.exceptionTrace(e));
            return unavailable(carlosRx);
        }
    }

    private static boolean hasText(String value) {
        return value != null && !"null".equalsIgnoreCase(value) && !value.trim().isEmpty();
    }

    private static MedHistoryViewModel unavailable(boolean serverError) {
        return new MedHistoryViewModel(false, serverError, "", "", false, List.of());
    }
}
