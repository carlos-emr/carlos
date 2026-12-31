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
 */
package io.github.carlos_emr.carlos.billings.ca.pageUtil;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * Opens the billing page of the province. Schedule, chart, reports and the billing pages themselves come here with all
 * values of the bill, by link and by form, and the page of the province reads them. It stands above both provinces and
 * knows neither.
 *
 * @since 2026-04-27
 */
@Controller
public class BillingController {

    /**
     * @param region {@code ON}, in small letters as well; anything else is British Columbia. Without it the setting
     *               {@code billregion} of the installation decides.
     */
    @GetOrPostMapping("/billing")
    @RequiresPrivilege("_billing")
    public String open(@RequestParam(name = "billRegion", required = false) String region) {
        String province = StringUtils.isEmpty(region) ? configuredRegion() : region;
        return "ON".equals(province) || "on".equals(province) ? "forward:/billing/CA/ON/billingView"
                : "forward:/billing/CA/BC/billingSetup";
    }

    /** Not read with {@code getProperty}, which logs a warning for each missing key: an installation may lack this one. */
    private static String configuredRegion() {
        return CarlosProperties.getInstance().get("billregion") instanceof String configured ? configured : null;
    }
}
