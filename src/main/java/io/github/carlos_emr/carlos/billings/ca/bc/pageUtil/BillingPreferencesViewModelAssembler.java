/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * Modifications by CARLOS Contributors, 2026: derived from billingPreferences.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;
import java.util.Objects;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.privateBilling.BcPayeeAndClinicDisplayResolver;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link BillingPreferencesViewModel} for {@code billing/CA/BC/billingPreferences.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class BillingPreferencesViewModelAssembler {

    private final PropertyDao propertyDao;
    private final BillingPreferencesDAO billingPreferencesDao;
    private final BcPayeeAndClinicDisplayResolver payeeAndClinicResolver;
    private final ClinicDAO clinicDao;

    /**
     * Constructs the assembler with its persistence and resolver collaborators.
     *
     * @param propertyDao            PropertyDao for provider and global auto-populate flags
     * @param billingPreferencesDao  BillingPreferencesDAO for stored provider billing preferences
     * @param payeeAndClinicResolver BcPayeeAndClinicDisplayResolver for preview blocks
     * @param clinicDao              ClinicDAO for loading default clinic contact details
     */
    public BillingPreferencesViewModelAssembler(
            PropertyDao propertyDao,
            @Qualifier("billingPreferencesDAO") BillingPreferencesDAO billingPreferencesDao,
            BcPayeeAndClinicDisplayResolver payeeAndClinicResolver,
            ClinicDAO clinicDao) {
        this.propertyDao = Objects.requireNonNull(propertyDao);
        this.billingPreferencesDao = Objects.requireNonNull(billingPreferencesDao);
        this.payeeAndClinicResolver = Objects.requireNonNull(payeeAndClinicResolver);
        this.clinicDao = Objects.requireNonNull(clinicDao);
    }

    /**
     * Builds the preview and flag model for the signed-in provider.
     *
     * @param user LoggedInInfo the signed-in user
     * @return BillingPreferencesViewModel for rendering {@code billingPreferences.jsp}
     */
    @Transactional(readOnly = true)
    public BillingPreferencesViewModel assemble(LoggedInInfo user) {
        String providerNo = resolveProviderNo(user);
        BillingPreference billingPreference = billingPreferencesDao.getUserBillingPreference(providerNo);
        boolean autoPopulateRefer = propertyDao.isActiveBooleanProperty(
                Property.PROPERTY_KEY.auto_populate_refer, providerNo);
        boolean globalAutoPopulateRefer = isGlobalAutoPopulateReferEnabled();
        String examplePayeeInfo = Objects.toString(
                payeeAndClinicResolver.resolvePayeeInfo(billingPreference, providerNo, false), "");
        boolean displayClinicInfo = payeeAndClinicResolver.shouldDisplayClinicInfo(providerNo);
        BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock clinicBlock = displayClinicInfo
                ? payeeAndClinicResolver.resolveClinicDisplay(new ClinicDataSnapshot(clinicDao.getClinic()))
                : null;
        return new BillingPreferencesViewModel(
                autoPopulateRefer,
                globalAutoPopulateRefer,
                displayClinicInfo,
                examplePayeeInfo,
                clinicBlock != null && clinicBlock.custom(),
                clinicBlock == null ? "" : Objects.toString(clinicBlock.customText(), ""),
                clinicBlock == null ? "" : Objects.toString(clinicBlock.clinicName(), ""),
                clinicBlock == null ? "" : Objects.toString(clinicBlock.addressLine(), ""),
                clinicBlock == null ? "" : Objects.toString(clinicBlock.phone(), ""),
                clinicBlock == null ? "" : Objects.toString(clinicBlock.fax(), ""),
                Property.PROPERTY_VALUE.clinicdefault.name());
    }

    private static String resolveProviderNo(LoggedInInfo user) {
        if (user == null) {
            return "";
        }
        if (user.getLoggedInProvider() != null && user.getLoggedInProvider().getProviderNo() != null) {
            return user.getLoggedInProvider().getProviderNo();
        }
        return Objects.toString(user.getLoggedInProviderNo(), "");
    }

    private boolean isGlobalAutoPopulateReferEnabled() {
        List<Property> propertyList = propertyDao.findGlobalByName("auto_populate_refer");
        if (propertyList == null) {
            return false;
        }
        for (Property property : propertyList) {
            if (property != null && "true".equalsIgnoreCase(property.getValue())) {
                return true;
            }
        }
        return false;
    }
}
