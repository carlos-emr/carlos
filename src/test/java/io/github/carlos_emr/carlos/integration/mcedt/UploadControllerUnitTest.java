/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt;

import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.UploadData;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** The files that wait in the older MCEDT interface, with a stand-in for the Ministry's service. */
@Tag("unit")
@Tag("mcedt")
class UploadControllerUnitTest extends CarlosUnitTestBase {

    private final UploadController controller = new UploadController();
    private final EDTDelegate service = mock(EDTDelegate.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final PageMessages messages = PageRequests.messages();
    private MockedStatic<DelegateFactory> factory;

    @BeforeEach
    void addFiles() {
        factory = mockStatic(DelegateFactory.class);
        factory.when(DelegateFactory::getEDTDelegateInstance).thenReturn(service);
        for (String description : List.of("FAKE first", "FAKE second", "FAKE third")) {
            var file = new UploadData();
            file.setDescription(description);
            ActionUtils.getUploadList(request.getSession()).add(file);
        }
        ActionUtils.setDetails(request, new ResourcePage(null, List.of()));
    }

    @AfterEach
    void disconnect() {
        factory.close();
    }

    @Test
    void shouldTakeTheTickedFilesOffTheList() {
        request.setParameter("resourceId", "0", "2", "2", "9");

        assertThat(controller.removeSelected(request)).isEqualTo("mcedt/uploads");

        assertThat(waiting()).containsExactly("FAKE second");
    }

    @Test
    void shouldAskForANewListOfTheMinistry_afterTheFilesWereSent() throws Exception {
        when(service.upload(any())).thenReturn(new ResourceResult());

        assertThat(controller.send(request, messages)).isEqualTo("forward:/mcedt/mcedt");

        assertThat(waiting()).isEmpty();
        assertThat(ActionUtils.getDetails(request)).isNull();
    }

    @Test
    void shouldKeepTheFiles_whenTheyCannotBeSent() throws Exception {
        when(service.upload(any())).thenThrow(new McedtNoticeException("FAKE reason"));

        assertThat(controller.send(request, messages)).isEqualTo("mcedt/uploads");

        assertThat(waiting()).hasSize(3);
        assertThat(messages.errors()).singleElement().asString().contains("FAKE reason");
    }

    private List<String> waiting() {
        return ActionUtils.getUploadList(request.getSession()).stream().map(UploadData::getDescription).toList();
    }
}
