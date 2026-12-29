/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Regression for #5527: a missing read right must take the standard 403 exception path. */
@Tag("dxresearch")
class DxResearchLoadQuickListControllerUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldRefuseQuickListRead_whenReadPrivilegeIsMissing() {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        QuickListDao quickLists = createAndRegisterMock(QuickListDao.class);
        LoggedInInfo login = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET",
                "/carlos/oscarResearch/oscarDxResearch/dxResearchLoadQuickList");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);

        try (MockedStatic<CurrentRequest> servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            DxResearchLoadQuickListController action = newController(DxResearchLoadQuickListController.class);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_dxresearch)");

            verify(security).hasPrivilege(login, "_dxresearch", "r", null);
            verifyNoInteractions(quickLists);
            assertThat(request.getSession().getAttribute("allQuickLists")).isNull();
        }
    }
}
