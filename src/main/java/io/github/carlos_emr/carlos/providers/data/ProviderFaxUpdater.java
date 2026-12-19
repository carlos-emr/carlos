/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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


package io.github.carlos_emr.carlos.providers.data;

import java.util.Comparator;
import java.util.ArrayList;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Manages Fax number for providers
 */
public class ProviderFaxUpdater {

    private static final String FAX_KEY = "faxnumber";
    private final String provider;
    private PropertyDao dao = SpringUtils.getBean(PropertyDao.class);
    private ClinicDAO clinicDao = (ClinicDAO) SpringUtils.getBean(ClinicDAO.class);

    public ProviderFaxUpdater(String p) {

        provider = p;
    }

    /**
     * Retrieve fax number for current providers first by querying property table then clinic table
     */
    public String getFax() {
        String faxNum = "";

        Property row = firstProperty();
        if (row != null && row.getValue() != null) faxNum = row.getValue();

        if (faxNum.equals("")) {
            List<Clinic> clinics = clinicDao.findAll();
            for (Clinic c : clinics) {
                faxNum = c.getClinicFax();
            }
        }

        return faxNum;
    }

    /**
     * set fax number in property table
     */
    public boolean setFax(String fax) {

        saveRow(firstProperty(), fax);
        return true;
    }

    /** The row the Rx fax editor shows, independent of the clinic's send-time default. */
    public Property firstProperty() {
        return dao.findByNameAndProvider(FAX_KEY, provider).stream()
                .filter(row -> FAX_KEY.equals(row.getName()))
                .min(Comparator.comparing(Property::getId)).orElse(null);
    }

    private Property saveRow(Property row, String value) {
        if (row != null) {
            row.setValue(value);
            dao.merge(row);
            return row;
        }
        row = new Property();
        row.setName(FAX_KEY);
        row.setProviderNo(provider);
        row.setValue(value);
        dao.persist(row);
        return row;
    }

    public void saveChecked(Property previous, PhoneFormResult checked) {
        if (checked.refused()) throw new IllegalArgumentException("Provider fax was refused");
        if (checked.toStore().isEmpty()) return;
        new TransactionTemplate(
                SpringUtils.getBean(PlatformTransactionManager.class))
                .executeWithoutResult(status -> {
                    String fax = checked.toStore().get("faxNumber");
                    List<Property> changed = new ArrayList<>();
                    if (previous == null) {
                        changed.add(saveRow(null, fax));
                    } else {
                        String prior = previous.valueAsNumber().stored();
                        for (Property row : dao.findByNameAndProvider(FAX_KEY, provider)) {
                            if (previous.getName().equals(row.getName())
                                    && PhoneColumn.unchanged(prior, row.valueAsNumber().stored(), PhoneFieldKind.FAX)) {
                                changed.add(saveRow(row, fax));
                            }
                        }
                    }
                    for (Property row : changed) {
                        for (var fix : checked.serverFixes()) {
                            String key = row.getId().toString();
                            var original = new PhoneOriginalRow(null, fix.route(),
                                    fix.kind(), fix.table(), fix.field(), key, fix.before(), row.valueAsNumber().stored(),
                                    fix.fix(), fix.detailJson());
                            SpringUtils.getBean(PhoneOriginalDao.class).save(List.of(original), key);
                        }
                    }
                });
    }
}
