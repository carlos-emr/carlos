/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.StringUtils;

import org.apache.commons.lang3.math.NumberUtils;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
/**
 * Legacy BC billing form backing bean.
 *
 * <p>The billing controllers fill this object for JSP rendering and billing
 * calculations. Keep request handling and privilege checks in the controllers
 * and database work in the services when changing this flow.</p>
 */


public class BillingBillingManager implements Serializable {
    private String billTtype;
    private String gstPercent = readCurrentGstPercent();

    private static String readCurrentGstPercent() {
        BigDecimal v = SpringUtils.getBean(GstSettingsService.class).getCurrentPercent();
        return v == null ? "" : v.toPlainString();
    }

    public BillingItem[] getBillingItem(String[] service, String service1, String service2, String service3, String service1unit, String service2unit, String service3unit) {
        BillingItem[] arr = {};

        String service_code;
        double units;
        ArrayList<BillingItem> lst = new ArrayList<BillingItem>();
        BillingItem billingitem;

        lst = getDups2(service, service1, service2, service3, service1unit, service2unit, service3unit);

        BillingServiceDao dao = SpringUtils.getBean(BillingServiceDao.class);
        for (int i = 0; i < lst.size(); i++) {
            BillingItem bi = lst.get(i);
            service_code = bi.service_code;
            units = bi.units;

            for (BillingService bs : dao.findByServiceCode(service_code)) {
                billingitem = new BillingItem(bs.getServiceCode(), bs.getDescription(), bs.getValue(), bs.getPercentage(), units);
                lst.add(billingitem);
            }
        }

        arr = lst.toArray(arr);

        return arr;
    }

    public ArrayList<BillingItem> getBillView(String billing_no) {
        ArrayList<BillingItem> billingItemsArray = new ArrayList<BillingItem>();

        BillingDao dao = SpringUtils.getBean(BillingDao.class);

        ///is msp or wcb?
        String billingType = "";
        Billing billing = dao.find(ConversionUtils.fromIntString(billing_no));
        if (billing != null) {
            billingType = billing.getBillingtype();
        }

        BillingmasterDAO masterDao = SpringUtils.getBean(BillingmasterDAO.class);
        List<Billingmaster> masters = masterDao.getBillingmasterByBillingNo(ConversionUtils.fromIntString(billing_no));

        for (Billingmaster m : masters) {
            String billingCode = "";
            String billingUnit = "";

            if (billingType.equals("WCB")) {
                WCB wcb = masterDao.getWcbByBillingNo(ConversionUtils.fromIntString(billing_no));

                if (wcb != null) {
                    billingCode = wcb.getW_feeitem();
                    billingUnit = "1";
                }
            }
            if (billingCode.equals("")) {
                billingCode = m.getBillingCode();
                billingUnit = m.getBillingUnit();
            }
            BillingItem billingItem = new BillingItem(billingCode, 0);
            billingItem.units = NumberUtils.toDouble(billingUnit, 0);
            double gst = 0.0;
            // Not the list price: a saved bill is shown with its own amount, whatever the fee list holds by now.
            billingItem.describe(this.billTtype, gst / (m.getBillAmountAsDouble() - gst) * 100);
            billingItem.savedAmount = m.getBillAmountAsDouble();
            billingItem.lineTotal = billingItem.savedAmount;
            billingItem.gstFlag = false;
            if (billingItem.units != 0) {
                billingItem.price = ((billingItem.lineTotal - gst) / billingItem.units);
            } else
                billingItem.price = 0.00;
            billingItem.setLineNo(m.getBillingmasterNo());
            billingItem.setBillingNo(String.valueOf(m.getBillingNo()));

            billingItemsArray.add(billingItem);
        }

        return billingItemsArray;
    }

    public ArrayList<BillingItem> getDups(String[] service, String service1, String service2, String service3, String service1unit, String service2unit, String service3unit) {
        ArrayList<String> lst = new ArrayList<String>();
        for (int i = 0; i < service.length; i++) {
            lst.add(service[i]);
        }
        if (service1.compareTo("") != 0) {
            if (service1unit.compareTo("") == 0) {
                service1unit = "1";
            }
            for (int j = 0; j < Integer.parseInt(service1unit); j++) {
                lst.add(service1);
            }
        }
        if (service2.compareTo("") != 0) {
            if (service2unit.compareTo("") == 0) {
                service2unit = "1";
            }
            for (int k = 0; k < Integer.parseInt(service2unit); k++) {
                lst.add(service2);
            }
        }
        if (service3.compareTo("") != 0) {
            if (service3unit.compareTo("") == 0) {
                service3unit = "1";
            }
            for (int l = 0; l < Integer.parseInt(service3unit); l++) {
                lst.add(service3);
            }
        }

        ArrayList<BillingItem> billingItemsArray = new ArrayList<BillingItem>();
        for (int i = 0; i < lst.size(); i++) {
            String code = lst.get(i);
            BillingItem b = isBilled(billingItemsArray, code);
            if (b == null) {
                BillingItem billingItem = new BillingItem(code, "1");
                billingItem.fill(this.billTtype);
                billingItemsArray.add(billingItem);
            } else {
                b.addUnits(1);
            }
        }

        return billingItemsArray;

    }

