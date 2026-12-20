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

import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.*;
import io.github.carlos_emr.carlos.billing.CA.BC.model.*;
import io.github.carlos_emr.carlos.entities.S21;
import io.github.carlos_emr.carlos.util.*;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.MSPBill;
import io.github.carlos_emr.carlos.entities.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillRecipient;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO.MissingBcPaymentProviderException;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingRows.*;

import java.beans.BeanInfo;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class MSPReconcile {
    private static Logger log = MiscUtils.getLogger();
    private BillRecipientsDao billRecipientDao = SpringUtils.getBean(BillRecipientsDao.class);

    private BillingDao billingDao = SpringUtils.getBean(BillingDao.class);
    private BillingmasterDAO billingmasterDao = SpringUtils.getBean(BillingmasterDAO.class);

    //Accounting Report Types
    public static final String REP_INVOICE = BcBillingConstants.REP_INVOICE;
    public static final String REP_PAYREF = BcBillingConstants.REP_PAYREF;
    public static final String REP_PAYREF_SUM = BcBillingConstants.REP_PAYREF_SUM;
    //	public static final String REP_PAYREF_GST = "REP_PAYREF_GST";
//	public static final String REP_PAYREF_SUM_GST = "REP_PAYREF_SUM_GST";
//	public static final String REP_GST_SUM = "REP_GST_SUM";
//	public static final String REP_GST_SUM_SPLIT = "REP_GST_SUM_SPLIT";
    public static final String REP_ACCOUNT_REC = BcBillingConstants.REP_ACCOUNT_REC;
    public static final String REP_REJ = BcBillingConstants.REP_REJ;
    public static final String REP_WO = BcBillingConstants.REP_WO;
    public static final String REP_MSPREM = BcBillingConstants.REP_MSPREM;
    public static final String REP_MSPREM_NEW = BcBillingConstants.REP_MSPREM_NEW;
    public static final String REP_MSPREMSUM = BcBillingConstants.REP_MSPREMSUM;
    public static final String REP_MSPREMSUM_PRACTSUM = BcBillingConstants.REP_MSPREMSUM_PRACTSUM;
    public static final String REP_MSPREMSUM_S23 = BcBillingConstants.REP_MSPREMSUM_S23;

    //MSP Bill Status Types
    public static final String REJECTED = BcBillingConstants.REJECTED;
    public static final String NOTSUBMITTED = BcBillingConstants.NOTSUBMITTED;
    public static final String SUBMITTED = BcBillingConstants.SUBMITTED;
    public static final String SETTLED = BcBillingConstants.SETTLED;
    public static final String DELETED = BcBillingConstants.DELETED;
    public static final String HELD = BcBillingConstants.HELD;
    public static final String DATACENTERCHANGED = BcBillingConstants.DATACENTERCHANGED;
    public static final String PAIDWITHEXP = BcBillingConstants.PAIDWITHEXP;
    public static final String REFUSED = BcBillingConstants.REFUSED;
    public static final String BADDEBT = BcBillingConstants.BADDEBT;
    public static final String WCB = BcBillingConstants.WCB;
    public static final String CAPITATED = BcBillingConstants.CAPITATED;
    public static final String DONOTBILL = BcBillingConstants.DONOTBILL;
    public static final String BILLPATIENT = BcBillingConstants.BILLPATIENT;
    public static final String COLLECTION = BcBillingConstants.COLLECTION;
    public static final String PAIDPRIVATE = BcBillingConstants.PAIDPRIVATE;

    private static Properties negValues = new Properties();
    public static final String BILLTYPE_PRI = BcBillingConstants.BILLTYPE_PRI;
    public static final String BILLTYPE_MSP = BcBillingConstants.BILLTYPE_MSP;
    public static final String BILLTYPE_ICBC = BcBillingConstants.BILLTYPE_ICBC;
    public static final String BILLTYPE_WCB = BcBillingConstants.BILLTYPE_WCB;

    public static final String PAYTYPE_CASH = BcBillingConstants.PAYTYPE_CASH;
    public static final String PAYTYPE_CHEQUE = BcBillingConstants.PAYTYPE_CHEQUE;
    public static final String PAYTYPE_VISA = BcBillingConstants.PAYTYPE_VISA;
    public static final String PAYTYPE_MC = BcBillingConstants.PAYTYPE_MC;
    public static final String PAYTYPE_AMEX = BcBillingConstants.PAYTYPE_AMEX;
    public static final String PAYTYPE_ELECTRONIC = BcBillingConstants.PAYTYPE_ELECTRONIC;
    public static final String PAYTYPE_DEBIT = BcBillingConstants.PAYTYPE_DEBIT;
    public static final String PAYTYPE_OTHER = BcBillingConstants.PAYTYPE_OTHER;
    public static final String PAYTYPE_NA = BcBillingConstants.PAYTYPE_NA;
    /**
     * Not truly a type of payment
     **/
    public static final String PAYTYPE_IA = BcBillingConstants.PAYTYPE_IA;

    public static final String DATE_FORMAT = BcBillingConstants.DATE_FORMAT;
    private SimpleDateFormat fmt = null;
    private BeanUtilHlp beanut = new BeanUtilHlp();
    private BillingHistoryDAO dao = new BillingHistoryDAO();

    private boolean failOnReadError;

    /** Strict mode is used by atomic spreadsheet downloads; legacy PDF callers retain their contract. */
    public MSPReconcile(boolean failOnReadError) {
        this();
        this.failOnReadError = failOnReadError;
        if (failOnReadError) fmt = new SimpleDateFormat(DATE_FORMAT, Locale.CANADA);
    }

    private void reportReadFailure(Exception exception) {
        // A report must never look complete after a read has failed. Values and SQL stay out of logs.
        throw new IllegalStateException("Billing export data could not be read", exception);
    }

    private String convertReportAmount(String value) {
        return failOnReadError
                ? io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanAmount.decode(value)
                : convCurValue(value);
    }

    /**
     * Decodes Teleplan cents while keeping corrupt fields out of summary arithmetic.
     *
     * @param value String encoded cents from one payment row
     * @param summary boolean whether malformed input contributes zero instead of visible source text
     * @return String decoded dollars, or the report-specific malformed-field representation
     */
    private String csvPaymentAmount(String value, boolean summary, MSPBill bill) {
        // A blank amount is not a parse failure: it is what every held (S04) remittance line stores, and it
        // decodes to zero. Counting it as unparsed kept those lines in the Payments/Refunds reports as $0.00
        // rows under a "known amounts only" notice. Only a non-blank field that cannot be decoded is flagged.
        try {
            return convertReportAmount(value);
        } catch (NumberFormatException invalid) {
            if (!failOnReadError) throw invalid;
            bill.recordUnparsedAmount();
            // A rejected wire value may still parse as decimal dollars (12.3, 1e3).
            // Preserve its source text with a diagnostic so downstream totals cannot reinterpret it.
            return summary ? "0.00" : "Unparsed Teleplan amount: " + value;
        }
    }

    /**
     * Sums usable adjustment components without hiding malformed source text in detail exports.
     *
     * @param row PaymentRow containing seven encoded adjustment components
     * @param summary boolean whether to return the known subtotal even when a component is invalid
     * @return String dollar total, or all decoded/raw components separated by a vertical bar
     */
    private String csvAdjustmentAmount(PaymentRow row, boolean summary, MSPBill bill) {
        String[] components = {row.tAja1(), row.tAja2(), row.tAja3(), row.tAja4(), row.tAja5(), row.tAja6(), row.tAja7()};
        BigDecimal total = BigDecimal.ZERO;
        List<String> details = new ArrayList<>();
        boolean malformed = false;
        for (String value : components) {
            try {
                String amount = convertReportAmount(value);
                total = total.add(new BigDecimal(amount));
                details.add(amount);
            } catch (NumberFormatException | ArithmeticException invalid) {
                malformed = true;
                bill.recordUnparsedAmount();
                details.add(value == null ? "" : value);
            }
        }
        // Detail shows every component when a total is unavailable; summary keeps the known subtotal.
        return summary || !malformed ? total.toPlainString() : String.join(" | ", details);
    }

    /**
     * Classifies usable payments and retains unknown amounts for later CSV reconciliation.
     *
     * @param bill MSPBill whose payment type is populated; null amounts become empty text
     * @return boolean true for unknown/nonzero payments or zero payments carrying adjustments
     */
    private boolean keepCsvPayment(MSPBill bill) {
        if (bill.amount == null) bill.amount = "";
        BigDecimal amount = io.github.carlos_emr.carlos.billings.ca.bc.data.PayRefSummary.knownAmount(bill.amount);
        if (amount == null) {
            // Rejected scientific notation must not be reparsed as money downstream.
            if (bill.amount.indexOf('e') >= 0 || bill.amount.indexOf('E') >= 0) {
                if (!bill.amount.startsWith("Unparsed ")) bill.amount = "Unparsed billing amount: " + bill.amount;
            }
            if (bill.getUnparsedAmounts() == 0) bill.recordUnparsedAmount();
            bill.type = "";
            return true;
        }
        int sign = amount.signum();
        bill.type = sign > 0 ? "PMT" : sign < 0 ? "RFD" : "";
        return sign != 0 || !bill.adjustmentCode.isEmpty() || bill.getUnparsedAmounts() > 0;
    }

    public MSPReconcile() {
        initTeleplanMonetarySuffixes();
        fmt = new SimpleDateFormat(DATE_FORMAT);
        //if (!patchApplied()) {
        //  migratePrivateTransactions();
        //  updatePrivateBillState();
        //  setPatched();
        //}
    }

    String propFile = "patch.properties";
    String key = "patched";
    String value = "true";

//	@Deprecated
//	private void setPatched() {
//		Properties patchInd = new Properties();
//		patchInd.setProperty(key, value);
//		try {
//			patchInd.store(new FileOutputStream(propFile), null);
//		} catch (IOException e) {
//			MiscUtils.getLogger().error("Error", e);
//		}
//	}
//
//	@Deprecated
//	private boolean patchApplied() {
//		boolean ret = false;
//		Properties patchInd = new Properties();
//		try {
//			patchInd.load(new FileInputStream(propFile));
//			String prop = patchInd.getProperty(key);
//			if (prop != null && value.equals(prop)) {
//				ret = true;
//			}
//		} catch (IOException e) {
//			MiscUtils.getLogger().error("Error", e);
//		}
//		return ret;
//	}

    /**
     * Initializes the Teleplan Payment suffixes.</P?
     * Teleplan employs a (COBOL??!) type numeric system wherein negative values
     * are represented with a non-numeric suffix, indicating the last numeral of the value.
     *
     * <p>The suffixes are as follows:</p>
     * } = 0<b/>
     * J = 1<b/>
     * K = 2<b/>
     * L = 3<b/>
     * M = 4<b/>
     * N = 5<b/>
     * O = 6<b/>
     * P = 7<b/>
     * Q = 8<b/>
     * R = 9<b/>
     */
    private void initTeleplanMonetarySuffixes() {
        negValues.setProperty("}", "0");
        negValues.setProperty("J", "1");
        negValues.setProperty("K", "2");
        negValues.setProperty("L", "3");
        negValues.setProperty("M", "4");
        negValues.setProperty("N", "5");
        negValues.setProperty("O", "6");
        negValues.setProperty("P", "7");
        negValues.setProperty("Q", "8");
        negValues.setProperty("R", "9");
    }

    /**
     * @param stat String
     * @return String
     * @todo This needs to go, the data is defined in the database
     */
    public String getStatusDesc(String stat) {
        String statusDesc = "";
        if (stat.equals(REJECTED)) {
            statusDesc = "REJ";
        } else if (stat.equals(NOTSUBMITTED)) {
            statusDesc = "NOSUB";
        } else if (stat.equals(SUBMITTED)) {
            statusDesc = "SUB";
        } else if (stat.equals(SETTLED)) {
            statusDesc = "SET";
        } else if (stat.equals(DELETED)) {
            statusDesc = "DEL";
        } else if (stat.equals(HELD)) {
            statusDesc = "HELD";
        } else if (stat.equals(DATACENTERCHANGED)) {
            statusDesc = "DCC";
        } else if (stat.equals(PAIDWITHEXP)) {
            statusDesc = "PWE";
        } else if (stat.equals(REFUSED)) {
            statusDesc = "REF";
        } else if (stat.equals(BADDEBT)) {
            statusDesc = "BAD";
        } else if (stat.equals(WCB)) {
            statusDesc = "WCB";
        } else if (stat.equals(CAPITATED)) {
            statusDesc = "CAP";
        } else if (stat.equals(DONOTBILL)) {
            statusDesc = "DNB";
        } else if (stat.equals(BILLPATIENT)) {
            statusDesc = "BP";
        } else if (stat.equals(COLLECTION)) {
            statusDesc = "COL";
        } else if (stat.equals(PAIDPRIVATE)) {
            statusDesc = "PRIV";
        }

        return statusDesc;
    }

    private HashMap<String, Vector<String>> getRejectionDetails() {

        TeleplanC12Dao dao = SpringUtils.getBean(TeleplanC12Dao.class);
        HashMap<String, Vector<String>> map = new HashMap<String, Vector<String>>();
        List<Object[]> rejectedList = dao.findRejected();

        for (Object[] rejectedArray : rejectedList) {

            TeleplanC12 tc = null;
            TeleplanS21 ts = null;
            String officeFolioClaimNo = "";

            if (rejectedArray == null) {
                continue;
            }

            Vector<String> exp = new Vector<String>();

            if (rejectedArray.length > 0) {
                tc = (TeleplanC12) rejectedArray[0];
            }

            if (rejectedArray.length > 1) {
                ts = (TeleplanS21) rejectedArray[1];
            }

            if (tc != null) {
                exp.addAll(Arrays.asList(tc.getExps()));
                officeFolioClaimNo = tc.getOfficeFolioClaimNo();
                officeFolioClaimNo = officeFolioClaimNo.replaceFirst("^0+(?!$)", "").trim();
            }

            if (ts != null) {
                exp.add(ts.getPayment());
            }

            map.put(officeFolioClaimNo, exp);

        }

        return map;
    }

    private int skippedC12Count;
    public int getSkippedC12Count() { return skippedC12Count; }

    public Properties currentC12Records() {
        Properties p = new Properties();
        TeleplanC12Dao dao = SpringUtils.getBean(TeleplanC12Dao.class);
        skippedC12Count = dao.countInvalidCurrentFolios();

        for (TeleplanC12 tc : dao.findCurrent()) {

            try {
                int i = Integer.parseInt(tc.getOfficeFolioClaimNo()); // this kludge rids leading zeros
                String exp[] = tc.getExps();
                String def = createCorrectionsString(exp);
                String s = Integer.toString(i);
                p.put(s, def);
            } catch (NumberFormatException intEx) {
                skippedC12Count++;
            }
        }
        if (skippedC12Count > 0) MiscUtils.getLogger().warn("Skipped {} C12 explanations with invalid claim identifiers", skippedC12Count);
        return p;
    }

    public String getS00String(String billingMasterNo) {
        String s = "";
        TeleplanS00Dao dao = SpringUtils.getBean(TeleplanS00Dao.class);
        for (TeleplanS00 ts : dao.findByOfficeNumber(forwardZero(billingMasterNo, 7))) {
            String exp[] = ts.getExps();
            s = createCorrectionsString(exp);
        }
        return s;
    }

    private String createCorrectionsString(String[] exp) {
        String retval = "";
        for (int i = 0; i < exp.length; i++) {
            if (exp[i] != null && !exp[i].isEmpty()) {
                retval += exp[i] + " ";
            }
        }
        return retval;
    }

    /**
     * MSPReconcile Nested Class BillSearch.
     */
    public class BillSearch {
        Properties p;
        public List<Object> list;
        int count = 0;
        ArrayList<String> justBillingMaster;

        public Properties getCurrentErrorMessages() {
            Properties errorsProps = new Properties();
            if (count > 0) {
                TeleplanS00Dao dao = SpringUtils.getBean(TeleplanS00Dao.class);
                List<String> officeNumbers = new ArrayList<String>();
                for (int i = 0; i < justBillingMaster.size(); i++) {
                    officeNumbers.add(forwardZero(justBillingMaster.get(i), 7));
                }

                for (TeleplanS00 ts : dao.findByOfficeNumbers(officeNumbers)) {
                    try {
                        int i = Integer.parseInt(ts.getOfficeNo()); // this kludge rids leading zeros
                        String exp[] = ts.getExps();
                        String def = createCorrectionsString(exp);
                        String s = Integer.toString(i);
                        errorsProps.put(s, def);
                    } catch (NumberFormatException intEx) {
                        MiscUtils.getLogger().error("Error", intEx);
                        MiscUtils.getLogger().debug("Had trouble Parsing int from " + ts.getOfficeNo());
                    }
                }

            }
            MiscUtils.getLogger().debug("errorsProps=" + errorsProps.isEmpty());
            return errorsProps;
        }
    }

    public String getMaxSeqNum(String billingMasterNo) {
        String maxNum = "";
        ArrayList<String> seqNums = getSequenceNumbers(billingMasterNo);
        if (!seqNums.isEmpty()) {
            Arrays.sort(seqNums.toArray());
            maxNum = seqNums.get(seqNums.size() - 1);
        }
        return maxNum;
    }

    public ArrayList<String> getSequenceNumbers(String billingNo) {
        ArrayList<String> retval = new ArrayList<String>();
        TeleplanC12Dao cDao = SpringUtils.getBean(TeleplanC12Dao.class);
        for (TeleplanC12 c : cDao.findByLocalClaimNo(forwardZero(billingNo, 7))) {
            retval.add(c.getDataSeq());
        }
        TeleplanS00Dao sDao = SpringUtils.getBean(TeleplanS00Dao.class);
        for (TeleplanS00 s : sDao.findByOfficeNumber(forwardZero(billingNo, 7))) {
            retval.add(s.getDataSeq());
        }
        return retval;
    }

    /**
     * Returns a map of values from the teleplanS00 table for quick lookup of
     * teleplan data(solves a performance problem related to joining the teleplanS00 table with the billingmaster table
     * due to the fact that related fields teleplanS00.t_officeno and billingmaster.billingmaster_no are of a different type
     * The resultant map currently returns a key/value pair containing the t_officeno and t_dataseq respectiveley
     *
     * @return Map
     */
    public Map<String, String> getS00Map() {
        HashMap<String, String> map = new HashMap<String, String>();
        TeleplanS00Dao sDao = SpringUtils.getBean(TeleplanS00Dao.class);
        for (TeleplanS00 s : sDao.findAll()) {
            if ("S00".equals(s.getS00Type())) continue; // §3.2.5, not a local folio
            String value = s.getDataSeq() != null ? s.getDataSeq() : "";
            String key = s.getOfficeNo();
            map.put(key, value);
        }
        return map;
    }

    public BillSearch getBills(String statusType, String providerNo, String startDate, String endDate) {
        return getBills(statusType, providerNo, startDate, endDate, null, false, false, false, false);
    }

    public BillSearch getBills(String statusType, String providerNo, String startDate, String endDate, String demoNo) {
        return getBills(statusType, providerNo, startDate, endDate, demoNo, false, false, false, false);
    }

    public BillSearch getBills(String statusType, String providerNo, String startDate, String endDate, String demoNo, boolean excludeWCB, boolean excludeMSP, boolean excludePrivate, boolean exludeICBC) {

        BillSearch billSearch = new BillSearch();
        billSearch.list = new ArrayList<Object>();
        billSearch.count = 0;
        billSearch.justBillingMaster = new ArrayList<String>();

        BillingDao dao = SpringUtils.getBean(BillingDao.class);
        for (Object[] o : dao.findByManyThings(statusType, providerNo, startDate, endDate, demoNo, excludeWCB, excludeMSP, excludePrivate, exludeICBC)) {
            Bill b = new Bill();
            b.billing_no = "" + o[0];
            b.apptDoctorNo = "" + o[16];
            b.apptNo = "" + o[7];
            b.demoNo = "" + o[1];
            b.demoName = "" + o[2];
            b.userno = "" + o[16];
            b.apptDate = "" + o[8];
            b.apptTime = "" + o[9];
            b.reason = "" + o[10];
            b.billMasterNo = "" + o[19];
            b.billingtype = "" + o[4];
            b.amount = "" + o[11];
            b.code = "" + o[12];
            b.dx1 = "" + o[13];
            b.dx2 = "" + o[14];
            b.dx3 = "" + o[15];
            b.providerFirstName = "" + o[20];
            b.providerLastName = "" + o[21];
            b.quantity = "" + o[22];

            Object[] seqNumsArray = getSequenceNumbers(b.billMasterNo).toArray();
            Arrays.sort(seqNumsArray);
            //Assign the geatest sequence number to this field
            b.seqNum = "";
            if (seqNumsArray.length > 0) {
                b.seqNum = seqNumsArray[seqNumsArray.length - 1].toString();
            }
            billSearch.justBillingMaster.add(b.billMasterNo);
            billSearch.list.add(b);
            billSearch.count++;
        }

        return billSearch;
    }

    public ArrayList<MSPBill> getBillsMaster(String statusType) {
        BillingDao dao = SpringUtils.getBean(BillingDao.class);
        ArrayList<MSPBill> list = new ArrayList<MSPBill>();

        for (Object[] o : dao.findBillingsByStatus(statusType)) {
            Billing bi = (Billing) o[0];
            Billingmaster bm = (Billingmaster) o[1];

            MSPBill b = new MSPBill();
            b.billing_no = "" + bi.getId();
            b.apptDoctorNo = bi.getApptProviderNo();
            b.apptNo = "" + bi.getAppointmentNo();
            b.demoNo = "" + bi.getDemographicNo();
            b.demoName = bi.getDemographicName();
            b.userno = bi.getProviderNo();
            b.apptDate = ConversionUtils.toDateString(bi.getBillingDate());
            b.apptTime = ConversionUtils.toTimeString(bi.getBillingTime());
            b.reason = bm.getBillingstatus();
            b.billMasterNo = "" + bm.getBillingmasterNo();

            b.amount = "" + bm.getBillAmount();
            b.code = bm.getBillingCode();
            b.dx1 = bm.getDxCode1();
            b.dx2 = bm.getDxCode2();
            b.dx3 = bm.getDxCode3();
            list.add(b);
        }

        return list;
    }

    public String getApptStyle(String s, String userno) {
        String retval = "";
        if (s.equals("none")) {
            retval = "No Appt / INR";
        } else {
            if (s.equals(userno)) {
                retval = "With Appt. Doctor";
            } else {
                retval = "Unmatched Appt. Doctor";
            }
        }

        return retval;
    }

    public class Bill {
        public String billing_no = "";
        public String apptDoctorNo = "";
        public String apptNo = "";
        public String demoNo = "";
        public String demoName = "";
        public String userno = "";
        public String apptDate = "";
        public String apptTime = "";
        public String reason = "";
        public String billMasterNo = "";
        public String billingtype = "";

        public String code = "";
        public String amount = "";
        public String dx1 = "";
        public String dx2 = "";
        public String dx3 = "";
        public String providerFirstName = "";
        public String providerLastName = "";
        public String quantity = "";

        public double amountPaid;
        public String seqNum;

        public void setAmountPaid(String paid) {
            try {
                Double dbl = Double.valueOf(paid);
                this.amountPaid = dbl.doubleValue();
            } catch (Exception ex) {
                MiscUtils.getLogger().error("Error", ex);
            }
        }

        public double getAmountPaid() {
            return this.amountPaid;
        }

        public boolean isWCB() {
            boolean retval = false;
            if (billingtype.equals("WCB")) {
                retval = true;
            }
            return retval;
        }

        public double getAmount() {
            double ret = 0;
            try {
                Double dbl = Double.valueOf(this.amount);
                ret = dbl.doubleValue();
            } catch (Exception ex) {
                MiscUtils.getLogger().error("Error", ex);
            }
            return ret;

        }

        public String getApptDate() {
            return apptDate;
        }

        public String getApptDoctorNo() {
            return apptDoctorNo;
        }

        public String getApptNo() {
            return apptNo;
        }

        public String getApptTime() {
            return apptTime;
        }

        public String getUserno() {
            return userno;
        }

        public String getReason() {
            return reason;
        }

        public String getQuantity() {
            return quantity;
        }

        public String getProviderLastName() {
            return providerLastName;
        }

        public String getProviderFirstName() {
            return providerFirstName;
        }

        public String getDx3() {
            return dx3;
        }

        public String getDx2() {
            return dx2;
        }

        public String getDx1() {
            return dx1;
        }

        public String getDemoNo() {
            return demoNo;
        }

        public String getDemoName() {
            return demoName;
        }

        public String getCode() {
            return code;
        }

        public String getBillMasterNo() {
            return billMasterNo;
        }

        public String getBillingtype() {
            return billingtype;
        }

        public String getBilling_no() {
            return billing_no;
        }

        public void setAmount(String amount) {
            this.amount = amount;
        }

        public void setApptDate(String apptDate) {
            this.apptDate = apptDate;
        }

        public void setApptDoctorNo(String apptDoctorNo) {
            this.apptDoctorNo = apptDoctorNo;
        }

        public void setApptNo(String apptNo) {
            this.apptNo = apptNo;
        }

        public void setApptTime(String apptTime) {
            this.apptTime = apptTime;
        }

        public void setBilling_no(String billing_no) {
            this.billing_no = billing_no;
        }

        public void setBillingtype(String billingtype) {
            this.billingtype = billingtype;
        }

        public void setBillMasterNo(String billMasterNo) {
            this.billMasterNo = billMasterNo;
        }

        public void setCode(String code) {
            this.code = code;
        }

        public void setDemoName(String demoName) {
            this.demoName = demoName;
        }

        public void setDemoNo(String demoNo) {
            this.demoNo = demoNo;
        }

        public void setDx1(String dx1) {
            this.dx1 = dx1;
        }

        public void setDx2(String dx2) {
            this.dx2 = dx2;
        }

        public void setDx3(String dx3) {
            this.dx3 = dx3;
        }

        public void setProviderFirstName(String providerFirstName) {
            this.providerFirstName = providerFirstName;
        }

        public void setProviderLastName(String providerLastName) {
            this.providerLastName = providerLastName;
        }

        public void setQuantity(String quantity) {
            this.quantity = quantity;
        }

        public void setReason(String reason) {
            this.reason = reason;
        }

        public void setUserno(String userno) {
            this.userno = userno;
        }
    }

    public ArrayList<String> getAllC12Records(String billingNo) {
        ArrayList<String> retval = new ArrayList<String>();
        Properties p = new MspErrorCodes();
        TeleplanC12Dao dao = SpringUtils.getBean(TeleplanC12Dao.class);

        for (TeleplanC12 t : dao.findByLocalClaimNo(forwardZero(billingNo, 7))) {
            String exp[] = t.getExps();
            String seq = t.getDataSeq();

            for (int i = 0; i < exp.length; i++) {
                if (exp[i] != null && !exp[i].isEmpty()) {
                    retval.add(seq + "&nbsp;&nbsp;" + exp[i] + "&nbsp;&nbsp;" + p.getProperty(exp[i], ""));
                }
            }
        }
        return retval;
    }

    /**
     * Returns the amount paid to a specific line item(billingmaster_no) in a bill
     * Amounts are derived from two potential sources
     * 1.)teleplanS00 table where msp payments are stored
     * 2.)billing_history table where internal adjustments are stored
     *
     * @param billingmaster_no String
     * @param billType         String
     * @return double the amount paid
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public double getAmountPaid(String billingmaster_no, String billType) {
        double retval = 0.0;
        //for msp, icbc, wcb payments
        if (!MSPReconcile.BILLTYPE_PRI.equalsIgnoreCase(billType)) {
            retval = getTotalPaidFromS00(billingmaster_no);
        } else {
            retval = getTotalPaidFromHistory(billingmaster_no, true);
        }
        return retval;
    }

    /**
     * Loads the two history totals once for all rows in a Bill Status result.
     *
     * @param bills initialized result from {@link #getBills(String, String, String, String)}
     * @return totals keyed by billing line ID; bills without history are absent
     */
    public Map<Integer, BillingHistoryDao.PaymentTotals> getPaymentHistoryTotals(BillSearch bills) {
        Set<Integer> billingMasterNos = new HashSet<>();
        for (String billingMasterNo : bills.justBillingMaster) {
            billingMasterNos.add(ConversionUtils.fromIntString(billingMasterNo));
        }
        if (billingMasterNos.isEmpty()) {
            return Collections.emptyMap();
        }
        BillingHistoryDao historyDao = SpringUtils.getBean(BillingHistoryDao.class);
        return historyDao.getPaymentTotalsByBillingMasterNos(billingMasterNos);
    }

    /**
     * Uses preloaded private payments; other payers still derive PAID from Teleplan.
     *
     * @param billingMasterNo billing line ID
     * @param billType payer type
     * @param history preloaded totals for this billing line, or zero totals if it has no history
     * @return amount paid, excluding internal adjustments for private bills
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal billing type; not a security decision")
    public double getAmountPaid(String billingMasterNo, String billType, BillingHistoryDao.PaymentTotals history) {
        return BILLTYPE_PRI.equalsIgnoreCase(billType)
                ? history.excludingAdjustments() : getTotalPaidFromS00(billingMasterNo);
    }

    /**
     * Returns the sum total of payments that were received for the specified billingmaster record
     * from the teleplanS00 table.
     *
     * @param billingmaster_no String
     * @return double
     */
    private double getTotalPaidFromS00(String billingmaster_no) {
        double retval = 0.0;
        TeleplanS00Dao dao = SpringUtils.getBean(TeleplanS00Dao.class);
        for (TeleplanS00 s : dao.findByOfficeNumber(forwardZero(billingmaster_no, 7))) {
            //this line fixes a bug where the amounts weren't calculating negative values
            String strAmount = convertReportAmount(s.getPaidAmount());
            double amount = Double.valueOf(strAmount).doubleValue();
            retval += amount;
        }
        return retval;
    }

    /**
     * Returns the sum total of payments that were received for the specified billingmaster record
     * from the billinghistory table.
     *
     * @param billingmaster_no String - The uid of the billingmaster record in question
     * @param ignoreIA         - Flag to ignore Internal Adjustments if set to true
     * @return double
     */
    private double getTotalPaidFromHistory(String billingmaster_no, boolean ignoreIA) {
        BillingHistoryDao dao = SpringUtils.getBean(BillingHistoryDao.class);
        return dao.getTotalPaidFromHistory(ConversionUtils.fromIntString(billingmaster_no), ignoreIA);
    }

    public ArrayList<String> getAllS00Records(String billingNo) {
        ArrayList<String> retval = new ArrayList<String>();
        Properties p = new MspErrorCodes();

        TeleplanS00Dao dao = SpringUtils.getBean(TeleplanS00Dao.class);
        for (TeleplanS00 s : dao.findByOfficeNumber(forwardZero(billingNo, 7))) {
            String exp[] = s.getExps();
            String seq = s.getDataSeq();

            for (int i = 0; i < exp.length; i++) {
                if (exp[i] != null && !exp[i].isEmpty()) {
                    retval.add(seq + "&nbsp;&nbsp;" + exp[i] + "&nbsp;&nbsp;" + p.getProperty(exp[i], ""));
                }
            }
        }
        return retval;
    }

    public Properties getBillingMasterRecord(String billingNo) {
        Properties p = null;
        String name = null;
        String value = null;

        BillingmasterDAO dao = SpringUtils.getBean(BillingmasterDAO.class);
        Billingmaster bm = dao.getBillingmaster(billingNo);
        if (bm != null) {
            p = new Properties();
            try {
                BeanInfo bi = Introspector.getBeanInfo(bm.getClass());
                for (PropertyDescriptor pd : bi.getPropertyDescriptors()) {
                    name = pd.getName();
                    Object valueAsObj = pd.getReadMethod().invoke(bm, new Object[]{});
                    value = (valueAsObj == null) ? "" : valueAsObj.toString();

                    p.setProperty(name, value);
                }
            } catch (Exception e) {
                MiscUtils.getLogger().debug("name: " + name + " value: " + value);
                MiscUtils.getLogger().error("Error", e);
            }

        }

        return p;
    }

    /**
     * Saves a BillRecipient to database. If a record with the specified  billing number exists, an update is performed<p>
     * otherwise, a new record is inserted
     *
     * @param recip BillReceipient - The BillRecipient instance to be persisted
     */
    public void saveOrUpdateBillRecipient(BillRecipient recip) {
        List<BillRecipients> bs = billRecipientDao.findByBillingNo(Integer.parseInt(recip.getBillingNo()));
        boolean existingBill = false;
        if (bs.size() > 0) existingBill = true;

        if (existingBill) {
            for (BillRecipients b : bs) {
                b.setName(recip.getName());
                b.setAddress(recip.getAddress());
                b.setCity(recip.getCity());
                b.setProvince(recip.getProvince());
                // remove spaces from postal
                String postal = removeSpaces(recip.getPostal());
                postal = postal.toUpperCase();
                b.setPostal(postal);
                b.setUpdateTime(new Date());
                billRecipientDao.merge(b);
            }
        } else {
            BillRecipients b = new BillRecipients();
            b.setName(recip.getName());
            b.setAddress(recip.getAddress());
            b.setCity(recip.getCity());
            b.setProvince(recip.getProvince());
            // remove spaces from postal
            String postal = removeSpaces(recip.getPostal());
            postal = postal.toUpperCase();
            b.setPostal(postal);
            b.setCreationTime(new Date());
            b.setUpdateTime(new Date());
            b.setBillingNo(Integer.parseInt(recip.getBillingNo()));
            billRecipientDao.persist(b);
        }

    }

    private static String removeSpaces(String str) {
        String newstr = "";
        if (str != null && !str.isEmpty()) {
            newstr = str.replaceAll("\\s", "");
        }
        return newstr;
    }

    /**
     * @Deprecated use method signature updateBillingStatusWCB(String stat, String billingMasterNo
     */
    @Deprecated
    public void updateBillingStatusWCB(@SuppressWarnings("unused") String billingNo, String stat, String billingMasterNo) {
        updateBillingStatusHlp2(billingMasterNo, stat);
    }

    /**
     * Updates the status of a bill but doesn't change it's type.Created because a WCB bill can not be
     * a WCB type Bill and a PRIVATE bill at the same time.
     */
    public void updateBillingStatusWCB(String stat, String billingMasterNo) {
        updateBillingStatusHlp2(billingMasterNo, stat);
    }

    /**
     * Updates the status of a the specified bill and adjusts the state of
     * of associated bill parameters including: bill type, payment method
     * e.g if the status of the bill is changed to 'A'(billpatient)
     * the corresponding billingtype is changed to 'Pri' to reflect this update
     *
     * @param billingNo String
     * @param stat      String
     */
    public void updateBillingStatus(String billingNo, String stat, String billingMasterNo) {
        updateBillingStatusHlp2(billingMasterNo, stat);
        String paymentMethod = MSPReconcile.PAYTYPE_ELECTRONIC;
        if (MSPReconcile.BILLPATIENT.equals(stat) || MSPReconcile.PAIDPRIVATE.equals(stat)) {
            this.updateBillTypeHlp(billingNo, BILLTYPE_PRI);
            paymentMethod = MSPReconcile.PAYTYPE_NA;
        } else if (MSPReconcile.WCB.equals(stat)) {
            this.updateBillTypeHlp(billingNo, BILLTYPE_WCB);
        } else if (MSPReconcile.NOTSUBMITTED.equals(stat)) {
            this.updateBillTypeHlp(billingNo, BILLTYPE_MSP);
        }

        updatePaymentMethodHlp(billingMasterNo, paymentMethod);
    }

    //Only updates only the billingmaster status
    private void updateBillingStatusHlp2(String billingNo, String stat) {
        Billingmaster b = billingmasterDao.getBillingmaster(Integer.parseInt(billingNo));
        if (b != null) {
            b.setBillingstatus(stat);
            billingmasterDao.update(b);
        }
    }

    private void updateBillingStatusHlp(String billingNo, String stat) {
        Billingmaster b = billingmasterDao.getBillingmaster(Integer.parseInt(billingNo));
        if (b != null) {
            b.setBillingstatus(stat);
            billingmasterDao.update(b);
        }

        Billing bb = billingDao.find(Integer.parseInt(billingNo));
        if (bb != null) {
            bb.setStatus(stat);
            billingDao.merge(bb);
        }

    }


//	@Deprecated
//	private void updatePaymentMethod(String billingNo, String paymentMethod) {
//		updatePaymentMethodHlp(billingNo, paymentMethod);
//		//if this is a private bill, update the status to bill patient
//		if (!MSPReconcile.PAYTYPE_ELECTRONIC.equals(paymentMethod)) {
//			this.updateBillingStatusHlp(billingNo, MSPReconcile.BILLPATIENT);
//		}
//	}

    /**
     * Updates the paymentMethod of the specified bill with the supplied paymentMethod code
     *
     * @param billingMasterNo String - The uid of the bill to be updated
     */
    private void updatePaymentMethodHlp(String billingMasterNo, String paymentMethod) {
        Billingmaster b = billingmasterDao.getBillingmaster(Integer.parseInt(billingMasterNo));
        if (b != null) {
            b.setPaymentMethod(Integer.parseInt(paymentMethod));
            billingmasterDao.update(b);
        }
    }

    /**
     * Updates the specified bill with the
     *
     * @param billingNo String
     * @param type      String
     */
    public void updateBillType(String billingNo, String type) {
        updateBillTypeHlp(billingNo, type);
        String paymentMethod = MSPReconcile.PAYTYPE_ELECTRONIC;
        if (MSPReconcile.BILLTYPE_PRI.equals(type)) {
            this.updateBillingStatusHlp(billingNo, MSPReconcile.BILLPATIENT);
            paymentMethod = MSPReconcile.PAYTYPE_NA;
        } else if (MSPReconcile.BILLTYPE_WCB.equals(type)) {
            this.updateBillingStatusHlp(billingNo, MSPReconcile.WCB);
        }
        this.updatePaymentMethodHlp(billingNo, paymentMethod);
    }

    /**
     * Updates the billingtype of the specified billing record
     *
     * @param billingNo String - The uid of the record to be updated
     * @param billType  String - The type of bill
     */
    private void updateBillTypeHlp(String billingNo, String billType) {
        Billing b = billingDao.find(Integer.parseInt(billingNo));
        if (b != null) {
            b.setBillingtype(billType);
            billingDao.merge(b);
        }
    }

    /**
     * Apply the S01–S04 status using the import transaction. A missing or settled
     * claim keeps its remittance detail without an automatic status change.
     * Archive failures must reach the transaction boundary.
     */
    void applyRemittanceStatus(String status, String billingNo, String sequence) {
        Billingmaster claim = billingmasterDao.lockForRemittance(Integer.parseInt(billingNo));
        if (claim != null && !SETTLED.equals(claim.getBillingstatus())) {
            claim.setBillingstatus(status);
            dao.createBillingHistoryArchive(billingNo, sequence);
        }
    }

    /**
     * Updates the status of the specified billingmaster record
     *
     * @param billingMasterNo String
     * @param stat            String
     */
    public void updateBillingMasterStatus(String billingMasterNo, String stat) {
        log.debug("setting billingmaster_no " + billingMasterNo + " to " + stat);
        Billingmaster b = billingmasterDao.getBillingmaster(Integer.parseInt(billingMasterNo));
        if (b != null) {
            b.setBillingstatus(stat);
            billingmasterDao.update(b);
        }

    }

    public boolean updateStat(String stat, String billingNo) {
        //get current status of bill
        boolean updated = true;
        String currStat = "";
        String newStat = "";

        BillingmasterDAO bmDao = SpringUtils.getBean(BillingmasterDAO.class);
        Billingmaster bm = bmDao.getBillingmaster(ConversionUtils.fromIntString(billingNo));

        if (bm != null) {
            currStat = bm.getBillingstatus();
        }

        if (!currStat.equals(SETTLED)) {
            if (stat.equals(REJECTED)) {
                newStat = REJECTED;
            } else if (stat.equals(NOTSUBMITTED)) {
                newStat = NOTSUBMITTED;
            } else if (stat.equals(SUBMITTED)) {
                newStat = SUBMITTED;
            } else if (stat.equals(SETTLED)) {
                newStat = SETTLED;
            } else if (stat.equals(DELETED)) {
                newStat = DELETED;
            } else if (stat.equals(HELD)) {
                newStat = HELD;
            } else if (stat.equals(DATACENTERCHANGED)) {
                newStat = DATACENTERCHANGED;
            } else if (stat.equals(PAIDWITHEXP)) {
                newStat = PAIDWITHEXP;
            } else if (stat.equals(REFUSED)) {
                // An S03 refusal in an uploaded remittance (genTA.jsp, GenTa2Action). Without this branch
                // newStat stayed empty and the refused claim was saved with a blank status (#4933).
                newStat = REFUSED;
            } else if (stat.equals(BADDEBT)) {
                newStat = BADDEBT;
            } else if (stat.equals(WCB)) {
                newStat = WCB;
            } else if (stat.equals(CAPITATED)) {
                newStat = CAPITATED;
            } else if (stat.equals(DONOTBILL)) {
                newStat = DONOTBILL;
            } else if (stat.equals(BILLPATIENT)) {
                newStat = BILLPATIENT;
            }
        } else {
            updated = false;
            MiscUtils.getLogger().debug("billing No " + billingNo + " is settled, will not be updated");
        }
        if (updated) {
            try {

                Billingmaster b = billingmasterDao.getBillingmaster(Integer.parseInt(billingNo));
                if (b != null) {
                    b.setBillingstatus(newStat);
                    billingmasterDao.update(b);
                    dao.createBillingHistoryArchive(billingNo);
                } else {
                    LogAction.addLogSynchronous(LoggedInInfo.getLoggedInInfoAsCurrentClassAndMethod(), "MSPReconcile", "Found a remittance record with no valid billingmaster No:" + billingNo);

                }
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
            }
        }
        return updated;
    }

    public String forwardZero(String y, int x) {
        String returnZeroValue = new String();
        for (int i = y.length(); i < x; i++) {
            returnZeroValue += "0";
        }
        return returnZeroValue + y;
    }

    /**
     * * Returns a BillSearch object containing a list of Bills according to the specified criteria
     *
     * @param account        String
     * @param payeeNo        String - The Payee responsible for the bill
     * @param providerNo     String - The practitioner whom provided the billable service
     * @param startDate      String - The lower limit of the specified date range
     * @param endDate        String - The upper limit of the specified date range
     * @param excludeWCB     boolean - Indicates whether to search for WCB insurer
     * @param excludeMSP     boolean - Indicates whether to search for MSP insurer
     * @param excludePrivate boolean - Indicates whether to search for Private insurer
     * @param exludeICBC     boolean - Indicates whether to search for ICBC insurer
     * @param type           String
     * @return BillSearch
     */
    public MSPReconcile.BillSearch getBillsByType(String account, String payeeNo, String providerNo, String startDate, String endDate, boolean excludeWCB,
                                                  boolean excludeMSP, boolean excludePrivate, boolean exludeICBC, String type) {
        BillSearch billSearch = new BillSearch();
        HashMap<String, Vector<String>> rejDetails = null;
        boolean skipBill = false;
        Properties c12 = REP_INVOICE.equals(type) ? currentC12Records() : new Properties();


        if (type.equals(REP_REJ)) {
            rejDetails = this.getRejectionDetails();
        }

        billSearch.list = new ArrayList<Object>();
        billSearch.count = 0;
        billSearch.justBillingMaster = new ArrayList<String>();

        List<MSPBill> bills = new ArrayList<>();
        try {
            for (BillRow row : billingmasterDao.findBcBills(account, payeeNo, providerNo, startDate, endDate, excludeWCB, excludeMSP, excludePrivate, exludeICBC, type)) {
                    MSPBill b = new MSPBill();
                    b.billingtype = row.billingtype();
                    b.billing_no = row.billingNo();
                    b.demoNo = row.demographicNo();
                    b.billingUnit = row.billingUnit();
                    b.demoName = row.demographicName();
                    b.apptDate = row.updateDate();
                    b.reason = row.billingstatus();
                    b.serviceEndTime = row.serviceEndTime();
                    b.serviceStartTime = row.serviceStartTime();
                    b.serviceToDate = row.serviceToDay();
                    b.status = b.reason;
                    b.billMasterNo = row.billingmasterNo();
                    b.amount = row.billAmount();
                    b.code = row.billingCode();
                    b.dx1 = row.dxCode1();
                    b.serviceDate = "".equals(row.serviceDate()) ? "00000000" : row.serviceDate();
                    b.mvaCode = row.mvaClaimCode();
                    b.hin = row.phn();
                    b.serviceLocation = row.serviceLocation();
                    b.demoDOB = row.dob();
                    b.demoSex = row.oinSexCode();
                    b.apptDoctorNo = row.apptProviderNo();
                    b.accountNo = row.providerNo();
                    b.updateDate = row.updateDate();
                    b.providerFirstName = row.firstName();
                    b.providerLastName = row.lastName();
                    bills.add(b);
            }

            Map<Integer, Double> paidTotals = Collections.emptyMap();
            if (!bills.isEmpty() && (REP_INVOICE.equals(type) || REP_ACCOUNT_REC.equals(type))) {
                Set<Integer> billingMasterNos = new HashSet<>();
                for (MSPBill bill : bills) {
                    billingMasterNos.add(ConversionUtils.fromIntString(bill.billMasterNo));
                }
                BillingHistoryDao historyDao = SpringUtils.getBean(BillingHistoryDao.class);
                paidTotals = historyDao.getTotalPaidFromHistoryByBillingMasterNos(billingMasterNos);
            }

            java.util.Map<String, BillingmasterDAO.PatientPhones> reportPhones = REP_REJ.equals(type)
                    ? billingmasterDao.findReportPhones(bills.stream().map(bill -> bill.demoNo).toList()) : java.util.Map.of();
            // Match legacy clinic-local service-day aging: deployments configure the server time zone.
            // Capture one date so every row uses the same boundary even across midnight.
            java.time.LocalDate reportDate = java.time.LocalDate.now(java.time.ZoneId.systemDefault());
            for (MSPBill b : bills) {
                b.setServiceDateRange(MSPBill.ageRange(b.serviceDate, reportDate));
                String expStr = getS00String(b.billMasterNo);
                b.expString = "".equals(expStr) ? expStr : "(" + expStr + ")";
                b.reason = this.getStatusDesc(b.reason);
                Provider accountProvider = this.getProvider(b.accountNo, 0);
                b.accountName = accountProvider.getFullName();
                b.acctInit = accountProvider.getInitials();
                b.payeeName = accountProvider.getInitials();
                b.provName = this.getProvider(b.apptDoctorNo, 1).getInitials();

                // WCB SECTION ---------------------------------------------------------
                if (b.isWCB()) {
                    WcbRow wcbRow = billingmasterDao.findBcWcb(b.billing_no);
                    if (wcbRow != null) {
                        b.amount = wcbRow.amount();
                        b.code = wcbRow.feeItem();
                        b.dx1 = wcbRow.diagnosis();
                    }
                }
                // REJECTED SECTION ---------------------------------------------------------
                if (type.equals(REP_REJ)) {
                    if (rejDetails.containsKey(b.billMasterNo)) {
                        Vector<String> dets = rejDetails.get(b.billMasterNo);
                        String[] exps = new String[7];
                        for (int i = 0; i < exps.length; i++) {
                            exps[i] = dets.get(i);
                        }
                        b.expString = this.createCorrectionsString(exps);
                        Hashtable<String, String> explCodes = new Hashtable<String, String>();
                        for (int i = 0; i < exps.length; i++) {
                            String code = exps[i];
                            String desc = this.getC12Description(code);
                            explCodes.put(code, desc);
                        }
                        b.explanations = explCodes;
                        b.rejectionDate = dets.get(7);
                        if (b.rejectionDate == null || b.rejectionDate.equals("")) {
                            b.rejectionDate = "00000000";
                        }
                    }

                    var phone = reportPhones.get(b.demoNo);
                    if (phone != null) {
                        b.demoPhone = PhoneColumn.shown(phone.phone());
                        b.demoPhone2 = PhoneColumn.shown(phone.phone2());
                    }
                } else if (MSPReconcile.REP_INVOICE.equals(type)) {
                    b.amtOwing = "";
                    if (canCalculateReportBalance(b.amount)) {
                        try {
                            double dblAmtOwing = this.getAmountOwing(b.billMasterNo, b.amount, b.billingtype,
                                    paidTotals.getOrDefault(ConversionUtils.fromIntString(b.billMasterNo), 0.0));
                            b.amtOwing = String.valueOf(dblAmtOwing);
                        } catch (NumberFormatException | ArithmeticException invalid) {
                            if (!failOnReadError) throw invalid;
                            // An unreadable payment makes the balance unknown, not an unpaid bill.
                        }
                    }
                    //append the explanatory code to end of reason field
                    String expString = c12.getProperty(b.billMasterNo) != null ? c12.getProperty(b.billMasterNo) : "";
                    b.reason += " " + expString;
                    if ("E".equals(b.status)) {
                        b.adjustmentCode = b.expString;
                    } else {
                        b.adjustmentCode = "";
                    }
                }

                // AR SECTION ---------------------------------------------------------
                /**
                 * If the report is of type AR and it was paid with an explanation or is private
                 * we need to get the difference between what was billed and what was paid
                 **/
                if (type.equals(MSPReconcile.REP_ACCOUNT_REC)) {
                    b.amtOwing = "";
                    if (canCalculateReportBalance(b.amount)) {
                        try {
                            double dblAmtOwing = this.getAmountOwing(b.billMasterNo, b.amount, b.billingtype,
                                    paidTotals.getOrDefault(ConversionUtils.fromIntString(b.billMasterNo), 0.0));
                            b.amtOwing = String.valueOf(dblAmtOwing);
                            skipBill = dblAmtOwing == 0.0;
                        } catch (NumberFormatException | ArithmeticException invalid) {
                            if (!failOnReadError) throw invalid;
                            // Keep the claim; an unknown balance cannot establish that it is settled.
                        }
                    }
                }

                if (!skipBill) {
                    billSearch.justBillingMaster.add(b.billMasterNo);
                    billSearch.list.add(b);
                    billSearch.count++;
                } else {
                    skipBill = false;
                }
            }
        } catch (Exception e) {
            reportReadFailure(e);
        }
        return billSearch;
    }

    /**
     * Protects CSV balance arithmetic from missing, malformed or non-finite billed values.
     *
     * @param amount String billed decimal dollars
     * @return boolean true for legacy PDF callers, or when CSV can use the double-based calculation
     */
    private boolean canCalculateReportBalance(String amount) {
        if (!failOnReadError) return true;
        if (amount == null || amount.isBlank()) return false;
        try {
            return Double.isFinite(new BigDecimal(amount).doubleValue());
        } catch (NumberFormatException invalid) {
            // CSV retains the source amount, but cannot infer a balance or call the bill settled.
            // Database/payment-read failures still propagate through reportReadFailure.
            return false;
        }
    }

    /**
     * Returns the dollar amount owing on a specific bill number
     * If the specified bill has an explanation code of 'HS'(Already paid) the amount is set to zero
     * If the bill is not private,"Internal Adjustments" are deducted from the total amount owing.
     *
     * @param billingMasterNo String - The UID of the bill in question
     * @param amountBilled    String - The total amount of the bill
     * @return String
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public double getAmountOwing(String billingMasterNo, String amountBilled, String billingType) {
        return getAmountOwing(billingMasterNo, amountBilled, billingType,
                getTotalPaidFromHistory(billingMasterNo, false));
    }

    /**
     * Uses the same amount-owing rules with the bulk-settle list's preloaded history.
     *
     * @param billingMasterNo billing line ID
     * @param amountBilled original amount billed
     * @param billingType payer type
     * @param history preloaded totals for this billing line, or zero totals if it has no history
     * @return rounded amount owing, including internal adjustments
     */
    public double getAmountOwing(String billingMasterNo, String amountBilled, String billingType,
                                 BillingHistoryDao.PaymentTotals history) {
        return getAmountOwing(billingMasterNo, amountBilled, billingType, history.includingAdjustments());
    }

    // The report supplies its request-local grouped total; single-bill callers still load theirs.
    // FindSecBugs IMPROPER_UNICODE: internal billing-type comparison, not an authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal billing type; not a security decision")
    private double getAmountOwing(String billingMasterNo, String amountBilled, String billingType,
                                 double totalPaidFromHistory) {
        amountBilled = (amountBilled != null && !amountBilled.equals("")) ? amountBilled : "0.0";
        double dbltBilled = Double.valueOf(amountBilled).doubleValue();
        if (!Double.isFinite(dbltBilled) || !Double.isFinite(totalPaidFromHistory))
            throw new NumberFormatException("Billing balance is unavailable");
        double totalPaidFromS00 = 0.0;
        if (!MSPReconcile.BILLTYPE_PRI.equalsIgnoreCase(billingType)) {
            //bills of type msp, icbc, wcb
            TeleplanS00Dao dao = SpringUtils.getBean(TeleplanS00Dao.class);
            for (TeleplanS00 s : dao.findByOfficeNumber(forwardZero(billingMasterNo, 7))) {
                if ("HS".equals(s.getExp1())) {
                    totalPaidFromS00 = Double.parseDouble(amountBilled);
                    if (!failOnReadError) log.debug("Bill has HS setting the totalPaid to amountBilled  " + amountBilled);
                    break;
                }
                String paidAmount = s.getPaidAmount();
                paidAmount = convertReportAmount(paidAmount);
                Double dblAmtPaid = Double.valueOf(paidAmount);
                totalPaidFromS00 += dblAmtPaid.doubleValue();
                if (!failOnReadError) log.debug("paidAmount " + paidAmount);
            }
        }
        if (!failOnReadError) log.debug("amtPaid = totalPaidFromHistory + totalPaidFromS00; " + totalPaidFromHistory + "+" + totalPaidFromS00);
        double amtPaid = totalPaidFromHistory + totalPaidFromS00;
        if (!failOnReadError) log.debug("amtPaid " + amtPaid);
        double dblAmountOwing = dbltBilled - amtPaid;
        dblAmountOwing = UtilMisc.toCurrencyDouble(dblAmountOwing);
        if (!Double.isFinite(dblAmountOwing)) throw new NumberFormatException("Billing balance is unavailable");
        return dblAmountOwing;
    }

    /**
     * String qry = "SELECT teleplanS00.t_exp1 FROM teleplanS00, billingmaster " +
     * "where t_officeno = billingmaster_no " + "and billingmaster_no  = " + billNo;
     */
    public String getAdjustmentCodeByBillNo(String billNo) {
        TeleplanS00Dao dao = SpringUtils.getBean(TeleplanS00Dao.class);
        for (TeleplanS00 s : dao.findByOfficeNumber(billNo)) {
            return s.getExp1();
        }
        return "";
    }

    /**
     * getC12Description
     *
     * @param code String
     * @return String
     */
    private String getC12Description(String code) {
        TeleplanRefusalCodeDao dao = SpringUtils.getBean(TeleplanRefusalCodeDao.class);
        List<TeleplanRefusalCode> codes = dao.findByCode(code);
        if (codes.isEmpty()) {
            return "";
        }
        return codes.get(0).getDescription();
    }

    /**
     * Retrieves a list of all bills that were Paid by MSP
     *
     * @param account
     * @param payeeNo
     * @param providerNo
     * @param startDate
     * @param endDate
     * @param excludeWCB
     * @param excludeMSP
     * @param excludePrivate
     * @param exludeICBC
     * @return BillSearch
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public MSPReconcile.BillSearch getPayments(String account, String payeeNo, String providerNo, String startDate, String endDate, boolean excludeWCB, boolean excludeMSP, boolean excludePrivate, boolean exludeICBC) {
        return getPayments(account, payeeNo, providerNo, startDate, endDate, excludeWCB, excludeMSP, excludePrivate, exludeICBC, REP_PAYREF);
    }

    /**
     * Reads payment rows for a detail or summary report. CSV summaries sum usable adjustment
     * components; detail rows retain malformed component text so it can be reconciled.
     *
     * @param account String account filter
     * @param payeeNo String payee filter
     * @param providerNo String provider filter
     * @param startDate String inclusive payment-date lower bound
     * @param endDate String inclusive payment-date upper bound
     * @param excludeWCB boolean whether to exclude WCB bills
     * @param excludeMSP boolean whether to exclude MSP bills
     * @param excludePrivate boolean whether to exclude private bills
     * @param exludeICBC boolean whether to exclude ICBC bills
     * @param reportType String REP_PAYREF or REP_PAYREF_SUM
     * @return BillSearch payment rows in report order
     * @throws MissingBcPaymentProviderException if a provider lookup fails in legacy PDF mode
     * @throws IllegalStateException if strict CSV mode cannot read billing data
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal billing type; not a security decision")
    public MSPReconcile.BillSearch getPayments(String account, String payeeNo, String providerNo, String startDate, String endDate,
            boolean excludeWCB, boolean excludeMSP, boolean excludePrivate, boolean exludeICBC, String reportType) {
        BillSearch billSearch = new BillSearch();


        billSearch.list = new ArrayList<Object>();
        billSearch.count = 0;
        billSearch.justBillingMaster = new ArrayList<String>();

        try {

            for (PaymentRow row : billingmasterDao.findBcPayments(account, payeeNo, providerNo, startDate, endDate, excludeWCB, excludeMSP, excludePrivate, exludeICBC)) {
                MSPBill b = new MSPBill();
                b.billingtype = row.billingtype();
                b.paymentDate = row.tPayment();
                b.paymentMethod = row.paymentMethod();
                b.setPaymentMethodName(this.getPaymentMethodDesc(b.paymentMethod));
                b.demoNo = row.demographicNo();
                b.demoName = row.demographicName();

                if (!MSPReconcile.BILLTYPE_PRI.equalsIgnoreCase(b.billingtype)) {
                    b.amount = csvPaymentAmount(row.tPaidamt(), REP_PAYREF_SUM.equals(reportType), b);
                } else {
                    b.amount = String.valueOf(getAmountPaid(row.billingmasterNo(), MSPReconcile.BILLTYPE_PRI));
                    if (!failOnReadError && !StringUtils.isNumeric(b.amount)) {
                        throw new RuntimeException("Amount not a number");
                        //     b.amount = this.convCurValue(row.tPaidamt());
                    }
                }
                b.status = b.reason;
                b.serviceDate = row.serviceDate();
                b.seqNum = row.tDataseq();
                b.exp1 = row.tExp1();
                b.exp2 = row.tExp2();
                b.apptDoctorNo = row.tPractitionerno();
                b.userno = row.providerNo();
                b.payeeNo = row.payeeNo();
                b.adjustmentCode = row.tAjc1();

                //should be empty string if there is no adjustment
                b.adjustmentCodeAmt = "";
                b.adjustmentCode = b.adjustmentCode == null ? "" : b.adjustmentCode;
                b.adjustmentCodeDesc = "";
                if (!"".equals(b.adjustmentCode)) {
                    if (failOnReadError) {
                        b.adjustmentCodeAmt = csvAdjustmentAmount(row, REP_PAYREF_SUM.equals(reportType), b);
                    } else {
                        String adjCode1amt1Str = convertReportAmount(row.tAja1());
                        String adjCode1amt2Str = convertReportAmount(row.tAja2());
                        String adjCode1amt3Str = convertReportAmount(row.tAja3());
                        String adjCode1amt4Str = convertReportAmount(row.tAja4());
                        String adjCode1amt5Str = convertReportAmount(row.tAja5());
                        String adjCode1amt6Str = convertReportAmount(row.tAja6());
                        String adjCode1amt7Str = convertReportAmount(row.tAja7());

                        double adjCode1amt1 = Double.parseDouble(adjCode1amt1Str);
                        double adjCode1amt2 = Double.parseDouble(adjCode1amt2Str);
                        double adjCode1amt3 = Double.parseDouble(adjCode1amt3Str);
                        double adjCode1amt4 = Double.parseDouble(adjCode1amt4Str);
                        double adjCode1amt5 = Double.parseDouble(adjCode1amt5Str);
                        double adjCode1amt6 = Double.parseDouble(adjCode1amt6Str);
                        double adjCode1amt7 = Double.parseDouble(adjCode1amt7Str);

                        String adjCodeAmt = String.valueOf(adjCode1amt1 + adjCode1amt2 + adjCode1amt3 + adjCode1amt4 + adjCode1amt5 + adjCode1amt6 + adjCode1amt7);
                        b.adjustmentCodeAmt = adjCodeAmt;
                    }
                    b.adjustmentCodeDesc = getAdjustmentCodeDesc(b.adjustmentCode) + "(" + b.adjustmentCode + ")";
                    if (b.adjustmentCodeDesc.equals("")) {
                        if (!failOnReadError) MiscUtils.getLogger().debug("no description for b.adjustmentCode:" + b.adjustmentCode);
                    }
                }

                b.accountName = this.getProvider(b.userno, 0).getFullName();
                b.acctInit = this.getProvider(b.userno, 0).getInitials();
                b.payeeName = this.getProvider(b.payeeNo, 1).getInitials();
                b.provName = this.getProvider(b.apptDoctorNo, 1).getInitials();

                if (failOnReadError) {
                    // Preserve malformed rows and zero payments with adjustments. Summary formatting
                    // treats unusable payment amounts as zero without discarding valid adjustments.
                    if (!keepCsvPayment(b)) continue;
                    billSearch.justBillingMaster.add(b.billMasterNo);
                    billSearch.list.add(b);
                    billSearch.count++;
                    continue;
                }
                double dblAmount = Double.valueOf(b.amount).doubleValue();
                /**
                 * @todo Get rid of hard coded strings
                 */
                b.type = dblAmount > 0 ? "PMT" : "RFD";
                /**
                 * Ignore bill If the amount is 0
                 */
                if (dblAmount != 0) {
                    billSearch.justBillingMaster.add(b.billMasterNo);
                    billSearch.list.add(b);
                    billSearch.count++;
                }
            }
        } catch (MissingBcPaymentProviderException e) {
            throw e;
        } catch (Exception e) {
            reportReadFailure(e);
        }

        //Now we need to get the Private Payments
        if (!excludePrivate) {
            MSPReconcile.BillSearch privatePayments = failOnReadError
                    ? getPrivatePayments(account, payeeNo, providerNo, startDate, endDate)
                    : getPrivatePayments(account, payeeNo, providerNo, startDate, endDate, true);
            List<Object> privatePaymentsList = privatePayments.list;
            if (privatePaymentsList != null && !privatePaymentsList.isEmpty()) {
                billSearch.list.addAll(privatePaymentsList);
            }
        }
        return billSearch;
    }

    /**
     * Retrieves a list of all bills that were Paid by Privately
     *
     * @param account
     * @param payeeNo
     * @param providerNo
     * @param startDate
     * @param endDate
     * @return BillSearch
     */
    public MSPReconcile.BillSearch getPrivatePayments(String account, String payeeNo, String providerNo, String startDate, String endDate) {

        startDate = UtilMisc.replace(startDate, "-", "");

        endDate = UtilMisc.replace(endDate, "-", "");
        BillSearch billSearch = new BillSearch();

        billSearch.list = new ArrayList<Object>();

        try {

            for (PrivatePaymentRow row : billingmasterDao.findBcPrivatePayments(account, payeeNo, providerNo, startDate, endDate)) {
                MSPBill b = new MSPBill();
                b.billMasterNo = row.billingmasterNo();
                b.billingtype = row.billingtype();
                b.demoNo = row.demographicNo();
                b.demoName = row.demographicName();
                b.status = b.reason;
                b.serviceDate = row.serviceDate();
                b.apptDoctorNo = row.apptProviderNo();
                b.userno = row.providerNo();
                b.payeeNo = row.payeeNo();

                Provider actProv = this.getProvider(b.userno, 0);
                b.accountName = actProv.getFullName();
                b.acctInit = actProv.getInitials();

                b.payeeName = this.getProvider(b.payeeNo, 1).getInitials();
                b.provName = this.getProvider(b.apptDoctorNo, 0).getInitials();

                b.amount = row.amountReceived();
                b.paymentDate = failOnReadError && row.creationDate() == null ? "" : this.fmt.format(java.sql.Date.valueOf(row.creationDate()));
                b.paymentMethod = row.paymentTypeId();
                b.setPaymentMethodName(this.getPaymentMethodDesc(b.paymentMethod));
                if (failOnReadError) {
                    if (keepCsvPayment(b)) billSearch.list.add(b);
                    continue;
                }
                double dblAmount = UtilMisc.safeParseDouble(b.amount);
                b.type = dblAmount > 0 ? "PMT" : "RFD";
                if (dblAmount != 0) {
                    billSearch.list.add(b);
                }
            }
        } catch (Exception e) {
            reportReadFailure(e);
        }
        return billSearch;
    }

    /**
     * @Deprecated use method signature getPrivatePayments(String account, String payeeNo, String providerNo, String startDate, String endDate)
     */
    @Deprecated
    public MSPReconcile.BillSearch getPrivatePayments(String account, String payeeNo, String providerNo,
                                                      String startDate, String endDate, @SuppressWarnings("unused") boolean excludePrivate) {

        startDate = UtilMisc.replace(startDate, "-", "");

        endDate = UtilMisc.replace(endDate, "-", "");
        BillSearch billSearch = new BillSearch();
        billSearch.list = new ArrayList<Object>();

        try {

            for (PrivatePaymentRow row : billingmasterDao.findBcPrivatePayments(account, payeeNo, providerNo, startDate, endDate)) {
                MSPBill b = new MSPBill();
                b.billMasterNo = row.billingmasterNo();
                b.billingtype = row.billingtype();
                b.demoNo = row.demographicNo();
                b.demoName = row.demographicName();
                b.status = b.reason;
                b.serviceDate = row.serviceDate();
                b.apptDoctorNo = row.apptProviderNo();
                b.userno = row.providerNo();
                b.payeeNo = row.payeeNo();

                Provider actProv = this.getProvider(b.userno, 0);
                b.accountName = actProv.getFullName();
                b.acctInit = actProv.getInitials();

                b.payeeName = this.getProvider(b.payeeNo, 1).getInitials();
                b.provName = this.getProvider(b.apptDoctorNo, 0).getInitials();

                double amountReceived = Double.parseDouble(row.amountReceived());
//				double billAmount = Double.parseDouble(row.billAmount());
//				double gst = Double.parseDouble(row.gst());
                b.amount = "" + amountReceived;

//				b.setGst(new BigDecimal(billAmount == 0 ? 0 : (amountReceived * (gst / billAmount))).setScale(2, RoundingMode.HALF_UP).toString());
//				b.setGstNo(row.gstNo());

                b.paymentDate = this.fmt.format(java.sql.Date.valueOf(row.creationDate()));
                b.paymentMethod = row.paymentTypeId();
                b.setPaymentMethodName(this.getPaymentMethodDesc(b.paymentMethod));
                if (failOnReadError) new BigDecimal(b.amount);
                double dblAmount = UtilMisc.safeParseDouble(b.amount);
                b.type = dblAmount > 0 ? "PMT" : "RFD";
                if (dblAmount != 0) {
                    billSearch.list.add(b);
                }
            }
        } catch (Exception e) {
            reportReadFailure(e);
        }
        return billSearch;
    }

    /**
     * Returns a string description of a billing payment method
     *
     * @param id String
     * @todo This should actually be a cached lookup map to improve performance
     */
    private String getPaymentMethodDesc(String id) {
        BillingPaymentTypeDao dao = SpringUtils.getBean(BillingPaymentTypeDao.class);
        BillingPaymentType bpt = dao.find(ConversionUtils.fromIntString(id));
        if (bpt != null) {
            return bpt.getPaymentType();
        }
        return "";
    }

    /**
     * Returns the count of distinct values for the specified Bill field
     * Really just a convenience method for selecting distinct values without hitting the database multiple times
     *
     * @param bills     List
     * @param fieldName String
     * @return int
     * @todo This method should be generalized to count the fields of a collection of arbitrary beans
     */
    public int getDistinctFieldCount(List<Object> bills, String fieldName) {
        ArrayList<String> fieldValueList = new ArrayList<String>(); //a lookup list containing all values that have been counted
        int colSize = bills.size();
        for (int i = 0; i < colSize; i++) {
            MSPBill bill = (MSPBill) bills.get(i);
            String propValue = beanut.getPropertyValue(bill, fieldName);
            //disgregard previously counted field value
            if (!fieldValueList.contains(propValue)) {
                fieldValueList.add(propValue);
            }
        }
        return fieldValueList.size();
    }

    /**
     * Returns the total paid for a specific set of bill types
     *
     * @param bills  List
     * @param status String
     * @return Double
     */
    public Double getTotalPaidByStatus(List<Object> bills, String status) {
        int colSize = bills.size();
        double amt = 0.0;
        for (int i = 0; i < colSize; i++) {
            MSPBill bill = (MSPBill) bills.get(i);
            String beanStatus = beanut.getPropertyValue(bill, "status");

            if (beanStatus.equals(status)) {
                amt += Double.valueOf(bill.getAmount()).doubleValue();
            }
        }
        return Double.valueOf(amt);
    }

    /**
     * Returns the count of distinct values for the specified Bill field
     * Really just a convenience method for selecting distinct values without hitting the database multiple times
     *
     * @param bills  List
     * @param status String
     * @return int
     * @todo This method should be generalized to count the fields of a collection of arbitrary beans
     */
    public Integer getCountByStatus(List<MSPBill> bills, String status) {
        int colSize = bills.size();
        int cnt = 0;
        for (int i = 0; i < colSize; i++) {
            MSPBill bill = bills.get(i);
            String beanStatus = beanut.getPropertyValue(bill, "status");
            if (beanStatus.equals(status)) {
                cnt++;
            }
        }
        return Integer.valueOf(cnt);
    }

    /**
     * Returns detached MSP remittance rows for the specified payee and S21 remittance.
     *
     * @param payeeNo String
     * @return detached remittance rows
     */
    public List<RemittanceRow> getMSPRemittanceQuery(String payeeNo, String s21Id) {
        return billingmasterDao.findBcRemittance(payeeNo, s21Id);
    }

    /**
     * Returns a Provider instance according to the supplied providers number
     *
     * @param providerNo String - The UID of the providers in question
     * @param criteria   int - If criteria == 1, retrieve Provider by ohip_no else by provider_no
     * @return Provider
     * @todo This method belongs in a ProviderDAO type class
     */
    public Provider getProvider(String providerNo, int criteria) {
        Provider prov = new Provider();

        // providers numbers are varchars (strings)
        if (providerNo == null || providerNo.isEmpty()) {
            prov.setFirstName("");
            prov.setLastName("");
            return prov;
        }

        ProviderDao dao = SpringUtils.getBean(ProviderDao.class);
        io.github.carlos_emr.carlos.commn.model.Provider provider = null;
        boolean isSearchingProvidersByOhipNumber = criteria == 1;

        if (isSearchingProvidersByOhipNumber) {
            List<io.github.carlos_emr.carlos.commn.model.Provider> providersByOhip = dao.getBillableProvidersByOHIPNo(providerNo);

            if (providersByOhip != null) {
                provider = providersByOhip.get(0); // get the first entry only.
            }

        } else {
            provider = dao.getProvider(providerNo);
        }

        if (provider != null) {
            prov.setFirstName(provider.getFirstName());
            prov.setLastName(provider.getLastName());
        }

        return prov;
    }

    /**
     * Returns an ArrayList of all Provider instances with a provider_type == 'doctor'
     *
     * @return ArrayList
     * @todo This belongs in a ProviderDAO class
     */
    public List<Provider> getAllProviders() {
        ArrayList<Provider> list = new ArrayList<Provider>();
        ProviderDao dao = SpringUtils.getBean(ProviderDao.class);
        for (io.github.carlos_emr.carlos.commn.model.Provider p : dao.getProvidersByType("doctor")) {
            Provider prov = new Provider();
            prov.setFirstName(p.getFirstName());
            prov.setLastName(p.getLastName());
            prov.setProviderNo(p.getProviderNo());
            list.add(prov);
        }

        return list;
    }

    /**
     * Returns a String description of the specified adjustment code
     *
     * @param code String
     * @return String
     */
    public String getAdjustmentCodeDesc(String code) {
        TeleplanAdjCodesDao dao = SpringUtils.getBean(TeleplanAdjCodesDao.class);
        for (TeleplanAdjCodes c : dao.findByCode(code)) {
            return c.getAdjDesc();
        }
        return "";
    }

    public S21 getS21Record(String s21id) {
        TeleplanS21Dao dao = SpringUtils.getBean(TeleplanS21Dao.class);
        TeleplanS21 t = dao.find(ConversionUtils.fromIntString(s21id));
        if (t.getStatus() == 'D') {
            t = null;
        }

        S21 s21 = new S21();
        if (t != null) {
            s21.setPaymentDate(t.getPayment());
            s21.setPayeeNo(t.getPayeeNo());
            s21.setPayeeName(t.getPayeeName());
            s21.setAmtBilled(convertReportAmount(t.getAmountBilled()));
            s21.setAmtPaid(convertReportAmount(t.getAmountPaid()));
            s21.setCheque(convertReportAmount(t.getCheque()));
        }

        return s21;
    }

    /**
     * Returns a properly formed negative numeric value
     * If the supplied value doesn't represent a negative number it is simply returned
     *
     * @param value String
     * @return String
     * @todo complete documentation
     * io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile.convCurValue(
     */
    public static String convCurValue(String value) {
        BigDecimal curValue = new BigDecimal(0.0);
        if (value == null || value.equals("")) {
            return "0.0";
        }
        // Teleplan pads unpaid amounts with spaces; preserve the legacy zero fallback without an error.
        if (value.isBlank()) return "0";
        try {
            boolean isNeg = false;
            String ret = value;
            String lastDigit = ret.substring(ret.length() - 1, ret.length());
            String preDigits = ret.substring(0, ret.length() - 1);
            //If string isn't negative(negative values contain alphabetic last char)
            if (negValues.containsKey(lastDigit)) {
                lastDigit = negValues.getProperty(lastDigit);
                isNeg = true;
                ret = preDigits + lastDigit;
            }
            int dblValue = Double.valueOf(ret).intValue();
            if (isNeg) {
                dblValue = dblValue * -1;
            }

            double newDouble = dblValue * .01;
            curValue = new BigDecimal(newDouble).setScale(2, BigDecimal.ROUND_HALF_UP);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            return curValue.toString();
        }
        return curValue.toString();
    }

    /**
     * Returns true if the specified demographic has any private bill where the amount paid is less than the bill amount
     *
     * @param demographicNo String - The demographic number
     * @return boolean - Tru
     */
    public boolean patientHasOutstandingPrivateBill(String demographicNo) {
        BillingDao dao = SpringUtils.getBean(BillingDao.class);
        boolean ret = false;
        for (Object[] o : dao.findOutstandingBills(ConversionUtils.fromIntString(demographicNo),
                MSPReconcile.BILLTYPE_PRI, Arrays.asList(new String[]{"S", "D", "A"}))) {
            Billingmaster bm = (Billingmaster) o[0];
            String billingmaster_no = "" + bm.getBillingmasterNo();
            double amount = Double.parseDouble(bm.getBillAmount());
            return isPrivateBillItemOutstanding(billingmaster_no, amount);
        }

        return ret;
    }

    /**
     * Returns true if the specified bill item(billingmaster record) has an amount owing;
     *
     * @param billingmaster_no String
     * @return boolean
     */
    public boolean isPrivateBillItemOutstanding(String billingmaster_no, double amount) {
        double amountPaid = Double.valueOf(getAmountPaid(billingmaster_no, BILLTYPE_PRI)).doubleValue();
        if (!Double.isFinite(amountPaid) || !Double.isFinite(amount)) {
            throw new IllegalStateException("Private bill balance is unavailable");
        }
        return amountPaid < amount;
    }

    /**
     * Sets the billmaster record status to SETTLED if an amount isn't owing and the bill.
     * NOTE: Private bills are set to PAIDPRIVATE
     *
     * @param billingmasterNo String
     */
    public void settleIfBalanced(String billingmasterNo) {
        settleIfBalanced(billingmasterNo, status -> updateBillingMasterStatus(billingmasterNo, status));
    }

    /** A correction can apply the result to its locked claim instead of opening an independent update. */
    public void settleIfBalanced(String billingmasterNo, java.util.function.Consumer<String> setStatus) {
        BillingDao dao = SpringUtils.getBean(BillingDao.class);
        for (Object[] o : dao.findByBillingMasterNo(ConversionUtils.fromIntString(billingmasterNo))) {
            Billingmaster b = (Billingmaster) o[0];
            Billing b1 = (Billing) o[1];

            double dblAmtOwing = this.getAmountOwing(billingmasterNo, b.getBillAmount(), b1.getBillingtype());
            String strOwing = String.valueOf(dblAmtOwing);
            double amountOwing = Double.parseDouble(strOwing);
            if (amountOwing <= 0) {
                if (MSPReconcile.BILLTYPE_PRI.equals(b1.getBillingtype())) { // Warning: This was probably a bug, as row[0] referred to bill amount...
                    setStatus.accept(MSPReconcile.PAIDPRIVATE);
                } else {
                    setStatus.accept(MSPReconcile.SETTLED);
                }
            } else {
                log.debug("amount owing is less than or equal to 0");
            }
        }
    }

    /**
     * Settles all bills paid by MSP that have an explanatory code of 'BG'
     * Bills of this type were paid an amount that was different from the original bill amount.
     * Therefore, an 'Internal Adjustment' is applied to the difference in order to ensure that the
     * amount owing is $0.00.
     */
    public void settleBGBills() {
        List<Integer> skipped = settleBGBillsWithReport();
        if (!skipped.isEmpty()) {
            log.warn("Skipped {} BG adjustments with missing billing records", skipped.size());
        }
    }

    /** Returns billing line numbers needing reconciliation after the other claims have run. */
    public List<Integer> settleBGBillsWithReport() {
        List<Integer> skipped = new ArrayList<>();
        //get all bills with explanation of type 'BG'
        TeleplanS00Dao sDao = SpringUtils.getBean(TeleplanS00Dao.class);
        BillingmasterDAO bDao = SpringUtils.getBean(BillingmasterDAO.class);
        //for each bill, get amount owing
        for (TeleplanS00 s : sDao.findBgs()) {
            int billingmaster_no = UtilMisc.safeParseInt(s.getOfficeNo());
            Billingmaster billingMaster = bDao.getBillingmaster(billingmaster_no);
            if (billingmaster_no > 0 && billingMaster == null) {
                skipped.add(billingmaster_no);
                continue;
            }
            //if billingmaster_no = 0 indicates corrupt record id
            if (shouldMakeInternalAdjustment(billingmaster_no, billingMaster)) {
                String strBmNo = String.valueOf(billingmaster_no);
                double parseAmt = UtilMisc.safeParseDouble(s.getBillAmount()) * .01; //ensure correct decimal position
                double amountOwing = this.getAmountOwing(strBmNo, String.valueOf(parseAmt), "");
                //if the the amount owing is not zero
                if (amountOwing != 0) {
                    //then apply an adjustment that is equal to the difference
                    try {
                        dao.createBillingHistoryArchive(strBmNo, amountOwing, MSPReconcile.PAYTYPE_IA);
                    } catch (BillingHistoryDAO.MissingBillingLineException missingLine) {
                        skipped.add(billingmaster_no);
                        continue;
                    }
                    settleIfBalanced(strBmNo);
                }
            }
        }
        return skipped;
    }

    private boolean shouldMakeInternalAdjustment(int billingMasterNumber,
                                                 Billingmaster billingMaster) {
        return billingMasterNumber != 0
                && billingMaster != null
                && "E".equals(billingMaster.getBillingstatus());
    }
}
