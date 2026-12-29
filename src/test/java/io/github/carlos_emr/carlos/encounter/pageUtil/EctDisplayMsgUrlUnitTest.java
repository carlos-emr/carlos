/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

@Tag("unit")
@Tag("encounter")
class EctDisplayMsgUrlUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldPreserveProviderDisplayName_inTheMessengerPopupQuery() {
        var manager = createAndRegisterMock(MessagingManager.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var user = mock(LoggedInInfo.class);
        when(security.hasPrivilege(eq(user), eq("_msg"), eq("r"), isNull())).thenReturn(true);
        when(manager.getMessagesLinkedToDemographic(user, 101)).thenReturn(List.of());
        var request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            var action = spy(new EctDisplayMsgController(security, manager, registered(OscarAppointmentDao.class)));
            doReturn("Messages").when(action).getText(anyString());
            var bean = mock(EctSessionBean.class);
            bean.demographicNo = "101";
            bean.providerNo = "999998";
            for (String name : List.of("Élodie & O'Neil", "A+B", "Name#suffix", "100% name", "漢字 🙂", "A&boxType=9")) {
                bean.userName = name;
                var panel = new NavBarDisplayDAO();
                assertThat(action.getInfo(bean, request, panel)).isTrue();
                URI url = URI.create(panel.getLeftPopup().url());
                Map<String, String> parameters = Arrays.stream(url.getRawQuery().split("&"))
                        .map(pair -> pair.split("=", 2))
                        .collect(Collectors.toMap(pair -> pair[0], pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
                assertThat(url.getPath()).isEqualTo("/carlos/messenger/DisplayDemographicMessages");
                assertThat(url.getRawFragment()).isNull();
                assertThat(parameters).containsExactlyInAnyOrderEntriesOf(Map.of("orderby", "date", "boxType", "3",
                        "demographic_no", "101", "providerNo", "999998", "userName", name));
            }
        }
    }

    @Test
    void shouldNameTheChartsPatient_inEachLinkedMessageLink() {
        var manager = createAndRegisterMock(MessagingManager.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var user = mock(LoggedInInfo.class);
        when(security.hasPrivilege(eq(user), eq("_msg"), eq("r"), isNull())).thenReturn(true);
        var message = new io.github.carlos_emr.carlos.commn.model.MessageTbl();
        message.setId(55);
        message.setSubject("Synthetic subject");
        message.setDate(new java.util.Date(0));
        when(manager.getMessagesLinkedToDemographic(user, 101)).thenReturn(List.of(message));
        var request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            var action = spy(new EctDisplayMsgController(security, manager, registered(OscarAppointmentDao.class)));
            doReturn("Messages").when(action).getText(anyString());
            var bean = mock(EctSessionBean.class);
            bean.demographicNo = "101";
            bean.providerNo = "999998";
            bean.userName = "Synthetic";
            var panel = new NavBarDisplayDAO();

            assertThat(action.getInfo(bean, request, panel)).isTrue();

            assertThat(panel.numItems()).isEqualTo(1);
            // ViewMessage lets a chart reader who is not the sender or a recipient open a message
            // only for the patient this link names (#6934).
            assertThat(panel.getItem(0).getURL())
                    .contains("'/carlos/messenger/ViewMessage?from=encounter&boxType=0&messageID=55&demographic_no=101'");
        }
    }
}