    private BillingItem isBilled(ArrayList<BillingItem> ar, String code) {
        for (int i = 0; i < ar.size(); i++) {
            BillingItem bi = ar.get(i);
            if (bi.service_code.equals(code)) {
                return bi;
            }
        }
        return null;
    }

    public ArrayList<BillingItem> getDups2(String[] service, String service1, String service2, String service3, String service1unit, String service2unit, String service3unit) {
        ArrayList<BillingItem> billingItemsArray = new ArrayList<BillingItem>();
        for (int i = 0; i < service.length; i++) {
            addBillItem(billingItemsArray, service[i], "1");
        }
        if (service1.compareTo("") != 0) {
            if (service1unit.compareTo("") == 0) {
                service1unit = "1";
            }
            //int numUnit = Integer.parseInt(service1unit);
            addBillItem(billingItemsArray, service1, service1unit);

        }
        if (service2.compareTo("") != 0) {
            if (service2unit.compareTo("") == 0) {
                service2unit = "1";
            }
            //int numUnit = Integer.parseInt(service2unit);
            addBillItem(billingItemsArray, service2, service2unit);

        }
        if (service3.compareTo("") != 0) {
            if (service3unit.compareTo("") == 0) {
                service3unit = "1";
            }
            //int numUnit = Integer.parseInt(service3unit);
            addBillItem(billingItemsArray, service3, service3unit);
        }

        return billingItemsArray;

    }

    private BillingItem addBillItem(ArrayList<BillingItem> ar, String code, String serviceUnits) {
        boolean newCode = true;
        BillingItem bi = null;
        for (int i = 0; i < ar.size(); i++) {
            bi = ar.get(i);
            if (bi.service_code.equals(code)) {
                newCode = false;
                bi.addUnits(serviceUnits);
                i = ar.size();
            }
        }
        if (newCode) {
            bi = new BillingItem(code, serviceUnits);
            bi.fill(this.billTtype);
            ar.add(bi);
        }
        return bi;
    }

    public String getGrandTotal(ArrayList<BillingItem> ar) {
        double grandtotal = 0.00;
        for (int i = 0; i < ar.size(); i++) {
            BillingItem bi = ar.get(i);
            grandtotal += bi.getLineTotal();
            MiscUtils.getLogger().debug("total:" + grandtotal);
        }
        BigDecimal bdFee = new BigDecimal(grandtotal).setScale(2, BigDecimal.ROUND_HALF_UP);
        return bdFee.toString();

    }

    /** A service code whose price in the fee list is not an amount; it cannot be billed until that is corrected. */
    public static final class UnreadablePriceException extends IllegalArgumentException {
        private final String serviceCode;

        public UnreadablePriceException(String serviceCode, Throwable cause) {
            super("No readable price on BC service " + LogSafe.sanitizeForDisplay(serviceCode), cause);
            this.serviceCode = serviceCode;
        }

        /** The code as the fee list holds it, for a message that tells the user which price to correct. */
        public String getServiceCode() {
            return serviceCode;
        }
    }

    public class BillingItem implements Serializable {

        String service_code;
        String description;
        double price;
        double percentage;
        double units;
        double lineTotal;
        /** The amount of a saved line, or null while the bill is being made. */
        Double savedAmount;
        boolean gstFlag = false;
        double gstTotal = 0;
        int lineNo;
        String billingNo;

        public BillingItem(String service_code, String description, String price1, String percentage1, double units1) {
            this.service_code = service_code;
            this.description = description;
            this.price = Double.parseDouble(price1);
            this.percentage = Double.parseDouble(percentage1);
            this.units = units1;
        }

        public BillingItem(String service_code, String units1) {
            this.service_code = service_code;
            this.units = Double.parseDouble(units1);
        }

        public BillingItem(String service_code, String units1, double gst) {
            this.service_code = service_code;
            this.units = Double.parseDouble(units1);
            this.gstTotal = gst;
        }

