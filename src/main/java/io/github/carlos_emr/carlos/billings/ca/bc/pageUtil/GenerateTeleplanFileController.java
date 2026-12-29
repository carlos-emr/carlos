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


package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;


import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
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
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchPublisher;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportCoordinator;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportErrors;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingRequestGuards;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;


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
@PageController
public class GenerateTeleplanFileController extends PageSupport {
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    /**
     * Creates a new instance of GenerateTeleplanFileController
     */
    public GenerateTeleplanFileController() {
    }

    @RequestMapping(path = "/billing/CA/BC/GenerateTeleplanFile", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/TeleplanSubmission.jsp")
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        // A plain GET or HEAD only opens the page and its Activity List; anything else is a request to generate.
        String method = request.getMethod();
        boolean readOnly = ("GET".equals(method) || "HEAD".equals(method)) && request.getParameter("providers") == null;
        if (readOnly) {
            BcTeleplanAccessValidator.requireBillingRead(securityInfoManager, loggedInInfo);
            return renderPage(loggedInInfo);
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }
        if (StringUtils.isBlank(request.getParameter("providers"))) {
            // With no physician chosen the lookup matches none, and the commit still wrote an empty batch.
            request.setAttribute("error", "Select a provider to generate the Teleplan file.");
            return renderPage(loggedInInfo);
        }

        // Check both the provider selection and the practitioners on the final claim lines.
        String selection = request.getParameter("providers");
        ProviderDataDao providerDataDao = SpringUtils.getBean(ProviderDataDao.class);
        BcTeleplanAccessValidator.requireGeneratePrivilege(securityInfoManager, loggedInInfo, selection,
                providerDataDao, null, null);
        BcTeleplanAccessValidator.Scope writeScope = BcTeleplanAccessValidator.resolveGenerateScope(
                securityInfoManager, loggedInInfo, providerDataDao, null, null);

        String home_dir = CarlosProperties.getInstance().getProperty("HOME_DIR");
        String dataCenterId = CarlosProperties.getInstance().getProperty("dataCenterId");

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        ProviderData[] providers = selectedProviders(selection);

        // Serialize exports across the clinic. The publisher locks the selected claims during rendering.
        try {
            SpringUtils.getBean(TeleplanExportCoordinator.class).generate(() -> {
                TeleplanFileWriter writer = newWriter();
                SpringUtils.getBean(TeleplanBatchPublisher.class).publish(home_dir, () -> {
                    TeleplanSubmission submission = writer.getSubmission(loggedInInfo, false, providers, dataCenterId);
                    if (submission.getNumClaims() == 0) {
                        throw new IllegalStateException("No eligible claims in the selected Teleplan batch");
                    }
                    BcTeleplanAccessValidator.requireContributors(writeScope, submission.getCoveredPractitioners());
                    BillActivityDAO activity = new BillActivityDAO();
                    String batchCount = activity.getNextMonthlySequence("");
                    String month = activity.getMonthCode();
                    String filename = "H" + month + UtilDateUtilities.getToday("yyMMdd_HHmmss")
                            + "_" + Misc.forwardZero(batchCount, 3);
                    return submission.prepareBatch(filename, month, batchCount, providerNo);
                });
                if (writer.hasMoreInvoices()) request.setAttribute("teleplanMoreInvoices", true);
                return null;
            });
        } catch (SecurityException refused) {
            // An out-of-scope practitioner is an authorization failure, not an export error.
            throw refused;
        } catch (Exception failure) {
            var error = TeleplanExportErrors.describe(failure);
            MiscUtils.getLogger().error("BC Teleplan generation failed: " + error.message(),
                    TeleplanExportErrors.diagnostic(failure));
            response.setStatus(error.status());
            request.setAttribute("error", TeleplanExportErrors.operatorMessage(failure));
        }
        return renderPage(loggedInInfo);
    }

    /**
     * Both Teleplan menus and the writer use the same active billing providers. A practitioner
     * number can also belong to a non-physician, for example a nurse practitioner.
     *
     * @param selection exact practitioner number or {@code all}
     * @return provider names and practitioner numbers for the menu and the writer
     */
    public static ProviderData[] selectedProviders(String selection) {
        return SpringUtils.getBean(ProviderDataDao.class).findAllBilling("1").stream()
                .filter(p -> StringUtils.isNotBlank(p.getOhipNo()))
                .filter(p -> "all".equals(selection) || p.getOhipNo().equals(selection))
                .map(p -> {
                    ProviderData provider = new ProviderData();
                    provider.setProviderNo(p.getId());
                    provider.setOhip_no(p.getOhipNo());
                    provider.setFirst_name(p.getFirstName());
                    provider.setLast_name(p.getLastName());
                    return provider;
                }).toArray(ProviderData[]::new);
    }

    static TeleplanFileWriter newWriter() {
        TeleplanFileWriter writer = new TeleplanFileWriter();
        writer.setBillingmasterDAO(SpringUtils.getBean(BillingmasterDAO.class));
        writer.setDemographicManager(SpringUtils.getBean(DemographicManager.class));
        return writer;
    }

    /** Renders the page with the choices {@link #publishPageScopes} allows this caller. */
    private String renderPage(LoggedInInfo loggedInInfo) {
        publishPageScopes(request, securityInfoManager, loggedInInfo);
        return SUCCESS;
    }

    /**
     * Publishes what TeleplanSubmission.jsp may offer the caller, for both actions that render it (this one and
     * {@link ManageTeleplanController}'s sendFile): the practitioners the generator accepts and whether All Providers
     * is among them, the batch files {@link DownloadBillingController} serves the caller, and so which batches it may
     * send. The page reads the attributes {@link ViewBillingTeleplanGroupReportController} publishes for the group
     * report, and offers nothing when one is missing.
     *
     * @param request HttpServletRequest the request the page renders
     * @param security SecurityInfoManager the privilege lookup service
     * @param loggedInInfo LoggedInInfo the caller
     */
    static void publishPageScopes(HttpServletRequest request, SecurityInfoManager security, LoggedInInfo loggedInInfo) {
        ProviderDataDao providerDataDao = SpringUtils.getBean(ProviderDataDao.class);
        request.setAttribute(ViewBillingTeleplanGroupReportController.SCOPE_ATTRIBUTE,
                BcTeleplanAccessValidator.resolveReadScope(security, loggedInInfo, providerDataDao, null, null));
        request.setAttribute(ViewBillingTeleplanGroupReportController.GENERATE_SCOPE_ATTRIBUTE,
                BcTeleplanAccessValidator.resolveGenerateScope(security, loggedInInfo, providerDataDao, null, null));
        request.setAttribute(ViewBillingTeleplanGroupReportController.CAN_GENERATE_ALL_ATTRIBUTE,
                BcTeleplanAccessValidator.canGenerateAll(security, loggedInInfo));
    }
}
/*
 // TODO:
 
 *-should i create a BillingDAO object? i think so
 *-should i create a billactivity primary key? i think so done
 */
