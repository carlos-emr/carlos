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
 * Modifications by CARLOS Contributors, 2026: rewritten from Demographic2Action.java.
 */
package io.github.carlos_emr.carlos.demographic.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.apache.commons.lang3.time.DateFormatUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.model.DemographicArchive;
import io.github.carlos_emr.carlos.commn.model.DemographicExtArchive;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;

/**
 * The former addresses and phone numbers of a patient, from the archived versions of the master record.
 *
 * @since 2026-12-31
 */
@Service
public class AddressPhoneHistoryLoader {

    private final DemographicArchiveDao archives;
    private final DemographicExtArchiveDao extensionArchives;

    public AddressPhoneHistoryLoader(DemographicArchiveDao archives, DemographicExtArchiveDao extensionArchives) {
        this.archives = archives;
        this.extensionArchives = extensionArchives;
    }

    /**
     * @param name     the address, or the number with its extension
     * @param dateSeen the day of the archived version, as {@code yyyy-MM-dd}, or {@code null}
     * @param type     {@code address}, {@code phone}, {@code phone2} or {@code cell}
     */
    public record Item(String name, String dateSeen, String type) {
    }

    /** Every value once for each time it changed, the oldest first. */
    public List<Item> history(int demographicNo) {
        // The values last listed, carried from one archived version to the next, so that a version whose
        // address or phone did not change is not listed again.
        String address = "";
        String city = "";
        String province = "";
        String postal = "";
        String phone = "";
        String phone2 = "";
        String cell = "";
        String hPhoneExt = "";
        String wPhoneExt = "";

        List<Item> items = new ArrayList<>();

        for (DemographicArchive archive : archives.findByDemographicNoChronologically(demographicNo)) {
            Map<String, DemographicExtArchive> extMap = extensions(archive);
            String day = archive.getLastUpdateDate() == null ? null : DateFormatUtils.ISO_DATE_FORMAT.format(archive.getLastUpdateDate());
            String nextHomeExtension = historyExtensionValue(extMap.get("hPhoneExt"));
            String nextWorkExtension = historyExtensionValue(extMap.get("wPhoneExt"));
            String nextCell = historyExtensionValue(extMap.get("demo_cell"));

            if (!Objects.equals(address, archive.getAddress()) || !Objects.equals(city, archive.getCity())
                    || !Objects.equals(province, archive.getProvince()) || !Objects.equals(postal, archive.getPostal())) {
                items.add(new Item(archive.getAddress() + ", " + archive.getCity() + "," + archive.getProvince() + "," + archive.getPostal(),
                        day, "address"));
                address = archive.getAddress();
                city = archive.getCity();
                province = archive.getProvince();
                postal = archive.getPostal();
            }

            if (!PhoneColumn.unchanged(phone, archive.getPhone(), PhoneFieldKind.PATIENT_PHONE)
                    || !hPhoneExt.equals(nextHomeExtension)) {
                String shown = Objects.toString(PhoneColumn.historyValue(archive.getPhone()), "");
                items.add(new Item(shown + extensionSuffix(extMap.get("hPhoneExt")),
                        day, "phone"));
                phone = archive.getPhone();
                hPhoneExt = nextHomeExtension;
            }

            if (!PhoneColumn.unchanged(phone2, archive.getPhone2(), PhoneFieldKind.PATIENT_PHONE)
                    || !wPhoneExt.equals(nextWorkExtension)) {
                String shown = Objects.toString(PhoneColumn.historyValue(archive.getPhone2()), "");
                items.add(new Item(shown + extensionSuffix(extMap.get("wPhoneExt")),
                        day, "phone2"));
                phone2 = archive.getPhone2();
                wPhoneExt = nextWorkExtension;
            }

            if (!PhoneColumn.unchanged(cell, nextCell, PhoneFieldKind.PATIENT_PHONE)) {
                items.add(new Item(PhoneColumn.historyValue(nextCell), day, "cell"));
                cell = nextCell;
            }
        }
        return items;
    }

    /** The extension rows of an archived version by their key. */
    private Map<String, DemographicExtArchive> extensions(DemographicArchive archive) {
        Map<String, DemographicExtArchive> rows = new HashMap<>();
        for (DemographicExtArchive row : extensionArchives.getDemographicExtArchiveByArchiveId(archive.getId())) {
            rows.put(row.getKey(), row);
        }
        return rows;
    }

    /** "x" and the extension, to follow a phone number in the history, or nothing when the extension is blank. */
    private static String extensionSuffix(DemographicExtArchive ext) {
        String value = historyExtensionValue(ext);
        return value.isEmpty() ? "" : "x" + value;
    }

    /** Missing, null and blank extension rows all represent the same cleared value. */
    private static String historyExtensionValue(DemographicExtArchive ext) {
        return ext == null || ext.getValue() == null || ext.getValue().isBlank() ? "" : ext.getValue();
    }
}