        public BillingItem(String service_code, int units1) {
            this.service_code = service_code;
            this.units = units1;
        }

        public void addUnits(int num) {
            units += num;
        }

        public void addUnits(String num) {
            units += (num.compareTo("") != 0) ? Double.parseDouble(num) : 0;
        }

        public String getServiceCode() {
            return service_code;
        }

        public String getDescription() {
            return description;
        }

        public double getUnit() {
            return units;
        }

        public String getDispPrice() {
            BigDecimal bdFee = new BigDecimal(price).setScale(2,
                    //BigDecimal.ROUND_HALF_UP);
                    RoundingMode.HALF_UP);
            MiscUtils.getLogger().debug("price" + price + " fee" + bdFee.toString());
            return bdFee.toString();
        }

        public double getPrice() {
            return price;
        }

        public double getPercentage() {
            return percentage;
        }

        public void setLineNo(int lineNo) {
            this.lineNo = lineNo;
        }

        /**
         * The bill this line was saved under. A private receipt combines several bills (one per
         * service line), so a line's bill is not always the receipt's first bill.
         *
         * @param billingNo the line's own {@code billing_no}
         */
        public void setBillingNo(String billingNo) {
            this.billingNo = billingNo;
        }

        /**
         * @return the line's own {@code billing_no}, or null for a line built before it was saved
         */
        public String getBillingNo() {
            return this.billingNo;
        }

        public int getLineNo() {
            return this.lineNo;
        }

        /**
         * Fills in the service code's description, tax and list price.
         *
         * @throws UnreadablePriceException if the fee list holds no amount as its price
         */
        public void fill(String billType) {
            BillingService service = describe(billType, null);
            if (service != null) {
                try {
                    this.price = new BigDecimal(StringUtils.noNull(service.getValue()).trim()).doubleValue();
                } catch (NumberFormatException notAnAmount) {
                    throw new UnreadablePriceException(service.getServiceCode(), notAnAmount);
                }
            }
        }

        // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
        @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
        private BillingService describe(String billType, Double percentage) {
            BillingServiceDao dao = SpringUtils.getBean(BillingServiceDao.class);
            List<BillingService> bss = null;
            //make sure to load private fee if required,but default to MSP fee if Private fee unavailable
            if ("pri".equalsIgnoreCase(billType)) {
                bss = dao.findByServiceCodes(Arrays.asList(new String[]{service_code, "A" + service_code}));
            } else {
                bss = dao.findByServiceCode(service_code);
            }

            if (bss.size() > 0) {
                BillingService bs = bss.get(0);
                this.description = bs.getDescription();

                try {
                    this.gstFlag = bs.getGstFlag() && (StringUtils.filled(gstPercent) || percentage != null);
                    if (this.gstFlag) {
                        this.percentage = percentage != null ? percentage : Double.parseDouble(gstPercent);
                    } else if (StringUtils.filled(bs.getPercentage())) {
                        this.percentage = Double.parseDouble(bs.getPercentage());
                    } else {
                        this.percentage = 100.00;
                    }
                } catch (NumberFormatException eNum) {
                    throw new IllegalArgumentException(
                            "BC BillingBillingManager: invalid percentage on service "
                                    + LogSafe.sanitizeForDisplay(bs.getServiceCode())
                                    + " (gstPercent=" + LogSafe.sanitizeForDisplay(gstPercent)
                                    + ", bsPercentage=" + LogSafe.sanitizeForDisplay(bs.getPercentage()) + ")",
                            eNum);
                }
                return bs;
            }
            return null;
        }

        public double getLineTotal() {
            if (savedAmount != null) {
                // Not price times quantity: older and imported lines can have an amount but no quantity.
                this.lineTotal = savedAmount;
                return lineTotal;
            }

            this.lineTotal = price * units;
            if (percentage < 100 && this.gstFlag) {
                this.gstTotal = (this.lineTotal * percentage / 100);
                this.lineTotal += this.gstTotal;
            }
            return lineTotal;
        }

        public boolean isGstFlag() {
            return gstFlag;
        }

        public double getGstTotal() {
            return gstTotal;
        }

        public String getDispGstTotal() {
            BigDecimal bdFee = new BigDecimal("" + gstTotal).setScale(2, RoundingMode.HALF_UP);
            return bdFee.toString();
        }

        public String getDispLineTotal() {
            BigDecimal bdFee = new BigDecimal("" + lineTotal).setScale(2, RoundingMode.HALF_UP);
            return bdFee.toString();
        }
    }

    public void setBillTtype(String billTtype) {
        this.billTtype = billTtype;
    }

    public String getBillTtype() {
        return billTtype;
    }
}
