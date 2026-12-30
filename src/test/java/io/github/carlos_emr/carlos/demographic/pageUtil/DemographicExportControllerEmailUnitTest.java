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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import cds.DemographicsDocument.Demographics;
import cds.OmdCdsDocument;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.DemographicPharmacy;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.utility.LegacyXmlBeans;

/** Checks the actual patient XML downloaded from the legacy EMR DM 5.0 export (#7316). */
@Tag("unit")
@Tag("demographic")
class DemographicExportControllerEmailUnitTest extends DemographicExportExecuteUnitTestBase {

    @ParameterizedTest
    @ValueSource(strings = {"%s@example.test (home)", "%s@example.test; second@example.test",
            "Call first <%s@example.test>", "%s+tag@example.test", "unspecified for %s"})
    void shouldPreserveCompleteValuesForReview_whenNoSingleAddressFits(String format) throws Exception {
        String patient = format.formatted("patient");
        String pharmacy = format.formatted("pharmacy");
        String contact = format.formatted("contact");
        chart(101, "FAKE-Ann").setEmail(patient);
        patientNotes.put("101", "Existing chart note");
        pharmacy(pharmacy);
        personalContact(contact, "Existing contact note");

        Demographics demo = exportedPatient();
        assertThat(demo.isSetEmail()).isFalse();
        assertThat(demo.getPreferredPharmacy().isSetEmailAddress()).isFalse();
        assertThat(demo.getContactArray(0).isSetEmailAddress()).isFalse();
        assertThat(demo.getNoteAboutPatient()).isEqualTo("Existing chart note\nPatient email for review: "
                + patient + "\nPreferred pharmacy email for review: " + pharmacy);
        assertThat(demo.getContactArray(0).getNote()).isEqualTo("Existing contact note\nEmail for review: " + contact);
    }

    @Test
    void shouldKeepDistinctContactsAndOnlyValidAddresses_whenTablesShareAnId() throws Exception {
        String fifty = "x".repeat(37) + "@example.test";
        chart(101, "FAKE-Ann").setEmail(fifty);
        pharmacy("rx@example.test");
        personalContact("contact@example.test", "Leave message");
        linkedDemographic(fifty + "a");
        when(demographicContactDao.findByDemographicNoAndCategory(101, "personal")).thenReturn(List.of(
                association(DemographicContact.TYPE_CONTACT, "Leave message"),
                association(DemographicContact.TYPE_DEMOGRAPHIC, "Linked note")));

        Demographics demo = exportedPatient();
        assertThat(demo.getEmail()).isEqualTo(fifty);
        assertThat(demo.getPreferredPharmacy().getEmailAddress()).isEqualTo("rx@example.test");
        assertThat(demo.isSetNoteAboutPatient()).isFalse();
        assertThat(demo.sizeOfContactArray()).isEqualTo(2);
        assertThat(demo.getContactArray(0).getEmailAddress()).isEqualTo("contact@example.test");
        assertThat(demo.getContactArray(0).getNote()).isEqualTo("Leave message");
        assertThat(demo.getContactArray(1).isSetEmailAddress()).isFalse();
        assertThat(demo.getContactArray(1).getNote()).isEqualTo("Linked note\nEmail for review: " + fifty + "a");
    }

    @Test
    void shouldKeepFullContactNote_whenReviewMustTravelInPatientNotes() throws Exception {
        property("NEW_CONTACTS_UI", "false");
        chart(101, "FAKE-Ann").setEmail("   ");
        String note = "n".repeat(200);
        String email = "relative@example.test,  other@example.test";
        linkedDemographic(email);
        relationships.put("101", List.of(Map.of("demographic_no", "7", "relation", "Friend", "notes", note)));

        Demographics demo = exportedPatient();
        assertThat(demo.isSetEmail()).isFalse();
        assertThat(demo.getContactArray(0).getNote()).isEqualTo(note);
        assertThat(demo.getContactArray(0).isSetEmailAddress()).isFalse();
        assertThat(demo.getNoteAboutPatient()).isEqualTo("Contact 1 email for review: " + email);
    }

    @Test
    void shouldReportOnlyUnrepresentableCharts_whenReviewWouldLoseInformation() throws Exception {
        chart(101, "FAKE-Ann").setEmail("a@example.test (home)");
        patientNotes.put("101", "n".repeat(65536));
        chart(102, "FAKE-Bea").setEmail("b@example.test\u0001");
        chart(103, "FAKE-Cyd").setEmail("c@example.test");

        assertThat(action.execute(request, response, Forms.of(DemographicExportForm.class, form), PageRequests.messages()))
                .isEqualTo(PageSupport.NONE);

        var archive = streamedArchive();
        assertThat(archive).doesNotContainKeys(patientXml(101, "FAKE-Ann"), patientXml(102, "FAKE-Bea"))
                .containsKey(patientXml(103, "FAKE-Cyd"));
        verify(response).setHeader("X-Export-Status", "incomplete");
        verify(response).setHeader("X-Export-Incomplete-Charts", "101,102");
        assertThat(new String(archive.get("ExportEvent.log"), StandardCharsets.UTF_8))
                .contains("Patient 101 was NOT exported", "Patient 102 was NOT exported")
                .doesNotContain("@example.test");
    }

    private Demographics exportedPatient() throws Exception {
        assertThat(action.execute(request, response, Forms.of(DemographicExportForm.class, form), PageRequests.messages()))
                .isEqualTo(PageSupport.NONE);
        var bytes = streamedArchive().get(patientXml(101, "FAKE-Ann"));
        var xml = Files.write(root.resolve("patient.xml"), bytes);
        assertThat(action.checkExport(xml.toFile())).isEqualTo(DemographicExportController.ExportValidation.VALID);
        return LegacyXmlBeans.parse(OmdCdsDocument.class, OmdCdsDocument.type, xml.toFile(), null)
                .getOmdCds().getPatientRecord().getDemographics();
    }

    private void pharmacy(String email) {
        var link = new DemographicPharmacy();
        link.setPharmacyId(4);
        var pharmacy = new PharmacyInfo();
        pharmacy.setName("FAKE Pharmacy");
        pharmacy.setEmail(email);
        pharmacy.setAddress("1 Main St");
        pharmacy.setCity("Toronto");
        pharmacy.setProvince("ON");
        pharmacy.setPostalCode("M5V 1A1");
        when(demographicPharmacyDao.findByDemographicId(101)).thenReturn(List.of(link));
        when(pharmacyInfoDao.find(4)).thenReturn(pharmacy);
    }

    private void personalContact(String email, String note) {
        property("NEW_CONTACTS_UI", "true");
        var contact = new Contact();
        contact.setFirstName("FAKE");
        contact.setLastName("Contact");
        contact.setEmail(email);
        when(contactDao.find(7)).thenReturn(contact);
        when(demographicContactDao.findByDemographicNoAndCategory(101, "personal"))
                .thenReturn(List.of(association(DemographicContact.TYPE_CONTACT, note)));
    }

    private static DemographicContact association(int type, String note) {
        var association = new DemographicContact();
        association.setContactId("7");
        association.setType(type);
        association.setRole("Friend");
        association.setNote(note);
        return association;
    }

    private void linkedDemographic(String email) {
        var relative = chart(7, "FAKE-Relative");
        relative.setPatientStatus("Contact-only");
        relative.setEmail(email);
    }
}
