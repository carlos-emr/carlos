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
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.billings.dto.BillingONCListItemDTO;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import io.github.carlos_emr.carlos.util.DateUtils;

import java.io.InputStream;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * @author mweston4
 */
@Service
public class BillingONManager {
    private static final String BILLING_INVOICE_EMAIL_PROPERTIES_FILE = "/billing_invoice_email.properties";

    @Autowired
    private BillingONCHeader1Dao billingONCHeader1Dao;

    @Autowired
    private BillingONExtDao billingONExtDao;

    @Autowired
    private ClinicDAO clinicDAO;

    @Autowired
    private DemographicDao demographicDao;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    protected static Properties emailProperties = getBillingEmailProperties();

    private static Properties getBillingEmailProperties() {

        Properties p = new Properties();
        InputStream is = null;
        try {
            is = BillingONManager.class.getResourceAsStream(BILLING_INVOICE_EMAIL_PROPERTIES_FILE);
            p.load(is);
        } catch (java.io.IOException e) {
            MiscUtils.getLogger().error("Error reading properties file : " + BILLING_INVOICE_EMAIL_PROPERTIES_FILE, e);
        } finally {
            try {
                if (is != null) is.close();
            } catch (java.io.IOException e) {
                MiscUtils.getLogger().error("Error closing properties file : " + BILLING_INVOICE_EMAIL_PROPERTIES_FILE, e);
            }
        }
        return (p);
    }

    /*
     * This method is deprecated because EmailUtilOld.java has been removed.
     * Currently, a new email feature (EmailManager.java) is in production.
     *
     * TODO: Once the new emailing feature is fully implemented, refactor and update this method to make it compatible with the latest email handling in EmailManager.java.
     */
    @Deprecated
    public void sendInvoiceEmailNotification(Integer invoiceNo, Locale locale) {
        throw new UnsupportedOperationException("This method is no longer supported.");
        // BillingONCHeader1 billingONCHeader1 = billingONCHeader1Dao.find(invoiceNo);   
        // if (billingONCHeader1 != null) {
        //     Integer demoNo = billingONCHeader1.getDemographicNo();
        //     Demographic demographic = demographicDao.getDemographic(String.valueOf(demoNo));
        //     String emailAddress = demographic.getEmail();

        //     if (EmailUtilsOld.isValidEmailAddress(emailAddress)) {
        //         Clinic clinic = clinicDAO.getClinic();

        //         //Get Due Date of Invoice
        //         String dueDateStr="";
        //         if (CarlosProperties.getInstance().hasProperty("invoice_due_date")) {
        //             BillingONExt dueDateExt = billingONExtDao.getDueDate(billingONCHeader1);
        //             if (dueDateExt != null) {
        //                 dueDateStr = dueDateExt.getValue();
        //             } else {
        //                 Integer numDaysTilDue = Integer.parseInt(CarlosProperties.getInstance().getProperty("invoice_due_date", "0")); 
        //                 Date serviceDate = billingONCHeader1.getBillingDate();
        //                 dueDateStr = DateUtils.sumDate(serviceDate, numDaysTilDue, locale);
        //             }  
        //         }

        //         BillingONService billingONService = (BillingONService) SpringUtils.getBean(BillingONService.class);
        //         BigDecimal bdBalance = billingONService.calculateBalanceOwing(invoiceNo);

        //         //Compile email                    
        //         VelocityContext velocityContext = VelocityUtils.createVelocityContextWithTools();
        //         velocityContext.put("clinic", clinic);
        //         velocityContext.put("demographic", demographic);
        //         velocityContext.put("billingONCHeader1", billingONCHeader1);

        //         String startHour = emailProperties.getProperty("clinic_open_hour","");
        //         velocityContext.put("start_hour",startHour);

        //         String endHour = emailProperties.getProperty("clinic_close_hour","");
        //         velocityContext.put("end_hour",endHour);

        //         velocityContext.put("date_due", dueDateStr);
        //         velocityContext.put("balance_owing",NumberFormat.getCurrencyInstance().format(bdBalance));

        //         InputStream is = null;
        //         String emailTemplate = null;
        //         try {
        //             is = BillingONManager.class.getResourceAsStream(BILLING_INVOICE_EMAIL_TEMPLATE_FILE);
        //             emailTemplate = IOUtils.toString(is);
        //         } 
        //         catch (java.io.IOException e) {
        //             MiscUtils.getLogger().error("Cannot read billing invoices email template:",e);
        //         } 
        //         finally {
        //             try {
        //                 if (is != null) is.close();
        //             } 
        //             catch (java.io.IOException e) {
        //                 MiscUtils.getLogger().error("Cannot close billing invoice email template:",e);
        //             }
        //         }
        //         String fromAddress = emailProperties.getProperty("from_address","");
        //         String emailSubject = emailProperties.getProperty("billing_invoice_subject","");
        //         String mergedSubject = VelocityUtils.velocityEvaluate(velocityContext, emailSubject);
        //         String mergedBody = VelocityUtils.velocityEvaluate(velocityContext, emailTemplate);

        //         try {
        //                 EmailUtilsOld.sendEmail(emailAddress, demographic.getFormattedName(), fromAddress, clinic.getClinicName(), mergedSubject, mergedBody, null);
        //         } catch (EmailException e) {
        //                 MiscUtils.getLogger().error("Unexpected error.", e);
        //         }
        //     } else {
        //         MiscUtils.getLogger().warn("Email Address is invalid:" + emailAddress + " for DemoNo:" + demographic.getDemographicNo());
        //     }    
        // }
        // else {
        //     MiscUtils.getLogger().error("Cannot find BillingONCHeader1 JPA entity for Invoice No." + invoiceNo + ". Email not sent");
        // }  
    }

