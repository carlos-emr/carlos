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


package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanSequenceDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.WCBTeleplanSubmission;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportErrors;
import io.github.carlos_emr.carlos.providers.data.ProviderData;

/**
 * @author jay
 */
public class TeleplanFileWriter {


    private static Logger log = MiscUtils.getLogger();
    private static final int MAX_RECORDS = 9_000;
    private boolean moreInvoices;


    StringBuilder mspFileStr = null;
    StringBuilder mspHtmlStr = null;
    int sequenceNum = 0;
    ArrayList<String> billingToBeMarkedAsBilled = null;
    ArrayList billingmasterToBeMarkedAsBilled = null;
    private BigDecimal bigTotal = null;
    ArrayList logList = null;
    int totalClaims = 0;

    private BillingmasterDAO billingmasterDAO = null;
    private DemographicManager demographicManager = null;
    private final BillingDao billingDao;
    private final BillingNoteDao billingNoteDao;
    private final PropertyDao propertyDao;

    public CheckBillingData checkData;

    /**
     * Creates a new instance of TeleplanFileWriter backed by the supplied collaborators.
     *
     * @param billingmasterDAO BillingmasterDAO used to read and lock claims
     * @param demographicManager DemographicManager used to read patient records for WCB claims
     * @param billingDao BillingDao used to query eligible invoices for previews
     * @param billingNoteDao BillingNoteDao used to read or lock N01 correspondence notes
     * @param billingServiceDao BillingServiceDao used to validate P40 service locations
     * @param propertyDao PropertyDao used to read the last Teleplan sequence number
     */
    public TeleplanFileWriter(BillingmasterDAO billingmasterDAO, DemographicManager demographicManager,
            BillingDao billingDao, BillingNoteDao billingNoteDao, BillingServiceDao billingServiceDao,
            PropertyDao propertyDao) {
        this.billingmasterDAO = billingmasterDAO;
        this.demographicManager = demographicManager;
        this.billingDao = billingDao;
        this.billingNoteDao = billingNoteDao;
        this.propertyDao = propertyDao;
        this.checkData = new CheckBillingData(billingServiceDao);
        mspFileStr = new StringBuilder();
        mspHtmlStr = new StringBuilder();
        sequenceNum = getLastSequenceNumber();
        billingToBeMarkedAsBilled = new ArrayList<String>();
        billingmasterToBeMarkedAsBilled = new ArrayList();
        bigTotal = new BigDecimal(0).setScale(2, BigDecimal.ROUND_HALF_UP);
        logList = new ArrayList();
    }

    /** True when the next complete invoice was left open for a later batch. */
    public boolean hasMoreInvoices() {
        return moreInvoices;
    }

    // The log already includes VS1. Never consume a sequence or mark a partial invoice.
    private boolean deferInvoice(int recordCount) {
        if (logList.size() + recordCount <= MAX_RECORDS) return false;
        if (logList.size() == 1) throw new IllegalArgumentException(TeleplanExportErrors.INVOICE_LIMIT);
        moreInvoices = true;
        return true;
    }

    private void addToTotal(BigDecimal bd) {
        bigTotal = bigTotal.add(bd);
    }

    private void addToMarkBillingmasterList(String billingmasterNo) {
        billingmasterToBeMarkedAsBilled.add(billingmasterNo);
    }

    private void addToMarkBillingList(String billingNo) {
        billingToBeMarkedAsBilled.add(billingNo);
    }
    /*
    private void increaseClaims(){
        totalClaims++;
    }*/

    private void increaseClaims(int numClaims) {
        totalClaims += numClaims;
    }

    private int getLastSequenceNumber() {
        TeleplanSequenceDAO seqDAO = new TeleplanSequenceDAO(propertyDao);
        return seqDAO.getLastSequenceNumber();
    }

    private int getCurrentSequenceNumber() {
        return sequenceNum;
    }

    private String getNextSequenceNumber() {
        sequenceNum = sequenceAfter(1);
        return Integer.toString(sequenceNum);
    }

    /** Sequence 9,999,999 rolls over to 1, including within a multi-record service. */
    private int sequenceAfter(int offset) {
        return (sequenceNum + offset - 1) % 9_999_999 + 1;
    }

