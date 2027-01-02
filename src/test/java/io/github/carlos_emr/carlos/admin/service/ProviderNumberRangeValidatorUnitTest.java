/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.service.ProviderNumberRefusal.Range;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@DisplayName("The number range of a provider")
class ProviderNumberRangeValidatorUnitTest {

    private static final String SWITCH = "multioffice.formalize.provider.id";
    private static final String OUTSIDE = "admin.provideraddrecord.msgFormalizeProviderIdFailure";

    private final CarlosProperties settings = mock(CarlosProperties.class);
    private final SiteDao sites = mock(SiteDao.class);
    private final ProviderNumberRangeValidator ranges = new ProviderNumberRangeValidator(sites);
    private MockedStatic<CarlosProperties> application;

    @BeforeEach
    void turnTheRangesOn() {
        when(settings.getProperty(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));
        set(SWITCH, "on");
        set("multioffice.formalize.doctor.minimum.provider.id", "100");
        set("multioffice.formalize.doctor.maximum.provider.id", "199");
        application = mockStatic(CarlosProperties.class);
        application.when(CarlosProperties::getInstance).thenReturn(settings);
        site(1, 200, 299);
        site(2, 300, 399);
    }

    @AfterEach
    void forgetTheSettings() {
        application.close();
    }

    private void set(String name, String value) {
        when(settings.getProperty(name, "")).thenReturn(value);
    }

    private void site(int id, Integer from, Integer to) {
        Site site = new Site();
        site.setProviderIdFrom(from);
        site.setProviderIdTo(to);
        when(sites.getById(id)).thenReturn(site);
    }

    @ParameterizedTest
    @CsvSource({"doctor, 100", "DOCTOR, 199", "receptionist, 200", "nurse, 299"})
    void shouldAllowANumber_insideItsRange(String type, String number) {
        assertThat(ranges.check(number, type, List.of(1, 1))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"99", "200", "12a"})
    void shouldNameTheRangeOfTheDoctors_forAnotherNumber(String number) {
        assertThat(ranges.check(number, "doctor", List.of(1, 2)))
                .contains(new ProviderNumberRefusal(OUTSIDE, null, new Range(100, 199)));
        verifyNoInteractions(sites);
    }

    @Test
    void shouldNameTheRangeOfTheSite_forAnyOtherProvider() {
        assertThat(ranges.check("250", "nurse", List.of(2)))
                .contains(new ProviderNumberRefusal(OUTSIDE, null, new Range(300, 399)));
    }

    @Test
    void shouldAskForOneSite_whereSeveralAreTicked() {
        assertThat(ranges.check("250", "nurse", List.of(1, 2))).contains(new ProviderNumberRefusal(
                "admin.provideraddrecord.msgFormalizeProviderIdMultiSiteFailure", null, new Range(0, 0)));
    }

    /** A site can be stored without numbers. It has none to give, and that is no reason for an error page. */
    @Test
    void shouldRefuseEveryNumber_atASiteWithoutARange() {
        site(3, null, null);

        assertThat(ranges.check("250", "nurse", List.of(3)))
                .contains(new ProviderNumberRefusal(OUTSIDE, null, new Range(0, 0)));
    }

    /** Without a site there is no range to be outside of. */
    @Test
    void shouldAllowEveryNumber_forAProviderWithoutASite() {
        assertThat(ranges.check("250", "nurse", List.of())).isEmpty();
        assertThat(ranges.check("25a", "nurse", List.of())).isPresent();
    }

    @Test
    void shouldAllowEveryNumber_whereTheInstallationHasNoRanges() {
        set(SWITCH, "off");

        assertThat(ranges.check("25a", "doctor", List.of(1, 2))).isEmpty();
        verifyNoInteractions(sites);
    }
}
