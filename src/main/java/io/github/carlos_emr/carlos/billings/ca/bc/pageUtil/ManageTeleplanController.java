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

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.text.MessageFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;
import java.util.SortedMap;
import java.util.TreeMap;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MspErrorCodes;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanAPI;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanCodesManager;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanDiagnosticCodeParser;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanExplanatoryCodeParser;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanResponse;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanSequenceDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanService;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanUserPassDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingCodeData;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeScheduleService;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * The page on which a clinic looks after its connection to Teleplan, through which it claims from MSP: the stored log
 * on, the sequence number of the claims, the lists of codes that MSP publishes and the remittance. The eligibility
 * check, which opens from the patient, asks Teleplan in the same way.
 *
 * @since 2026-12-29
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public class ManageTeleplanController {

    /** Shown when Teleplan may or may not have changed the password. */
    static final String NO_PASSWORD_CHANGE_ANSWER = "Teleplan did not confirm the password change, so the password "
            + "stored here was not changed. Teleplan may still have changed it: if the next connection is refused, "
            + "set the password here to the new one.";
    static final String PASSWORD_CHANGE_REFUSED =
            "Teleplan refused the password change and gave no reason. The password was not changed.";
    static final String NO_SEQUENCE_ANSWER = "Teleplan did not answer, so the sequence number stored here was not "
            + "changed. Please try again or contact support.";

    private static final Logger logger = MiscUtils.getLogger();

    private static final String PAGE = "billing/CA/BC/teleplan/ManageTeleplan";
    private static final String ELIGIBILITY_PAGE = "billing/CA/BC/checkEligibility";
    /** Model value: why nothing was done. */
    private static final String ERROR = "error";
    /** Model value: what was done. */
    private static final String MESSAGE = "message";

    /** The numbers under which Teleplan offers its lists. */
    private static final String EXPLANATORY_CODES = "1";
    private static final String DIAGNOSTIC_CODES = "2";
    private static final String BILLING_CODES = "3";

    private static final int HIGHEST_SEQUENCE_NUMBER = 9_999_999;

    private final DiagnosticCodeDao diagnosticCodeDao;
    private final DemographicManager demographicManager;

    public ManageTeleplanController(DiagnosticCodeDao diagnosticCodeDao, DemographicManager demographicManager) {
        this.diagnosticCodeDao = diagnosticCodeDao;
        this.demographicManager = demographicManager;
    }

    @GetMapping(value = "/billing/CA/BC/ManageTeleplan", params = "!method")
    @RequiresPrivilege({"_billing", "_admin.billing"})
    public String show() {
        return PAGE;
    }

    @PostMapping("/billing/CA/BC/ManageTeleplanSetUserNameAndPassword")
    @RequiresPrivilege(value = {"_billing", "_admin.billing"}, level = SecurityInfoManager.WRITE)
    public String setUserNameAndPassword(@RequestParam(name = "user", required = false) String userName,
            @RequestParam(name = "pass", required = false) String password, LoggedInInfo user, Locale locale,
            Model model) {
        requireBillingSuperuser(user);
        if (StringUtils.isAnyBlank(userName, password)) {
            return failed(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.enterUserNameAndPassword"), model);
        }
        TeleplanUserPassDAO account = new TeleplanUserPassDAO();
        account.saveUpdateUsername(userName);
        account.saveUpdatePasssword(password);
        return done(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.userNameAndPasswordSaved"), model);
    }

    /** Stores the password in CARLOS only. An empty box must not replace the one that every log on needs. */
    @PostMapping("/billing/CA/BC/ManageTeleplanSetPassword")
    @RequiresPrivilege(value = {"_billing", "_admin.billing"}, level = SecurityInfoManager.WRITE)
    public String setPassword(@RequestParam(name = "newpass", required = false) String password, LoggedInInfo user,
            Locale locale, Model model) {
        requireBillingSuperuser(user);
        if (StringUtils.isBlank(password)) {
            return failed(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.enterPassword"), model);
        }
        new TeleplanUserPassDAO().saveUpdatePasssword(password);
        return done(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.passwordSaved"), model);
    }

    /** Changes the password at Teleplan, and stores it in CARLOS once Teleplan has confirmed the change. */
    @PostMapping("/billing/CA/BC/ManageTeleplanChangePassword")
    @RequiresPrivilege(value = {"_billing", "_admin.billing"}, level = SecurityInfoManager.WRITE)
    public String changePassword(@RequestParam(name = "newpass", required = false) String password,
            @RequestParam(name = "confpass", required = false) String repeated, LoggedInInfo user, Locale locale,
            Model model) {
        requireBillingSuperuser(user);
        if (StringUtils.isBlank(password)) {
            return failed(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.enterPassword"), model);
        }
        if (!password.equals(repeated)) {
            return failed(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.passwordsDiffer"), model);
        }
        TeleplanUserPassDAO account = new TeleplanUserPassDAO();
        String[] stored = account.getUsernamePassword();
        TeleplanAPI teleplan = new TeleplanAPI();
        String refusal = logOnToChangePassword(teleplan, stored, locale);
        if (refusal != null) {
            return failed(refusal, model);
        }
        TeleplanResponse reply = teleplan.changePassword(stored[0], stored[1], password, repeated);
        if (reply == null) {
            return failed(NO_PASSWORD_CHANGE_ANSWER, model);
        }
        if (!reply.isSuccess()) {
            return failed(StringUtils.defaultIfBlank(reply.getMsgs(), PASSWORD_CHANGE_REFUSED).trim(), model);
        }
        account.saveUpdatePasssword(password);
        return done(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.passwordChanged"), model);
    }

    @PostMapping("/billing/CA/BC/ManageTeleplanFetchSequenceNumber")
    @RequiresPrivilege(value = {"_billing", "_admin.billing"}, level = SecurityInfoManager.WRITE)
    public String fetchSequenceNumber(LoggedInInfo user, Locale locale, Model model) throws Exception {
        requireBillingSuperuser(user);
        String dataCenter = CarlosProperties.getInstance().getProperty("dataCenterId", "");
        if (dataCenter.length() != 5) {
            return failed(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.dataCenterNotSet"), model);
        }
        TeleplanService service = new TeleplanService();
        TeleplanAPI teleplan = logOn(service, locale, model);
        if (teleplan == null) {
            return PAGE;
        }
        OptionalInt sequenceNumber = service.getSequenceNumber(teleplan, dataCenter);
        if (sequenceNumber.isEmpty()) {
            return failed(NO_SEQUENCE_ANSWER, model);
        }
        new TeleplanSequenceDAO().saveUpdateSequence(sequenceNumber.getAsInt());
        return PAGE;
    }

    /** @param number read as text, so that the page can say why it is refused (issue #5066) */
    @PostMapping("/billing/CA/BC/ManageTeleplanSetSequenceNumber")
    @RequiresPrivilege(value = {"_billing", "_admin.billing"}, level = SecurityInfoManager.WRITE)
    public String setSequenceNumber(@RequestParam(name = "num", required = false) String number, LoggedInInfo user,
            Locale locale, Model model) {
        requireBillingSuperuser(user);
        int sequenceNumber;
        try {
            sequenceNumber = Integer.parseInt(number);
        } catch (NumberFormatException _) {
            return failed(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.sequenceNotNumber"), model);
        }
        if (sequenceNumber < 0 || sequenceNumber > HIGHEST_SEQUENCE_NUMBER) {
            return failed(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.sequenceOutOfRange"), model);
        }
        new TeleplanSequenceDAO().saveUpdateSequence(sequenceNumber);
        return PAGE;
    }

    /** Lists the codes that are new or have another price at MSP; the user chooses which of them CARLOS takes over. */
    @PostMapping("/billing/CA/BC/ManageTeleplanFetchBillingCodes")
    @RequiresPrivilege(value = {"_billing", "_admin.billing"}, level = SecurityInfoManager.WRITE)
    public String fetchBillingCodes(Locale locale, Model model) throws Exception {
        File list = download(BILLING_CODES, locale, model);
        if (list == null) {
            return PAGE;
        }
        model.addAttribute("codes", new TeleplanCodesManager().parse(list));
        return "billing/CA/BC/teleplan/ManageBillingCodes";
    }

    /** @param codes the chosen lines of MSP's list: the code in five columns, its fee in eight, then its text */
    @PostMapping("/billing/CA/BC/ManageTeleplanCommitBillingCodes")
    @RequiresPrivilege(value = {"_billing", "_admin.billing"}, level = SecurityInfoManager.WRITE)
    public String commitBillingCodes(@RequestParam(name = "codes", required = false) String[] codes, Locale locale,
            Model model) {
        if (codes == null) {
            return failed(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.noBillingCodesChosen"), model);
        }
        if (!Arrays.stream(codes).allMatch(ManageTeleplanController::namesCodeAndFee)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        BillingCodeData billingCodes = new BillingCodeData();
        int added = 0;
        for (String line : codes) {
            String code = line.substring(0, 5);
            String fee = line.substring(5, 13).trim();
            if (billingCodes.getBillingCodeByCode(code) == null) {
                billingCodes.addBillingCode(code, line.substring(13).trim(), fee);
                added++;
            } else {
                billingCodes.updateBillingCodePrice(code, fee);
            }
        }
        return done(MessageFormat.format(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.billingCodesUpdated"),
                added, codes.length - added), model);
    }

    private static boolean namesCodeAndFee(String line) {
        return line.length() >= 13 && BcFeeScheduleService.isPrice(line.substring(5, 13).trim());
    }

    /** Adds the diagnostic codes that CARLOS does not know. The text of a known code stays as the clinic has it. */
    @PostMapping("/billing/CA/BC/ManageTeleplanUpdateDiagnosticCodes")
    @RequiresPrivilege(value = {"_billing", "_admin.billing"}, level = SecurityInfoManager.WRITE)
    public String updateDiagnosticCodes(Locale locale, Model model) throws IOException {
        File list = download(DIAGNOSTIC_CODES, locale, model);
        if (list == null) {
            return PAGE;
        }
        SortedMap<String, String> codes;
        try (BufferedReader lines = open(list)) {
            codes = TeleplanDiagnosticCodeParser.parse(lines);
        }
        int added = 0;
        for (Map.Entry<String, String> code : codes.entrySet()) {
            if (diagnosticCodeDao.getByDxCode(code.getKey()).isEmpty()) {
                DiagnosticCode unknown = new DiagnosticCode();
                unknown.setDiagnosticCode(code.getKey());
                unknown.setDescription(code.getValue());
                unknown.setRegion("BC");
                unknown.setStatus("A");
                diagnosticCodeDao.persist(unknown);
                added++;
            }
        }
        return done(MessageFormat.format(
                LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.diagnosticCodesUpdated"), added), model);
    }

    @PostMapping("/billing/CA/BC/ManageTeleplanUpdateExplanatoryCodes")
    @RequiresPrivilege(value = {"_billing", "_admin.billing"}, level = SecurityInfoManager.WRITE)
    public String updateExplanatoryCodes(Locale locale, Model model) throws IOException {
        File list = download(EXPLANATORY_CODES, locale, model);
        if (list == null) {
            return PAGE;
        }
        SortedMap<String, String> received;
        try (BufferedReader lines = open(list)) {
            received = TeleplanExplanatoryCodeParser.parse(lines);
        }
        if (received.isEmpty()) {
            return failed(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.explanatoryCodesNotFound"), model);
        }
        MspErrorCodes codes = new MspErrorCodes();
        codes.putAll(received);
        if (!codes.save()) {
            return failed(LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.explanatoryCodesNotSaved"), model);
        }
        logger.info("Msp error codes {}", codes.size());
        StringBuilder result = new StringBuilder(
                LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.explanatoryCodesUpdated"));
        new TreeMap<>(codes).forEach((code, text) -> result.append('\n').append(code).append(" -- ").append(text));
        return done(result.toString(), model);
    }

    /**
     * The import of the remittance needs the same right: without it Teleplan must not hand over a remittance that the
     * import would then turn away.
     */
    @PostMapping("/billing/CA/BC/ManageTeleplanFetchRemittance")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String fetchRemittance(Locale locale, Model model) {
        TeleplanAPI teleplan = logOn(new TeleplanService(), locale, model);
        if (teleplan == null) {
            return PAGE;
        }
        TeleplanResponse reply = teleplan.getRemittance(true);
        if (!bringsFile(reply, locale, model)) {
            return PAGE;
        }
        model.addAttribute("filename", reply.getRealFilename());
        return "forward:/billing/CA/BC/ProcessRemittance";
    }

    /** Asks about one patient, so it needs the billing right itself; the right to administer billing is not enough. */
    @PostMapping("/billing/CA/BC/ManageTeleplanCheckEligibility")
    @RequiresPrivilege("_billing")
    public String checkEligibility(@RequestParam("demographic") Integer demographicNo, LoggedInInfo user,
            Locale locale, Model model) throws IOException {
        Demographic patient = demographicManager.getDemographic(user, demographicNo.toString());
        if (patient == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        TeleplanAPI teleplan = logOn(new TeleplanService(), locale, model);
        if (teleplan == null) {
            return ELIGIBILITY_PAGE;
        }
        Date today = new Date();
        TeleplanResponse reply = teleplan.checkElig(patient.getHin(),
                patient.getYearOfBirth(), patient.getMonthOfBirth(), patient.getDateOfBirth(),
                UtilDateUtilities.justYear(today), UtilDateUtilities.justMonth(today), UtilDateUtilities.justDay(today),
                true, true, true); // also the charge for a visit, the last eye exam and restrictions
        if (reply == null) {
            model.addAttribute(ERROR, TeleplanMessages.NO_ANSWER);
            return ELIGIBILITY_PAGE;
        }
        model.addAttribute("Result", reply.getResult());
        if (StringUtils.isBlank(reply.getRealFilename())) {
            model.addAttribute("Msgs", reply.getMsgs());
            return ELIGIBILITY_PAGE;
        }
        List<String> answer;
        try (BufferedReader lines = open(reply.getFile())) {
            answer = lines.lines().toList();
        }
        model.addAttribute("MsgsLines", answer);
        if (answer.stream().anyMatch(ManageTeleplanController::saysNotEligible)) {
            model.addAttribute("Result", "Failure");
        }
        return ELIGIBILITY_PAGE;
    }

    /** Teleplan answers a check with success also for a patient who is not covered on the day of service. */
    private static boolean saysNotEligible(String line) {
        return line.startsWith("ELIG_ON_DOS:")
                && AsciiStrings.equalsIgnoreCase("no", line.substring("ELIG_ON_DOS:".length()).trim());
    }

    /** Not showing the forms to others is not enough: a POST of another billing login reaches the same handlers. */
    private static void requireBillingSuperuser(LoggedInInfo user) {
        String superuser = CarlosProperties.getInstance().getProperty("BILLING_SUPERUSER");
        if (StringUtils.isEmpty(superuser) || !superuser.equals(user.getLoggedInProviderNo())) {
            throw new SecurityException("missing required billing superuser (BILLING_SUPERUSER)");
        }
    }

    /**
     * Logs on without {@link TeleplanService}, which refuses an expired password: Teleplan accepts nothing else with
     * such a password, but it does take the change.
     *
     * @return why the log on failed, or {@code null} when the password can be changed
     */
    private static String logOnToChangePassword(TeleplanAPI teleplan, String[] stored, Locale locale) {
        TeleplanResponse reply;
        try {
            reply = teleplan.login(stored[0], stored[1]);
        } catch (RuntimeException e) {
            logger.debug("Failed to log on to Teleplan for a password change: {}", LogSafe.exceptionTrace(e));
            return TeleplanMessages.NOT_REACHED;
        }
        if (reply == null) {
            return TeleplanMessages.NO_ANSWER;
        }
        if (reply.isSuccess() || "EXPIRED.PASSWORD".equals(reply.getResult())) {
            return null;
        }
        return TeleplanMessages.reason(reply.getMsgs(), "billing.bc.manageTeleplan.logOnRefused", locale);
    }

    /** @return the client that is logged on, or {@code null} when the log on failed; the page then says why */
    private static TeleplanAPI logOn(TeleplanService service, Locale locale, Model model) {
        String[] stored = new TeleplanUserPassDAO().getUsernamePassword();
        try {
            return service.getTeleplanAPI(stored[0], stored[1]);
        } catch (Exception e) {
            logger.debug("Failed to log on to Teleplan: {}", LogSafe.exceptionTrace(e));
            model.addAttribute(ERROR, TeleplanMessages.logOnFailed(e, locale));
            return null;
        }
    }

    /** @return the list that Teleplan sent, or {@code null} when it sent none; the page then says why */
    private static File download(String list, Locale locale, Model model) {
        TeleplanAPI teleplan = logOn(new TeleplanService(), locale, model);
        if (teleplan == null) {
            return null;
        }
        TeleplanResponse reply = teleplan.getAsciiFile(list);
        return bringsFile(reply, locale, model) ? reply.getFile() : null;
    }

    /** Whether Teleplan's reply is a success that brings a file. When it is not, the page says why. */
    private static boolean bringsFile(TeleplanResponse reply, Locale locale, Model model) {
        if (reply == null) {
            model.addAttribute(ERROR, TeleplanMessages.NO_ANSWER);
            return false;
        }
        if (reply.isSuccess() && StringUtils.isNotBlank(reply.getRealFilename())) {
            return true;
        }
        model.addAttribute(ERROR,
                TeleplanMessages.reason(reply.getMsgs(), "billing.bc.manageTeleplan.noFile", locale));
        return false;
    }

    /** Opens a file that Teleplan sent, which lies in the document directory or in a temporary directory. */
    // FindSecBugs PATH_TRAVERSAL_IN: DOCUMENT_DIR comes from the configuration, not from the request.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
            justification = "DOCUMENT_DIR comes from the configuration, not from the request")
    private static BufferedReader open(File file) throws IOException {
        File documents = new File(CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"));
        File validated;
        try {
            validated = PathValidationUtils.validateExistingPath(file, documents);
        } catch (SecurityException _) {
            if (!PathValidationUtils.isInAllowedTempDirectory(file)) {
                throw new SecurityException("File access not allowed outside designated directory");
            }
            validated = file;
        }
        return new BufferedReader(new FileReader(validated)); // codeql[java/path-injection] -- checked just above
    }

    private static String failed(String reason, Model model) {
        model.addAttribute(ERROR, reason);
        return PAGE;
    }

    private static String done(String result, Model model) {
        model.addAttribute(MESSAGE, result);
        return PAGE;
    }
}
