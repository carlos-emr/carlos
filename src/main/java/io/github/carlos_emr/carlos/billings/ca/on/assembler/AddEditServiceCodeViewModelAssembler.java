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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingPercLimit;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister.AddEditServiceCodeResult;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.AddEditServiceCodeViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.AddEditServiceCodeViewModel.CssStyleEntry;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CSSStylesDAO;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Prepares the page of the service codes: before a search, for the code that was searched, and after a save.
 *
 * @since 2026-04-26
 */
@Service
public class AddEditServiceCodeViewModelAssembler {

    private static final int SERVICE_CODE_LEN = 5;

    private final BillingServiceDao billingServiceDao;
    private final BillingPercLimitDao billingPercLimitDao;
    private final CSSStylesDAO cssStylesDao;

    public AddEditServiceCodeViewModelAssembler(BillingServiceDao billingServiceDao,
                                     BillingPercLimitDao billingPercLimitDao,
                                     CSSStylesDAO cssStylesDao) {
        this.billingServiceDao = billingServiceDao;
        this.billingPercLimitDao = billingPercLimitDao;
        this.cssStylesDao = cssStylesDao;
    }

    public AddEditServiceCodeViewModel beforeSearch() {
        return page("info", ServiceCodePersister.SEARCH_PROMPT, null, new Properties(), Map.of());
    }

    /** Shows the newest entry of the code, or empty fields for a code that has none. */
    public AddEditServiceCodeViewModel search(String serviceCode) {
        if (serviceCode.length() != SERVICE_CODE_LEN) {
            return page("warning", "Please type in a right service code.", null, new Properties(), Map.of());
        }
        List<BillingService> entries = entriesOf(serviceCode);
        if (entries.isEmpty()) {
            return page("success", "It is a NEW service code. You can add it.", serviceCode, onlyCode(serviceCode), Map.of());
        }
        return edit(entries.getFirst(), serviceCode, entries);
    }

    /** Shows the entry that the user has chosen from the list, unless it is gone or belongs to another code. */
    public AddEditServiceCodeViewModel chooseEntry(String serviceCode, int entryNo) {
        BillingService chosen = billingServiceDao.find(entryNo);
        if (chosen == null || !isOntarioFee(chosen) || !serviceCode.equals(chosen.getServiceCode())) {
            return page("danger", "The chosen entry no longer matches service code " + SafeEncode.forHtml(serviceCode)
                    + ". Please search the service code again.", null, onlyCode(serviceCode), Map.of());
        }
        return edit(chosen, serviceCode, entriesOf(serviceCode));
    }

    public AddEditServiceCodeViewModel afterSave(AddEditServiceCodeResult result) {
        return page(result.alert(), result.message(), result.searchedCode(), result.prop(), result.codes());
    }

    private AddEditServiceCodeViewModel edit(BillingService shown, String serviceCode, List<BillingService> entries) {
        Map<String, String> codes = new LinkedHashMap<>();
        for (BillingService entry : entries) {
            codes.put(entry.getId().toString(), MyDateFormat.getMyStandardDate(entry.getBillingserviceDate()));
        }
        return page("info", "You can edit the service code by clicking 'Save' or add a new entry for this code by clicking"
                + " 'Add Service Code'", serviceCode, valuesOf(shown, serviceCode), codes);
    }

    private AddEditServiceCodeViewModel page(String alert, String message, String searchedCode, Properties prop,
                                             Map<String, String> codes) {
        if (prop.getProperty("termination_date", "").isEmpty()) {
            prop.setProperty("termination_date", "9999-12-31");
        }
        // ServiceCodePersister stores a blank fee beside a percentage as .00. Shown as it is stored, it would
        // stop the next save: the page takes either a fee or a percentage, not both.
        if (".00".equals(prop.getProperty("value")) && !prop.getProperty("percentage", "").isBlank()) {
            prop.setProperty("value", "");
        }
        List<CssStyleEntry> styles = cssStylesDao.findAll().stream()
                .map(style -> new CssStyleEntry(style.getId().toString(), style.getName(), style.getStyle())).toList();
        return new AddEditServiceCodeViewModel(alert, message, searchedCode, prop, codes, styles);
    }

    private List<BillingService> entriesOf(String serviceCode) {
        return billingServiceDao.findByServiceCode(serviceCode).stream()
                .filter(AddEditServiceCodeViewModelAssembler::isOntarioFee).toList();
    }

    private static boolean isOntarioFee(BillingService entry) {
        return BillingOnConstants.isOntarioFeeForEditing(entry.getRegion(), entry.getServiceCode());
    }

    private static Properties onlyCode(String serviceCode) {
        Properties prop = new Properties();
        prop.setProperty("service_code", serviceCode);
        return prop;
    }

    private Properties valuesOf(BillingService bs, String serviceCode) {
        Properties prop = onlyCode(serviceCode);
        prop.setProperty("billingservice_no", bs.getId().toString());
        prop.setProperty("description", StringUtils.noNull(bs.getDescription()));
        prop.setProperty("value", StringUtils.noNull(bs.getValue()));
        prop.setProperty("percentage", StringUtils.noNull(bs.getPercentage()));
        prop.setProperty("billingservice_date",
                StringUtils.noNull(MyDateFormat.getMyStandardDate(bs.getBillingserviceDate())));
        prop.setProperty("sliFlag", StringUtils.noNull(String.valueOf(bs.getSliFlag())));
        prop.setProperty("termination_date",
                StringUtils.noNull(MyDateFormat.getMyStandardDate(bs.getTerminationDate())));
        if (bs.getDisplayStyle() != null) {
            prop.setProperty("displaystyle", StringUtils.noNull(bs.getDisplayStyle().toString()));
        }
        BillingPercLimit limit = billingPercLimitDao.findByServiceCodeAndEffectiveDate(serviceCode,
                MyDateFormat.getSysDate(prop.getProperty("billingservice_date")));
        if (limit != null) {
            prop.setProperty("min", StringUtils.noNull(limit.getMin()));
            prop.setProperty("max", StringUtils.noNull(limit.getMax()));
        }
        return prop;
    }
}