    /** Validate a whole service and its notes before consuming their numbers. */
    private String upcomingSequence(int offset) {
        return Integer.toString(sequenceAfter(offset));
    }

    private void appendToFile(String str) {
        mspFileStr.append(str);
    }

    private void appendToHTML(String str) {
        mspHtmlStr.append(str);
    }

    /** Generation requires the publisher's transaction. Preview reads never lock source rows. */
    public TeleplanSubmission getSubmission(LoggedInInfo loggedInInfo, boolean testRun, ProviderData[] providers, String dataCenterId) {
        return buildSubmission(loggedInInfo, testRun, providers, dataCenterId, null, null);
    }

    /** Billing-date filters are only available on a preview. Generation always takes all eligible invoices. */
    public TeleplanSubmission preview(LoggedInInfo login, ProviderData[] providers, String centre,
                                      LocalDate from, LocalDate through) {
        return buildSubmission(login, true, providers, centre, from, through);
    }

    private TeleplanSubmission buildSubmission(LoggedInInfo loggedInInfo, boolean testRun, ProviderData[] providers,
                                               String dataCenterId, LocalDate from, LocalDate through) {
        log.debug("Start getSubmission");

        String logNo = getNextSequenceNumber();
        log.debug("LogNo :" + logNo);
        String headerLine = TeleplanClaimFields.wireRecord("VS1" + dataCenterId + Misc.forwardZero(logNo, 7)
                + "V6242" + "OSCAR_MCMASTER           " + "V1.1      " + "20030930"
                + "OSCAR MCMASTER                          " + "(905) 575-1300 " + Misc.space(25) + Misc.space(57), 200) + "\r";
        String errorMsg = checkData.checkVS1("VS1", dataCenterId, Misc.forwardZero(logNo, 7), "V6242", "OSCAR_MCMASTER           ", "V1.1      ", "20030930", "OSCAR MCMASTER                          ", "(905) 575-1300 ", Misc.space(25), Misc.space(57));
        setLog(logNo, headerLine);

        appendToHTML(HtmlTeleplanHelper.htmlHeaderGen(errorMsg));
        appendToFile(headerLine);
        errorMsg = "";


        List<String> providerBillingNumbers = new ArrayList();
        for (int p = 0; p < providers.length; p++) {
            if (!providerBillingNumbers.contains(providers[p].getOhip_no())) {
                providerBillingNumbers.add(providers[p].getOhip_no());
            }
        }

        // The claim file carries only the claim lines' practitioners; the HTML report also names each
        // provider section that contributed a claim. BillActivity records the two sets per file.
        Set<String> mspPractitioners = new LinkedHashSet<>();
        Set<String> htmlPractitioners = new LinkedHashSet<>();
        for (String providerBillingNumber : providerBillingNumbers) {
            appendToHTML(HtmlTeleplanHelper.htmlNewProviderSection(providerBillingNumber, new Date()));
            log.debug("For Provider  :" + providerBillingNumber);
            List<Billing> invoices = testRun
                    ? billingDao.findByProviderStatusForTeleplanFileWriter(providerBillingNumber)
                    : billingmasterDAO.lockTeleplanInvoices(providerBillingNumber, MAX_RECORDS);
            int providerClaimsCount = 0;
            BigDecimal providerTotals = new BigDecimal(0).setScale(2, BigDecimal.ROUND_HALF_UP);
            for (Billing invoice : invoices) {
                if (!inPeriod(invoice.getBillingDate(), from, through)) continue;
                String billType = invoice.getBillingtype();
                String billing_no = invoice.getId().toString();
                String demoName = invoice.getDemographicName();
                Claims c = null;
                try {
                    if (billType.equals("MSP") || billType.equals("ICBC")) {
                        log.debug("Billing # :" + billing_no + " Data Center :" + dataCenterId + " ICBC / MSP BILL");
                        c = createMSPICBCLines(billing_no, dataCenterId, demoName, mspPractitioners, testRun);
                    } else if (billType.equals("WCB")) {
                        log.debug("Billing # :" + billing_no + " Data Center :" + dataCenterId + " WCB BILL");
                        c = createWCB2(loggedInInfo, billing_no, demoName, mspPractitioners, testRun);
                    }
                } catch (IllegalArgumentException invalid) {
                    // One claim stops the whole batch, so the operator has to know which invoice to correct.
                    throw new TeleplanExportErrors.InvoiceFailure(billing_no, invalid);
                }

                if (moreInvoices) {
                    if (providerBillingNumbers.size() > 1) throw new IllegalArgumentException(TeleplanExportErrors.BATCH_LIMIT);
                    break;
                }
                if (c == null || c.getNumClaims() == 0) {
                    continue;
                }
                htmlPractitioners.add(StringUtils.trimToNull(providerBillingNumber));

                providerClaimsCount += c.getNumClaims();
                providerTotals = providerTotals.add(c.getClaimTotal());

                log.debug("line Claims :" + c.getNumClaims());
                log.debug("To Claims to this point :" + providerClaimsCount);
                log.debug("Claim Total :" + c.getClaimTotal());
                log.debug("Provider Total  :" + providerTotals);

                addToMarkBillingList(billing_no);
                log.debug("End loop, added billing no " + billing_no + " to list");
            }
            //Add to Providers Totals to the  submission
            addToTotal(providerTotals);
            increaseClaims(providerClaimsCount);
            appendToHTML(HtmlTeleplanHelper.htmlFooter(providerBillingNumber, providerClaimsCount, providerTotals));
        }
        htmlPractitioners.addAll(mspPractitioners);
        appendToHTML(HtmlTeleplanHelper.htmlFooter("", totalClaims, bigTotal));
        appendToHTML(HtmlTeleplanHelper.htmlBottom());

        TeleplanSubmission submission = new TeleplanSubmission(mspFileStr.toString(),
                mspHtmlStr.toString(),
                getCurrentSequenceNumber(),
                billingToBeMarkedAsBilled,
                billingmasterToBeMarkedAsBilled,
                bigTotal,
                logList,
                totalClaims,
                mspPractitioners,
                htmlPractitioners);
        return submission;
    }

