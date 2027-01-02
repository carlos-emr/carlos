/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from SitesManage2Action.java.
 */

package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.app.mvc.form.Label;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.model.Site;
import jakarta.validation.constraints.NotBlank;

/**
 * What the page {@code admin/sitesAdminDetail} sends.
 *
 * @param siteId         empty for a new site
 * @param status         1 for an active site, otherwise not sent
 * @param providerIdFrom sent like {@code providerIdTo} only while the provider numbers of a site have a range
 * @since 2026-12-31
 */
public record SiteForm(
        Integer siteId,
        @Label("admin.sitesAdminDetail.label.siteName")
        @NotBlank(message = "errors.required")
        String name,
        @Label("admin.sitesAdminDetail.label.shortName")
        @NotBlank(message = "errors.required")
        String shortName,
        @Label("admin.sitesAdminDetail.label.themeColor")
        @NotBlank(message = "errors.required")
        String bgColor,
        Integer status,
        String phone,
        String fax,
        String address,
        String city,
        String province,
        String postal,
        Integer providerIdFrom,
        Integer providerIdTo) {

    /** Everything but the numbers, which are checked before they are stored. What the page does not show stays. */
    void copyTo(Site site) {
        site.setName(name);
        site.setShortName(shortName);
        site.setBgColor(bgColor);
        site.setStatus((byte) (status != null && status == 1 ? 1 : 0));
        site.setAddress(address);
        site.setCity(city);
        site.setProvince(province);
        site.setPostal(postal);
        if (IsPropertiesOn.isProviderFormalizeEnable()) {
            site.setProviderIdFrom(providerIdFrom);
            site.setProviderIdTo(providerIdTo);
        }
    }

    /** The site as it was typed, for the page that asks for what is missing. */
    Site typed() {
        Site site = new Site();
        site.setSiteId(siteId);
        copyTo(site);
        site.setPhone(phone);
        site.setFax(fax);
        return site;
    }
}