    /**
     * Appends a localized "printed" comment to the given billing invoice header in a transaction.
     *
     * @param invoiceNo Integer the Ontario billing invoice number
     * @param locale Locale the locale used for message and timestamp formatting
     */
    @Transactional
    public void addPrintedBillingComment(Integer invoiceNo, Locale locale) {
        String printedMsg = LocaleUtils.getMessage(locale, "billing.billing3rdInv.msgPrinted");
        addBillingComment(printedMsg, invoiceNo, locale);
    }

    /**
     * Appends a localized "emailed" comment to the given billing invoice header in a transaction.
     *
     * @param invoiceNo Integer the Ontario billing invoice number
     * @param locale Locale the locale used for message and timestamp formatting
     */
    @Transactional
    public void addEmailedBillingComment(Integer invoiceNo, Locale locale) {
        String emailedMsg = LocaleUtils.getMessage(locale, "billing.billing3rdInv.msgEmailed");
        addBillingComment(emailedMsg, invoiceNo, locale);
    }

    /**
     * Returns lightweight Ontario billing DTOs for a demographic. Enforces
     * {@code _billing} read privilege and writes a synchronous audit log entry.
     *
     * @param loggedInInfo LoggedInInfo the logged-in user context
     * @param demographicNo Integer the patient demographic number
     * @return List&lt;BillingONCListItemDTO&gt; of active billing records ordered by billing date descending
     * @throws SecurityException if the caller lacks {@code _billing} read privilege
     * @since 2026-04-12
     */
    public List<BillingONCListItemDTO> getBillingDTOs(LoggedInInfo loggedInInfo, Integer demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        List<BillingONCListItemDTO> results = billingONCHeader1Dao.findBillingDTOsByDemographicNo(demographicNo);
        LogAction.addLogSynchronous(loggedInInfo, "BillingONManager.getBillingDTOs",
                "demographicNo=" + demographicNo);
        return results;
    }

    private void addBillingComment(String comment, Integer invoiceNo, Locale locale) {
        BillingONCHeader1 billingONCHeader1 = billingONCHeader1Dao.find(invoiceNo);
        //Log that we printed the invoice in billing comments
        String existingComment = billingONCHeader1.getComment();
        StringBuilder sb = new StringBuilder(existingComment == null ? "" : existingComment.trim());

        if (!sb.toString().isEmpty()) {
            sb.append("\n");
        }

        billingONCHeader1.setComment(sb.append(comment).append(": ").append(DateUtils.formatDateTime(new Date(), locale)).toString());
        billingONCHeader1Dao.merge(billingONCHeader1);
    }
}
