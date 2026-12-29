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

/**
 * The fields of a request to {@link SaveBillingPreferencesController}.
 *
 * @since 2026-12-29
 */
public class SaveBillingPreferencesForm {

    // Core provider and billing identifiers
    /** Provider number for whom preferences are being saved */
    private String providerNo;

    /** Referral number for billing purposes */
    private String referral;

    /** Default payee provider number for this provider's billing */
    private String payeeProviderNo;

    // GST preferences
    /** GST number for billing */
    private String gstNo;

    /** Whether to use the clinic's GST number instead of provider-specific GST */
    private boolean useClinicGstNo;

    // Referral preferences
    /** Whether to automatically populate referral information in billing forms */
    private boolean autoPopulateRefer;

    // Invoice payee display preferences
    /** Custom text to display for payee info when this provider is referenced as a payee on an invoice */
    private String invoicePayeeInfo;

    /** Whether to display clinic information on invoices where this provider is the payee */
    private boolean invoicePayeeDisplayClinicInfo;

    // Default billing form preferences
    /** Default billing form to use for this provider */
    private String defaultBillingForm;

    /** Form code for billing */
    private String formCode;

    /** Description of the billing form */
    private String description;

    // Default billing provider preference
    /** Default billing provider number to use when creating bills */
    private String defaultBillingProvider;

    // Default Teleplan service location preference (BC-specific)
    /** Default Teleplan service location code (visit type) for BC MSP billing */
    private String defaultServiceLocation;

    public String getProviderNo() {

        return providerNo;
    }

    public void setProviderNo(String providerNo) {

        this.providerNo = providerNo;
    }

    public void setReferral(String referral) {
        this.referral = referral;
    }

    public void setPayeeProviderNo(String payeeProviderNo) {
        this.payeeProviderNo = payeeProviderNo;
    }

    public String getReferral() {
        return referral;
    }

    public String getPayeeProviderNo() {
        return payeeProviderNo;
    }

    public String getGstNo() {
        return gstNo;
    }

    public void setGstNo(String gstNo) {
        this.gstNo = gstNo;
    }

    public boolean isUseClinicGstNo() {
        return useClinicGstNo;
    }

    public void setUseClinicGstNo(boolean useClinicGstNo) {
        this.useClinicGstNo = useClinicGstNo;
    }

    public String getInvoicePayeeInfo() {
        return invoicePayeeInfo;
    }

    public void setInvoicePayeeInfo(String invoicePayeeInfo) {
        this.invoicePayeeInfo = invoicePayeeInfo;
    }

    public boolean isInvoicePayeeDisplayClinicInfo() {
        return invoicePayeeDisplayClinicInfo;
    }

    public void setInvoicePayeeDisplayClinicInfo(boolean invoicePayeeDisplayClinicInfo) {
        this.invoicePayeeDisplayClinicInfo = invoicePayeeDisplayClinicInfo;
    }

    public String getDefaultBillingForm() {
        return defaultBillingForm;
    }

    public void setDefaultBillingForm(String defaultBillingForm) {
        this.defaultBillingForm = defaultBillingForm;
    }

    public String getFormCode() {
        return formCode;
    }

    public void setFormCode(String formCode) {
        this.formCode = formCode;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getDefaultBillingProvider() {
        return defaultBillingProvider;
    }

    public void setDefaultBillingProvider(String defaultBillingProvider) {
        this.defaultBillingProvider = defaultBillingProvider;
    }

    public String getDefaultServiceLocation() {
        return defaultServiceLocation;
    }

    public void setDefaultServiceLocation(String defaultServiceLocation) {
        this.defaultServiceLocation = defaultServiceLocation;
    }

    public boolean isAutoPopulateRefer() {
        return autoPopulateRefer;
    }

    public void setAutoPopulateRefer(boolean autoPopulateRefer) {
        this.autoPopulateRefer = autoPopulateRefer;
    }
}
