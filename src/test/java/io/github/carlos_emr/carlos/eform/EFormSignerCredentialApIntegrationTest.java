/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Date;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

/**
 * The credential a letter may write after the signer's name, from the bundled {@code apconfig.xml}
 * tags and real provider rows. FAKE people only.
 *
 * @since 2026-12-24
 */
@DisplayName("eForm signer credential tags")
@Tag("integration")
@Tag("eform")
@Transactional
class EFormSignerCredentialApIntegrationTest extends CarlosTestBase {
    private static final String SIGNER = "900001";
    private static final String COLLEAGUE = "900002";

    @Autowired private DemographicDao demographicDao;
    @Autowired private EFormDao eFormDao;

    @ParameterizedTest(name = "{0} registered with {1} signs as [{2}]")
    @CsvSource(delimiter = '|', nullValues = "NULL", value = {
            "doctor   | CPSO   | MD",
            "doctor   | CPSBC  | MD",
            "resident | CPSO   | MD",
            // The preselected provider type is doctor, so only the register says who is a physician.
            "doctor   | CNORNP | NP",
            "nurse    | CNORNP | NP",
            "nurse    | CNORN  | RN",
            "nurse    | CNORPN | RPN",
            "midwife  | CMO    | RM",
            "midwife  | CMBC   | RM",
            // The physicians' colleges register other professions as well.
            "nurse    | CPSO   | ''",
            // These registers do not say which title a member has, or are not known here.
            "nurse    | CRNBC  | ''",
            "doctor   | OCP    | ''",
            "doctor   | ''     | ''",
            "doctor   | NULL   | ''"})
    void shouldGiveRecordedCredential_forSignerAndMainProvider(String type, String register, String expected) throws Exception {
        hibernateTemplate.save(provider(SIGNER, type, register));
        hibernateTemplate.save(provider(COLLEAGUE, "nurse", "CNORPN"));

        var ownLetter = render(SIGNER, COLLEAGUE);
        assertThat(ownLetter.selectFirst("[name=user]").attr("value")).isEqualTo(expected);
        assertThat(ownLetter.selectFirst("[name=named]").attr("value"))
                .isEqualTo("FAKE FAKE-900001" + (expected.isEmpty() ? "" : ", " + expected));
        assertThat(ownLetter.selectFirst("[name=main]").attr("value")).isEqualTo("RPN");

        var letterOfColleague = render(COLLEAGUE, SIGNER);
        assertThat(letterOfColleague.selectFirst("[name=user]").attr("value")).isEqualTo("RPN");
        assertThat(letterOfColleague.selectFirst("[name=main]").attr("value")).isEqualTo(expected);
    }

    @Test
    void shouldGiveNoCredential_forPatientWithoutMainProvider() throws Exception {
        hibernateTemplate.save(provider(SIGNER, "doctor", "CPSO"));

        var letter = render(SIGNER, null);
        assertThat(letter.selectFirst("[name=user]").attr("value")).isEqualTo("MD");
        assertThat(letter.selectFirst("[name=main]").attr("value")).isEmpty();
    }

    private org.jsoup.nodes.Document render(String user, String mainProvider) throws Exception {
        EForm template = new EForm();
        template.setFormName("FAKE_LETTER");
        template.setSubject("");
        template.setFileName("");
        template.setCreator(user);
        template.setFormDate(new Date());
        template.setFormTime(new Date());
        template.setCurrent(true);
        template.setFormHtml("<form><input name=\"user\" oscarDB=current_user_credentials>"
                + "<input name=\"named\" oscarDB=current_user_fname_lname_credentials>"
                + "<input name=\"main\" oscarDB=doctor_credentials></form>");
        eFormDao.persist(template);
        Demographic patient = patient(mainProvider);
        var letter = new io.github.carlos_emr.carlos.eform.data.EForm(
                template.getId().toString(), patient.getDemographicNo().toString(), user);
        letter.setDatabaseAPs();
        return Jsoup.parse(letter.getFormHtml());
    }

    private Demographic patient(String mainProvider) {
        Demographic patient = new Demographic();
        patient.setFirstName("FAKE");
        patient.setLastName("FAKE-Patient");
        patient.setSex("F");
        patient.setPrefName("");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        patient.setPatientStatus("AC");
        patient.setProviderNo(mainProvider);
        demographicDao.save(patient);
        hibernateTemplate.flush();
        return patient;
    }

    private static Provider provider(String providerNo, String type, String register) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setLastName("FAKE-" + providerNo);
        provider.setFirstName("FAKE");
        provider.setProviderType(type);
        provider.setSex("F");
        provider.setSpecialty("");
        provider.setStatus("1");
        provider.setPractitionerNoType(register);
        return provider;
    }
}