    private List<Billingmaster> openClaimLines(String billingNo, boolean preview) {
        if (!preview) return billingmasterDAO.lockTeleplanClaims(Integer.parseInt(billingNo), MAX_RECORDS);
        return billingmasterDAO.getBillingMasterByBillingNo(billingNo).stream()
                .filter(line -> "O".equals(line.getBillingstatus()) || "W".equals(line.getBillingstatus()))
                .sorted(java.util.Comparator.comparing(Billingmaster::getBillingmasterNo))
                .toList();
    }

    /**
     * The text of the simulation's row for a claim that cannot be written. That row stands under the claim before it,
     * where the errors of that claim stand too, so it names its own claim and patient. The patient's name is added
     * here because the messages of {@link TeleplanExportErrors} also go to the log.
     */
    private static String omittedClaim(String invoiceNo, Billingmaster claim, String patient,
                                       IllegalArgumentException invalid) {
        String localId = Misc.forwardZero(String.valueOf(claim.getBillingmasterNo()), 7);
        return TeleplanExportErrors.forInvoice(invoiceNo, "Local ID " + localId + " — "
                + StringUtils.defaultIfBlank(patient, "patient name missing") + " — not in the file: "
                + TeleplanExportErrors.describe(invalid).message());
    }

    private Claims createWCB2(LoggedInInfo loggedInInfo, String billing_no, String demoName,
                              Set<String> contributingPractitioners, boolean preview) {
        List<Billingmaster> openLines = openClaimLines(billing_no, preview);
        if (openLines.isEmpty()) {
            return new Claims();
        }
        Billingmaster bm = openLines.getFirst();
        WCB wcbForm;
        WCBTeleplanSubmission wcbSub;
        List<String> records;
        BigDecimal amount;
        try {
            if (openLines.size() != 1) {
                throw new IllegalArgumentException("A WCB invoice must have one open form and one eligible claim");
            }
            // An explicit claim link takes precedence. Never substitute an invoice form for a broken link.
            Integer formId = bm.getWcbId();
            if (preview) {
                wcbForm = formId == null || formId == 0
                        ? billingmasterDAO.findSingleOpenWcbForm(bm.getBillingNo())
                        : billingmasterDAO.getWCBForm(formId.toString());
            } else {
                wcbForm = billingmasterDAO.lockTeleplanForm(bm.getBillingNo(), formId);
            }
            if (wcbForm == null || !("O".equals(wcbForm.getStatus()) || "W".equals(wcbForm.getStatus()))
                    || (wcbForm.getBilling_no() != 0 && wcbForm.getBilling_no() != bm.getBillingNo())) {
                throw new IllegalArgumentException("A WCB invoice must have one open form and one eligible claim");
            }
            if (!TeleplanClaimFields.isForServiceCode(wcbForm, bm)) {
                throw new IllegalArgumentException("WCB form and claim fee codes do not match");
            }
            if (wcbForm.getDemographic_no() != bm.getDemographicNo()) {
                throw new IllegalArgumentException("WCB form and claim belong to different patients");
            }
            // Validate before consuming a sequence or appending any of the WSBC notes.
            TeleplanClaimFields.officeFolio(bm.getBillingmasterNo());
            TeleplanClaimFields.roundedClaimUnits(bm.getBillingUnit());
            amount = TeleplanClaimFields.claimAmount(bm.getBillAmount());
            boolean includeNotes = WCBTeleplanSubmission.isFormNeeded(bm);
            if (!preview && deferInvoice(includeNotes ? 8 : 1)) return new Claims();
            // A legacy form can lack fields used by notes 1, 2 and 4. An explicit empty
            // problem still selects the existing "Intentionally left blank" note.
            if (includeNotes && (StringUtils.isBlank(wcbForm.getW_reporttype()) || wcbForm.getW_problem() == null
                    || StringUtils.isBlank(wcbForm.getW_clinicinfo()))) {
                throw new IllegalArgumentException(TeleplanExportErrors.INCOMPLETE_WCB_REPORT);
            }
            // Clinical information is MEDIUMTEXT in upgraded installations. Each of the two
            // fixed-width notes consumes at most 400 characters of the text as it is sent.
            if (includeNotes && WCBTeleplanSubmission.noteText(wcbForm.getW_clinicinfo()).length() > 800) {
                throw new IllegalArgumentException(TeleplanExportErrors.WCB_CLINICAL_LIMIT);
            }
            var worker = demographicManager.getDemographic(loggedInInfo, String.valueOf(bm.getDemographicNo()));
            wcbSub = new WCBTeleplanSubmission(worker, TeleplanClaimFields.workSafeRegistration(worker, bm, wcbForm));
            records = includeNotes
                    ? List.of(wcbSub.Line1(upcomingSequence(1), bm, wcbForm),
                            wcbSub.Line2(upcomingSequence(2), bm, wcbForm),
                            wcbSub.Line3(upcomingSequence(3), bm, wcbForm),
                            wcbSub.Line4(upcomingSequence(4), bm, wcbForm),
                            wcbSub.Line5(upcomingSequence(5), bm, wcbForm),
                            wcbSub.Line6(upcomingSequence(6), bm, wcbForm),
                            wcbSub.Line7(upcomingSequence(7), bm, wcbForm),
                            wcbSub.Line8(upcomingSequence(8), bm, wcbForm))
                    : List.of(wcbSub.Line9(upcomingSequence(1), bm, wcbForm));
        } catch (IllegalArgumentException invalid) {
            if (!preview) throw invalid;
            appendToHTML(HtmlTeleplanHelper.wcbCorrectionErrorRow(String.valueOf(bm.getBillingmasterNo()),
                    omittedClaim(billing_no, bm, demoName, invalid)));
            return new Claims();
        }

        appendToHTML(wcbSub.getHtmlLine(wcbForm, bm));
        appendToHTML(wcbSub.validate(wcbForm, bm));

        Claims claims = new Claims();
        claims.increaseClaims();
        contributingPractitioners.add(StringUtils.trimToNull(bm.getPractitionerNo()));

        claims.addToTotal(amount);
        for (String record : records) {
            appendToFile("\n" + record + "\r");
            setLog(getNextSequenceNumber(), record, bm.getBillingmasterNo());
        }
        addToMarkBillingmasterList("" + bm.getBillingmasterNo());
        return claims;
    }



