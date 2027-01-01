/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prescript.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link RxTopLinksViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("prescript")
class RxTopLinksViewModelAssemblerUnitTest {

    @Test
    void shouldPopulateDemographicAndMrpRight_whenRequestHasPatient() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo user = new LoggedInInfo();
        when(security.hasPrivilege(user, "_newCasemgmt.doctorName", SecurityInfoManager.READ, null)).thenReturn(true);
        RxTopLinksViewModelAssembler assembler = new RxTopLinksViewModelAssembler(security);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("demographicNo", "42");

        RxTopLinksViewModel model = assembler.assemble(user, request);

        assertThat(model.getDemographicNo()).isEqualTo("42");
        assertThat(model.getChartContext()).isEmpty();
        assertThat(model.isCanViewMrp()).isTrue();
    }

    @Test
    void shouldBlankDemographicAndHideMrp_whenPatientIsInvalidOrPrivilegeMissing() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo user = new LoggedInInfo();
        when(security.hasPrivilege(user, "_newCasemgmt.doctorName", SecurityInfoManager.READ, null)).thenReturn(false);
        RxTopLinksViewModelAssembler assembler = new RxTopLinksViewModelAssembler(security);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("demographicNo", "invalid");

        RxTopLinksViewModel model = assembler.assemble(user, request);

        assertThat(model.getDemographicNo()).isEmpty();
        assertThat(model.getChartContext()).isEmpty();
        assertThat(model.isCanViewMrp()).isFalse();
    }
}
