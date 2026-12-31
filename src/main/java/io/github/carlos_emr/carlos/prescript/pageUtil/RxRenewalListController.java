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


package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

/**
 * The saved drugs that the prescriber has ticked to prescribe again. They are kept with the page of the patient, and
 * the save of their new prescriptions archives them.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
public class RxRenewalListController {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final DrugDao drugDao;

    RxRenewalListController(SecurityInfoManager securityInfoManager, DrugDao drugDao) {
        this.securityInfoManager = securityInfoManager;
        this.drugDao = drugDao;
    }

    /**
     * Ticks a drug. Ticking it twice is no fault, so a double click stays harmless.
     *
     * <p>The drug must belong to the patient of the page: the next save would archive the medication of somebody else
     * otherwise.</p>
     */
    @PostMapping("/rx/writeScriptAddToReRxList")
    public void add(@RequestParam(required = false) String reRxDrugId, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        RxSessionBean bean = openPage(request, response);
        if (bean == null) {
            return;
        }
        synchronized (bean) {
            List<String> renewals = bean.getReRxDrugIdList();
            if (renewals.contains(reRxDrugId)) {
                return;
            }
            if (!isDrugOfPatient(reRxDrugId, bean.getDemographicNo())) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            renewals.add(reRxDrugId);
        }
    }

    /** Unticks a drug and takes its new card off the page. A drug that is not ticked is no fault. */
    @PostMapping("/rx/writeScriptRemoveFromReRxList")
    public void remove(@RequestParam(required = false) String reRxDrugId, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        RxSessionBean bean = openPage(request, response);
        if (bean == null) {
            return;
        }
        synchronized (bean) {
            if (bean.getReRxDrugIdList().remove(reRxDrugId)) {
                removeStagedCopy(bean, reRxDrugId);
            }
        }
    }

    /** The page of the patient that the request names, never the one that was opened last (#3875). */
    private RxSessionBean openPage(HttpServletRequest request, HttpServletResponse response) throws IOException {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
        }
        return bean;
    }

    @SuppressWarnings("java:S2445")
    private static void removeStagedCopy(RxSessionBean bean, String drugId) {
        int sourceId;
        try {
            sourceId = Integer.parseInt(drugId);
        } catch (NumberFormatException e) {
            logger.warn("No staged copy removed: malformed drug id");
            return;
        }
        synchronized (bean) {
            for (int i = bean.getStashSize() - 1; i >= 0; i--) {
                if (bean.getStashItem(i).getDrugReferenceId() == sourceId) {
                    bean.removeStashItem(i);
                }
            }
        }
    }

    /**
     * Confirms a client-supplied drug id belongs to the demographic the Rx session is scoped to.
     *
     * <p>The {@code _rx} write privilege says the caller may prescribe, not that this drug row is
     * theirs to touch.</p>
     */
    private boolean isDrugOfPatient(String drugIdParam, int demographicNo) {
        if (drugIdParam == null || drugIdParam.trim().isEmpty()) {
            logger.warn("Blocked re-Rx staging: no drug id supplied");
            return false;
        }

        int parsedDrugId;
        try {
            parsedDrugId = Integer.parseInt(drugIdParam.trim());
        } catch (NumberFormatException _) {
            logger.warn("Blocked re-Rx staging: malformed drug id");
            return false;
        }

        Drug drug = drugDao.find(parsedDrugId);
        if (drug == null) {
            logger.warn("Blocked re-Rx staging: drug not found");
            return false;
        }

        // getDemographicId() is a nullable Integer -- '!=' would unbox to an NPE on a null demographic_no.
        if (!Objects.equals(drug.getDemographicId(), demographicNo)) {
            // No ids: drug and demographic numbers correlate to patient records.
            logger.warn("Blocked cross-patient re-Rx staging: drug does not belong to the Rx session's patient");
            return false;
        }

        return true;
    }
}
