/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * What the Administration panel and the inbox say about HRM, and to whom.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM notices on other pages")
class HrmPageNoticeLoaderUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final HrmAlertEventDao alerts = mock(HrmAlertEventDao.class);
    private final HrmSftpConfigDao settings = mock(HrmSftpConfigDao.class);
    private final LoggedInInfo user = new LoggedInInfo();

    @Test
    void shouldCountOpenAlerts_forHrmAdministratorsOnly() {
        when(alerts.countUnacknowledged()).thenReturn(7L);

        assertThat(openAlerts("ON")).as("no HRM administrator").isNull();
        when(rights.hasPrivilege(user, "_admin.hrm", "r", null)).thenReturn(true);
        assertThat(openAlerts("BC")).as("another province").isNull();
        verifyNoInteractions(alerts);
        assertThat(openAlerts("ON")).isEqualTo(7L);
    }

    @Test
    void shouldOfferTheFetch_toReadersOfHospitalReportsOnly() {
        HrmSftpConfig config = new HrmSftpConfig();
        config.setEnabled(true);
        when(settings.findSingleton()).thenReturn(Optional.of(config));

        assertThat(fetchOffered("ON")).as("no right to hospital reports").isNull();
        when(rights.hasPrivilege(user, "_hrm", "r", null)).thenReturn(true);
        assertThat(fetchOffered("BC")).as("another province").isNull();
        assertThat(fetchOffered("ON")).isEqualTo(true);

        config.setEnabled(false);
        assertThat(fetchOffered("ON")).as("no reports through HRM").isEqualTo(false);
    }

    @Test
    void shouldSayNothing_whenTheTablesCannotBeRead() {
        when(rights.hasPrivilege(user, "_admin.hrm", "r", null)).thenReturn(true);
        when(rights.hasPrivilege(user, "_hrm", "r", null)).thenReturn(true);
        when(alerts.countUnacknowledged()).thenThrow(new IllegalStateException("FAKE no table"));
        when(settings.findSingleton()).thenThrow(new IllegalStateException("FAKE no table"));

        assertThat(openAlerts("ON")).isNull();
        assertThat(fetchOffered("ON")).isNull();
    }

    private Object openAlerts(String region) {
        MockHttpServletRequest page = new MockHttpServletRequest();
        notices(region).loadOpenAlerts(page, user);
        return page.getAttribute(HrmPageNoticeLoader.COUNT_ATTR);
    }

    private Object fetchOffered(String region) {
        MockHttpServletRequest page = new MockHttpServletRequest();
        notices(region).loadFetchLink(page, user);
        return page.getAttribute(HrmPageNoticeLoader.FETCH_ATTR);
    }

    private HrmPageNoticeLoader notices(String region) {
        return new HrmPageNoticeLoader(rights, new HrmFeatureAvailability(() -> region), alerts, settings);
    }
}
