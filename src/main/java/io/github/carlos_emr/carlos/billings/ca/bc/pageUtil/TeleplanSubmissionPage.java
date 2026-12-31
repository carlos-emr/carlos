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

import org.apache.commons.lang3.StringUtils;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** What the pages that make, send and preview a Teleplan claim file share. */
public final class TeleplanSubmissionPage {

    /** Request attribute holding the caller's resolved {@link BcTeleplanAccessValidator.Scope}. */
    public static final String SCOPE_ATTRIBUTE = "teleplanReadScope";
    /**
     * Request attribute holding the caller's {@link BcTeleplanAccessValidator.Scope} for generation:
     * the practitioner numbers for which {@link TeleplanFileController} makes a claim file.
     */
    public static final String GENERATE_SCOPE_ATTRIBUTE = "teleplanGenerateScope";
    /** Request attribute indicating whether the caller may generate clinic-wide {@code all} batches. */
    public static final String CAN_GENERATE_ALL_ATTRIBUTE = "teleplanCanGenerateAll";

    private TeleplanSubmissionPage() {
    }

    /**
     * Both Teleplan menus and the writer use the same active billing providers. A practitioner
     * number can also belong to a non-physician, for example a nurse practitioner.
     *
     * @param providerDataDao ProviderDataDao reads the active billing providers
     * @param selection exact practitioner number or {@code all}
     * @return provider names and practitioner numbers for the menu and the writer
     */
    public static ProviderData[] selectedProviders(ProviderDataDao providerDataDao, String selection) {
        return providerDataDao.findAllBilling("1").stream()
                .filter(p -> StringUtils.isNotBlank(p.getOhipNo()))
                .filter(p -> "all".equals(selection) || p.getOhipNo().equals(selection))
                .map(p -> {
                    ProviderData provider = new ProviderData();
                    provider.setProviderNo(p.getId());
                    provider.setOhip_no(p.getOhipNo());
                    provider.setFirst_name(p.getFirstName());
                    provider.setLast_name(p.getLastName());
                    return provider;
                }).toArray(ProviderData[]::new);
    }

    /**
     * Publishes what TeleplanSubmission.jsp may offer the caller: the practitioners whose claims it may bill and
     * whether All Providers is among them, the files of the batches that it may read, and so which batches it may
     * send. The page offers nothing when one of these attributes is missing.
     */
    static void publishScopes(Model model, LoggedInInfo user, SecurityInfoManager security,
            ProviderDataDao providerDataDao, SiteDao siteDao, ProviderDao providerDao) {
        model.addAttribute(SCOPE_ATTRIBUTE,
                BcTeleplanAccessValidator.resolveReadScope(security, user, providerDataDao, siteDao, providerDao));
        model.addAttribute(GENERATE_SCOPE_ATTRIBUTE,
                BcTeleplanAccessValidator.resolveGenerateScope(security, user, providerDataDao, siteDao, providerDao));
        model.addAttribute(CAN_GENERATE_ALL_ATTRIBUTE, BcTeleplanAccessValidator.canGenerateAll(security, user));
    }
}
