/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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


package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

import org.apache.commons.lang3.StringUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanFileWriter;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanSubmission;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingRequestGuards;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Generate Teleplan File: the page that writes the MSP claim file for the chosen billing physicians (or all of
 * them) into HOME_DIR, records the batch in billactivity, marks the claims billed and lists earlier batches.
 *
 * <p>Opening the page (the Administration menu item, the year archive links) is a GET with no {@code providers}
 * and only renders it. Generating is the page's Create Report form, a POST naming {@code providers}; a GET or HEAD
 * naming them is refused with 405 before anything is read or written, because the menu GET used to write a batch
 * of its own (issue #4439 D3).</p>
 *
 * @author jay
 */
public class GenerateTeleplanFile2Action extends ActionSupport {
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    /**
     * Creates a new instance of GenerateTeleplanFile2Action
     */
    public GenerateTeleplanFile2Action() {
    }

    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        // A plain GET or HEAD only opens the page and its Activity List; anything else is a request to generate.
        String method = request.getMethod();
        boolean readOnly = ("GET".equals(method) || "HEAD".equals(method)) && request.getParameter("providers") == null;
        if (readOnly) {
            return renderPage(loggedInInfo);
        }
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }
        if (StringUtils.isBlank(request.getParameter("providers"))) {
            // With no physician chosen the lookup matches none, and the commit still wrote an empty batch.
            request.setAttribute("error", "Select a provider to generate the Teleplan file.");
            return renderPage(loggedInInfo);
        }

        // The _billing w gate above admits every billing writer, but generating marks the selected
        // providers' claims billed. Hold this route to the same provider/site/team scope as the legacy
        // generator (ViewGenTeleplanGroupReport2Action): the selection is checked here, before anything
        // is read, and every practitioner the files cover is checked before the batch is committed.
        String selection = request.getParameter("providers");
        ProviderDataDao providerDataDao = SpringUtils.getBean(ProviderDataDao.class);
        BcTeleplanAccessValidator.requireGeneratePrivilege(securityInfoManager, loggedInInfo, selection,
                providerDataDao, null, null);
        BcTeleplanAccessValidator.Scope writeScope = BcTeleplanAccessValidator.resolveGenerateScope(
                securityInfoManager, loggedInInfo, providerDataDao, null, null);

        String home_dir = CarlosProperties.getInstance().getProperty("HOME_DIR");
        String dataCenterId = CarlosProperties.getInstance().getProperty("dataCenterId");

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String provider = request.getParameter("providers");
        String providerBillingNo = request.getParameter("providers");
        if (provider != null && provider.equals("all")) {
            providerBillingNo = "%";
        }
        ProviderData pd = new ProviderData();
        List list = pd.getProviderListWithInsuranceNo(providerBillingNo);

        ProviderData[] pdArr = new ProviderData[list.size()];

        for (int i = 0; i < list.size(); i++) {
            String provNo = (String) list.get(i);
            pdArr[i] = new ProviderData(provNo);
        }

        //This needs to be replaced for sim
        boolean testRun = false;
        //To prevent multiple submissions being generated at the same time
        try {
            SpringUtils.getBean(io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportCoordinator.class).generate(() -> {

                BillingmasterDAO billingmasterDAO = (BillingmasterDAO) SpringUtils.getBean(BillingmasterDAO.class);
                DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
                TeleplanFileWriter teleplanWr = new TeleplanFileWriter();
                teleplanWr.setBillingmasterDAO(billingmasterDAO);
                teleplanWr.setDemographicManager(demographicManager);
                TeleplanSubmission submission = teleplanWr.getSubmission(LoggedInInfo.getLoggedInInfoFromSession(request), testRun, pdArr, dataCenterId);

                if (submission.getNumClaims() == 0) {
                    throw new IllegalStateException("No eligible claims in the selected Teleplan batch");
                }
                // A corrected invoice can carry claim lines of a practitioner outside the selection, so
                // refuse before any file is written or claim marked billed.
                for (String practitioner : submission.getCoveredPractitioners()) {
                    if (!writeScope.permitsOhipNo(practitioner)) {
                        throw new SecurityException("missing required sec object (_admin.billing)");
                    }
                }
                BillActivityDAO bActDao = new BillActivityDAO();
                String batchCount = bActDao.getNextMonthlySequence("");

                // -commit the record to Bill Activity
                //Create Filename
                String filename = "H" + bActDao.getMonthCode() + UtilDateUtilities.getToday("yyMMdd_HHmmss") + "_" + Misc.forwardZero(batchCount, 3);

                MiscUtils.getLogger().debug("filename: " + filename + " home_dir " + home_dir);
                MiscUtils.getLogger().debug("Preparing Teleplan batch with {} claims", submission.getNumClaims());
            
            
            /*
              -Saves the html and msp file
              -commits updated for billing, billingmaster
              -commits log statements
              -commits Submission Links
             */
                //submission.commit(filename,home_dir);
                submission.commit(filename, home_dir, bActDao.getMonthCode(), batchCount, providerNo);

                return null;
            });
        } catch (SecurityException refused) {
            // An out-of-scope practitioner is an authorization failure, not an export error.
            throw refused;
        } catch (Exception failure) {
            var error = io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportErrors.describe(failure);
            MiscUtils.getLogger().error("BC Teleplan generation failed: " + error.message(),
                    io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportErrors.diagnostic(failure));
            response.setStatus(error.status());
            request.setAttribute("error", error.message());
        }
        return renderPage(loggedInInfo);
    }

    /** Renders the page with the choices {@link #publishPageScopes} allows this caller. */
    private String renderPage(LoggedInInfo loggedInInfo) {
        publishPageScopes(request, securityInfoManager, loggedInInfo);
        return SUCCESS;
    }

    /**
     * Publishes what TeleplanSubmission.jsp may offer the caller, for both actions that render it (this one and
     * {@link ManageTeleplan2Action}'s sendFile): the practitioners the generator accepts and whether All Providers
     * is among them, the batch files {@link DownloadBilling2Action} serves the caller, and so which batches it may
     * send. The page reads the attributes {@link ViewBillingTeleplanGroupReport2Action} publishes for the group
     * report, and offers nothing when one is missing.
     *
     * @param request HttpServletRequest the request the page renders
     * @param security SecurityInfoManager the privilege lookup service
     * @param loggedInInfo LoggedInInfo the caller
     */
    static void publishPageScopes(HttpServletRequest request, SecurityInfoManager security, LoggedInInfo loggedInInfo) {
        ProviderDataDao providerDataDao = SpringUtils.getBean(ProviderDataDao.class);
        request.setAttribute(ViewBillingTeleplanGroupReport2Action.SCOPE_ATTRIBUTE,
                BcTeleplanAccessValidator.resolveReadScope(security, loggedInInfo, providerDataDao, null, null));
        request.setAttribute(ViewBillingTeleplanGroupReport2Action.GENERATE_SCOPE_ATTRIBUTE,
                BcTeleplanAccessValidator.resolveGenerateScope(security, loggedInInfo, providerDataDao, null, null));
        request.setAttribute(ViewBillingTeleplanGroupReport2Action.CAN_GENERATE_ALL_ATTRIBUTE,
                BcTeleplanAccessValidator.canGenerateAll(security, loggedInInfo));
    }
}
/*
 // TODO:
 
 *-should i create a BillingDAO object? i think so
 *-should i create a billactivity primary key? i think so done
 */
