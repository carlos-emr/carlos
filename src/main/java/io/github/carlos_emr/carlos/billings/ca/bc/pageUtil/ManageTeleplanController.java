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
import java.util.ArrayList;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.OptionalInt;
import java.util.Properties;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.entities.Billactivity;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MspErrorCodes;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanAPI;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanCodesManager;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanExplanatoryCodeParser;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanLogOnException;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanNotSentException;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanResponse;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanSequenceDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanService;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanUserPassDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingCodeData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * @author jay
 */
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class ManageTeleplanController extends PageSupport {
    /** Request attribute holding the message the Teleplan page shows when an action fails. */
    private static final String ERROR_MESSAGE = "error";
    /** Request attribute holding the text the Teleplan page shows, line by line, when an action has done its work. */
    private static final String RESULT_MESSAGE = "message";
    private static final String SET_USER_NAME = "setUserName";
    private static final String GET_SEQUENCE_NUMBER = "getSequenceNumber";
    private static final String SET_SEQUENCE_NUMBER = "setSequenceNumber";
    private static final String SET_PASS = "setPass";

    private static final String CHANGE_PASS = "changePass";
    private static final String CHECK_ELIG = "checkElig";
    private static final String REMIT = "remit";

    private static final Set<String> WRITE_METHODS = Set.of(
            SET_USER_NAME,
            "updateBillingCodes",
            "updateteleplanICDCodesList",
            "updateExplanatoryCodesList",
            "commitUpdateBillingCodes",
            GET_SEQUENCE_NUMBER,
            SET_SEQUENCE_NUMBER,
            "sendFile",
            REMIT,
            SET_PASS,
            CHANGE_PASS);
    /**
     * The writes the page offers only to the billing superuser (BILLING_SUPERUSER, compared as the page's
     * oscarPropertiesCheck does): the Teleplan sequence, set by hand or fetched from Teleplan and stored, and the
     * stored Teleplan username and password.
     */
    private static final Set<String> SUPERUSER_METHODS =
            Set.of(SET_SEQUENCE_NUMBER, GET_SEQUENCE_NUMBER, SET_USER_NAME, SET_PASS, CHANGE_PASS);

    private final SecurityInfoManager securityInfoManager;

    private static Logger log = MiscUtils.getLogger();

    /**
     * Shown when a Teleplan request got no reply with a result: none came, the exchange failed once the request was
     * sent, or Teleplan redirected it, which is never followed (TeleplanAPI). Whether Teleplan acted on the request
     * is not known.
     */
    static final String NO_TELEPLAN_ANSWER = "Teleplan did not answer. Please try again or contact support.";

    /**
     * Shown when a password change got no reply with a result. The stored password is kept: Teleplan may or may not
     * have changed it.
     */
    static final String NO_PASSWORD_CHANGE_ANSWER = "Teleplan did not confirm the password change, so the password "
            + "stored here was not changed. Teleplan may still have changed it: if the next connection is refused, "
            + "set the password here to the new one.";

    /** Shown when Teleplan refused a password change without giving a reason. */
    static final String PASSWORD_CHANGE_REFUSED =
            "Teleplan refused the password change and gave no reason. The password was not changed.";

    /**
     * Shown when Get Sequence # got no reply with a result. The sequence stored here is kept: Teleplan named no
     * number to store.
     */
    static final String NO_SEQUENCE_ANSWER = "Teleplan did not answer, so the sequence number stored here was not "
            + "changed. Please try again or contact support.";
    private final DiagnosticCodeDao diagnosticCodeDao;
    private final TeleplanBatchSendService teleplanBatchSendService;
    private final ProviderDataDao providerDataDao;
    private final BillActivityDao billActivityDao;
    private final DemographicManager demographicManager;

    /**
     * Creates a new instance of ManageTeleplanController
     */
    public ManageTeleplanController(SecurityInfoManager securityInfoManager, DiagnosticCodeDao diagnosticCodeDao,
            TeleplanBatchSendService teleplanBatchSendService, ProviderDataDao providerDataDao,
            BillActivityDao billActivityDao, DemographicManager demographicManager) {
        this.securityInfoManager = securityInfoManager;
        this.diagnosticCodeDao = diagnosticCodeDao;
        this.teleplanBatchSendService = teleplanBatchSendService;
        this.providerDataDao = providerDataDao;
        this.billActivityDao = billActivityDao;
        this.demographicManager = demographicManager;
    }

    @GetOrPostMapping("/billing/CA/BC/ManageTeleplan")
    @RequiresPrivilege({"_billing", "_admin.billing"})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/teleplan/ManageTeleplan.jsp")
    @Outcome(name = "codelist", view = "/WEB-INF/jsp/billing/CA/BC/teleplan/ManageBillingCodes.jsp")
    @Outcome(name = "submission", view = "/WEB-INF/jsp/billing/CA/BC/TeleplanSubmission.jsp")
    @Outcome(name = "remit", forward = "/billing/CA/BC/ProcessRemittance")
    @Outcome(name = "checkElig", view = "/WEB-INF/jsp/billing/CA/BC/checkEligibility.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String method = request.getParameter("method");
        boolean writes = method != null && WRITE_METHODS.contains(method);
        if ((writes || CHECK_ELIG.equals(method)) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (CHECK_ELIG.equals(method)) {
            // Asks Teleplan about one patient, so it needs the billing right itself, not billing administration.
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)) {
                throw new SecurityException("missing required sec object (_billing)");
            }
        } else {
            // Either right opens the page, as for Generate Teleplan File, whose Send posts here.
            BcTeleplanAccessValidator.requireBillingRead(securityInfoManager, loggedInInfo);
        }
        if (writes && !securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing or _admin.billing)");
        }
        // The page goes on to the remittance import (GenTaController), which needs this right. Without it the caller is
        // refused here, before Teleplan hands over a remittance the import would then turn away.
        if (REMIT.equals(method) && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }
        requireBillingSuperuser(method, loggedInInfo);

        //log.debug("UNSPECIFIED ACTION!");
        if (SET_USER_NAME.equals(method)) {
            return setUserName(request);
        } else if ("updateBillingCodes".equals(method)) {
            return updateBillingCodes(request);
        } else if ("updateteleplanICDCodesList".equals(method)) {
            return updateteleplanICDCodesList(request);
        } else if ("updateExplanatoryCodesList".equals(method)) {
            return updateExplanatoryCodesList(request);
        } else if ("commitUpdateBillingCodes".equals(method)) {
            return commitUpdateBillingCodes(request);
        } else if (GET_SEQUENCE_NUMBER.equals(method)) {
            return getSequenceNumber(request);
        } else if (SET_SEQUENCE_NUMBER.equals(method)) {
            return setSequenceNumber(request);
        } else if ("sendFile".equals(method)) {
            return sendFile(request);
        } else if (REMIT.equals(method)) {
            return remit(request);
        } else if (SET_PASS.equals(method)) {
            return setPass(request);
        } else if (CHANGE_PASS.equals(method)) {
            return changePass(request);
        } else if (CHECK_ELIG.equals(method)) {
            return checkElig(request);
        } 
        return SUCCESS;
    }

    public String setUserName(HttpServletRequest request) {
        log.debug("SET USER NA<E ACTION JACKSON");
        String username = request.getParameter("user");
        String password = request.getParameter("pass");

        log.debug("username {} password [REDACTED]", LogSafe.sanitize(username));

        if (isBlank(username) || isBlank(password)) {
            request.setAttribute(ERROR_MESSAGE,
                    LocaleUtils.getMessage(request, "billing.bc.manageTeleplan.enterUserNameAndPassword"));
            return SUCCESS;
        }

        TeleplanUserPassDAO dao = new TeleplanUserPassDAO();
        dao.saveUpdateUsername(username);
        dao.saveUpdatePasssword(password);
        request.setAttribute(RESULT_MESSAGE,
                LocaleUtils.getMessage(request, "billing.bc.manageTeleplan.userNameAndPasswordSaved"));
        return SUCCESS;
    }

    /**
     * Logs on to Teleplan with the stored user name and password. When that fails, the Teleplan page's message says
     * why: Teleplan's own reason, or a text of CARLOS's own when the password has expired, when Teleplan gave no
     * reason, and when it could not be reached.
     *
     * @return the logged on client, or {@code null} when the log on failed
     */
    private TeleplanAPI logOn(HttpServletRequest request, TeleplanService service) {
        String[] userpass = new TeleplanUserPassDAO().getUsernamePassword();
        try {
            return service.getTeleplanAPI(userpass[0], userpass[1]);
        } catch (Exception e) {
            log.debug("Failed to log on to Teleplan: {}", LogSafe.exceptionTrace(e));
            request.setAttribute(ERROR_MESSAGE, logOnFailure(request, e));
            return null;
        }
    }

    private String logOnFailure(HttpServletRequest request, Exception failure) {
        if (!(failure instanceof TeleplanLogOnException logOn) || !logOn.isRefusal()) {
            return "Failed to connect to Teleplan. Please try again or contact support.";
        }
        if (logOn.isPasswordExpired()) {
            return LocaleUtils.getMessage(request, "billing.bc.manageTeleplan.passwordExpired");
        }
        return teleplanReason(request, logOn.getMessage(), "billing.bc.manageTeleplan.logOnRefused");
    }

    /**
     * Whether Teleplan's reply to a download is a success that brings a file. When it is not, the Teleplan page's
     * message says why and there is no file to open.
     */
    private boolean bringsFile(HttpServletRequest request, TeleplanResponse reply) {
        if (reply == null) {
            request.setAttribute(ERROR_MESSAGE, NO_TELEPLAN_ANSWER);
            return false;
        }
        String file = reply.getRealFilename();
        if (reply.isSuccess() && file != null && !file.isBlank()) {
            return true;
        }
        request.setAttribute(ERROR_MESSAGE, teleplanReason(request,
                reply.getMsgs(), "billing.bc.manageTeleplan.noFile"));
        return false;
    }

    /** Teleplan's own message, which the page encodes, or the text of {@code keyWithoutReason} when it gave none. */
    private String teleplanReason(HttpServletRequest request, String teleplanMessage, String keyWithoutReason) {
        return teleplanMessage == null || teleplanMessage.isBlank()
                ? LocaleUtils.getMessage(request, keyWithoutReason) : teleplanMessage.trim();
    }

    public String updateBillingCodes(HttpServletRequest request)
            throws Exception {

        TeleplanAPI tAPI = logOn(request, new TeleplanService());
        if (tAPI == null) {
            return SUCCESS;
        }

        TeleplanResponse tr = tAPI.getAsciiFile("3");
        if (!bringsFile(request, tr)) {
            return SUCCESS;
        }

        log.debug("Teleplan file selected");

        File file = tr.getFile();
        TeleplanCodesManager tcm = new TeleplanCodesManager();
        List list = tcm.parse(file);
        request.setAttribute("codes", list);
        return "codelist";
    }

    public String updateteleplanICDCodesList(HttpServletRequest request)
            throws Exception {

        log.debug("UPDATE ICD  CODE WITH PARSING");
        TeleplanAPI tAPI = logOn(request, new TeleplanService());
        if (tAPI == null) {
            return SUCCESS;
        }
        TeleplanResponse tr = tAPI.getAsciiFile("2");
        if (!bringsFile(request, tr)) {
            return SUCCESS;
        }

        log.debug("Teleplan file selected");

        File file = tr.getFile();

        // Use PathValidationUtils to validate file is in allowed directory or temp
        File allowedDir = new File(CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"));
        try {
            file = PathValidationUtils.validateExistingPath(file, allowedDir);
        } catch (SecurityException _) {
            // File might be in temp directory from Teleplan API
            if (!PathValidationUtils.isInAllowedTempDirectory(file)) {
                throw new SecurityException("File access not allowed outside designated directory");
            }
        }

        String line = null;
        Properties dxProp = new Properties();
        try (BufferedReader buff = new BufferedReader(new FileReader(file))) { // codeql[java/path-injection] — validated by PathValidationUtils.validateExistingPath + isInAllowedTempDirectory guard
            while ((line = buff.readLine()) != null) {
                if (!line.startsWith("REM")) {
                    log.debug("{}={}", LogSafe.sanitize(line.substring(0, 5).trim()), LogSafe.sanitize(line.substring(4).trim()));
                    String code = line.substring(0, 5).trim();
                    String desc = line.substring(4).trim();

                    if (dxProp.containsKey(code)) {//Some of the lines in file double up for a longer desc.
                        String dxDesc = dxProp.getProperty(code);
                        dxDesc += " " + desc;
                        dxProp.setProperty(code, dxDesc);
                    } else {
                        dxProp.put(code, desc);
                    }

                }
            }
        }

        Enumeration dxKeys = dxProp.keys();
        while (dxKeys.hasMoreElements()) {
            String code = (String) dxKeys.nextElement();
            String desc = dxProp.getProperty(code);

            List<DiagnosticCode> dxList = diagnosticCodeDao.getByDxCode(code);
            if (dxList == null || dxList.size() == 0) { //New Code
                DiagnosticCode dxCode = new DiagnosticCode();
                log.debug("Adding new code {} desc : {}", LogSafe.sanitize(code), LogSafe.sanitize(desc));
                dxCode.setDiagnosticCode(code);
                dxCode.setDescription(desc);
                dxCode.setRegion("BC");
                dxCode.setStatus("A");
                diagnosticCodeDao.persist(dxCode);
            }


        }
        return SUCCESS;
    }

    /*
     *  2 = MSP ICD9 Codes (3 char)
     *      1 = MSP Explanatory Codes List
     */

    public String updateExplanatoryCodesList(HttpServletRequest request)
            throws Exception {


        TeleplanAPI tAPI = logOn(request, new TeleplanService());
        if (tAPI == null) {
            return SUCCESS;
        }

        TeleplanResponse tr = tAPI.getAsciiFile("1");
        if (!bringsFile(request, tr)) {
            return SUCCESS;
        }

        log.debug("Teleplan file selected");

        File file = tr.getFile();

        // Use PathValidationUtils to validate file is in allowed directory or temp
        File allowedDir = new File(CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"));
        try {
            file = PathValidationUtils.validateExistingPath(file, allowedDir);
        } catch (SecurityException _) {
            // File might be in temp directory from Teleplan API
            if (!PathValidationUtils.isInAllowedTempDirectory(file)) {
                throw new SecurityException("File access not allowed outside designated directory");
            }
        }

        SortedMap<String, String> received;
        try (BufferedReader buff = new BufferedReader(new FileReader(file))) { // codeql[java/path-injection] — validated by PathValidationUtils.validateExistingPath + isInAllowedTempDirectory guard
            received = TeleplanExplanatoryCodeParser.parse(buff);
        }
        if (received.isEmpty()) {
            request.setAttribute(ERROR_MESSAGE,
                    LocaleUtils.getMessage(request, "billing.bc.manageTeleplan.explanatoryCodesNotFound"));
            return SUCCESS;
        }

        MspErrorCodes errorCodes = new MspErrorCodes();
        errorCodes.putAll(received);
        if (!errorCodes.save()) {
            request.setAttribute(ERROR_MESSAGE,
                    LocaleUtils.getMessage(request, "billing.bc.manageTeleplan.explanatoryCodesNotSaved"));
            return SUCCESS;
        }

        StringBuilder result = new StringBuilder(
                LocaleUtils.getMessage(request, "billing.bc.manageTeleplan.explanatoryCodesUpdated"));
        new TreeMap<>(errorCodes).forEach((code, text) ->
                result.append('\n').append(code).append(" -- ").append(text));
        request.setAttribute(RESULT_MESSAGE, result.toString());

        log.info("Msp error codes {}", errorCodes.size());
        return SUCCESS;
    }

    public String commitUpdateBillingCodes(HttpServletRequest request) {
        String[] codes = request.getParameterValues("codes");
        if (codes != null) {
            for (String code : codes) {
                String nCode = code.substring(0, 5);
                String fee = code.substring(5, 13).trim();
                String desc = code.substring(13).trim();
                BillingCodeData bcd = new BillingCodeData();
                if (bcd.getBillingCodeByCode(nCode) == null) { //NEW CODE
                    bcd.addBillingCode(nCode, desc, fee);
                } else { //UPDATE PRICE
                    bcd.updateBillingCodePrice(nCode, fee);
                }
            }
        }
        return SUCCESS;
    }

    public String getSequenceNumber(HttpServletRequest request)
            throws Exception {
        log.debug("getSequenceNumber");
        CarlosProperties prop = CarlosProperties.getInstance();
        String datacenter = prop.getProperty("dataCenterId", "");
        if (datacenter.length() != 5) {
            //this.addMessages() //TODO:ADD MESSAGE ABOUT DATA CENTER NOT BEING CORRECT
            log.debug("returning because of datacenter #{}", LogSafe.sanitize(datacenter));
            return SUCCESS;
        }
        TeleplanService tService = new TeleplanService();
        TeleplanAPI tAPI = logOn(request, tService);
        if (tAPI == null) {
            return SUCCESS;
        }

        OptionalInt sequenceNumber = tService.getSequenceNumber(tAPI, datacenter);
        if (sequenceNumber.isEmpty()) {
            request.setAttribute(ERROR_MESSAGE, NO_SEQUENCE_ANSWER);
            return SUCCESS;
        }

        TeleplanSequenceDAO seq = new TeleplanSequenceDAO();
        seq.saveUpdateSequence(sequenceNumber.getAsInt());
        return SUCCESS;
    }

    /**
     * Refuses one of {@link #SUPERUSER_METHODS} to any login but the billing superuser. Hiding the forms is not enough: a
     * POST from another billing login reaches the same methods.
     */
    private static void requireBillingSuperuser(String method, LoggedInInfo loggedInInfo) {
        if (method != null && SUPERUSER_METHODS.contains(method) && !isBillingSuperuser(loggedInInfo)) {
            throw new SecurityException("missing required billing superuser (BILLING_SUPERUSER)");
        }
    }

    /** Whether the login is the one BILLING_SUPERUSER names, exactly as ManageTeleplan.jsp decides to show the forms. */
    private static boolean isBillingSuperuser(LoggedInInfo loggedInInfo) {
        String superUser = CarlosProperties.getInstance().getProperty("BILLING_SUPERUSER");
        return superUser != null && !superUser.isEmpty() && loggedInInfo != null
                && superUser.equals(loggedInInfo.getLoggedInProviderNo());
    }

    public String setSequenceNumber(HttpServletRequest request) {
        log.debug("setSequenceNumber");
        String sequence = request.getParameter("num");
        int sequenceNumber = -1;
        try {
            sequenceNumber = Integer.parseInt(sequence);
        } catch (Exception _) {
            // A refused number stores nothing; the page shows "error" so the user knows why (issue #5066).
            request.setAttribute(ERROR_MESSAGE, LocaleUtils.getMessage(request, "billing.bc.manageTeleplan.sequenceNotNumber"));
            return SUCCESS;
        }

        if (sequenceNumber < 0 || sequenceNumber > 9999999) {
            request.setAttribute(ERROR_MESSAGE, LocaleUtils.getMessage(request, "billing.bc.manageTeleplan.sequenceOutOfRange"));
            return SUCCESS;
        }

        TeleplanSequenceDAO seq = new TeleplanSequenceDAO();
        seq.saveUpdateSequence(sequenceNumber);
        return SUCCESS;
    }

    /**
     * Sends one claim batch to Teleplan, at most once (issue #7011).
     *
     * <p>{@link TeleplanBatchSendService#sendOnce} holds the batch locked from its status check until it is marked
     * sent, and a second Send of the batch (a double click, another window) is refused at once rather than queued
     * behind the first ({@link TeleplanBatchSendService.BatchBusyException}): it uploads nothing and the page asks the
     * user to wait for the other Send's message. Logging
     * in to Teleplan happens inside that lock, so a second Send cannot wait on the login while the first uploads and
     * then upload again. A Send after the first has finished is told the batch was already sent. Every outcome
     * returns to the submission page with a message, and a batch whose upload may have reached Teleplan without a
     * confirmed reply stays unsent with a message asking the user to check with MSP before sending it again. The page
     * then shows that warning beside the batch and offers Send again, which posts the upload's number as
     * {@code reconciledAttempt}; every other Send of the batch is refused until it is sent, and every Send while an
     * upload may still be on its way. A Send holds every batch that names the same claim file, since the whole file
     * is uploaded. A batch whose claim file
     * cannot be read, or whose upload never reached Teleplan (the login failed, or Teleplan could not be reached), is
     * not sent, and the page says so rather than asking the user to check with MSP. So is a Send that could not start
     * for any reason but another Send of the batch (the database unavailable, say): the page says nothing was sent,
     * not that another Send is under way.</p>
     */
    public String sendFile(HttpServletRequest request) {
        log.debug("sendFile Start");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        Integer batchId = parseBatchId(request.getParameter("id"));
        List l = batchId == null ? List.of() : new BillActivityDAO().getBillactivityByID(batchId.toString());
        if (l.isEmpty()) {
            return sendFinished(request, loggedInInfo, "billing.bc.manageTeleplan.sendBatchNotFound");
        }

        Billactivity b = (Billactivity) l.get(0);
        String filename = b.getOhipfilename();
        requireSendScope(loggedInInfo, filename);

        CarlosProperties prop = CarlosProperties.getInstance();
        File homeDir = new File(prop.getProperty("HOME_DIR", ""));
        File f = PathValidationUtils.validatePath(filename, homeDir);


        if (log.isDebugEnabled()) {
            // File.canRead() returns a boolean.
            // nosemgrep: carlos.crlf-injection-logs
            log.debug("File is Readable: {}", f.canRead());
            // File.exists() returns a boolean.
            // nosemgrep: carlos.crlf-injection-logs
            log.debug("File exists: {}", f.exists());
            log.debug("Resolved Teleplan file");
        }
        if (!f.isFile() || !f.canRead()) {
            // Checked before the send: the upload would fail on opening the file, before anything went to Teleplan,
            // and be reported as an upload of unknown outcome, asking the user to check with MSP for claims that
            // were never sent.
            log.warn("Teleplan claim file for the batch is missing or unreadable; nothing was sent");
            return sendFinished(request, loggedInInfo, "billing.bc.manageTeleplan.sendFileMissing");
        }

        AtomicReference<Exception> loginFailure = new AtomicReference<>();
        AtomicBoolean uploadStarted = new AtomicBoolean(false);
        // This Send's upload number, once its records are committed: a failure after that settles this upload only.
        AtomicReference<Long> recordedAttempt = new AtomicReference<>();
        TeleplanBatchSendService.SendResult sent;
        try {
            sent = teleplanBatchSendService.sendOnce(batchId, parseAttempt(request.getParameter("reconciledAttempt")),
                    loginAndUpload(f, loginFailure, uploadStarted), recordedAttempt::set);
        } catch (TeleplanBatchSendService.BatchBusyException _) {
            // Another Send holds the batch or another batch naming its claim file (a double click, another window):
            // nothing went to Teleplan, and the other Send's page says what happened to the file.
            log.info("Teleplan send refused: another Send of the batch or its claim file holds it");
            return sendFinished(request, loggedInInfo, "billing.bc.manageTeleplan.sendNotStarted");
        } catch (RuntimeException e) {
            // Thrown before the upload: the send could not start (the database unavailable, say) and nothing went to
            // Teleplan; no other Send is involved, so the page does not tell the user to wait for one. Thrown after
            // it: settling the upload failed (the commit that marks the batch sent, say), so Teleplan may hold the
            // claims while the batch still reads unsent. The upload's record was committed before it started and
            // stays, so the page warns beside the batch and refuses a plain Send of it.
            log.warn("Teleplan send did not finish (upload started: {}): {}", uploadStarted.get(),
                    LogSafe.exceptionTrace(e));
            Long attempt = recordedAttempt.get();
            if (attempt != null) {
                settleFailedSend(teleplanBatchSendService, batchId, attempt, uploadStarted.get());
            }
            if (uploadStarted.get()) {
                return sendFinished(request, loggedInInfo, "billing.bc.manageTeleplan.sendOutcomeUnknown");
            }
            return sendFinished(request, loggedInInfo, "billing.bc.manageTeleplan.sendFailedBeforeUpload");
        }
        if (log.isDebugEnabled()) {
            log.debug("sendFile End {}", LogSafe.sanitizeObject(sent.outcome()));
        }

        return sendOutcomePage(request, loggedInInfo, sent, loginFailure.get());
    }

    /**
     * Settles the failed Send's own upload ({@link TeleplanBatchSendService#settleFailedSend}): marked ended when the
     * claim file may have gone out, so the page shows the warning and Send again at once rather than the upload as
     * under way, and removed when it never went out. A failure here is logged and left: the page then shows the upload
     * as under way until {@link TeleplanBatchSendService#ENDED_AFTER} has passed, and refuses every Send of the file
     * until then.
     */
    private static void settleFailedSend(TeleplanBatchSendService sender, int batchId, long attempt,
            boolean uploadStarted) {
        try {
            sender.settleFailedSend(batchId, attempt, uploadStarted);
        } catch (RuntimeException e) {
            log.warn("Could not settle the failed Teleplan upload: {}", LogSafe.exceptionTrace(e));
        }
    }

    /**
     * The upload {@link TeleplanBatchSendService#sendOnce} runs under the batch's lock: it logs in to Teleplan there,
     * so a second Send waiting on the login while this one uploaded could not, once this upload's outcome turned out
     * unknown, take the lock and upload the claims again. A failed login sends no claims, so it is reported as
     * nothing sent ({@code loginFailure}); {@code uploadStarted} is set just before the claim file goes out.
     */
    private TeleplanBatchSendService.BatchUpload loginAndUpload(File claimFile, AtomicReference<Exception> loginFailure,
            AtomicBoolean uploadStarted) {
        return () -> {
            TeleplanAPI teleplan;
            try {
                String[] userpass = new TeleplanUserPassDAO().getUsernamePassword();
                // Each request, the log on and the upload, is cancelled after TeleplanAPI.SEND_EXCHANGE_DEADLINE.
                teleplan = new TeleplanService().getTeleplanAPIForSend(userpass[0], userpass[1]);
            } catch (Exception e) {
                // The login sends no claims, so nothing of the batch reached Teleplan.
                loginFailure.set(e);
                throw new TeleplanNotSentException(e);
            }
            uploadStarted.set(true);
            log.info("sending file");
            return teleplan.putMSPFileForSend(claimFile);
        };
    }

    /** The submission page for a finished Send, with the message its outcome calls for. */
    private String sendOutcomePage(HttpServletRequest request,
            LoggedInInfo loggedInInfo, TeleplanBatchSendService.SendResult sent,
            Exception loginFailure) {
        switch (sent.outcome()) {
            case SENT:
                return sendFinished(request, loggedInInfo, null);
            case ALREADY_SENT:
                return sendFinished(request, loggedInInfo, "billing.bc.manageTeleplan.sendAlreadySent");
            case NOT_FOUND:
                return sendFinished(request, loggedInInfo, "billing.bc.manageTeleplan.sendBatchNotFound");
            case REFUSED_BY_TELEPLAN:
                if (sent.teleplanMessages() != null && !sent.teleplanMessages().isBlank()) {
                    // Teleplan's own reason, as before; the page encodes it.
                    request.setAttribute(ERROR_MESSAGE, sent.teleplanMessages());
                    TeleplanSubmissionPage.publishScopes(request, securityInfoManager, providerDataDao, loggedInInfo);
                    return "submission";
                }
                return sendFinished(request, loggedInInfo, "billing.bc.manageTeleplan.sendRefused");
            case NOT_SENT:
                if (loginFailure instanceof TeleplanLogOnException logOn && logOn.isRefusal()) {
                    request.setAttribute(ERROR_MESSAGE, logOnFailure(request, logOn));
                    TeleplanSubmissionPage.publishScopes(request, securityInfoManager, providerDataDao, loggedInInfo);
                    return "submission";
                }
                return sendFinished(request, loggedInInfo, loginFailure != null
                        ? "billing.bc.manageTeleplan.sendLoginFailed"
                        : "billing.bc.manageTeleplan.sendNotDelivered");
            case EARLIER_SEND_UNCONFIRMED:
                return sendFinished(request, loggedInInfo, "billing.bc.manageTeleplan.sendEarlierUnconfirmed");
            case UPLOAD_IN_PROGRESS:
                return sendFinished(request, loggedInInfo, "billing.bc.manageTeleplan.sendInProgress");
            case OUTCOME_UNKNOWN:
            default:
                return sendFinished(request, loggedInInfo, "billing.bc.manageTeleplan.sendOutcomeUnknown");
        }
    }

    /** The batch id a Send posts, or {@code null} when it is missing or not a whole number. */
    private static Integer parseBatchId(String id) {
        if (id == null) {
            return null;
        }
        try {
            return Integer.valueOf(id.trim());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    /**
     * The unconfirmed upload a Send again names, or {@code null} for a plain Send or a value that is not a number:
     * a {@code null} is never taken as reconciling an upload, so a mangled value sends nothing.
     */
    private static Long parseAttempt(String attempt) {
        if (attempt == null || attempt.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(attempt.trim());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    /** Returns to the submission page with {@code messageKey}'s text as its error, or none when it is null. */
    private String sendFinished(HttpServletRequest request, LoggedInInfo loggedInInfo, String messageKey) {
        if (messageKey != null) {
            request.setAttribute(ERROR_MESSAGE, LocaleUtils.getMessage(request, messageKey));
        }
        TeleplanSubmissionPage.publishScopes(request, securityInfoManager, providerDataDao, loggedInInfo);
        return "submission";
    }

    /**
     * Sending submits a batch's claims to MSP, so it is held to the generator's scope: a caller whose billing is
     * site- or team-restricted sends only a claim file whose every practitioner it may generate for, which is
     * when TeleplanSubmission.jsp offers Send. An unrestricted caller is not checked.
     */
    private void requireSendScope(LoggedInInfo loggedInInfo, String filename) {
        BcTeleplanAccessValidator.Scope writeScope = BcTeleplanAccessValidator.resolveGenerateScope(
                securityInfoManager, loggedInInfo, providerDataDao, null, null);
        if (writeScope.unrestricted()) {
            return;
        }
        List<BillActivity> batches = billActivityDao.findCurrentByFilename(filename);
        if (!BcTeleplanAccessValidator.permitsDownload(filename, batches, BcTeleplanAccessValidator.ReportType.MSP,
                writeScope)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }
    }

    public String remit(HttpServletRequest request) {

        TeleplanAPI tAPI = logOn(request, new TeleplanService());
        if (tAPI == null) {
            return SUCCESS;
        }

        TeleplanResponse tr = tAPI.getRemittance(true);
        if (!bringsFile(request, tr)) {
            return SUCCESS;
        }
        log.debug("{}", LogSafe.sanitize(tr.toString()));
        log.debug("Teleplan file selected");
        request.setAttribute("filename", tr.getRealFilename());
        return "remit";
    }

    public String setPass(HttpServletRequest request) {
        String newpass = request.getParameter("newpass");
        if (isBlank(newpass)) {
            return askForThePassword(request);
        }
        TeleplanUserPassDAO dao = new TeleplanUserPassDAO();
        dao.saveUpdatePasssword(newpass);
        request.setAttribute(RESULT_MESSAGE, LocaleUtils.getMessage(request, "billing.bc.manageTeleplan.passwordSaved"));
        return SUCCESS;
    }

    /** An empty box must not replace the stored password, which every log on to Teleplan needs. */
    private String askForThePassword(HttpServletRequest request) {
        request.setAttribute(ERROR_MESSAGE, LocaleUtils.getMessage(request, "billing.bc.manageTeleplan.enterPassword"));
        return SUCCESS;
    }

    private static boolean isBlank(String entered) {
        return entered == null || entered.isBlank();
    }

    public String changePass(HttpServletRequest request) {

        String newpass = request.getParameter("newpass");
        String confpass = request.getParameter("confpass");

        if (isBlank(newpass)) {
            return askForThePassword(request);
        }
        if (!newpass.equals(confpass)) {
            request.setAttribute(ERROR_MESSAGE,
                    LocaleUtils.getMessage(request, "billing.bc.manageTeleplan.passwordsDiffer"));
            return SUCCESS;
        }
        //CHECK TELEPLAN

        TeleplanUserPassDAO dao = new TeleplanUserPassDAO();
        String[] userpass = dao.getUsernamePassword();


        TeleplanAPI tAPI = new TeleplanAPI();
        TeleplanResponse loginResponse;
        try {
            //THIS IS DIFFERENT BECAUSE THE NORMAL TELEPLAN SERVICE WILL THROW AN EXCEPTION BECAUSE IT CHECKS FOR RESULT OF SUCCESS.
            //IF PASSWORD HAS EXPIRED THE RESULTS is EXPIRED.PASSWORD
            loginResponse = tAPI.login(userpass[0], userpass[1]);
        } catch (Exception e) {
            log.debug("Failed to connect to Teleplan API in changePass: {}", LogSafe.exceptionTrace(e));
            request.setAttribute(ERROR_MESSAGE, "Failed to connect to Teleplan. Please try again or contact support.");
            return SUCCESS;
        }
        if (loginResponse == null) {
            request.setAttribute(ERROR_MESSAGE, NO_TELEPLAN_ANSWER);
            return SUCCESS;
        }
        if (!loginResponse.isSuccess() && !"EXPIRED.PASSWORD".equals(loginResponse.getResult())) {
            request.setAttribute(ERROR_MESSAGE,
                    teleplanReason(request, loginResponse.getMsgs(), "billing.bc.manageTeleplan.logOnRefused"));
            return SUCCESS;
        }

        TeleplanResponse tr = tAPI.changePassword(userpass[0], userpass[1], newpass, confpass);
        if (tr == null) {
            request.setAttribute(ERROR_MESSAGE, NO_PASSWORD_CHANGE_ANSWER);
            return SUCCESS;
        }
        log.debug("change password {}", LogSafe.sanitize(tr.getResult()));
        if (!tr.isSuccess()) {
            String message = tr.getMsgs();
            request.setAttribute(ERROR_MESSAGE,
                    message == null || message.isBlank() ? PASSWORD_CHANGE_REFUSED : message.trim());
        } else {
            dao.saveUpdatePasssword(newpass);
            request.setAttribute(RESULT_MESSAGE,
                    LocaleUtils.getMessage(request, "billing.bc.manageTeleplan.passwordChanged"));
        }
        return SUCCESS;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String checkElig(HttpServletRequest request)
            throws Exception {
        log.debug("checkElig");
        String demographicNo = request.getParameter("demographic");
        CarlosProperties prop = CarlosProperties.getInstance();
        Demographic demo = demographicManager.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demographicNo);

        Date billingDate = new Date();

        TeleplanAPI tAPI = logOn(request, new TeleplanService());
        if (tAPI == null) {
            return "checkElig";
        }

        String phn = demo.getHin();
        String dateofbirthyyyy = demo.getYearOfBirth();
        String dateofbirthmm = demo.getMonthOfBirth();
        String dateofbirthdd = demo.getDateOfBirth();
        String dateofserviceyyyy = UtilDateUtilities.justYear(billingDate);
        String dateofservicemm = UtilDateUtilities.justMonth(billingDate);
        String dateofservicedd = UtilDateUtilities.justDay(billingDate);
        boolean patientvisitcharge = true;
        boolean lasteyeexam = true;
        boolean patientrestriction = true;

        TeleplanResponse tr = tAPI.checkElig(phn, dateofbirthyyyy, dateofbirthmm, dateofbirthdd, dateofserviceyyyy, dateofservicemm, dateofservicedd, patientvisitcharge, lasteyeexam, patientrestriction);
        if (tr == null) {
            request.setAttribute(ERROR_MESSAGE, NO_TELEPLAN_ANSWER);
            return "checkElig";
        }
        log.debug("{}", LogSafe.sanitize(tr.getResult()));
        // isSuccess() returns a boolean, not raw response text.
        // nosemgrep: carlos.crlf-injection-logs
        log.debug("isSuccess: {}", tr.isSuccess());
        log.debug("{}", LogSafe.sanitize(tr.toString()));
        request.setAttribute("Result", tr.getResult());


        String realFile = tr.getRealFilename();
        if (realFile != null && !realFile.trim().equals("")) {
            File file = tr.getFile();

            // Use PathValidationUtils to validate file is in allowed directory or temp
            File allowedDir = new File(CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"));
            try {
                file = PathValidationUtils.validateExistingPath(file, allowedDir);
            } catch (SecurityException _) {
                // File might be in temp directory from Teleplan API
                if (!PathValidationUtils.isInAllowedTempDirectory(file)) {
                    throw new SecurityException("File access not allowed outside designated directory");
                }
            }

            List<String> msgLines = new ArrayList<>();
            String line = null;

            try (BufferedReader buff = new BufferedReader(new FileReader(file))) { // codeql[java/path-injection] — validated by PathValidationUtils.validateExistingPath + isInAllowedTempDirectory guard
                while ((line = buff.readLine()) != null) {
                    if (line.startsWith("ELIG_ON_DOS:")) {
                        String el = line.substring(12).trim();
                        if (el.equalsIgnoreCase("no")) {
                            request.setAttribute("Result", "Failure");
                        }
                    }
                    msgLines.add(line);
                }
            }
            request.setAttribute("MsgsLines", msgLines);

        } else {
            request.setAttribute("Msgs", tr.getMsgs());

        }

        //request.setAttribute("message", tr.toString());
        return "checkElig";
    }

}
