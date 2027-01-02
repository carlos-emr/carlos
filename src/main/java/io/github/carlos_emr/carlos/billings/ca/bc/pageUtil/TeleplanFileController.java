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
 * Modifications by CARLOS Contributors, 2026: rewritten from GenerateTeleplanFile2Action.java,
 * SimulateTeleplanFile2Action.java and DownloadBilling2Action.java.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.LogTeleplanTxDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanSubmissionLinkDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanFileWriter;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanSubmission;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchPublisher;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportCoordinator;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportErrors;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanScopeResolver;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * The claim files for MSP: makes one for the chosen billing practitioners, previews one without changing anything,
 * lists the batches made so far and hands out their files. {@link TeleplanSendController} sends a batch.
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public class TeleplanFileController {

    private static final Logger logger = MiscUtils.getLogger();

    private static final String PAGE = "billing/CA/BC/TeleplanSubmission";
    private static final String SIMULATION_PAGE = "billing/CA/BC/TeleplanSimulation";
    /** Model value: why no claim file was made. */
    private static final String ERROR = "error";

    private final SecurityInfoManager securityInfoManager;
    private final TeleplanScopeResolver scopes;
    private final TeleplanExportCoordinator exportCoordinator;
    private final TeleplanBatchPublisher batchPublisher;
    private final BillingmasterDAO billingmasterDAO;
    private final DemographicManager demographicManager;
    private final BillActivityDao billActivityDao;
    private final BillingDao billingDao;
    private final BillingNoteDao billingNoteDao;
    private final BillingServiceDao billingServiceDao;
    private final PropertyDao propertyDao;
    private final LogTeleplanTxDao logTeleplanTxDao;
    private final TeleplanSubmissionLinkDao teleplanSubmissionLinkDao;
    private final TeleplanSubmissionViewModelAssembler submissionViewModel;
    private final TeleplanSimulationViewModelAssembler simulationViewModel;

    public TeleplanFileController(SecurityInfoManager securityInfoManager, TeleplanScopeResolver scopes,
            TeleplanExportCoordinator exportCoordinator,
            TeleplanBatchPublisher batchPublisher, @Qualifier("billingmasterDAO") BillingmasterDAO billingmasterDAO,
            DemographicManager demographicManager, BillActivityDao billActivityDao,
            @Qualifier("billingBCDaoImpl") BillingDao billingDao, BillingNoteDao billingNoteDao,
            BillingServiceDao billingServiceDao, PropertyDao propertyDao, LogTeleplanTxDao logTeleplanTxDao,
            TeleplanSubmissionLinkDao teleplanSubmissionLinkDao,
            TeleplanSubmissionViewModelAssembler submissionViewModel,
            TeleplanSimulationViewModelAssembler simulationViewModel) {
        this.securityInfoManager = securityInfoManager;
        this.scopes = scopes;
        this.exportCoordinator = exportCoordinator;
        this.batchPublisher = batchPublisher;
        this.billingmasterDAO = billingmasterDAO;
        this.demographicManager = demographicManager;
        this.billActivityDao = billActivityDao;
        this.billingDao = billingDao;
        this.billingNoteDao = billingNoteDao;
        this.billingServiceDao = billingServiceDao;
        this.propertyDao = propertyDao;
        this.logTeleplanTxDao = logTeleplanTxDao;
        this.teleplanSubmissionLinkDao = teleplanSubmissionLinkDao;
        this.submissionViewModel = submissionViewModel;
        this.simulationViewModel = simulationViewModel;
    }

    /** The second address is the one of the former group report, which bookmarks still open. */
    @GetMapping({"/billing/CA/BC/GenerateTeleplanFile", "/billing/CA/BC/ViewBillingTeleplanGroupReport"})
    @RequiresPrivilege({"_admin.billing", "_billing"})
    public String show(@RequestParam(name = "year", required = false) String year, LoggedInInfo user, Model model) {
        String error = (String) model.getAttribute(ERROR);
        boolean moreInvoices = Boolean.TRUE.equals(model.getAttribute("teleplanMoreInvoices"));
        model.addAttribute("page", submissionViewModel.assemble(year, user, error, moreInvoices));
        return PAGE;
    }

    /**
     * Writes the claim file into HOME_DIR, records the batch in billactivity and marks its claims as billed.
     *
     * @param selection the practitioner number whose claims are billed, or {@code all}
     * @param year      optional 4-digit archive year for the displayed Activity List
     */
    @PostMapping("/billing/CA/BC/GenerateTeleplanFile")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String generate(@RequestParam(name = "providers", required = false) String selection,
            @RequestParam(name = "year", required = false) String year, LoggedInInfo user,
            HttpServletResponse response, Model model) {
        if (StringUtils.isBlank(selection)) {
            // With no practitioner chosen the lookup matches none, and the commit still wrote an empty batch.
            model.addAttribute(ERROR, "Select a provider to generate the Teleplan file.");
            return show(year, user, model);
        }
        // Check both the provider selection and the practitioners on the final claim lines.
        BcTeleplanAccessValidator.Scope scope = scopes.requireBillable(user, selection);
        ProviderData[] providers = scopes.practitioners(selection);
        String directory = CarlosProperties.getInstance().getProperty("HOME_DIR");
        try {
            // One export at a time in the clinic. The publisher locks the selected claims during rendering.
            boolean moreInvoices = exportCoordinator.generate(() -> {
                TeleplanFileWriter writer = new TeleplanFileWriter(billingmasterDAO, demographicManager,
                        billingDao, billingNoteDao, billingServiceDao, propertyDao);
                batchPublisher.publish(directory, () -> prepareBatch(writer, providers, scope, user));
                return writer.hasMoreInvoices();
            });
            model.addAttribute("teleplanMoreInvoices", moreInvoices);
        } catch (SecurityException refused) {
            // An out-of-scope practitioner is an authorization failure, not an export error.
            throw refused;
        } catch (Exception failure) {
            TeleplanExportErrors.Failure error = TeleplanExportErrors.describe(failure);
            logger.error("BC Teleplan generation failed: {}", error.message(),
                    TeleplanExportErrors.diagnostic(failure));
            response.setStatus(error.status());
            model.addAttribute(ERROR, TeleplanExportErrors.operatorMessage(failure));
        }
        return show(year, user, model);
    }

    private TeleplanBatchPublisher.Batch prepareBatch(TeleplanFileWriter writer, ProviderData[] providers,
            BcTeleplanAccessValidator.Scope scope, LoggedInInfo user) {
        TeleplanSubmission submission = writer.getSubmission(user, false, providers, dataCenterId());
        if (submission.getNumClaims() == 0) {
            throw new IllegalStateException("No eligible claims in the selected Teleplan batch");
        }
        BcTeleplanAccessValidator.requireContributors(scope, submission.getCoveredPractitioners());
        BillActivityDAO activity = new BillActivityDAO(billActivityDao);
        String batchCount = activity.getNextMonthlySequence("");
        String month = activity.getMonthCode();
        String filename = "H" + month + UtilDateUtilities.getToday("yyMMdd_HHmmss")
                + "_" + Misc.forwardZero(batchCount, 3);
        return submission.prepareBatch(filename, month, batchCount, user.getLoggedInProviderNo(),
                new TeleplanSubmission.BatchDaos(billActivityDao, billingmasterDAO, logTeleplanTxDao,
                        teleplanSubmissionLinkDao, propertyDao));
    }

    /** Shows what a claim file would hold, without changing a bill or the sequence of the batches. */
    @GetMapping("/billing/CA/BC/SimulateTeleplanFile")
    @RequiresPrivilege("_billing")
    public String simulate(@RequestParam(name = "providers", required = false) String selection,
            @RequestParam(name = "xml_vdate", required = false) String from,
            @RequestParam(name = "xml_appointment_date", required = false) String through, LoggedInInfo user,
            Model model) {
        if (!securityInfoManager.hasPrivilege(user, "_admin.billing", SecurityInfoManager.WRITE, null)
                && !securityInfoManager.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_admin.billing or _admin)");
        }
        String reportHtml = StringUtils.isNotBlank(selection) ? preview(selection, from, through, user) : null;
        model.addAttribute("page", simulationViewModel.assemble(selection, from, through,
                (String) model.getAttribute(ERROR), reportHtml));
        return SIMULATION_PAGE;
    }

    private String preview(String selection, String from, String through, LoggedInInfo user) {
        LocalDate first = parseDate(from);
        LocalDate last = parseDate(through);
        if (first != null && last != null && last.isBefore(first)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return new TeleplanFileWriter(billingmasterDAO, demographicManager,
                billingDao, billingNoteDao, billingServiceDao, propertyDao).preview(user,
                scopes.practitioners(selection), dataCenterId(), first, last).getHtmlFile();
    }

    /**
     * Hands out one file of a batch, the claim file or its HTML report, as an attachment. The files hold health
     * numbers and claims of patients: a file goes out only when a batch names it, when the user may see every
     * practitioner in it, and after the audit entry has been written.
     *
     * @param type {@code msp} or {@code html} when only that file of the batch is wanted
     */
    // FindSecBugs PATH_TRAVERSAL_IN: the name is a single validated path component that a billactivity row names,
    // and the resolved file is checked to lie inside the canonical HOME_DIR before it is read.
    @GetMapping("/billing/CA/BC/DownloadBilling")
    @RequiresPrivilege({"_admin.billing", "_billing"})
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
            justification = "the name is a single validated path component that a billactivity row names, and the "
                    + "resolved file is checked to lie inside the canonical HOME_DIR before it is read")
    public void download(@RequestParam("filename") String name,
            @RequestParam(name = "type", required = false) String type, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        BcTeleplanAccessValidator.ReportType reportType = BcTeleplanAccessValidator.parseReportType(type)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
        String filename = validatedName(name);
        requireReadable(filename, reportType, user);
        // Read whole before any header is set, so a failed read still gets a clean error status.
        byte[] contents = read(filename);
        audit(filename, user, request);

        response.setContentType("application/octet-stream");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Content-Disposition", ContentDispositionHeader.attachment(filename, "teleplan"));
        response.setContentLength(contents.length);
        response.getOutputStream().write(contents); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- attachment download, octet-stream with nosniff
    }

    private static String validatedName(String name) {
        try {
            return PathValidationUtils.validatePathComponent(name, "Teleplan file name");
        } catch (FileValidationException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, e);
        }
    }

    /** Refuses what is not a file of a Teleplan batch: HOME_DIR holds the claim files of Ontario too. */
    private void requireReadable(String filename, BcTeleplanAccessValidator.ReportType reportType, LoggedInInfo user) {
        List<BillActivity> batches = billActivityDao.findCurrentByFilename(filename);
        if (batches.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        BcTeleplanAccessValidator.Scope scope = scopes.readable(user);
        if (!batches.stream().allMatch(batch -> BcTeleplanAccessValidator.permitsFileInBatch(filename, batch, scope))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (!BcTeleplanAccessValidator.permitsDownload(filename, batches, reportType, scope)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static byte[] read(String filename) {
        try {
            File homeDirectory = PathValidationUtils.getRequiredHomeDirectory();
            File file = PathValidationUtils.validateExistingPath(new File(homeDirectory, filename), homeDirectory);
            if (!file.isFile()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            return Files.readAllBytes(file.toPath());
        } catch (IOException | SecurityException e) {
            logger.warn("Teleplan batch file could not be read: {}", LogSafe.exceptionTrace(e));
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, null, e);
        }
    }

    /** A file whose reading cannot be recorded is not handed out. */
    private static void audit(String filename, LoggedInInfo user, HttpServletRequest request) {
        try {
            LogAction.addLogStrict(user.getLoggedInProviderNo(), LogConst.READ, LogConst.CON_BILLING, filename,
                    request.getRemoteAddr(), null, null);
        } catch (RuntimeException auditFailure) {
            logger.error("Teleplan batch download refused: the audit record could not be written: {}",
                    LogSafe.exceptionTrace(auditFailure));
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, null, auditFailure);
        }
    }

    private static String dataCenterId() {
        return CarlosProperties.getInstance().getProperty("dataCenterId");
    }

    private static LocalDate parseDate(String date) {
        try {
            return StringUtils.isBlank(date) ? null : LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, e);
        }
    }
}