    private Claims createMSPICBCLines(String billing_no, String dataCenterId, String demoName,
                                     Set<String> contributingPractitioners, boolean preview) {
        log.debug("createMSPICBCLines Start");

        Claims claims = new Claims();
        var lines = openClaimLines(billing_no, preview);
        if (!preview && deferInvoice(lines.stream().mapToInt(line -> line.hasNoteRecord() ? 2 : 1).sum())) {
            return claims;
        }
        for (Billingmaster bm : lines) {
            bm.setDatacenter(dataCenterId);

            String dataLine;
            String noteLine;
            try {
                dataLine = getClaimDetailRecord(bm, upcomingSequence(1));
                noteLine = bm.hasNoteRecord() ? getNoteRecord(bm, upcomingSequence(2), preview) : null;
            } catch (IllegalArgumentException invalid) {
                // Committing a partial invoice would also mark the parent of the omitted line billed.
                if (!preview) {
                    throw invalid;
                }
                appendToHTML(checkData.printErrorMsg(String.valueOf(bm.getBillingmasterNo()),
                        omittedClaim(billing_no, bm, demoName, invalid)));
                continue;
            }

            claims.increaseClaims();
            contributingPractitioners.add(StringUtils.trimToNull(bm.getPractitionerNo()));
            appendToFile("\n" + dataLine + "\r");
            setLog(getNextSequenceNumber(), dataLine, bm.getBillingmasterNo());

            if (noteLine != null) {
                appendToFile("\n" + noteLine + "\r");
                setLog(getNextSequenceNumber(), noteLine, bm.getBillingmasterNo());
            }
            claims.addToTotal(bm.getBillingAmountBigDecimal());
            //?this null is supposed to be the demographic name
            appendToHTML(HtmlTeleplanHelper.htmlLine("" + bm.getBillingmasterNo(), billing_no, demoName, TeleplanClaimFields.reportHealthNumber(bm), bm.getServiceDate(), bm.getBillingCode(), bm.getBillAmount(), bm.getDxCode1(), bm.getDxCode2(), bm.getDxCode3()));
            appendToHTML(checkData.checkC02("" + bm.getBillingmasterNo(), bm));

            addToMarkBillingmasterList("" + bm.getBillingmasterNo());
        }
        log.debug("createMSPICBCLines End");
        return claims;
    }

