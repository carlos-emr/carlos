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

import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeResolver;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.util.StringUtils;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
/**
 * Legacy BC billing form backing bean.
 *
 * <p>The billing controllers fill this object for JSP rendering and billing
 * calculations. Keep request handling and privilege checks in the controllers
 * and database work in the services when changing this flow.</p>
 */


public class BillingBillingManager implements Serializable {
    private final transient BillingServiceDao billingServiceDao;
    private String billTtype;
    private String gstPercent;

    /**
     * Creates a BC billing manager backed by the supplied tax settings and fee schedule DAO.
     *
     * @param gstSettingsService GstSettingsService used to read the current GST percentage
     * @param billingServiceDao BillingServiceDao used to look up BC billing service fees
     */
    public BillingBillingManager(GstSettingsService gstSettingsService, BillingServiceDao billingServiceDao) {
        this.billingServiceDao = billingServiceDao;
        BigDecimal v = gstSettingsService == null ? null : gstSettingsService.getCurrentPercent();
        this.gstPercent = v == null ? "" : v.toPlainString();
    }

    /**
     * Makes the lines of a bill. A code that is entered twice becomes one line with the units of both.
     *
     * @param day the day of the service, which decides the fee of each code
     */
    public ArrayList<BillingItem> getDups2(LocalDate day, String service1, String service2, String service3, String service1unit, String service2unit, String service3unit) {
        ArrayList<BillingItem> billingItemsArray = new ArrayList<BillingItem>();
        if (service1.compareTo("") != 0) {
            if (service1unit.compareTo("") == 0) {
                service1unit = "1";
            }
            //int numUnit = Integer.parseInt(service1unit);
            addBillItem(billingItemsArray, service1, service1unit, day);

        }
        if (service2.compareTo("") != 0) {
            if (service2unit.compareTo("") == 0) {
                service2unit = "1";
            }
            //int numUnit = Integer.parseInt(service2unit);
            addBillItem(billingItemsArray, service2, service2unit, day);

        }
        if (service3.compareTo("") != 0) {
            if (service3unit.compareTo("") == 0) {
                service3unit = "1";
            }
            //int numUnit = Integer.parseInt(service3unit);
            addBillItem(billingItemsArray, service3, service3unit, day);
        }

        return billingItemsArray;

    }

    private BillingItem addBillItem(ArrayList<BillingItem> ar, String code, String serviceUnits, LocalDate day) {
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
            bi.fill(this.billTtype, day);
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
        boolean gstFlag = false;
        double gstTotal = 0;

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

        /**
         * Fills in the service code's description, tax and list price, as {@link BcFeeResolver} finds them.
         *
         * @param day the day of the service
         * @throws UnreadablePriceException if the fee list holds no amount as its price
         */
        public void fill(String billType, LocalDate day) {
            BillingService service = describe(billType, day);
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
        private BillingService describe(String billType, LocalDate day) {
            BillingService bs = new BcFeeResolver(billingServiceDao)
                    .feeOfBill(service_code, "pri".equalsIgnoreCase(billType), day).orElse(null);
            if (bs != null) {
                this.description = bs.getDescription();

                try {
                    this.gstFlag = bs.getGstFlag() && StringUtils.filled(gstPercent);
                    if (this.gstFlag) {
                        this.percentage = Double.parseDouble(gstPercent);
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
