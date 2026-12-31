/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.service;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.model.DemographicArchive;
import io.github.carlos_emr.carlos.commn.model.DemographicExtArchive;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The Master Record's address and phone history ({@link AddressPhoneHistoryLoader}): built
 * from the patient's archived versions, it lists a value once for each time it changed, and a phone without an
 * extension shows no "x" (#5013).
 *
 * @since 2026-10-18
 */
@Tag("unit")
@Tag("demographic")
@DisplayName("Master Record address and phone history")
class AddressPhoneHistoryLoaderUnitTest {

    private static final int DEMOGRAPHIC_NO = 1001;

    private final DemographicArchiveDao archiveDao = mock(DemographicArchiveDao.class);
    private final DemographicExtArchiveDao extArchiveDao = mock(DemographicExtArchiveDao.class);
    private final List<DemographicArchive> archives = new ArrayList<>();
    private List<AddressPhoneHistoryLoader.Item> items;

    /** Adds an archived version of the FAKE patient with the given address and phones, and its extension rows. */
    private void version(String address, String phone, String phone2, String hPhoneExt, String wPhoneExt) {
        DemographicArchive archive = new DemographicArchive();
        long id = archives.size() + 1L;
        archive.setId(id);
        archive.setAddress(address);
        archive.setCity("Faketown");
        archive.setProvince("ON");
        archive.setPostal("K1A0A1");
        archive.setPhone(phone);
        archive.setPhone2(phone2);
        archive.setLastUpdateDate(new Date());
        archives.add(archive);
        List<DemographicExtArchive> exts = new ArrayList<>();
        exts.add(ext(id, "hPhoneExt", hPhoneExt));
        exts.add(ext(id, "wPhoneExt", wPhoneExt));
        when(extArchiveDao.getDemographicExtArchiveByArchiveId(id)).thenReturn(exts);
    }

    private static DemographicExtArchive ext(long archiveId, String key, String value) {
        DemographicExtArchive ext = new DemographicExtArchive();
        ext.setArchiveId(archiveId);
        ext.setKey(key);
        ext.setValue(value);
        return ext;
    }

    /** The listed values of the given type ("address", "phone" or "phone2"), in order; the history is built once. */
    private List<String> history(String type) {
        if (items == null) {
            when(archiveDao.findByDemographicNoChronologically(DEMOGRAPHIC_NO)).thenReturn(archives);
            items = new AddressPhoneHistoryLoader(archiveDao, extArchiveDao).history(DEMOGRAPHIC_NO);
        }
        return items.stream().filter(item -> type.equals(item.type())).map(AddressPhoneHistoryLoader.Item::name).toList();
    }

    @Test
    void shouldNameTheDay_ofTheArchivedVersion() {
        version("20 FAKE Second Ave", "613-555-0100", "", "", "");
        archives.get(0).setLastUpdateDate(new Date(126, Calendar.MARCH, 5, 23, 59));
        version("30 FAKE Third St", "613-555-0100", "", "", "");
        archives.get(1).setLastUpdateDate(null);

        assertThat(history("address")).hasSize(2);
        assertThat(items).extracting(AddressPhoneHistoryLoader.Item::dateSeen).containsExactly("2026-03-05", "2026-03-05", null);
    }

    @Test
    void shouldIgnoreSpellingChanges_whenBaseAndExtensionAreUnchanged() {
        version("Fake", "(604) 555-0101", "604-555-0102 x22", "", "");
        version("Fake", "604-555-0101", "604-555-0102 ext. 22", "", "");
        version("Fake", null, "604-555-0102 ext. 23", "", "");
        assertThat(history("phone")).containsExactly("(604) 555-0101", "");
        assertThat(history("phone2")).containsExactly("604-555-0102 x22", "604-555-0102 ext. 23");
    }

    /** Two saves that changed the address, then two that changed only the home phone. */
    private void twoAddressChangesThenTwoPhoneChanges() {
        version("20 FAKE Second Ave", "613-555-0100", "", "", "");
        version("30 FAKE Third St", "613-555-0100", "", "", "");
        version("30 FAKE Third St", "613-555-0177", "", "", "");
        version("30 FAKE Third St", "613-555-0188", "", "", "");
    }

    @Test
    void shouldListEachAddressOnce_whenLaterSavesChangedOnlyThePhone() {
        twoAddressChangesThenTwoPhoneChanges();

        assertThat(history("address")).containsExactly(
                "20 FAKE Second Ave, Faketown,ON,K1A0A1", "30 FAKE Third St, Faketown,ON,K1A0A1");
    }

    @Test
    void shouldListEachHomePhoneOnceWithoutAnX_whenEarlierSavesChangedOnlyTheAddress() {
        twoAddressChangesThenTwoPhoneChanges();

        assertThat(history("phone")).containsExactly("613-555-0100", "613-555-0177", "613-555-0188");
    }

    @Test
    void shouldShowTheExtension_whenAPhoneHasOne() {
        version("20 FAKE Second Ave", "613-555-0100", "613-555-0300", "12", "345");

        assertThat(history("phone")).containsExactly("613-555-0100x12");
        assertThat(history("phone2")).containsExactly("613-555-0300x345");
    }

    @Test
    void shouldListThePhoneAgain_whenOnlyItsExtensionChanged() {
        version("20 FAKE Second Ave", "613-555-0100", "", "", "");
        version("20 FAKE Second Ave", "613-555-0100", "", "12", "");

        assertThat(history("phone")).containsExactly("613-555-0100", "613-555-0100x12");
    }

    @Test
    void shouldRecordExtensionRemovalAndRestoration_whenArchiveHasNoExtensionRows() {
        version("20 FAKE Second Ave", "613-555-0100", "613-555-0300", "12", "345");
        version("20 FAKE Second Ave", "613-555-0100", "613-555-0300", "", "");
        when(extArchiveDao.getDemographicExtArchiveByArchiveId(2L)).thenReturn(List.of());
        version("20 FAKE Second Ave", "613-555-0100", "613-555-0300", "12", "345");

        assertThat(history("phone")).containsExactly("613-555-0100x12", "613-555-0100", "613-555-0100x12");
        assertThat(history("phone2")).containsExactly("613-555-0300x345", "613-555-0300", "613-555-0300x345");
    }

    @Test
    void shouldAvoidDuplicatePhoneEntries_whenBlankExtensionStorageChanges() {
        version("20 FAKE Second Ave", "613-555-0100", "613-555-0300", "", "");
        version("20 FAKE Second Ave", "613-555-0100", "613-555-0300", null, null);
        version("20 FAKE Second Ave", "613-555-0100", "613-555-0300", " ", " ");

        assertThat(history("phone")).containsExactly("613-555-0100");
        assertThat(history("phone2")).containsExactly("613-555-0300");
    }

    @Test
    void shouldRecordCellRemovalAndRestoration_whenCellExtensionRowIsRemoved() {
        version("20 FAKE Second Ave", "", "", "", "");
        when(extArchiveDao.getDemographicExtArchiveByArchiveId(1L))
                .thenReturn(List.of(ext(1L, "demo_cell", "613-555-0101")));
        version("20 FAKE Second Ave", "", "", "", "");
        when(extArchiveDao.getDemographicExtArchiveByArchiveId(2L)).thenReturn(List.of());
        version("20 FAKE Second Ave", "", "", "", "");
        when(extArchiveDao.getDemographicExtArchiveByArchiveId(3L))
                .thenReturn(List.of(ext(3L, "demo_cell", "613-555-0101")));

        assertThat(history("cell")).containsExactly("613-555-0101", "", "613-555-0101");
    }

    @Test
    void shouldListThePhones_whenAnExtensionRowHasNoValue() {
        version("20 FAKE Second Ave", "613-555-0100", "613-555-0300", null, null);
        version("20 FAKE Second Ave", "613-555-0177", "613-555-0300", null, null);

        assertThat(history("phone")).containsExactly("613-555-0100", "613-555-0177");
        assertThat(history("phone2")).containsExactly("613-555-0300");
    }

    @Test
    void shouldListAPhoneOnce_whenAnEarlierVersionHadNoAddressOrPhone() {
        version(null, null, null, "", "");
        version(null, null, null, "", "");
        version("20 FAKE Second Ave", "613-555-0100", "", "", "");
        version("20 FAKE Second Ave", "613-555-0100", "", "", "");

        assertThat(history("phone")).containsOnlyOnce("613-555-0100");
        assertThat(history("address")).containsOnlyOnce("20 FAKE Second Ave, Faketown,ON,K1A0A1");
    }
}
