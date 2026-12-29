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


package io.github.carlos_emr.carlos.lab.ca.all.web;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Lab;
import io.github.carlos_emr.carlos.commn.model.LabTest;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.CMLLabHL7Generator;
import io.github.carlos_emr.carlos.lab.ca.all.util.GDMLLabHL7Generator;
import io.github.carlos_emr.carlos.lab.ca.all.util.MDSLabHL7Generator;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;

import io.github.carlos_emr.CarlosProperties;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class SubmitLabByFormController extends PageSupport {
    /** Stored with every lab this page imports ({@code hl7TextMessage.serviceName}): the name earlier imports carry. */
    private static final String SERVICE_NAME = "SubmitLabByForm2Action";

    private static final int STORAGE_NOT_STARTED = -1;
    private static final Pattern TEST_ROW = Pattern.compile("test_([1-9][0-9]{0,8})\\.id");

    /** Shared with the HTML input. A test name needs a character other than a separator, control, or BOM. */
    public static final String TEST_NAME_PATTERN = "[\\s\\S]*[^\\p{Z}\\p{Cc}\\uFEFF][\\s\\S]*";
    private static final Pattern TEST_NAME = Pattern.compile(TEST_NAME_PATTERN);

    Logger logger = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;

    public SubmitLabByFormController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/oscarMDS/SubmitLab", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "manage", view = "/WEB-INF/jsp/oscarMDS/CreateLab.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws Exception {
        if ("saveManage".equals(request.getParameter("method"))) {
            return saveManage(request, response, messages);
        }
        return manage();
    }

    public String manage() {
        return "manage";
    }

    /**
     * Process a lab form submission: validate privileges, construct a Lab with its LabTest entries,
     * generate an HL7 message, check that its own parser reads every result back, save and register the
     * HL7 file, and invoke the configured message handler.
     *
     * Storage and handler exceptions are logged and reported according to transaction completion.
     *
     * @return {@link #NONE} after redirecting a completed or uncertain storage attempt,
     *         or after rejecting a non-POST request with HTTP 405;
     *         or "manage" with errors when storage was rejected, rolled back or never started
     * @throws SecurityException if the current user lacks the required "_lab" write privilege
     * @throws Exception for form-field parsing or file I/O errors before storage begins
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use.
    // FindSecBugs PREDICTABLE_RANDOM: Math.random only adds a local HL7 filename suffix.
    // Do not use this suppression for secrets, tokens, authorization, or request-controlled random values.
    @SuppressFBWarnings(value = {"PATH_TRAVERSAL_IN", "PREDICTABLE_RANDOM"}, justification = "PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use. PREDICTABLE_RANDOM: Math.random only creates a local HL7 filename suffix, not a secret, token, or authorization decision")
    public String saveManage(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        logger.info("in save lab from form");
        String labName = request.getParameter("labname");
        String accession = request.getParameter("accession");
        String labReqDate = request.getParameter("lab_req_date");

        String lastName = request.getParameter("lastname");
        String firstName = request.getParameter("firstname");
        String hin = request.getParameter("hin");
        String sex = request.getParameter("sex");
        String dob = request.getParameter("dob");
        String phone = request.getParameter("phone");

        String billingNo = request.getParameter("billingNo");
        String pLastName = request.getParameter("pLastname");
        String pFirstName = request.getParameter("pFirstname");
        String cc = request.getParameter("cc");

        String ipAddr = request.getRemoteAddr();
        SimpleDateFormat dateTimeFormatter = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        SimpleDateFormat dateFormatter = new SimpleDateFormat("yyyy-MM-dd");


        Lab lab = new Lab();
        lab.setLabName(labName);
        lab.setAccession(accession);
        lab.setLabReqDate(dateTimeFormatter.parse(labReqDate));
        lab.setLastName(lastName);
        lab.setFirstName(firstName);
        lab.setHin(hin);
        lab.setSex(sex);
        lab.setDob(dateFormatter.parse(dob));
        lab.setPhone(phone);
        lab.setBillingNo(billingNo);
        lab.setProviderLastName(pLastName);
        lab.setProviderFirstName(pFirstName);
        lab.setCc(cc);

        // A deleted row leaves a gap in the monotonically assigned field names.
        // Read the submitted rows in entry order, independent of the form's display count.
        var rowIds = request.getParameterMap().keySet().stream()
                .map(TEST_ROW::matcher).filter(matcher -> matcher.matches())
                .mapToInt(matcher -> Integer.parseInt(matcher.group(1))).sorted().toArray();
        // The manage result can redisplay this POST, including rows after a deletion.
        // Keep clinical values in the current request only.
        request.setAttribute("submittedLabRows", rowIds);
        request.setAttribute("lastSubmittedLabRow", rowIds.length == 0 ? 0 : rowIds[rowIds.length - 1]);
        if (rowIds.length == 0) {
            messages.addError("oscarMDS.createLab.validation.requireTest");
            return manage();
        }
        String formCount = request.getParameter("test_num");
        if (formCount != null && !Integer.toString(rowIds.length).equals(formCount)) {
            messages.addError("oscarMDS.createLab.validation.invalidTest");
            return manage();
        }
        for (int x : rowIds) {
            if (!Integer.toString(x).equals(request.getParameter("test_" + x + ".id"))) {
                messages.addError("oscarMDS.createLab.validation.invalidTest");
                return manage();
            }
            String testDate = request.getParameter("test_" + x + ".valDate");
            String testName = request.getParameter("test_" + x + ".lab_test_name");
            if (testName == null || !TEST_NAME.matcher(testName).matches() || testDate == null || testDate.isBlank()) {
                messages.addError("oscarMDS.createLab.validation.invalidTest");
                return manage();
            }
            String testDescr = request.getParameter("test_" + x + ".test_descr");
            String codeType = request.getParameter("test_" + x + ".codeType");
            String code = request.getParameter("test_" + x + ".code");
            String codeVal = request.getParameter("test_" + x + ".codeVal");
            String codeUnit = request.getParameter("test_" + x + ".codeUnit");
            String refRangeLow = request.getParameter("test_" + x + ".refRangeLow");
            String refRangeHigh = request.getParameter("test_" + x + ".refRangeHigh");
            String refRangeText = request.getParameter("test_" + x + ".refRangeText");
            String flag = request.getParameter("test_" + x + ".flag");
            String stat = request.getParameter("test_" + x + ".stat");
            String blocked = request.getParameter("test_" + x + ".blocked");
            String labNotes = request.getParameter("test_" + x + ".labnotes");
            LabTest test = new LabTest();
            test.setDate(dateTimeFormatter.parse(testDate));
            test.setName(testName);
            test.setDescription(testDescr);
            test.setCodeType(codeType);
            test.setCode(code);
            test.setCodeValue(codeVal);
            test.setCodeUnit(codeUnit);
            test.setRefRangeLow(refRangeLow);
            test.setRefRangeHigh(refRangeHigh);
            test.setRefRangeText(refRangeText);
            test.setFlag(flag);
            test.setStat(stat);
            test.setBlocked(blocked);
            test.setNotes(labNotes);
            lab.getTests().add(test);
        }


        //generate the HL7 from the Lab object.
        String hl7 = generateHL7(lab);
        // Request-derived HL7 content, including MSH fields, must not enter logs.
        if (hl7 != null) {
            logger.info("HL7 generated for lab submission");
        } else {
            logger.error("HL7 generation returned null for lab submission");
            messages.addErrorText("Failed to generate lab result. Please verify all required fields and try again.");
            return manage();
        }

        // The upload handlers accept a message that only the fallback parser can open, which shows an empty report.
        if (!ManualLabMessageValidator.isReadBack(lab, hl7)) {
            logger.error("The generated HL7 message does not read back every entered result; nothing was stored");
            messages.addError("oscarMDS.createLab.validation.notReadBack");
            return manage();
        }

        //save file
        String filename = "Lab" + providerNo + ((int) (Math.random() * 1000)) + ".hl7";
        ByteArrayInputStream is = new ByteArrayInputStream(hl7.getBytes());
        String filePath = Utilities.saveFile(is, filename);
        is.close();
        if (filePath == null) {
            // Utilities.saveFile returns null when the write failed and the partial file was removed.
            logger.error("Lab file save returned no path; aborting lab submission");
            messages.addError("oscarMDS.createLab.submitError");
            return manage();
        }
        File uploadDir = new File(CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"));
        File file = PathValidationUtils.validateExistingPath(filePath, uploadDir);

        MessageHandler msgHandler = HandlerClassFactory.getHandler(labName);
        if (msgHandler == null) {
            FileUploadCheck.discardUnreferenced(file, uploadDir);
            messages.addError("oscarMDS.createLab.submitError");
            return manage();
        }
        FileUploadCheck.StoreOutcome outcome;
        AtomicInteger storageCompletion = new AtomicInteger(STORAGE_NOT_STARTED);
        try {
            // The generated HL7 file is removed unless the stored lab may reference it.
            outcome = FileUploadCheck.storeSavedFileIfNew(file, uploadDir,
                    file.getName(), providerNo, checksumId -> {
                        // Observe the owned storage transaction before any lab writes. Exception
                        // types alone cannot distinguish rollback from a lost commit acknowledgement.
                        storageCompletion.set(TransactionSynchronization.STATUS_UNKNOWN);
                        if (TransactionSynchronizationManager.isSynchronizationActive()) {
                            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                                @Override
                                public void afterCompletion(int status) {
                                    storageCompletion.set(status);
                                }
                            });
                        }
                        String parsed = msgHandler.parse(loggedInInfo, SERVICE_NAME,
                                file.getPath(), checksumId, ipAddr);
                        Integer labNo = msgHandler.getLastLabNo();
                        if (parsed == null || labNo == null || labNo <= 0) {
                            return false;
                        }
                        new ProviderLabRouting().routeMagic(labNo, providerNo, "HL7");
                        return true;
                    });
        } catch (Exception e) {
            logger.error("Lab submission storage raised an exception: {}", LogSafe.exceptionTrace(e));
            int completion = storageCompletion.get();
            if (completion == STORAGE_NOT_STARTED || completion == TransactionSynchronization.STATUS_ROLLED_BACK) {
                messages.addError("oscarMDS.createLab.submitError");
                return manage();
            }
            // A commit acknowledgement can fail after the lab was stored. A refresh of this
            // POST would generate different HL7 and could duplicate it, just as on success.
            return redirectToForm(request, response, completion == TransactionSynchronization.STATUS_COMMITTED
                    ? ManualLabSubmissionReceipt.Outcome.STORED : ManualLabSubmissionReceipt.Outcome.UNKNOWN);
        }

        if (outcome == FileUploadCheck.StoreOutcome.STORED
                || outcome == FileUploadCheck.StoreOutcome.ALREADY_RECORDED) {
            // A reloaded POST regenerates timestamped HL7 and evades checksum deduplication.
            // Redirect only after storage/commit completes, carrying a notice without PHI.
            return redirectToForm(request, response, outcome == FileUploadCheck.StoreOutcome.STORED
                    ? ManualLabSubmissionReceipt.Outcome.STORED : ManualLabSubmissionReceipt.Outcome.ALREADY_RECORDED);
        }
        messages.addError("oscarMDS.createLab.submitError");
        return manage();
    }

    /** Redirects a completed storage attempt without putting clinical data or session IDs in the URL. */
    // FindSecBugs UNVALIDATED_REDIRECT: The container supplies the context path. The route is fixed
    // and the UUID is server-generated. No request parameter controls the destination.
    // See docs/static-analysis-workflows.md.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "Container context path, fixed application route and server-generated UUID; no request parameter controls the destination")
    private String redirectToForm(HttpServletRequest request, HttpServletResponse response,
            ManualLabSubmissionReceipt.Outcome outcome) {
        String receipt = ManualLabSubmissionReceipt.save(request.getSession(), outcome);
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", request.getContextPath()
                + "/oscarMDS/ViewCreateLab?submission=" + receipt);
        return NONE;
    }

	/**
	 * Generate an HL7 message for the provided lab using a lab-specific generator.
	 *
	 * Uses the lab's labName to select a generator; if the lab type is unsupported the CML generator is used.
	 *
	 * @param lab the Lab model containing patient and test data to include in the message
	 * @return the generated HL7 message as a String
	 */
	// FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
	@SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
	private String generateHL7(Lab lab) {
		// Generate appropriate HL7 format based on lab type
		String labType = lab.getLabName();
		labType = labType == null ? "" : labType.trim().toUpperCase();
		logger.info("Generating HL7 for lab type: [{}]", LogSafe.sanitize(labType)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe

		switch (labType) {
			case "MDS":
				return MDSLabHL7Generator.generate(lab);
			case "GDML":
				return GDMLLabHL7Generator.generate(lab);
			case "CML":
				return CMLLabHL7Generator.generate(lab);
			default:
				logger.error("Unsupported lab type: [{}]; defaulting to CML.", LogSafe.sanitize(labType)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
				return CMLLabHL7Generator.generate(lab);
		}
	}
}
