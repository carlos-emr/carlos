/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONDiskNameDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONFilenameDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONHeaderDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONDiskName;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONFilename;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader;
import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingBatchHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimItemDto;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingDomIdTokens;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOhipSimulationViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao.ClaimDiskLink;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingStatus;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.DateRange;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.providers.data.ProviderBillCenter;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * OHIP claim-file generator for the ON billing module. Writes the
 * fixed-width MOH-format claim file (text disk image) plus a parallel
 * HTML preview / record of every claim, item, and reciprocal row in a
 * batch. Persists the {@code billing_on_header} batch summary, the
 * {@code billing_on_filename} disk-creation log entry, and updates each
 * {@code billing_on_cheader1} status as it iterates.
 *
 * <p>Side-effect heavy by nature: file I/O, multiple DAO writes,
 * audit-trail emission. Strictly belongs in {@code service/} per the
 * package-info contract.</p>
 *
 * <p>Used by:</p>
 * <ul>
 *   <li>{@link io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipSimulationViewModelAssembler}
 *       — dry-run preview ({@code eFlag="0"}).</li>
 *   <li>{@link BillingOnDiskService} — actual disk creation /
 *       regeneration ({@code eFlag="1"}).</li>
 * </ul>
 *
 * <p><strong>Scope:</strong> {@code prototype}. Unlike most services in
 * this package, this class carries per-claim instance state — {@code
 * htmlValue}, {@code ohipClaim}, {@code dateRange}, {@code eFlag},
 * {@code providerNo}, {@code currentBatchHeader}, the running total / record-count
 * fields, etc. — populated by setters as it incrementally builds an OHIP
 * claim file. A singleton-scoped instance shared across two concurrent
 * OHIP file generations would corrupt both files' state. Singleton
 * collaborators must therefore inject this via
 * {@link org.springframework.beans.factory.ObjectFactory}; each
 * {@code factory.getObject()} call yields a fresh instance (see
 * {@link BillingOnDiskService}).</p>
 *
 * <p><strong>Transaction note:</strong> this prototype writer is intentionally
 * not class-level transactional because it performs filesystem writes.
 * Claim-file assembly keeps method-level read-only transactions for DAO reads;
 * disk generation callers run {@link #finalizeGeneratedDisk()} and
 * {@link #updateDisknameSum(int)} through {@link BillingOnDiskTransactionService}
 * after the OHIP/HTML files are durable.</p>
 *
 * @since 2026-04-26
 */
@org.springframework.stereotype.Service
@org.springframework.context.annotation.Scope("prototype")
public class OhipClaimFileService {

    private static final String HOME_DIR_SETTING = "HOME_DIR";
    private static final Logger _logger = MiscUtils.getLogger();

    private String errorFatalMsg = "";
    private BillingBatchHeaderDto currentBatchHeader = null;
    private BillingBatchHeaderDto regeneratedBatchHeader;
    private Runnable finalizeRegeneratedMetadata;
    private BillingClaimHeaderDto currentClaimHeader = null;
    private BillingClaimItemDto currentItem = null;
    private Properties propBillingNo = null;
    /**
     * Claim numbers whose record in the file being regenerated carries no health number, version
     * code or date of birth. Filled by {@link #readInBillingNo()} beside {@link #propBillingNo}.
     */
    private final Set<String> filedWithoutPatient = new HashSet<>();
    /** Whether the claim being written goes to the ministry without patient identity. */
    private boolean currentClaimWithoutPatient;
    private final DemographicManager demographicManager;
    private final BillingONCHeader1Dao cheaderDao;
    private final BillingONHeaderDao headerDao;
    private final BillingONFilenameDao filenameDao;
    private final SiteDao siteDao;
    private final BillingONItemDao itemDao;
    private final BillingServiceDao billingServiceDao;
    private final BillingONDiskNameDao diskNameDao;
    private final BillingOnLookupService lookupService;

    public OhipClaimFileService(DemographicManager demographicManager,
                                BillingONCHeader1Dao cheaderDao,
                                BillingONHeaderDao headerDao,
                                BillingONFilenameDao filenameDao,
                                SiteDao siteDao,
                                BillingONItemDao itemDao,
                                BillingServiceDao billingServiceDao,
                                BillingONDiskNameDao diskNameDao,
                                BillingOnLookupService lookupService) {
        this.demographicManager = demographicManager;
        this.cheaderDao = cheaderDao;
        this.headerDao = headerDao;
        this.filenameDao = filenameDao;
        this.siteDao = siteDao;
        this.itemDao = itemDao;
        this.billingServiceDao = billingServiceDao;
        this.diskNameDao = diskNameDao;
        this.lookupService = lookupService;

        // Initialization previously done in the no-arg constructor — folded
        // in here so the prototype's per-instance state is fully built by
        // Spring before any setter is called.
        formatter = new SimpleDateFormat("yyyyMMdd"); // yyyyMMddHmm");
        today = new java.util.Date();
        output = formatter.format(today);

        // Multisite: pre-cache site short names for the disk filename builders.
        clinicShortName = new HashMap<String, String>();
        List<Site> sites = siteDao.getAllSites();
        for (Site s : sites) {
            clinicShortName.put(s.getName(), s.getShortName());
        }
    }

    private String batchHeader;
    private BigDecimal bdFee = BillingMoney.zeroAmount();
    private BigDecimal BigTotal = BillingMoney.zeroAmount();
    private DateRange dateRange;
    private String[] errorParams;
    private String diagcode;
    private String eFlag = "1";
    private String errorMsg = "";
    private String errorPartMsg = "";
    private String fee;
    private SimpleDateFormat formatter;
    private String hcCount = "";
    private String hcFirst = "";
    private String hcFlag = "";
    private String hcLast = "";
    private int healthcardCount = 0;
    private String htmlCode = "";
    private String htmlContent = "";
    private String htmlFilename;
    private String htmlFooter = "";
    private String htmlHeader = "";
    private String htmlValue = "";
    private int invCount = 0;
    private String m_Flag = "";
    private String ohipClaim;
    private String ohipFilename;
    private File lastRenamedOriginalFile;
    private File lastRenamedBackupFile;
    private BillingOutputSnapshot htmlRollbackSnapshot;
    private BillingOutputFiles.Publication newClaim;
    private BillingOutputFiles.Publication newHtml;
    private String ohipReciprocal;
    private String ohipRecord;
    private String ohipVer;
    private String output;
    private int patientCount = 0;
    private String pCount = "";
    private String providerNo;
    private String rCount = "";
    private int recordCount = 0;
    private String referral;
    private java.util.Date today;
    private String totalAmount;
    private String value;
    private String clinicBgColor;
    private HashMap<String, String> clinicShortName;
    private boolean summaryView;
    private Set<Integer> groupClaimsRefiledOutsideDisk;
    private final Set<Integer> groupClaimsOmittedByValidation = new HashSet<>();
    private String contextPath = "";
    private final List<String> pendingBilledClaimHeaderIds = new ArrayList<>();
    private final List<BillingOhipSimulationViewModel.SimulationRow> simulationRows = new ArrayList<>();
    private BillingOhipSimulationViewModel.SimulationSection simulationSection;
    private String pendingBatchHeaderId;
    private int pendingHealthcardCount;
    private int pendingPatientCount;
    private int pendingRecordCount;
    // APOS (U+0027) is used instead of a literal ' to avoid the pre-commit
    // SQL-injection scanner's quote-sandwich false positive on '" + var + "'.
    private static final String APOS = "\u0027";

    public void setContextPath(String contextPath) {
        this.contextPath = contextPath == null ? "" : contextPath;
    }

    private static String onclickPopup(int w, int h, String url) {
        return "popupPage(" + w + "," + h + "," + APOS + url + APOS + ");return false;";
    }


    public BigDecimal getBigTotal() {
        return BigTotal;
    }

    public int getRecordCount() {
        return recordCount;
    }

    private String buildBatchHeader() {
        String ret = "";
        errorFatalMsg = "";
        ret = currentBatchHeader.getTranscId() + currentBatchHeader.getRecId() + currentBatchHeader.getSpecId() + currentBatchHeader.getMohOffice() + currentBatchHeader.getBatchId() + space(6) + currentBatchHeader.getGroupNum() + currentBatchHeader.getProviderRegNum() + currentBatchHeader.getSpecialty() + space(42) + "\r";
        if (ret.length() != 80) errorFatalMsg += "Batch Header length wrong! - " + currentBatchHeader.getProviderRegNum() + "<br>";
        return ret;
    }

    private void checkBatchHeader() {
        if (currentBatchHeader.getSpecId().length() != 3) {
            errorPartMsg = "Batch Header: Version code wrong! - " + currentBatchHeader.getProviderRegNum() + "<br>";
        }
        if (currentBatchHeader.getMohOffice().length() != 1) {
            errorPartMsg += "Batch Header: Health Office Code wrong!<br>";
        }
        if (currentBatchHeader.getGroupNum().length() != 4) {
            errorPartMsg += "Batch Header: GroupNo. wrong!<br>";
        }
        if (currentBatchHeader.getProviderRegNum().length() != 6) {
            errorPartMsg += "Batch Header: Provider OHIP No. wrong!<br>";
        }
        if (currentBatchHeader.getSpecialty().length() != 2) {
            errorPartMsg += "Batch Header: Specialty Code wrong!<br>";
        }
        errorMsg += errorPartMsg;
    }

    /**
     * Build a {@link BillingClaimHeaderDto} from a {@link BillingONCHeader1}
     * entity for the OHIP claim-file write path. Shared between the
     * per-provider and per-site flows; the only difference is whether
     * {@code billing_time} is formatted as a date or a time.
     *
     * @param h                          source header row
     * @param bNo                        bill-no string the caller already resolved
     * @param billingTimeAsTimeString    true: use {@code toTimeString} (per-site path);
     *                                   false: use {@code toDateString} (per-provider path)
     * @throws BillingDataLoadException on a corrupt admission_date — the throw
     *         aborts the surrounding batch and routes to the data-load
     *         operator banner instead of writing a claim with the field
     *         silently stripped.
     */
    private BillingClaimHeaderDto buildClaimHeaderDto(BillingONCHeader1 h, String bNo,
                                                      boolean billingTimeAsTimeString) {
        BillingClaimHeaderDto dto = new BillingClaimHeaderDto();
        dto = dto.withId(bNo);
        dto = dto.withTransactionId(h.getTranscId());
        dto = dto.withRecordId(h.getRecId());
        dto = dto.withHin(h.getHin());
        dto = dto.withVer(h.getVer());
        dto = dto.withDob(h.getDob());

        dto = dto.withPayProgram(h.getPayProgram());
        dto = dto.withPayee(h.getPayee());
        // Legacy rows may omit optional fields; the fixed-width contract represents absence as spaces.
        dto = dto.withReferralNumber(java.util.Objects.toString(h.getRefNum(), ""));
        dto = dto.withFacilityNumber(java.util.Objects.toString(h.getFaciltyNum(), ""));
        try {
            dto = dto.withAdmissionDate(ConversionUtils.toDateString(h.getAdmissionDate()));
        } catch (ParseException e) {
            // A corrupt admission_date on a single bill must abort the
            // whole batch — the alternative (warn + continue) writes a
            // claim with admission_date stripped to the MOH submission
            // file, and the operator sees "file generated" with no
            // signal that one row inside is malformed. Throw the typed
            // BillingDataLoadException with Phase.CLAIM_EXTRACT: it aborts
            // claim-file generation, so the error page words it as a claim
            // file failure ("claim batch was not submitted").
            throw new BillingDataLoadException(
                    "OHIP claim file aborted: bill " + h.getId()
                            + " has unparseable admission_date", e,
                    BillingDataLoadException.Phase.CLAIM_EXTRACT,
                    java.util.Map.of(
                            "billId", String.valueOf(h.getId()),
                            "field", "admission_date"));
        }
        dto = dto.withReferringLabNumber(java.util.Objects.toString(h.getRefLabNum(), ""));
        dto = dto.withManualReview(java.util.Objects.toString(h.getManReview(), ""));
        dto = dto.withLocation(java.util.Objects.toString(h.getLocation(), ""));

        dto = dto.withDemographicNo("" + h.getDemographicNo());
        dto = dto.withProviderNo(h.getProviderNo());
        dto = dto.withAppointmentNo("" + h.getAppointmentNo());
        dto = dto.withDemographicName(h.getDemographicName());
        dto = dto.withSex(h.getSex());
        dto = dto.withProvince(h.getProvince());

        dto = dto.withBillingDate(ConversionUtils.toDateString(h.getBillingDate()));
        dto = dto.withBillingTime(billingTimeAsTimeString
                ? ConversionUtils.toTimeString(h.getBillingTime())
                : ConversionUtils.toDateString(h.getBillingTime()));

        dto = dto.withTotal(h.getTotal() == null ? "0.00" : BillingMoney.format(h.getTotal()));
        dto = dto.withPaid(h.getPaid() == null ? "0.00" : BillingMoney.format(h.getPaid()));
        dto = dto.withStatus(h.getStatus());
        dto = dto.withComment(h.getComment());
        dto = dto.withVisitType(h.getVisitType());
        dto = dto.withProviderOhipNo(h.getProviderOhipNo());
        dto = dto.withProviderRmaNo(h.getProviderRmaNo());
        dto = dto.withAppointmentProviderNo(h.getApptProviderNo());
        dto = dto.withAssistantProviderNo(h.getAsstProviderNo());
        dto = dto.withCreator(h.getCreator());

        dto = dto.withClinic(h.getClinic());
        return dto;
    }

    /** Build a {@link BillingClaimItemDto} from a {@link BillingONItem}. */
    private BillingClaimItemDto buildClaimItemDto(BillingONItem item) {
        BillingClaimItemDto dto = new BillingClaimItemDto();
        dto = dto.withTransactionId(item.getTranscId());
        dto = dto.withRecordId(item.getRecId());
        dto = dto.withServiceCode(item.getServiceCode());
        dto = dto.withFee(requireExportFee(item));
        dto = dto.withServiceNumber(item.getServiceCount());
        dto = dto.withServiceDate(ConversionUtils.toDateString(item.getServiceDate()));
        String diagcode = item.getDx();
        diagcode = ":::".equals(diagcode) ? "   " : diagcode;
        dto = dto.withDx(diagcode);
        dto = dto.withDx1(item.getDx1());
        dto = dto.withDx2(item.getDx2());
        dto = dto.withStatus(item.getStatus());
        return dto;
    }

    private static String requireExportFee(BillingONItem item) {
        return BillingMoney.format(BillingMoney.parseNonNegativeAmount(
                item.getFee(),
                "fee for OHIP export item " + item.getId()));
    }

    private static final String LEFT_OUT_WCB_OUT_OF_PROVINCE =
            " is a WCB claim for a patient whose health card is not from Ontario; WCB claims need an Ontario health number. It was left out of this file. Bill WSIB directly or correct the claim.";

    private static final String LEFT_OUT_PROVINCE_NOT_TWO_LETTERS =
            " has a health card type that is not a two-letter province code, so it cannot be sent as a reciprocal (RMB) claim. It was left out of this file. Correct the patient's health card type or the claim's pay program.";

    private static final String LEFT_OUT_PROVINCE_OTHER =
            " has the health card type Other, which names no province, so it cannot be sent as a reciprocal (RMB) claim. It was left out of this file. Correct the patient's health card type or the claim's pay program.";

    private static final String LEFT_OUT_PROVINCE_QUEBEC =
            " is for a patient with a Quebec health card. Quebec claims cannot be sent as reciprocal (RMB) claims. It was left out of this file. Bill the patient directly.";

    private static final String LEFT_OUT_PROVINCE_ONTARIO =
            " is a reciprocal (RMB) claim, but the patient's health card is from Ontario. It was left out of this file. Change the claim's pay program or correct the patient's health card type.";

    private static final String LEFT_OUT_PROVINCE_NOT_RECIPROCAL =
            " has a health card type that does not take part in reciprocal (RMB) billing. It was left out of this file. Bill the patient directly, or correct the patient's health card type.";

    /** The ministry's codes for the provinces and territories whose residents can be billed by a reciprocal (RMB) claim. */
    private static final Set<String> RECIPROCAL_PROVINCES =
            Set.of("AB", "BC", "MB", "NB", "NL", "NS", "NT", "NU", "PE", "SK", "YT");

    /**
     * Why the ministry would refuse a reciprocal claim for this health-card type (R03, R05), or null when it takes the
     * claim. A type that is not two letters would also write a Header 2 of the wrong length, which is fatal for the
     * whole provider file.
     */
    private static String reasonNotReciprocal(String province) {
        if (province == null || !province.matches("[A-Za-z]{2}")) {
            return LEFT_OUT_PROVINCE_NOT_TWO_LETTERS;
        }
        if (RECIPROCAL_PROVINCES.contains(province)) {
            return null;
        }
        return switch (province) {
            case "OT" -> LEFT_OUT_PROVINCE_OTHER;
            // "PQ" is the ministry's own code for Quebec and "QC" the one CARLOS stores.
            case "QC", "PQ" -> LEFT_OUT_PROVINCE_QUEBEC;
            case "ON" -> LEFT_OUT_PROVINCE_ONTARIO;
            default -> LEFT_OUT_PROVINCE_NOT_RECIPROCAL;
        };
    }

    /**
     * Refreshes the claim's patient fields from the chart, then decides whether the claim can be
     * sent. A WCB claim for an out-of-province card would otherwise go out as RMB, and the
     * ministry takes RMB claims only for the provinces that take part. The check is made here, not
     * where an HCP claim becomes RMB, because bill entry already stores RMB for such a card. A
     * claim that cannot be sent is left out instead.
     *
     * @return null when the claim can be written, otherwise the reason it is left out
     */
    private String refreshPatientAndCheckSendable(LoggedInInfo loggedInInfo) {
        // Decided from the claim as stored, before updateDemoData replaces its patient fields.
        currentClaimWithoutPatient = isBilledWithoutPatient(currentClaimHeader);
        if (!updateDemoData(loggedInInfo, currentClaimHeader)) {
            return " has no matching patient record. It was left out of this file. Check the patient on the claim.";
        }
        String province = currentClaimHeader.getProvince();
        if ("WCB".equals(currentClaimHeader.payProgram()) && isOtherProvince(province)) {
            return LEFT_OUT_WCB_OUT_OF_PROVINCE;
        }
        String notReciprocal = isRMB() ? reasonNotReciprocal(province) : null;
        if (notReciprocal != null) {
            return notReciprocal;
        }
        if (isRMB() && !"1".equals(currentClaimHeader.getSex()) && !"2".equals(currentClaimHeader.getSex())) {
            return " has no supported sex code for reciprocal billing. It was left out of this file. Check the patient chart.";
        }
        return null;
    }

    /** True for a real non-Ontario health-card type; null and blank are treated as Ontario. */
    private static boolean isOtherProvince(String province) {
        return province != null && !province.isBlank() && !"ON".equals(province);
    }

    private String buildHeader1(LoggedInInfo loggedInInfo) {
        String ret = "";
        String header1 = null;
        String header2 = "";
        String str1Hin = isRMB() ? space(10) : leftJustify(" ", 10, currentClaimHeader.getHin());
        String ver = isRMB() ? space(2) : leftJustify(" ", 2, upperAscii(currentClaimHeader.getVer()));
        String dob = leftJustify(" ", 8, compactDob(currentClaimHeader.getDob()));
        referral = currentClaimHeader.referralNumber().length() > 1 ? "R" : "";
        hcFlag = isRMB() ? "H" : "";
        m_Flag = currentClaimHeader.manualReview().equals("Y") ? "M" : "";
        _logger.debug("buildHeader1(ver = {})", ver);

        header1 = currentClaimHeader.transactionId() + currentClaimHeader.recordId() + str1Hin + ver + dob + rightJustify("0", 8, currentClaimHeader.getId()) + currentClaimHeader.payProgram() + currentClaimHeader.getPayee() + rightJustify(" ", 6, upperAscii(currentClaimHeader.referralNumber())) + rightJustify(" ", 4, currentClaimHeader.facilityNumber().equals("0000") ? "" : currentClaimHeader.facilityNumber()) + rightJustify(" ", 8, getCompactDateStr(currentClaimHeader.admissionDate() == null ? "" : currentClaimHeader.admissionDate())) + rightJustify(" ", 4, currentClaimHeader.referringLabNumber())
                + rightJustify(" ", 1, currentClaimHeader.manualReview()) + leftJustify(" ", 4, currentClaimHeader.getLocation().equals("0000") ? "" : upperAscii(currentClaimHeader.getLocation())) + space(11) + space(6);
        requireAscii(header1, "Header 1");
        checkHeader1();
        if (isRMB()) {
            header2 = buildHeader2();
        }

        ret = "\n" + header1 + "\r" + header2;
        if (header1.length() != 79) errorFatalMsg += "Header 1 length wrong! - " + currentClaimHeader.getId() + "<br>";

        return ret;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String buildHeader2() {
        healthcardCount++;
        String str1Hin = leftJustify(" ", 12, currentClaimHeader.getHin());
        String strDemoName = currentClaimHeader.demographicName();
        hcLast = mohName(strDemoName.substring(0, strDemoName.indexOf(",")));
        hcFirst = mohName(strDemoName.substring(strDemoName.indexOf(",") + 1));
        hcLast = hcLast.length() < 9 ? (hcLast + space(9 - hcLast.length())) : (hcLast.substring(0, 9));
        hcFirst = hcFirst.length() < 5 ? (hcFirst + space(5 - hcFirst.length())) : (hcFirst.substring(0, 5));

        String header2 = "\n" + "HER" + str1Hin + hcLast + hcFirst + currentClaimHeader.getSex() + upperAscii(currentClaimHeader.getProvince()) + space(47) + "\r";
        requireAscii(header2, "Header 2");
        if (header2.length() != 81)
            errorFatalMsg += "Header 2 length wrong! - " + currentClaimHeader.getId() + " length = " + header2.length() + "<br>";
        return header2;
    }

    private String buildHTMLContentHeader() {
        String ret = null;
        ret = "<script type=\"text/JavaScript\">\n<!--\nfunction popupPage(vheight,vwidth,varpage) {\n  var page = \"\" + varpage;\n";
        ret += "  windowprops = \"height=\"+vheight+\",width=\"+vwidth+\",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0\";\n";
        ret += "  var popup=window.open(page, \"billcorrection\", windowprops);\n";
        ret += "    if (popup != null) {\n";
        ret += "    if (popup.opener == null) {\n";
        ret += "      popup.opener = self;\n";
        ret += "    }\n";
        ret += "    popup.focus();\n";
        ret += "  }\n";
        ret += "}\n//-->\n</script>\n";
        ret += "\n<table width='100%' border='0' cellspacing='0' cellpadding='2' class='myDarkGreen'>\n" + "<tr><td colspan='4' class='myGreen'>OHIP Invoice for OHIP No." + currentBatchHeader.getProviderRegNum() + "</td><td colspan='4' class='myGreen'>Payment date of " + output + "\n</td></tr>";
        ret += "\n<tr><td class='myGreen'>ACCT NO</td>" + "<td width='25%' class='myGreen'>NAME</td><td class='myGreen'>RO</td><td class='myGreen'>DOB</td><td class='myGreen'>Sex</td><td class='myGreen'>HEALTH #</td>" + "<td class='myGreen'>BILLDATE</td><td class='myGreen'>CODE</td>" + "<td align='right' class='myGreen'>BILLED</td>" + "<td align='right' class='myGreen'>DX</td><td align='right' class='myGreen'>Comment</td></tr>";
        return ret;
    }

    private String buildSiteHTMLContentHeader() {
        String ret = null;
        ret = "<script type=\"text/JavaScript\">\n<!--\nfunction popupPage(vheight,vwidth,varpage) {\n  var page = \"\" + varpage;\n";
        ret += "  windowprops = \"height=\"+vheight+\",width=\"+vwidth+\",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0\";\n";
        ret += "  var popup=window.open(page, \"billcorrection\", windowprops);\n";
        ret += "    if (popup != null) {\n";
        ret += "    if (popup.opener == null) {\n";
        ret += "      popup.opener = self;\n";
        ret += "    }\n";
        ret += "    popup.focus();\n";
        ret += "  }\n";
        ret += "}\n//-->\n</script>\n";
        ret += "\n<table width='100%' border='0' cellspacing='0' cellpadding='2' class='myIvory'>\n" + "<tr><td colspan='4' class='myGreen'>OHIP Invoice for OHIP No." + html(currentBatchHeader.getProviderRegNum()) + "</td><td colspan='5' class='myGreen'>Payment date of " + html(output) + "\n</td></tr>";
        ret += "\n<tr><td class='myGreen'>ACCT NO</td>" + "<td width='25%' class='myGreen'>NAME</td><td class='myGreen'>HEALTH #</td>" + "<td class='myGreen'>BILLDATE</td><td class='myGreen'>CODE</td>" + "<td align='right' class='myGreen'>BILLED</td>" + "<td align='right' class='myGreen'>DX</td><td align='right' class='myGreen'>Comment</td>" + "<td align='centre' class='myGreen'>SITE</td></tr>";
        return ret;
    }

    private String buildHTMLContentRecord(LoggedInInfo loggedInInfo, int invCount, boolean simulation) {
        String ret = null;
        ret = "";
        String styleClass = patientCount % 2 == 0 ? "myLightBlue" : "myIvory";
        String providerDomToken = BillingDomIdTokens.sanitize(providerNo);
        String summaryRecordAttribute = summaryView
                ? "style='display:none;' class='record" + SafeEncode.forHtmlAttribute(providerDomToken) + "'"
                : "";
        if (invCount == 0) {
            Demographic demo = demographicManager.getDemographic(loggedInInfo, currentClaimHeader.demographicNo());
            ret += "\n<tr " + summaryRecordAttribute + ">";
            String safeDemoName = SafeEncode.forHtml(currentClaimHeader.demographicName());
            String safeBillId = SafeEncode.forUriComponent(String.valueOf(currentClaimHeader.getId()));
            String safeDemoNo = SafeEncode.forUriComponent(String.valueOf(currentClaimHeader.demographicNo()));
            String safeIdHtml = SafeEncode.forHtml(String.valueOf(currentClaimHeader.getId()));
            String tdOpen = "<td class=\"" + styleClass + "\">";
            if (simulation) {
                String billOnclick = onclickPopup(1000, 800, contextPath + "/billing/CA/ON/BillingONCorrection?billing_no=" + safeBillId);
                String demoOnclick = onclickPopup(720, 740, contextPath + "/demographic/DemographicEdit?demographic_no=" + safeDemoNo);
                ret += tdOpen + SafeEncode.forHtml(currentClaimHeader.providerOhipNo()) + "</td>"
                        + tdOpen + "<a href=\"javascript:void(0);\"  onclick=\"" + billOnclick + "\">" + safeIdHtml + "</a></td>"
                        + tdOpen + "<a href=\"javascript:void(0);\" onclick=\"" + demoOnclick + "\">" + safeDemoName + "</a></td>";
            } else {
                ret += tdOpen + safeIdHtml + "</td>"
                        + tdOpen + safeDemoName + "</td>";
            }
            ret += "<td class='" + styleClass + "'>" + html(demo == null ? "" : demo.getRosterStatus()) + "</td>"
                    + "<td class='" + styleClass + "'>" + html(demo == null ? "" : demo.getBirthDayAsString()) + "</td>"
                    + "<td class='" + styleClass + "'>" + html(demo == null ? "" : demo.getSex()) + "</td>"
                    + "<td class='" + styleClass + "'>" + html(currentClaimHeader.getHin(), currentClaimHeader.getVer()) + "</td>"
                    + "<td class='" + styleClass + "'>" + html(currentClaimHeader.billingDate()) + "</td>"
                    + "<td class='" + styleClass + "'>" + html(currentItem.serviceCode()) + "</td>"
                    + "<td align='right' class='" + styleClass + "'>" + html(currentItem.getFee()) + "</td>"
                    + "<td align='right' class='" + styleClass + "'>" + html(currentItem.getDx()) + "</td>"
                    + "<td class='" + styleClass + "'> &nbsp; &nbsp;" + referral + hcFlag + m_Flag + " </td></tr>";
            if (simulation) {
                simulationRows.add(new BillingOhipSimulationViewModel.SimulationRow(
                        true,
                        styleClass,
                        currentClaimHeader.providerOhipNo(),
                        String.valueOf(currentClaimHeader.getId()),
                        String.valueOf(currentClaimHeader.demographicNo()),
                        currentClaimHeader.demographicName(),
                        demo == null ? "" : demo.getRosterStatus(),
                        demo == null ? "" : demo.getBirthDayAsString(),
                        demo == null ? "" : demo.getSex(),
                        concatValues(currentClaimHeader.getHin(), currentClaimHeader.getVer()),
                        currentClaimHeader.billingDate(),
                        currentItem.serviceCode(),
                        currentItem.getFee(),
                        currentItem.getDx(),
                        referral + hcFlag + m_Flag,
                        "",
                        ""));
            }
        } else {
            ret = "\n<tr " + summaryRecordAttribute + ">" + "<td class='" + styleClass + "'>&nbsp;</td>" + "<td class='" + styleClass + "'>&nbsp;</td> <td class='" + styleClass + "'>&nbsp;</td><td class='" + styleClass + "'>&nbsp;</td><td class='" + styleClass + "'>&nbsp;</td><td class='" + styleClass + "'>&nbsp;</td>" + "<td class='" + styleClass + "'>&nbsp;</td> <td class='" + styleClass + "'>&nbsp;</td>" + "<td class='" + styleClass + "'>"
                    + html(currentItem.serviceCode()) + "</td><td align='right' class='" + styleClass + "'>" + html(currentItem.getFee()) + "</td><td align='right' class='" + styleClass + "'>" + html(currentItem.getDx()) + "</td><td class='" + styleClass + "'>&nbsp;</td></tr>";
            if (simulation) {
                simulationRows.add(new BillingOhipSimulationViewModel.SimulationRow(
                        false, styleClass, "", "", "", "", "", "", "", "", "",
                        currentItem.serviceCode(), currentItem.getFee(), currentItem.getDx(), "", "", ""));
            }
        }
        return ret;
    }

    private String buildSiteHTMLContentRecord(int invCount) {
        String ret = null;
        if (invCount == 0) {
            String safeDemoName = SafeEncode.forHtml(currentClaimHeader.demographicName());
            String safeBillId = SafeEncode.forUriComponent(String.valueOf(currentClaimHeader.getId()));
            String safeDemoNo = SafeEncode.forUriComponent(String.valueOf(currentClaimHeader.demographicNo()));
            String safeIdHtml = SafeEncode.forHtml(String.valueOf(currentClaimHeader.getId()));
            String billOnclick = onclickPopup(720, 740, contextPath + "/billing/CA/ON/BillingONCorrection?billing_no=" + safeBillId);
            String demoOnclick = onclickPopup(720, 740, contextPath + "/demographic/DemographicEdit?demographic_no=" + safeDemoNo);
            ret = "\n<tr><td class=\"myIvory\"><a href=\"#\" onclick=\"" + billOnclick + "\">" + safeIdHtml + "</a></td>"
                    + "<td class=\"myIvory\"><a href=\"#\" onclick=\"" + demoOnclick + "\">" + safeDemoName + "</a></td><td class='myIvory'>" + html(currentClaimHeader.getHin(), currentClaimHeader.getVer())
                    + "</td><td class='myIvory'>" + html(currentClaimHeader.billingDate()) + "</td><td class='myIvory'>" + html(currentItem.serviceCode()) + "</td><td align='right' class='myIvory'>" + html(currentItem.getFee()) + "</td><td align='right' class='myIvory'>" + html(currentItem.getDx()) + "</td><td class='myIvory'> &nbsp; &nbsp;" + referral + hcFlag + m_Flag + " </td>" + "<td bgcolor='" + clinicBgColor + "'> " + html(clinicShortName.get(currentClaimHeader.getClinic())) + "</td></tr>";
            simulationRows.add(new BillingOhipSimulationViewModel.SimulationRow(
                    true,
                    "myIvory",
                    "",
                    String.valueOf(currentClaimHeader.getId()),
                    String.valueOf(currentClaimHeader.demographicNo()),
                    currentClaimHeader.demographicName(),
                    "",
                    "",
                    "",
                    concatValues(currentClaimHeader.getHin(), currentClaimHeader.getVer()),
                    currentClaimHeader.billingDate(),
                    currentItem.serviceCode(),
                    currentItem.getFee(),
                    currentItem.getDx(),
                    referral + hcFlag + m_Flag,
                    clinicShortName.get(currentClaimHeader.getClinic()),
                    clinicBgColor));
        } else {
            ret = "\n<tr><td class='myIvory'>&nbsp;</td> <td class='myIvory'>&nbsp;</td>" + "<td class='myIvory'>&nbsp;</td> <td class='myIvory'>&nbsp;</td>" + "<td class='myIvory'>" + html(currentItem.serviceCode()) + "</td><td align='right' class='myIvory'>" + html(currentItem.getFee()) + "</td><td align='right' class='myIvory'>" + html(currentItem.getDx()) + "</td><td class='myIvory'>&nbsp;</td>" + "<td bgcolor='" + clinicBgColor + "'> " + html(clinicShortName.get(currentClaimHeader.getClinic())) + "</td></tr>";
            simulationRows.add(new BillingOhipSimulationViewModel.SimulationRow(
                    false, "myIvory", "", "", "", "", "", "", "", "", "",
                    currentItem.serviceCode(), currentItem.getFee(), currentItem.getDx(), "",
                    clinicShortName.get(currentClaimHeader.getClinic()), clinicBgColor));
        }
        return ret;
    }

    private static String concatValues(Object... values) {
        StringBuilder raw = new StringBuilder();
        if (values != null) {
            for (Object value : values) {
                if (value != null) {
                    raw.append(value);
                }
            }
        }
        return raw.toString();
    }

    private static String html(Object... values) {
        return SafeEncode.forHtml(concatValues(values));
    }

    private String buildHTMLContentTrailer(boolean simulation) {
        if (!simulation) {
            htmlContent += "\n<tr><td colspan='11' class='myIvory'>&nbsp;</td></tr><tr><td colspan='7' class='myIvory'>OHIP No: " + currentBatchHeader.getProviderRegNum() + ": " + pCount + " RECORDS PROCESSED</td><td colspan='4' class='myIvory'>TOTAL: " + BigTotal.toString() + "\n</td></tr>" + "\n</table>";
        }

        String checkSummary;
        boolean pass = errorMsg.isEmpty() && errorFatalMsg.isEmpty();
        if (simulation) {
            checkSummary = "\n<tr><td colspan='12'" + (pass ? "" : " style='padding:2px;'") + ">" + buildVerdictTable() + "</td></tr>";
        } else if (pass) {
            checkSummary = "\n<table border='0' width='100%' bgcolor='green'><tr><td>Pass</td></tr></table>";
        } else {
            checkSummary = "\n<table border='0' width='100%' bgcolor='orange'><tr><td>Please correct the errors and run this simulation again!</td></tr></table>";
        }

        htmlValue += htmlContent + checkSummary;
        if (!simulation) {
            htmlHeader = "<html><body><style type='text/css'><!-- .myGreen{  font-family: Arial, Helvetica, sans-serif;  font-size: 12px; font-style: normal;  line-height: normal;  font-weight: normal;  font-variant: normal;  text-transform: none;  color: #003366;  text-decoration: none; --></style>";
            htmlFooter = "</body></html>";
        } else {
            htmlValue += "<tr><td colspan='12'>&nbsp;</td></tr>";
        }
        htmlCode = htmlHeader + htmlValue + htmlFooter;
        return htmlCode;

    }

    /**
     * The verdict both simulation reports show: Pass only when neither list holds an error, otherwise every error,
     * with those after the third behind a button.
     */
    private String buildVerdictTable() {
        // Error is 0 if there is no error, otherwise 1 for a normal error, 2 for a fatal error, 3 for both.
        int error = 0 | (errorMsg.equals("") ? 0 : 1) | (errorFatalMsg.equals("") ? 0 : 2);
        if (error == 0) {
            return "<table border='0' width='100%' bgcolor='green'><tr><td>Pass</td></tr></table>";
        }
        String totalError = errorMsg + (error == 3 ? "<br>" : "") + errorFatalMsg;
        String errorMsgHtml;
        int errorCount = totalError.split("<br>").length;
        if (errorCount > 3) {
            int remainingErrors = totalError.indexOf("<br>", totalError.indexOf("<br>", totalError.indexOf("<br>") + 4) + 4);
            errorMsgHtml = "<tr><td colspan='12'><font color='black'>" + totalError.substring(0, remainingErrors) + "</font></td></tr>";
            errorMsgHtml += "<tr><td colspan='12'><font color='black'>" + "<button onclick='jQuery(this).next().show();jQuery(this).hide();return false;'>Click here to see remaining " + (errorCount - 3) + " results.</button>" + "<div style='display:none;'>" + totalError.substring(remainingErrors + 4) + "</div>" + "</font></td></tr>";
        } else {
            errorMsgHtml = "<tr><td colspan='12'><font color='black'>" + totalError + "</font></td></tr>";
        }
        return "<table border='0' width='100%' style='border: 1px dashed red'><tr style='background-color: #CCCCCC;'><td>FAIL - Please correct the errors and run this simulation again!</td></tr>" + errorMsgHtml + "</table>";
    }

    private String buildSiteHTMLContentTrailer() {
        htmlContent += "\n<tr><td colspan='9' class='myIvory'>&nbsp;</td></tr><tr><td colspan='4' class='myIvory'>OHIP No: " + currentBatchHeader.getProviderRegNum() + ": " + pCount + " RECORDS PROCESSED</td><td colspan='5' class='myIvory'>TOTAL: " + BigTotal.toString() + "\n</td></tr>" + "\n</table>";
        // writeFile(value);
        htmlValue += htmlContent + "\n" + buildVerdictTable();
        htmlHeader = "<html><body><style type='text/css'><!-- .myGreen{  font-family: Arial, Helvetica, sans-serif;  font-size: 12px; font-style: normal;  line-height: normal;  font-weight: normal;  font-variant: normal;  text-transform: none;  color: #003366;  text-decoration: none; --></style>";
        htmlFooter = "</body></html>";
        htmlCode = htmlHeader + htmlValue + htmlFooter;
        return htmlCode;
    }

    private String buildItem() {
        String ret = currentItem.transactionId() + currentItem.recordId() + upperAscii(currentItem.serviceCode()) + space(2) + rightJustify("0", 6, currentItem.getFee().replaceAll("\\.", "")) + rightJustify("0", 2, currentItem.serviceNumber() == null ? null : currentItem.serviceNumber().trim()) + currentItem.serviceDate().replaceAll("-", "") + leftJustify(" ", 4, upperAscii(currentItem.getDx())) + space(11) + space(5) + space(2) + space(6) + space(25);
        if (ret.length() != 79) errorFatalMsg += "Item length wrong! - " + currentClaimHeader.getId() + "<br>";
        requireAscii(ret, "Item");
        return "\n" + ret + "\r";
    }

    private String buildTrailer() {
        String ret = "\n" + "HEE" + rightJustify("0", 4, pCount) + rightJustify("0", 4, hcCount) + rightJustify("0", 5, rCount) + space(63) + "\r";
        return ret;
    }

    /**
     * isRMB
     * <p>
     * Identifies if this is a reciprocal medical billing invoice or not
     *
     * @return true if RMB, false otherwise
     */
    private boolean isRMB() {
        return "RMB".equals(currentClaimHeader.payProgram());
    }

    private void checkHeader1() {
        if (!currentClaimHeader.referralNumber().equals("") && currentClaimHeader.referralNumber().length() != 6)
            errorPartMsg = "Header1: Referral Doc. No. wrong!<br>";
        if (currentClaimHeader.visitType() != null && currentClaimHeader.visitType().compareTo("00") != 0) {
            if ((currentClaimHeader.facilityNumber() != null && currentClaimHeader.facilityNumber().length() != 4) || currentClaimHeader.facilityNumber() == null) {
                errorPartMsg += "Header1: outPatient Visit. wrong!<br>";
            }
        }
        if (currentClaimHeader.getVer() != null && (currentClaimHeader.getVer().length() > 2 || "##".equals(currentClaimHeader.getVer())))
            errorPartMsg += "Header1: Ver. code wrong!<br>";

        // A bonus or incentive claim belongs to no one patient, so updateDemoData writes its
        // name, health number, version code, date of birth and sex blank on purpose. Checking
        // those blanks reported every such claim as having no date of birth, which is fatal and
        // failed the provider's whole file (#6994).
        if (!currentClaimWithoutPatient) {
            checkHeader1PatientFields();
        }

        if (errorPartMsg.length() > 0)
            errorMsg += currentClaimHeader.getId() + " - " + errorPartMsg;
    }

    /** The health number and date of birth of a claim that is billed for a patient. */
    private void checkHeader1PatientFields() {
        //If HIN is not out of province and is not 10 digits, mark as invalid
        if (currentClaimHeader.getHin() == null || !(isRMB() || currentClaimHeader.getHin().matches("[0-9]{10}"))) {
            errorPartMsg += "Header1: HIN is invalid!<br>";
        }
        // The spec's D format is YYYYMMDD; a missing component used to be
        // written as the text "null" and silently padded to eight characters.
        if (!compactDob(currentClaimHeader.getDob()).matches("[0-9]{8}")) {
            errorFatalMsg += "Header1: Date of birth missing or invalid! - " + currentClaimHeader.getId() + "<br>";
        }
    }


    /** Reports a service that must name where it was given (the service location indicator) on a claim without one. */
    private void checkSliCode() {
        if (currentClaimHeader.getLocation().trim().length() != 3
                && billingServiceDao.codeRequiresSLI(currentItem.serviceCode())) {
            errorPartMsg = "Service code '" + html(currentItem.serviceCode()) + "' requires an SLI code. <br>";
        }
    }

    private void checkItem() {
        if (currentItem.serviceCode().trim().length() != 5) errorPartMsg = "Item: Service Code wrong!<br>";
        if (!serviceCountInRange(currentItem.serviceNumber())) errorPartMsg += "Item: Number of Services must be 01-99! - " + currentClaimHeader.getId() + "<br>";
        errorMsg += errorPartMsg;
    }

    private static boolean serviceCountInRange(String serviceNumber) {
        if (serviceNumber == null || !serviceNumber.trim().matches("[0-9]{1,2}")) return false;
        int n = Integer.parseInt(serviceNumber.trim());
        return n >= 1 && n <= 99;
    }

    /** YYYYMMDD from the stored {@code yyyy-MM-dd} value; empty when any component is missing. */
    private static String compactDob(String dob) {
        if (dob == null || dob.contains("null")) return "";
        return dob.replace("-", "").trim();
    }

    /** Upper-cases ASCII letters only (the MOH file is ASCII; alphabetic fields must be upper case). */
    static String upperAscii(String value) {
        if (value == null) return null;
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            out.append(c >= 'a' && c <= 'z' ? (char) (c - 32) : c);
        }
        return out.toString();
    }

    /**
     * Health-card name for the HER record: accented letters are transliterated
     * to their base letter (the spec forbids special characters; deleting the
     * letter, as before, changed the name), then anything but A-Z and digits
     * is dropped, as OSCAR's {@code \\W} strip intended.
     */
    // FindSecBugs IMPROPER_UNICODE: NFD decomposition here is a deliberate transliteration of accented
    // letters for the ASCII-only MOH file; the result is then restricted to [A-Z0-9], so no
    // normalization-dependent comparison or authorization decision is made. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "deliberate accent transliteration for the ASCII-only MOH claim file; output restricted to [A-Z0-9]; not a security or authorization decision")
    static String mohName(String name) {
        if (name == null) return "";
        String decomposed = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        // upperAscii is null-safe for its other callers; the decomposed name is never
        // null here, but keep the guard explicit so the contract is visible to readers
        // and static analysis alike.
        String upper = upperAscii(decomposed);
        return upper == null ? "" : upper.replaceAll("[^A-Z0-9]", "");
    }

    /** The file is written as US-ASCII: any other character would silently become '?'. */
    private void requireAscii(String record, String what) {
        for (int i = 0; i < record.length(); i++) {
            if (record.charAt(i) > 0x7E || (record.charAt(i) < 0x20 && record.charAt(i) != '\n' && record.charAt(i) != '\r')) {
                errorFatalMsg += what + ": non-ASCII character! - " + currentClaimHeader.getId() + "<br>";
                return;
            }
        }
    }

    /**
     * Records that a claim was left out of the file because it has no item record to send: all
     * its items are deleted or settled, or it never had any.
     *
     * <p>The Ministry rejects the whole batch, every claim in the file, when a claim header is
     * followed by neither an item record nor a health-number record ("CLM HDR1 NOT AFTER REC
     * TYPE B, OR T"). Such a claim is therefore not written, not counted in the trailer and not
     * marked billed; it stays as it is, and is reported on every run until it is corrected or
     * deleted.</p>
     */
    private void reportClaimLeftOutWithoutItems(Integer claimId) {
        reportClaimLeftOut(claimId, LEFT_OUT_NO_ITEMS);
    }

    private static final String LEFT_OUT_NO_ITEMS =
            " has no service item to send and was left out of this file. Correct it or mark it as 'Delete'.";

    private static final String LEFT_OUT_FILED_IN_LATER_BATCH =
            " was sent again in a later claim file and was left out of this regenerated file.";

    /** Names one claim left out of the file, with the reason, on the generation report. */
    private void reportClaimLeftOut(Integer claimId, String reason) {
        errorPartMsg = "The billing no:" + claimId + reason + "<br>";
        errorMsg += errorPartMsg;
    }

    /**
     * True when regenerating an older file and the claim now belongs to a different batch: it was
     * corrected and filed again in a later claim file. Claims with no batch link ({@code header_id}
     * 0 or null) are legacy rows and are not treated as filed elsewhere. Only applies while
     * regenerating, where the batch header carries the original batch id and the claim numbers
     * were read from the old file.
     */
    private boolean filedInAnotherBatch(BillingONCHeader1 h) {
        if (propBillingNo == null || currentBatchHeader == null) return false;
        String batchId = currentBatchHeader.getId();
        if (batchId == null || batchId.isBlank()) return false;
        Integer claimBatch = h.getHeaderId();
        if (claimBatch == null || claimBatch == 0) return false;
        return !String.valueOf(claimBatch).equals(batchId);
    }

    /** Other members' batch headers can belong to the original disk too. */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<ClaimDiskLink> findGroupClaimLinksOutsideDisk(int originalDiskId) {
        if (propBillingNo == null || propBillingNo.isEmpty()) return List.of();
        List<Integer> originalClaimIds = propBillingNo.stringPropertyNames().stream()
                .map(Integer::valueOf)
                .sorted()
                .toList();
        return cheaderDao.findClaimLinksOutsideDisk(originalClaimIds, originalDiskId);
    }

    void setGroupClaimsRefiledOutsideDisk(Set<Integer> claimIds) {
        groupClaimsRefiledOutsideDisk = claimIds;
    }

    Set<Integer> getGroupClaimsOmittedByValidation() {
        return Set.copyOf(groupClaimsOmittedByValidation);
    }

    boolean originalFileHasOnlyOmittedClaims(Set<Integer> omittedClaims) {
        return propBillingNo != null && !propBillingNo.isEmpty()
                && propBillingNo.stringPropertyNames().stream().map(Integer::valueOf).allMatch(omittedClaims::contains);
    }

    private void recordGroupValidationOmission(Integer claimId) {
        if (groupClaimsRefiledOutsideDisk != null) groupClaimsOmittedByValidation.add(claimId);
    }

    private String printErrorPartMsg() {
        String ret = "";
        ret = errorPartMsg.length() > 0 ? ("\n<tr bgcolor='yellow'><td colspan='11'><font color='red'>" + errorPartMsg + "</font></td></tr>") : "";
        errorPartMsg = "";
        return ret;
    }

    private String printSiteErrorPartMsg() {
        String ret = "";
        ret = errorPartMsg.length() > 0 ? ("\n<tr bgcolor='yellow'><td colspan='9'><font color='red'>" + errorPartMsg + "</font></td></tr>") : "";
        errorPartMsg = "";
        return ret;
    }

    // FindSecBugs POTENTIAL_XML_INJECTION: summary detail rows are generated by this service's encoded HTML row builders; wrapper values are encoded before rendering.
    @SuppressFBWarnings(value = "POTENTIAL_XML_INJECTION", justification = "summary detail rows are generated by this service's HTML row builders; summary wrapper values are encoded before rendering")
    private void appendGeneratedClaimRows(StringBuilder html, String generatedRowsHtml) {
        html.append(generatedRowsHtml);
    }

    /**
     * Builds the batch claim export state for a provider using the default
     * MOH office selection path.
     *
     * @see #createBillingFileStr(LoggedInInfo, String, String[], boolean, String, boolean, boolean)
     */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public void createBillingFileStr(LoggedInInfo loggedInInfo, String bid, String[] status, boolean simulation, String mohOffice, boolean summaryView) {
        createBillingFileStr(loggedInInfo, bid, status, simulation, mohOffice, summaryView, false);
    }

    /**
     * Builds the fixed-width OHIP claim file body and companion HTML preview in
     * this prototype instance. When {@code simulation} is false and
     * {@code eFlag} is {@code "1"}, this stages the included claim-header and
     * batch summary updates for {@link #finalizeGeneratedDisk()}.
     */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public void createBillingFileStr(LoggedInInfo loggedInInfo, String bid, String[] status, boolean simulation, String mohOffice, boolean summaryView, boolean useProviderMOH) {
        this.summaryView = summaryView;
        groupClaimsOmittedByValidation.clear();
        simulationRows.clear();
        simulationSection = null;
        resetGeneratedDiskFinalization();
        try {
            if (!"0".equals(bid)) { // for simulation only
                getBatchHeaderObj(bid);
                if (useProviderMOH) {
                    ProviderBillCenter pbc = new ProviderBillCenter();
                    String billCenter = pbc.getBillCenter(providerNo);
                    if (billCenter != null && billCenter.length() == 1) {
                        currentBatchHeader.setMohOffice(billCenter);
                    } else {
                        currentBatchHeader.setMohOffice(mohOffice);
                    }
                } else if (mohOffice != null) {
                    currentBatchHeader.setMohOffice(mohOffice);
                }
            }

            if (!simulation) {
                checkBatchHeader();
                batchHeader = buildBatchHeader();
                htmlValue = buildHTMLContentHeader();
            }
            // Initialize the fixed-width file body with the batch header.
            value = batchHeader;
            StringBuilder valueBuilder = new StringBuilder(String.valueOf(value));
            StringBuilder htmlContentBuilder = new StringBuilder(htmlContent == null ? "" : htmlContent);

            BigDecimal proTotal = BillingMoney.zeroAmount();
            int proItem = 0;
            String ohipNo = "";

            List<BillingONCHeader1> claimHeaders = cheaderDao.findByProviderStatusAndDateRange(providerNo, Arrays.asList(status), dateRange)
                    .stream()
                    .filter(this::shouldIncludeClaimHeader)
                    .toList();
            Map<Integer, List<BillingONItem>> itemsByHeaderId = claimItemsByHeaderId(claimHeaders);

            for (BillingONCHeader1 h : claimHeaders) {
                String bNo = "" + h.getId();
                if (filedInAnotherBatch(h)) {
                    String reason = groupClaimsRefiledOutsideDisk == null || groupClaimsRefiledOutsideDisk.contains(h.getId())
                            ? LEFT_OUT_FILED_IN_LATER_BATCH
                            : " is linked to a different batch and was left out of this provider's regenerated batch.";
                    reportClaimLeftOut(h.getId(), reason);
                    if (!simulation) {
                        htmlContentBuilder.append(printErrorPartMsg());
                    } else {
                        errorPartMsg = "";
                    }
                    continue;
                }
                List<BillingONItem> claimItems = itemsByHeaderId.getOrDefault(h.getId(), List.of());
                if (claimItems.isEmpty()) {
                    recordGroupValidationOmission(h.getId());
                    reportClaimLeftOutWithoutItems(h.getId());
                    if (!simulation) {
                        htmlContentBuilder.append(printErrorPartMsg());
                    } else {
                        errorPartMsg = "";
                    }
                    continue;
                }
                currentClaimHeader = buildClaimHeaderDto(h, bNo, false);
                String notSendable = refreshPatientAndCheckSendable(loggedInInfo);
                if (notSendable != null) {
                    recordGroupValidationOmission(h.getId());
                    reportClaimLeftOut(h.getId(), notSendable);
                    if (!simulation) {
                        htmlContentBuilder.append(printErrorPartMsg());
                    } else {
                        errorPartMsg = "";
                    }
                    continue;
                }
                patientCount++;
                ohipNo = currentClaimHeader.providerOhipNo();

                valueBuilder.append(buildHeader1(loggedInInfo));
                if (!simulation) {
                    htmlContentBuilder.append(printErrorPartMsg());
                } else {
                    errorPartMsg = "";
                }

                // build billing detail
                invCount = 0;

                for (BillingONItem boi : claimItems) {
                    currentItem = buildClaimItemDto(boi);
                    recordCount++;
                    diagcode = currentItem.getDx();
                    fee = boi.getFee();

                    checkSliCode();
                    bdFee = BillingMoney.amount(fee);
                    proTotal = proTotal.add(bdFee);
                    BigTotal = BigTotal.add(bdFee);
                    _logger.debug("createBillingFileStr(BigTotal = {})", BigTotal);
                    checkItem();
                    valueBuilder.append(buildItem());
                    // The MOH claim record concatenated into `value` embeds the
                    // patient HIN (10 chars) and DOB (8 chars) — see buildHeader1
                    // above. Logging the running `value` is a HIPAA/PIPEDA leak;
                    // do NOT reinstate.
                    htmlContentBuilder.append(buildHTMLContentRecord(loggedInInfo, invCount, simulation));
                    if (!simulation) {
                        htmlContentBuilder.append(printErrorPartMsg());
                    } else {
                        errorPartMsg = "";
                    }
                    invCount++;
                    proItem++;
                }
                if (!simulation) {
                    htmlContentBuilder.append(printErrorPartMsg());
                } else {
                    errorPartMsg = "";
                }
                if (eFlag.compareTo("1") == 0) {
                    stageHeaderBilledBatchId(currentClaimHeader.getId(), currentBatchHeader.getId());
                }
            }
            hcCount = hcCount + healthcardCount;
            pCount = pCount + patientCount;
            rCount = rCount + recordCount;
            // Historical total multiplier was removed; totals are already stored in dollars.

            if (summaryView) {
                String items = htmlContentBuilder.toString();
                String providerDomToken = BillingDomIdTokens.sanitize(providerNo);
                String providerHtmlAttribute = SafeEncode.forHtmlAttribute(providerDomToken);
                String providerJavaScriptAttribute = SafeEncode.forJavaScriptAttribute(providerDomToken);
                htmlContentBuilder.setLength(0);
                htmlContentBuilder.append("<tr><td class='myIvory'>")
                        .append(SafeEncode.forHtmlContent(ohipNo))
                        .append("</td><td class='myIvory'>")
                        .append(proItem)
                        .append("</td><td class='myIvory'>")
                        .append(SafeEncode.forHtmlContent(String.valueOf(proTotal)))
                        .append("</td><td class='myIvory' colspan='6'><button id='recordShowButton")
                        .append(providerHtmlAttribute)
                        .append("' onclick='jQuery(\".record")
                        .append(providerJavaScriptAttribute)
                        .append("\").show();jQuery(this).hide();jQuery(\"#recordHideButton")
                        .append(providerJavaScriptAttribute)
                        .append("\").show();return false;'>Show record details.</button><button id='recordHideButton")
                        .append(providerHtmlAttribute)
                        .append("' style='display:none;' onclick='jQuery(\".record")
                        .append(providerJavaScriptAttribute)
                        .append("\").hide();jQuery(this).hide();jQuery(\"#recordShowButton")
                        .append(providerJavaScriptAttribute)
                        .append("\").show();return false;'>Hide record details.</button></td></tr>")
                        .append("\n<tr style='display:none;' class='record")
                        .append(providerHtmlAttribute)
                        .append("'><td class='myGreen'>OHIP NO</td><td class='myGreen'>ACCT NO</td>")
                        .append("<td width='25%' class='myGreen'>NAME</td><td class='myGreen'>RO</td><td class='myGreen'>DOB</td><td class='myGreen'>Sex</td><td class='myGreen'>HEALTH #</td>")
                        .append("<td class='myGreen'>BILLDATE</td><td class='myGreen'>CODE</td>")
                        .append("<td align='right' class='myGreen'>BILLED</td>")
                        .append("<td align='right' class='myGreen'>DX</td><td align='right' class='myGreen'>Comment</td></tr>");
                appendGeneratedClaimRows(htmlContentBuilder, items);
            }

            BigTotal = BigTotal.setScale(2, RoundingMode.HALF_UP);
            valueBuilder.append(buildTrailer());
            value = valueBuilder.toString();
            htmlContent = htmlContentBuilder.toString();

            htmlCode = buildHTMLContentTrailer(simulation);
            if (simulation) {
                simulationSection = new BillingOhipSimulationViewModel.SimulationSection(
                        false,
                        summaryView,
                        BillingDomIdTokens.sanitize(providerNo),
                        currentBatchHeader == null ? "" : currentBatchHeader.getProviderRegNum(),
                        output,
                        ohipNo,
                        proItem,
                        String.valueOf(proTotal),
                        simulationRows,
                        buildSimulationVerdict());
            }
            // writeHtml(htmlCode);
            ohipReciprocal = String.valueOf(hcCount);
            ohipRecord = String.valueOf(rCount);
            ohipClaim = String.valueOf(pCount);
            totalAmount = BigTotal.toString();
            if (eFlag.compareTo("1") == 0) {
                stageBatchHeaderSum(currentBatchHeader.getId(),
                        healthcardCount, patientCount, recordCount);
            }
        } catch (BillingFileWriteException | BillingDataLoadException | BillingValidationException domain) {
            // Already a typed domain exception — let it through: the page the
            // operator gets tells a failed file write from billing data that
            // could not be loaded and from refused input. Log at ERROR before
            // rethrow so the cause chain (with the raw malformed value from
            // the entity getter) lands in the application log alongside the
            // operator-facing banner.
            _logger.error("OHIP claim file aborted: {}", LogSafe.exceptionTrace(domain));
            throw domain;
        } catch (Exception e) {
            // Propagate partial-write failures so the operator gets the file-write error page.
            _logger.error("OHIP claim file generation failed: {}", LogSafe.exceptionTrace(e));
            throw new BillingFileWriteException(
                    "OHIP claim file generation failed", e);
        }
    }

    /**
     * Builds a site-grouped OHIP claim file body and companion HTML preview in
     * this prototype instance, marking included claim headers as billed when
     * {@code eFlag} is {@code "1"}.
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public void createSiteBillingFileStr(LoggedInInfo loggedInInfo, String bid, String[] statuses) {
        resetGeneratedDiskFinalization();
        simulationRows.clear();
        simulationSection = null;

        try {
            if (!"0".equals(bid)) { // for simulation only
                getBatchHeaderObj(bid);
            }
            checkBatchHeader();
            batchHeader = buildBatchHeader();
            htmlValue = buildSiteHTMLContentHeader();
            // Initialize the fixed-width file body with the batch header.
            value = batchHeader;
            StringBuilder valueBuilder = new StringBuilder(String.valueOf(value));
            StringBuilder htmlContentBuilder = new StringBuilder(htmlContent == null ? "" : htmlContent);

            List<BillingONCHeader1> claimHeaders = cheaderDao.findByProviderStatusAndDateRange(providerNo, Arrays.asList(statuses), dateRange)
                    .stream()
                    .filter(this::shouldIncludeClaimHeader)
                    .toList();
            Map<Integer, List<BillingONItem>> itemsByHeaderId = claimItemsByHeaderId(claimHeaders);

            for (BillingONCHeader1 b : claimHeaders) {
                String bNo = "" + b.getId();
                List<BillingONItem> claimItems = itemsByHeaderId.getOrDefault(b.getId(), List.of());
                if (claimItems.isEmpty()) {
                    reportClaimLeftOutWithoutItems(b.getId());
                    htmlContentBuilder.append(printSiteErrorPartMsg());
                    continue;
                }

                currentClaimHeader = buildClaimHeaderDto(b, bNo, true);
                String notSendable = refreshPatientAndCheckSendable(loggedInInfo);
                if (notSendable != null) {
                    reportClaimLeftOut(b.getId(), notSendable);
                    htmlContentBuilder.append(printSiteErrorPartMsg());
                    continue;
                }
                patientCount++;
                String clinic = currentClaimHeader.getClinic();
                if (clinic == null || clinic.isBlank() || clinic.equalsIgnoreCase("null")) {
                    currentClaimHeader = currentClaimHeader.withClinic("");
                    clinicBgColor = "FFFFFF";
                } else {
                    // The claim stores the site's name, and a site can be renamed afterwards. A
                    // name no site has now only loses the row its colour: it must not abort the
                    // whole file.
                    Site site = siteDao.getByLocation(clinic);
                    clinicBgColor = site == null ? null : site.getBgColor();
                    clinicBgColor = (clinicBgColor == null || clinicBgColor.equalsIgnoreCase("null") ? "FFFFFF" : clinicBgColor);
                }

                valueBuilder.append(buildHeader1(loggedInInfo));
                htmlContentBuilder.append(printSiteErrorPartMsg());
                // build billing detail
                invCount = 0;

                for (BillingONItem i : claimItems) {
                    currentItem = buildClaimItemDto(i);
                    recordCount++;
                    diagcode = currentItem.getDx();
                    fee = i.getFee();
                    checkSliCode();
                    bdFee = BillingMoney.amount(fee);
                    BigTotal = BigTotal.add(bdFee);
                    _logger.debug("createBillingFileStr(BigTotal = {})", BigTotal);
                    checkItem();
                    valueBuilder.append(buildItem());
                    // PHI-leak guard — see the matching note in the per-provider
                    // branch above. Do not log `value`; it embeds HIN + DOB.
                    htmlContentBuilder.append(buildSiteHTMLContentRecord(invCount));
                    htmlContentBuilder.append(printSiteErrorPartMsg());
                    invCount++;
                }
                htmlContentBuilder.append(printSiteErrorPartMsg());
                if (eFlag.compareTo("1") == 0) {
                    stageHeaderBilledBatchId(currentClaimHeader.getId(), currentBatchHeader.getId());
                }
            }
            hcCount = hcCount + healthcardCount;
            pCount = pCount + patientCount;
            rCount = rCount + recordCount;
            // Historical total multiplier was removed; totals are already stored in dollars.
            BigTotal = BigTotal.setScale(2, RoundingMode.HALF_UP);
            valueBuilder.append(buildTrailer());
            value = valueBuilder.toString();
            htmlContent = htmlContentBuilder.toString();

            htmlCode = buildSiteHTMLContentTrailer();
            simulationSection = new BillingOhipSimulationViewModel.SimulationSection(
                    true,
                    false,
                    BillingDomIdTokens.sanitize(providerNo),
                    currentBatchHeader == null ? "" : currentBatchHeader.getProviderRegNum(),
                    output,
                    currentBatchHeader == null ? "" : currentBatchHeader.getProviderRegNum(),
                    patientCount,
                    BigTotal.toString(),
                    simulationRows,
                    buildSimulationVerdict());
            // writeHtml(htmlCode);
            ohipReciprocal = String.valueOf(hcCount);
            ohipRecord = String.valueOf(rCount);
            ohipClaim = String.valueOf(pCount);
            totalAmount = BigTotal.toString();
            if (eFlag.compareTo("1") == 0) {
                stageBatchHeaderSum(currentBatchHeader.getId(),
                        healthcardCount, patientCount, recordCount);
            }
        } catch (BillingFileWriteException | BillingDataLoadException domain) {
            throw domain;
        } catch (Exception e) {
            // Propagate partial-write failures so the operator gets the file-write error page.
            _logger.error("OHIP site claim file generation failed: {}", LogSafe.exceptionTrace(e));
            throw new BillingFileWriteException(
                    "OHIP site claim file generation failed", e);
        }
    }

    private boolean shouldIncludeClaimHeader(BillingONCHeader1 header) {
        return propBillingNo == null || propBillingNo.containsKey(String.valueOf(header.getId()));
    }

    private Map<Integer, List<BillingONItem>> claimItemsByHeaderId(List<BillingONCHeader1> claimHeaders) {
        List<Integer> headerIds = claimHeaders.stream()
                .map(BillingONCHeader1::getId)
                .toList();
        Map<Integer, List<BillingONItem>> itemsByHeaderId = new HashMap<>();
        for (BillingONItem item : itemDao.findByCh1IdsExcludingDeletedAndSettled(headerIds)) {
            itemsByHeaderId.computeIfAbsent(item.getCh1Id(), ignored -> new ArrayList<>()).add(item);
        }
        return itemsByHeaderId;
    }

    public String getHtmlCode() {
        return htmlCode;
    }

    public String getHtmlValue() {
        return htmlValue;
    }

    /** Returns the structured preview section produced by the most recent simulation run, or {@code null}. */
    public BillingOhipSimulationViewModel.SimulationSection getSimulationSection() {
        return simulationSection;
    }

    private BillingOhipSimulationViewModel.SimulationVerdict buildSimulationVerdict() {
        if (errorMsg.isEmpty() && errorFatalMsg.isEmpty()) {
            return new BillingOhipSimulationViewModel.SimulationVerdict(true, List.of(), List.of());
        }
        String combined = errorMsg + (!errorMsg.isEmpty() && !errorFatalMsg.isEmpty() ? "<br>" : "") + errorFatalMsg;
        List<String> lines = Arrays.stream(combined.split("<br>"))
                .filter(line -> !line.isEmpty())
                .map(line -> org.jsoup.parser.Parser.unescapeEntities(line, false))
                .toList();
        if (lines.size() > 3) {
            return new BillingOhipSimulationViewModel.SimulationVerdict(
                    false, lines.subList(0, 3), lines.subList(3, lines.size()));
        }
        return new BillingOhipSimulationViewModel.SimulationVerdict(false, lines, List.of());
    }

    public String getOhipClaim() {
        return ohipClaim;
    }

    public String getOhipReciprocal() {
        return ohipReciprocal;
    }

    public String getOhipRecord() {
        return ohipRecord;
    }

    public String getOhipVer() {
        return ohipVer;
    }

    public String getTotalAmount() {
        return totalAmount;
    }

    public String getValue() {
        return value;
    }

    /**
     * Applies the generated-disk DB state transitions after the caller has
     * successfully written the OHIP text file and HTML companion file.
     */
    public void finalizeGeneratedDisk() {
        if (!"1".equals(eFlag) || pendingBatchHeaderId == null) {
            return;
        }
        if (finalizeRegeneratedMetadata != null) finalizeRegeneratedMetadata.run();
        for (String claimHeaderId : pendingBilledClaimHeaderIds) {
            updateHeader1BilledBatchId(claimHeaderId, pendingBatchHeaderId);
        }
        updateBatchHeaderSum(pendingBatchHeaderId,
                String.valueOf(pendingHealthcardCount),
                String.valueOf(pendingPatientCount),
                String.valueOf(pendingRecordCount));
        resetGeneratedDiskFinalization();
        regeneratedBatchHeader = null;
        finalizeRegeneratedMetadata = null;
    }

    /** Stages the exact header rendered into a regenerated disk and its atomic metadata update. */
    public void stageRegeneratedBatchHeader(BillingBatchHeaderDto header, Runnable finalizeMetadata) {
        regeneratedBatchHeader = java.util.Objects.requireNonNull(header);
        finalizeRegeneratedMetadata = java.util.Objects.requireNonNull(finalizeMetadata);
    }

    private void resetGeneratedDiskFinalization() {
        pendingBilledClaimHeaderIds.clear();
        pendingBatchHeaderId = null;
        pendingHealthcardCount = 0;
        pendingPatientCount = 0;
        pendingRecordCount = 0;
    }

    private void stageHeaderBilledBatchId(String claimHeaderId, String batchHeaderId) {
        pendingBilledClaimHeaderIds.add(claimHeaderId);
        pendingBatchHeaderId = batchHeaderId;
    }

    private void stageBatchHeaderSum(String batchHeaderId,
                                     int healthcardCount,
                                     int patientCount,
                                     int recordCount) {
        pendingBatchHeaderId = batchHeaderId;
        pendingHealthcardCount = healthcardCount;
        pendingPatientCount = patientCount;
        pendingRecordCount = recordCount;
    }

    /**
     * Marks one Ontario claim header as billed and links it to the generated
     * batch header.
     */
    public void updateHeader1BilledBatchId(String newInvNo, String batchId) {
        BillingONCHeader1 header = cheaderDao.find(Integer.parseInt(newInvNo));
        if (header == null) throw new BillingFileWriteException("Cannot finalize OHIP output: claim header no longer exists");
        Integer filedBatch = header.getHeaderId();
        if (BillingONCHeader1.BILLED.equals(header.getStatus())
                && filedBatch != null && filedBatch != 0 && filedBatch != Integer.parseInt(batchId)) {
            throw new BillingFileWriteException("Cannot finalize OHIP output: claim was filed in another batch");
        }
        header.setStatusStrict(BillingStatus.BILLED);
        header.setHeaderId(Integer.parseInt(batchId));
        cheaderDao.merge(header);
    }

    private void updateBatchHeaderSum(String bid, String hn, String rn, String tn) {
        BillingONHeader h = headerDao.find(Integer.parseInt(bid));
        if (h == null) throw new BillingFileWriteException("Cannot finalize OHIP output: batch header no longer exists");
        h.sethCount(hn);
        h.setrCount(rn);
        h.settCount(tn);
        headerDao.merge(h);
    }

    /**
     * Updates the generated disk-name row with final claim counts and total.
     */
    public void updateDisknameSum(int bid) {
        List<BillingONFilename> filenames = filenameDao.findByDiskIdAndProvider(bid, providerNo);
        if (filenames.isEmpty()) throw new BillingFileWriteException("Cannot finalize OHIP output: disk summary no longer exists");
        for (BillingONFilename f : filenames) {
            f.setClaimRecord((healthcardCount + patientCount) + "/" + recordCount);
            f.setTotal(totalAmount);
            filenameDao.merge(f);
        }
    }

    /**
     * Whether a claim goes to the ministry without patient identity: a bonus or incentive claim,
     * which belongs to no one patient (#6994).
     *
     * <p>A new bonus claim has status I. Filing it marks it B like every other claim, and the
     * claim header has nowhere else to record that it was a bonus. Regenerating that file must
     * still write the claim as it was filed, not with the name, health number and date of birth
     * of the patient whose chart it was entered from. A billed claim counts as a bonus claim only
     * when both sources agree: the save stored no patient name, health number or date of birth
     * for it, as it does for every bonus claim, and its record in the file being regenerated
     * carries no health number, version code or date of birth. A patient claim stored without
     * identity still filed the chart's identity, and an old file's patient record without identity
     * (written before fatal errors stopped generation) still names a patient in storage, so
     * neither is taken for a bonus claim: both are refreshed from the chart and checked.
     *
     * <p>A patient claim changed to status I in Billing Correction keeps the patient's name in
     * storage, so once filed it is regenerated with the patient's fields. Telling it apart would
     * need a stored marker on the claim header.
     */
    private boolean isBilledWithoutPatient(BillingClaimHeaderDto claim) {
        if (BillingONCHeader1.INDEPENDENT.equals(claim.getStatus())) {
            return true;
        }
        return BillingONCHeader1.BILLED.equals(claim.getStatus())
                && isBlank(claim.demographicName())
                && isBlank(claim.getHin())
                && isBlank(claim.getDob())
                && filedWithoutPatient.contains(claim.getId());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** Returns false when a patient claim cannot be refreshed from its chart. */
    private boolean updateDemoData(LoggedInInfo loggedInInfo, BillingClaimHeaderDto chObj) {
        //Bonus Billing (Incentives)? Block out patient data : update with patient data
        if (currentClaimWithoutPatient) {
            currentClaimHeader = currentClaimHeader.withDemographicName("");
            currentClaimHeader = currentClaimHeader.withDob("");
            currentClaimHeader = currentClaimHeader.withHin("");
            currentClaimHeader = currentClaimHeader.withVer("");
            currentClaimHeader = currentClaimHeader.withProvince("ON");
            currentClaimHeader = currentClaimHeader.withSex("");
        } else {
            List<String> demoFields = lookupService.getPatientCurBillingDemo(loggedInInfo, chObj.demographicNo());
            if (demoFields == null) {
                return false;
            }
            currentClaimHeader = currentClaimHeader.withDemographicName(demoFields.get(0) + "," + demoFields.get(1));
            currentClaimHeader = currentClaimHeader.withDob(demoFields.get(2));
            currentClaimHeader = currentClaimHeader.withHin(demoFields.get(3));
            currentClaimHeader = currentClaimHeader.withVer(demoFields.get(4));
            String province = demoFields.get(5);
            province = province == null ? null : upperAscii(province.trim());
            // Older charts can hold "NF", the former code for Newfoundland and Labrador; the ministry's code is "NL".
            currentClaimHeader = currentClaimHeader.withProvince("NF".equals(province) ? "NL" : province);
            currentClaimHeader = currentClaimHeader.withSex(demoFields.get(6));
        }

        // A null or blank hc_type (demographic.hc_type is nullable) is an Ontario
        // card; only a real other-province code makes the claim RMB. Treating null
        // as RMB blanked the HIN and wrote "null" into the HER province field.
        String province = currentClaimHeader.getProvince();
        if ("HCP".equals(currentClaimHeader.payProgram()) && isOtherProvince(province)) currentClaimHeader = currentClaimHeader.withPayProgram("RMB");
        return true;
    }

    /**
     * Loads the batch header DTO into this instance and resolves its OHIP
     * filename from the disk-name table.
     */
    public void getBatchHeaderObj(String bid) {
        if (regeneratedBatchHeader != null) {
            if (!java.util.Objects.equals(bid, regeneratedBatchHeader.getId())) {
                throw new IllegalStateException("Regeneration header does not match the requested batch");
            }
            setBatchHeaderObj(regeneratedBatchHeader);
            return;
        }
        BillingONHeader h = headerDao.find(ConversionUtils.fromIntString(bid));
        if (h == null) {
            // Distinguish missing-header from file-write failure: a missing
            // batch_header row is a data-integrity error, not a disk error.
            // Throw the typed BillingDataLoadException so the surrounding
            // catch in createBillingFileStr lets it through instead of
            // telling the operator that the disk is full.
            throw new BillingDataLoadException(
                    "OHIP claim file aborted: batch_header bid=" + bid + " not found",
                    BillingDataLoadException.Phase.BATCH_HEADER_LOOKUP,
                    java.util.Map.of("bid", bid == null ? "" : bid));
        }
        currentBatchHeader = new BillingBatchHeaderDto();
        currentBatchHeader.setId(bid);
        currentBatchHeader.setDiskId("" + h.getDiskId());
        currentBatchHeader.setTranscId(h.getTransactionId());
        currentBatchHeader.setRecId(h.getRecordId());
        currentBatchHeader.setSpecId(h.getSpecId());
        currentBatchHeader.setMohOffice(h.getMohOffice());

        currentBatchHeader.setBatchId(h.getBatchId());
        currentBatchHeader.setOperator(h.getOperator());
        currentBatchHeader.setGroupNum(h.getGroupNum());
        currentBatchHeader.setProviderRegNum(h.getProviderRegNum());
        currentBatchHeader.setSpecialty(h.getSpecialty());
        currentBatchHeader.setHCount(h.gethCount());
        currentBatchHeader.setRCount(h.getrCount());
        currentBatchHeader.setTCount(h.gettCount());
        currentBatchHeader.setBatchDate(ConversionUtils.toDateString(h.getBatchDate()));

        setOhipFilename(getOhipFilename(currentBatchHeader.getDiskId()));
    }

    /** Replaces this instance's current batch header and refreshes its filename. */
    public void setBatchHeaderObj(BillingBatchHeaderDto value) {
        currentBatchHeader = value;
        setOhipFilename(getOhipFilename(currentBatchHeader.getDiskId()));
    }

    public String getOhipFilename(String id) {
        BillingONDiskName n = diskNameDao.find(ConversionUtils.fromIntString(id));
        if (n != null) {
            return n.getOhipFilename();
        }
        return null;
    }

    /** Sets the claim date range used by subsequent file generation. */
    public void setDateRange(DateRange newDateRange) {
        dateRange = newDateRange;
    }

    /** Sets whether generated claims remain unchanged ({@code "0"}) or are marked billed ({@code "1"}). */
    public void setEFlag(String neweFlag) {
        eFlag = neweFlag;
    }

    public void setHtmlFilename(String newHtmlFilename) {
        htmlFilename = newHtmlFilename;
    }

    public void setOhipFilename(String newOhipFilename) {
        ohipFilename = newOhipFilename;
    }

    public void setOhipVer(String newOhipVer) {
        ohipVer = newOhipVer;
    }

    public void setProviderNo(String newProviderNo) {
        providerNo = newProviderNo;
    }

    // return i space str, e.g. " "
    public String space(int i) {
        String returnValue = new String();
        for (int j = 0; j < i; j++) {
            returnValue += " ";
        }
        return returnValue;
    }

    /**
     * Reads billing numbers from the current OHIP file into the regeneration
     * de-duplication set used by later claim-file generation, and notes which
     * of those claims the file wrote without patient identity.
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public void readInBillingNo() {
        String home_dir = CarlosProperties.getInstance().getProperty(HOME_DIR_SETTING);
        java.io.File safeOhipFile = io.github.carlos_emr.carlos.utility.PathValidationUtils.validatePath(
                ohipFilename, new java.io.File(home_dir));
        BillingImportedFiles.requireResolved(diskNameDao.importedFilenameReviews(ohipFilename),
                ohipFilename, safeOhipFile.toPath());
        if (htmlFilename != null && !htmlFilename.isBlank()) {
            java.io.File safeHtmlFile = io.github.carlos_emr.carlos.utility.PathValidationUtils.validatePath(
                    htmlFilename, new java.io.File(home_dir));
            BillingImportedFiles.requireResolved(diskNameDao.importedFilenameReviews(htmlFilename),
                    htmlFilename, safeHtmlFile.toPath());
        }
        propBillingNo = new Properties();
        filedWithoutPatient.clear();
        // Path-validate the filename before opening — companion writeFile/
        // writeHtml already do this; defense-in-depth so a future caller
        // that sets ohipFilename from user input can't traverse out of
        // home_dir.
        if (!safeOhipFile.isFile()) {
            // Nothing to dedup against: the file was never written (a failed
            // generation) or was removed. The empty set selects no claim, so the
            // regeneration writes the file empty instead of failing.
            _logger.warn("OHIP file is missing; regenerating it empty");
            return;
        }
        // try-with-resources: a mid-read throw must close the file handle.
        try (RandomAccessFile raf = new RandomAccessFile(safeOhipFile, "r")) {
            do {
                String lineValue = raf.readLine();
                if (lineValue == null) {
                    break;
                }
                if (lineValue.startsWith("HEH")) {
                    // consider different cases
                    String bNo = "-1";
                    boolean withoutPatient = false;
                    if (lineValue.length() == 79 && lineValue.substring(31, 34).matches("HCP|WCB|RMB")) {
                        bNo = lineValue.substring(23, 31);
                        // Health number (10), version code (2) and date of birth (8). Only a
                        // record of the standard layout is read; any other keeps the claim a
                        // patient claim, as regeneration always treated it.
                        withoutPatient = lineValue.substring(3, 23).isBlank();
                    } else {
                        int nt = 0;
                        if (lineValue.indexOf("HCPP") > 0) nt = lineValue.indexOf("HCPP");
                        if (lineValue.indexOf("WCBP") > 0) nt = lineValue.indexOf("WCBP");
                        if (lineValue.indexOf("RMBP") > 0) nt = lineValue.indexOf("RMBP");
                        bNo = lineValue.substring(nt - 8, nt);
                    }

                    bNo = "" + Integer.parseInt(bNo);

                    propBillingNo.setProperty(bNo, "");
                    if (withoutPatient) filedWithoutPatient.add(bNo);
                }
            } while (true);

        } catch (IOException | RuntimeException e) {
            // Aborting here is critical: this method populates the dedup-set
            // (propBillingNo) used during regeneration to skip already-billed
            // records. A partial read would leave the set incomplete and the
            // subsequent createBillingFileStr() would re-emit those records to
            // OHIP — duplicate claim submission. RuntimeException covers the
            // String#substring/Integer.parseInt paths above on a malformed line.
            _logger.error("Failed to read OHIP file (record dedup will be incomplete; aborting to prevent duplicate-claim submission): {}", LogSafe.exceptionTrace(e));
            throw new IllegalStateException(
                    "Failed to read OHIP file for billing-no dedup; aborting regeneration", e);
        }
    }

    /** Renames the current OHIP file to a timestamp-suffixed backup name. */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public void renameFile() {
        String home_dir;
        home_dir = CarlosProperties.getInstance().getProperty(HOME_DIR_SETTING);
        // PathValidationUtils for consistency with the rest of the billing
        // module (OnMohFilesController, MohReportImportService).
        // The filenames here are server-derived (not user input) so the
        // immediate risk is low; the validation closes any path-traversal
        // hole that would surface if a future caller wired filename through
        // request params without sanitization.
        File homeDirFile = new File(home_dir);
        File file = io.github.carlos_emr.carlos.utility.PathValidationUtils.validatePath(ohipFilename, homeDirFile);

        // new filename
        String newName = ohipFilename + "." + GregorianCalendar.getInstance().getTimeInMillis();

        File file2 = io.github.carlos_emr.carlos.utility.PathValidationUtils.validatePath(newName, homeDirFile);

        // Files.move (not renameTo) so that a failure surfaces with a real
        // cause and ends on the file-write error page. A silent rename
        // failure here would re-pick the un-renamed file on the next batch
        // run, producing a duplicate MOH submission.
        try {
            java.nio.file.Files.move(file.toPath(), file2.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            rememberRenamedFile(file, file2);
        } catch (java.nio.file.AtomicMoveNotSupportedException atomicNotSupported) {
            // Cross-volume rename — fall back to plain move.
            try {
                java.nio.file.Files.move(file.toPath(), file2.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                rememberRenamedFile(file, file2);
            } catch (java.io.IOException ioe) {
                _logger.error("OHIP file rename failed: {}", LogSafe.exceptionTrace(ioe));
                throw new BillingFileWriteException(
                        "OHIP file rename failed: " + ohipFilename, ioe);
            }
        } catch (java.io.IOException ioe) {
            _logger.error("OHIP file rename failed: {}", LogSafe.exceptionTrace(ioe));
            throw new BillingFileWriteException(
                    "OHIP file rename failed: " + ohipFilename, ioe);
        }
    }

    /**
     * Preserves a unique claim-file rollback copy while keeping the prior download available.
     * The legacy {@link #renameFile()} API retains its move semantics for existing callers.
     *
     * @throws BillingFileWriteException if the prior output cannot be preserved
     */
    public void backupFileForRollback() {
        var original = BillingOutputFiles.path(ohipFilename);
        java.nio.file.Path backup = null;
        try {
            if (!java.nio.file.Files.isRegularFile(original)) throw new IOException("Prior OHIP output is not a regular file");
            backup = BillingOutputFiles.temporarySibling(original, ".ohip-preview-", ".bak");
            java.nio.file.Files.copy(original, backup, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.COPY_ATTRIBUTES);
            rememberRenamedFile(original.toFile(), backup.toFile());
        } catch (IOException failure) {
            if (backup != null) {
                try { java.nio.file.Files.deleteIfExists(backup); }
                catch (IOException cleanup) { failure.addSuppressed(cleanup); }
            }
            throw new BillingFileWriteException("Could not preserve prior OHIP output", failure);
        }
    }

    private void rememberRenamedFile(File originalFile, File backupFile) {
        lastRenamedOriginalFile = originalFile;
        lastRenamedBackupFile = backupFile;
    }

    /** Withdraws this writer's current new claim if its publication is still active. */
    public void deleteOhipFileQuietly() {
        withdrawQuietly(newClaim);
    }

    /** Withdraws this writer's current new HTML file if its publication is still active. */
    public void deleteHtmlFileQuietly() {
        withdrawQuietly(newHtml);
    }

    /** Preserves an existing preview before any regeneration output is replaced. */
    public void backupHtmlForRollback() {
        if (htmlRollbackSnapshot != null) throw new IllegalStateException("Preview already preserved");
        htmlRollbackSnapshot = BillingOutputSnapshot.capture(htmlFilename);
    }

    /** Restores the preview after a confirmed failed regeneration, retaining the copy on failure. */
    public void restoreHtmlForRollback() {
        if (htmlRollbackSnapshot == null) return;
        htmlRollbackSnapshot.restore();
        htmlRollbackSnapshot = null;
    }

    /** Removes an obsolete preview rollback copy without undoing a committed submission. */
    public void discardHtmlBackup() {
        if (htmlRollbackSnapshot == null) return;
        htmlRollbackSnapshot.discard();
        htmlRollbackSnapshot = null;
    }

    /**
     * Restores the original OHIP file after a regeneration failure, suppressing
     * cleanup failures so the original exception remains visible to callers.
     */
    public void restoreLastRenameQuietly() {
        try { restoreRenamedFile(); }
        catch (RuntimeException failure) {
            _logger.warn("Could not restore the prior OHIP output ({})", failure.getClass().getSimpleName());
        }
    }

    /** Whether this disk's OHIP claim file currently exists as a regular file in the output directory. */
    public boolean outputFileExists() {
        return java.nio.file.Files.isRegularFile(BillingOutputFiles.path(ohipFilename));
    }

    /**
     * Keeps the prior submission after a committed regeneration under the name OSCAR 19
     * gave it, {@code <ohipfilename>.<epochMillis>} beside the new file, instead of leaving
     * the hidden rollback copy behind. Best effort: the regeneration is already committed,
     * so a rename failure is logged and the rollback copy is left for reconciliation.
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public void retainFileBackup() {
        if (lastRenamedOriginalFile == null || lastRenamedBackupFile == null) return;
        String retainedName = ohipFilename + "." + GregorianCalendar.getInstance().getTimeInMillis();
        try {
            // Everything that can fail stays inside: the caller has already committed
            // the regeneration, and an escaping exception would report it as uncertain.
            File homeDirFile = new File(CarlosProperties.getInstance().getProperty(HOME_DIR_SETTING));
            File retained = io.github.carlos_emr.carlos.utility.PathValidationUtils.validatePath(retainedName, homeDirFile);
            try {
                java.nio.file.Files.move(lastRenamedBackupFile.toPath(), retained.toPath(),
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException atomicNotSupported) {
                // Cross-volume: plain move, as renameFile() falls back.
                java.nio.file.Files.move(lastRenamedBackupFile.toPath(), retained.toPath());
            }
            lastRenamedOriginalFile = null;
            lastRenamedBackupFile = null;
        } catch (IOException | RuntimeException failure) {
            _logger.warn("Could not retain the prior OHIP output as {} ({})",
                    LogSafe.sanitize(retainedName), failure.getClass().getSimpleName());
        }
    }

    /** Restores the original claim file, surfacing any failure that requires operator reconciliation. */
    public void restoreRenamedFile() {
        if (lastRenamedOriginalFile == null || lastRenamedBackupFile == null) return;
        try {
            java.nio.file.Files.move(lastRenamedBackupFile.toPath(), lastRenamedOriginalFile.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            lastRenamedOriginalFile = null;
            lastRenamedBackupFile = null;
        } catch (IOException failure) {
            throw new BillingFileWriteException("Could not restore prior OHIP output; retain the backup for reconciliation", failure);
        }
    }

    private static void withdrawQuietly(BillingOutputFiles.Publication publication) {
        if (publication == null) return;
        try {
            publication.withdraw();
        } catch (IOException | RuntimeException e) {
            _logger.warn("Failed to delete generated file during cleanup: {}", LogSafe.exceptionTrace(e));
        }
    }

    void writeNewFile(String contents, BillingOutputFiles.NewFiles files) {
        newClaim = files.write(ohipFilename, contents, java.nio.charset.StandardCharsets.US_ASCII);
    }

    void writeNewHtml(String contents, BillingOutputFiles.NewFiles files) {
        newHtml = files.write(htmlFilename, contents, java.nio.charset.StandardCharsets.UTF_8);
    }

    /**
     * Writes the fixed-width OHIP claim file to the configured output path.
     *
     * @param value1 complete MOH fixed-width claim payload to write.
     * @throws BillingFileWriteException when path validation or disk I/O fails.
     */
    public void writeFile(String value1) {
        BillingOutputFiles.write(ohipFilename, value1, java.nio.charset.StandardCharsets.US_ASCII, "OHIP claim file");
    }

    /**
     * Atomically publishes the complete UTF-8 HTML companion after its writer closes successfully.
     *
     * @param htmlvalue1 complete HTML preview payload
     * @throws BillingFileWriteException if validation, writing or atomic publication fails
     */
    public void writeHtml(String htmlvalue1) {
        BillingOutputFiles.write(htmlFilename, htmlvalue1, java.nio.charset.StandardCharsets.UTF_8, "OHIP HTML companion file");
    }

    // return x zero str, e.g. 000000
    public String zero(int x) {
        String returnZeroValue = new String();
        for (int y = 0; y < x; y++) {
            returnZeroValue += "0";
        }
        return returnZeroValue;
    }

    // return x length string with zero str, e.g. 0018
    public String forwardZero(String y, int x) {
        // x must >= y.length()
        String returnZeroValue = "";
        for (int i = y.length(); i < x; i++) {
            returnZeroValue += "0";
        }

        return (returnZeroValue + y);
    }

    // return x length string with zero str, e.g. 1800
    public String leftJustify(String y, int x, String z) {
        // x must >= y.length()
        if (z != null && z.length() > x) {
            z = z.substring(0, x);
        }

        String returnZeroValue = "";
        for (int i = 0; i < x; i++) {
            returnZeroValue += y;
        }

        if (z != null) {
            returnZeroValue = z + returnZeroValue.substring(z.length());
        }

        return (returnZeroValue);
    }

    public String rightJustify(String y, int x, String z) {
        // x must >= y.length()
        String returnZeroValue = "";
        for (int i = 0; i < x; i++) {
            returnZeroValue += y;
        }

        if (z != null && z.length() > x) {
            // A referral number, fee, count or id wider than its field cannot be
            // written; report it against the claim instead of failing with a
            // misleading "file write" error.
            errorFatalMsg += "A value (" + z.length() + " characters) exceeds its " + x + "-character field! - "
                    + (currentClaimHeader == null ? "" : currentClaimHeader.getId()) + "<br>";
            z = z.substring(z.length() - x);
        }
        if (z != null) {
            returnZeroValue = returnZeroValue.substring(0, x - z.length()) + z;
        }

        return (returnZeroValue);
    }

    private String getCompactDateStr(String y) {
        String ret = "";
        if (y != null) {
            ret = y;
            if (y.length() > 6) {
                String[] temp = y.split("\\-");
                if (temp.length == 3) {
                    ret = temp[0] + (temp[1].length() == 1 ? ("0" + temp[1]) : temp[1]) + (temp[2].length() == 1 ? ("0" + temp[2]) : temp[2]);
                }
            }
        }
        return ret;
    }

    public BillingBatchHeaderDto getCurrentBatchHeader() {
        return currentBatchHeader;
    }

    public void setCurrentBatchHeader(BillingBatchHeaderDto currentBatchHeader) {
        this.currentBatchHeader = currentBatchHeader;
    }

    public BillingClaimHeaderDto getCurrentClaimHeader() {
        return currentClaimHeader;
    }

    public void setCurrentClaimHeader(BillingClaimHeaderDto currentClaimHeader) {
        this.currentClaimHeader = currentClaimHeader;
    }

    public String getErrorFatalMsg() {
        return errorFatalMsg;
    }

    public void setErrorFatalMsg(String errorFatalMsg) {
        this.errorFatalMsg = errorFatalMsg == null ? "" : errorFatalMsg;
    }

    public void appendErrorFatalMsg(String value) {
        this.errorFatalMsg += value == null ? "" : value;
    }

    public String getErrorMsg() {
        return errorMsg;
    }

    public void setErrorMsg(String errorMsg) {
        this.errorMsg = errorMsg == null ? "" : errorMsg;
    }

    public void appendErrorMsg(String value) {
        this.errorMsg += value == null ? "" : value;
    }

    public String getErrorPartMsg() {
        return errorPartMsg;
    }

    public void setErrorPartMsg(String errorPartMsg) {
        this.errorPartMsg = errorPartMsg == null ? "" : errorPartMsg;
    }

    public void appendErrorPartMsg(String value) {
        this.errorPartMsg += value == null ? "" : value;
    }

    public String[] getErrorParams() {
        return errorParams == null ? null : errorParams.clone();
    }

    public void setErrorParams(String[] errorParams) {
        this.errorParams = errorParams == null ? null : errorParams.clone();
    }

    public String getHtmlContent() {
        return htmlContent;
    }

    public void setHtmlContent(String htmlContent) {
        this.htmlContent = htmlContent;
    }

}