    private String getNoteRecord(Billingmaster bm, String seqNo, boolean preview) {
        var note = preview ? billingNoteDao.findSingleNote(bm.getBillingmasterNo(), 1)
                : billingNoteDao.lockSingleNote(bm.getBillingmasterNo(), 1);
        return MSPBillingNote.getN01(bm.getDatacenter(), seqNo, bm.getPayeeNo(), bm.getPractitionerNo(),
                "A", note == null ? "" : note.getNote());
    }

    private void setLog(String logNo, String value) {
        logList.add(new TeleplanLog(logNo, value));
    }

    private void setLog(String logNo, String value, int billingmaster) {
        logList.add(new TeleplanLog(logNo, value, "" + billingmaster));
    }

    static boolean inPeriod(Date date, LocalDate from, LocalDate through) {
        if (from == null && through == null) return true;
        if (date == null) return false;
        // Billing.billingDate is a SQL DATE, including on installations using a non-UTC time zone.
        LocalDate day = new java.sql.Date(date.getTime()).toLocalDate();
        return (from == null || !day.isBefore(from)) && (through == null || !day.isAfter(through));
    }

    public static String roundUp(String str) {
        return TeleplanClaimFields.roundedClaimUnits(str);
    }

    public String getClaimDetailRecord(Billingmaster bm, String logNo) {
        String icbcClaimNo = StringUtils.defaultIfBlank(bm.getIcbcClaimNo(), "00000000");
        if (!CheckBillingData.checkIcbcClaimNumber(icbcClaimNo).isEmpty()) {
            throw new IllegalArgumentException(TeleplanExportErrors.INVALID_ICBC_NUMBER);
        }
        StringBuilder dLine = new StringBuilder();
        dLine.append(Misc.forwardSpace(bm.getClaimcode(), 3));                       //p00   3
        dLine.append(Misc.forwardSpace(bm.getDatacenter(), 5));                      //p02   5
        dLine.append(Misc.forwardZero(logNo, 7));                                    //p04   7
        dLine.append(Misc.forwardSpace(bm.getPayeeNo(), 5));                         //p06   5
        dLine.append(Misc.forwardSpace(bm.getPractitionerNo(), 5));                  //p08   5
        dLine.append(TeleplanClaimFields.patientFields(bm));                                 // P14–P18
        dLine.append(Misc.forwardZero(TeleplanClaimFields.roundedClaimUnits(bm.getBillingUnit()), 3)); //p20   3
        dLine.append(Misc.forwardZero(bm.getClarificationCode(), 2));               //p22   2
        dLine.append(Misc.forwardSpace(bm.getAnatomicalArea(), 2));                 //p23   2
        dLine.append(Misc.forwardSpace(bm.getAfterHour(), 1));                       //p24   1
        dLine.append(Misc.forwardZero(bm.getNewProgram(), 2));                       //p25   2
        dLine.append(Misc.forwardZero(bm.getBillingCode(), 5));                      //p26   5
        dLine.append(TeleplanClaimFields.wireClaimAmount(bm.getBillAmount()));    //p27   7
        dLine.append(Misc.forwardZero(bm.getPaymentMode(), 1));                     //p28   1
        dLine.append(Misc.forwardSpace(bm.getServiceDate(), 8));                    //p30   8
        dLine.append(Misc.forwardZero(bm.getServiceToDay(), 2));                     //p32   2
        dLine.append(Misc.forwardSpace(bm.getSubmissionCode(), 1));                 //p34   1
        dLine.append(Misc.space(1));                                                //p35   1
        dLine.append(Misc.backwardSpace(bm.getDxCode1(), 5));                       //p36   5
        dLine.append(Misc.backwardSpace(bm.getDxCode2(), 5));                       //p37   5
        dLine.append(Misc.backwardSpace(bm.getDxCode3(), 5));                       //p38   5
        dLine.append(Misc.space(15));                                               //p39  15
        dLine.append(Misc.forwardSpace(bm.getServiceLocation(), 1));                //p40   1
        dLine.append(TeleplanClaimFields.referralFields(bm.getReferralFlag1(), bm.getReferralNo1())); // P41–P42
        dLine.append(TeleplanClaimFields.referralFields(bm.getReferralFlag2(), bm.getReferralNo2())); // P44–P46
        dLine.append(Misc.forwardZero(bm.getTimeCall(), 4));                         //p47   4
        dLine.append(Misc.forwardZero(bm.getServiceStartTime(), 4));                 //p48   4
        dLine.append(Misc.forwardZero(bm.getServiceEndTime(), 4));                   //p50   4
        dLine.append(Misc.forwardZero(bm.getBirthDate(), 8));                        //p52   8
        dLine.append(TeleplanClaimFields.officeFolio(bm.getBillingmasterNo()));              //p54   7
        dLine.append(Misc.forwardSpace(bm.getCorrespondenceCode(), 1));             //p56   1
        dLine.append(TeleplanClaimFields.shortComment(bm));        //p58  20
        dLine.append(Misc.forwardSpace(bm.getMvaClaimCode(), 1));                    //p60   1
        dLine.append(Misc.forwardZero(icbcClaimNo, 8));                             //p62   8
        dLine.append(Misc.forwardZero(bm.getOriginalClaim(), 20));                 //p64  20
        dLine.append(Misc.forwardZero(bm.getFacilityNo(), 5));                      //p70   5
        dLine.append(Misc.forwardZero(bm.getFacilitySubNo(), 5));                   //p72   5
        dLine.append(Misc.space(58));                                               //p80  58
        dLine.append(TeleplanClaimFields.otherInsurerFields(bm));
        return TeleplanClaimFields.wireRecord(dLine.toString(), 424);
    }

    public void setBillingmasterDAO(BillingmasterDAO masDAO) {
        this.billingmasterDAO = masDAO;
    }


    public void setDemographicManager(DemographicManager demographicManager) {
        this.demographicManager = demographicManager;
    }


    class Claims {
        BigDecimal claimTotal = null;
        int numClaims = 0;

        public Claims() {
            claimTotal = new BigDecimal(0).setScale(2, BigDecimal.ROUND_HALF_UP);
        }

        public void addToTotal(BigDecimal bd) {
            claimTotal = claimTotal.add(bd);
        }

        public void increaseClaims() {
            numClaims++;
        }

        public int getNumClaims() {
            return numClaims;
        }

        public BigDecimal getClaimTotal() {
            return claimTotal;
        }

    }

}
