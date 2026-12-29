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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class RxChooseDrugController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    public RxChooseDrugController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    public void p(String s) {

    }

    @RequestMapping(path = "/carlosrx/chooseDrug", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    public String chooseDrug(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = "/rx/chooseDrug", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    public String rxChooseDrug(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * Stages the chosen drug as a new card.
     *
     * @return the staging result, or {@code null} after a redirect when the request names no open patient
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // Choosing a drug stages a card in the patient's stash: POST-only, refused before anything
        // else, because CSRFGuard does not check GET and a cross-site link must not be able to
        // stage medication (#3908). ChooseDrug.jsp posts its hidden chooseDrugForm.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "w", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        // Extract attributes we will need

        //     p("locale="+locale.toString());
        //    p("message="+messages.toString());
        // Setup variables
        // Changes staged Rx state: only the explicitly named patient's bean, never the fallback (#3875),
        // staged only by a caller with _rx write, globally and for that patient: a staged card can
        // only ever be saved by a writer (#3908).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendRedirect("error.html");
            return null;
        }

        try {

            RxPrescriptionData rxData = new RxPrescriptionData();
            RxDrugData drugData = new RxDrugData();

            // create Prescription
            RxPrescriptionData.Prescription rx =
                    rxData.newPrescription(bean.getProviderNo(), bean.getDemographicNo());


            String BN = request.getParameter("BN");
            String drugId = request.getParameter("drugId");
            rx.setBrandName(BN);
            // The results page's "drug not found" link chooses a custom drug with a blank id. Decide
            // that here: DrugRef refuses a blank id before the NumberFormatException fallback below
            // could see it (the failure crosses XML-RPC as "no record"), so the link staged nothing
            // and sent the prescriber straight back to the Rx page (#3908).
            if (drugId == null || drugId.isBlank()) {
                stageCustom(rx);
            } else {
                try {
                    stageFromMonograph(request, rx, drugData.getDrug(drugId), drugId);
                } catch (java.lang.NumberFormatException _) {          // Custom
                    stageCustom(rx);
                }
            }

            rx.setRxDate(RxUtil.Today());
            rx.setWrittenDate(new java.util.Date(rx.getRxDate().getTime()));
            rx.setEndDate(null);
            rx.setTakeMin(1);
            rx.setTakeMax(1);
            rx.setFrequencyCode("OID");
            rx.setDuration("30");
            rx.setDurationUnit("D");

            bean.setStashIndex(bean.addStashItem(loggedInInfo, rx));
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        }

        return SUCCESS;
    }

    /**
     * Fills the staged card from the DrugRef monograph of the chosen product: the brand, generic
     * name (its components), ATC, regional identifier and the combined strength as the dosage.
     */
    private void stageFromMonograph(HttpServletRequest request,
            RxPrescriptionData.Prescription rx, RxDrugData.DrugMonograph monograph, String drugId) {
        // Same key createNewRx stores: RxSessionBean.addStashItem de-dupes on brand name +
        // GCN_SEQNO, so leaving it null collapsed different products that share a brand name into
        // one stash entry.
        rx.setGCN_SEQNO(drugId);
        rx.setAtcCode(monograph.atc);
        rx.setBrandName(monograph.product);
        rx.setRegionalIdentifier(monograph.regionalIdentifier);
        StagedSigCalculator.applyMonographFormAndRoute(rx, monograph);
        request.setAttribute("components", monograph.components);
        if (monograph.components == null) {
            rx.setDosage("");
            rx.setGenericName(monograph.name);
            return;
        }
        StringBuilder dosage = new StringBuilder();
        StringBuilder genericName = new StringBuilder();
        for (Object component : monograph.components) {
            RxDrugData.DrugMonograph.DrugComponent dc = (RxDrugData.DrugMonograph.DrugComponent) component;
            if (!dosage.isEmpty()) {
                dosage.append(" / ");
            }
            dosage.append(dc.strength).append(' ').append(dc.unit);
            genericName.append(dc.name).append(' ').append(dc.strength).append(' ').append(dc.unit).append(' ');
        }
        rx.setDosage(dosage.toString());
        rx.setGenericName(genericName.toString());
    }

    /** Marks the card as a custom drug the prescriber names on the write-script page. */
    private static void stageCustom(RxPrescriptionData.Prescription rx) {
        rx.setBrandName(null);
        rx.setCustomName("");
        rx.setGCN_SEQNO("0");
    }
}
