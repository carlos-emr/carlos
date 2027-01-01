/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt;

import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.UploadData;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The files that wait in the older MCEDT interface, with a stand-in for the Ministry's service. */
@Tag("unit")
@Tag("mcedt")
class UploadControllerUnitTest extends CarlosUnitTestBase {

    private final DelegateFactory factory = mock(DelegateFactory.class);
    private final UploadController controller = new UploadController(factory);
    private final EDTDelegate service = mock(EDTDelegate.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final ExtendedModelMap model = new ExtendedModelMap();
    private final PageMessages messages = PageRequests.messages();

    @BeforeEach
    void addFiles() {
        when(factory.getEDTDelegateInstance()).thenReturn(service);
        for (String description : List.of("FAKE first", "FAKE second", "FAKE third")) {
            var file = new UploadData();
            file.setDescription(description);
            ActionUtils.getUploadList(request.getSession()).add(file);
        }
        ActionUtils.setDetails(request, new ResourcePage(null, List.of()));
    }

    @Test
    void shouldTakeTheTickedFilesOffTheList() {
        request.setParameter("resourceId", "0", "2", "2", "9");

        assertThat(controller.removeSelected(request, model)).isEqualTo("mcedt/uploads");

        assertThat(waiting()).containsExactly("FAKE second");
        assertThat(((McedtUploadsViewModel) model.get("page")).uploads()).hasSize(1);
    }

    @Test
    void shouldAskForANewListOfTheMinistry_afterTheFilesWereSent() throws Exception {
        when(service.upload(any())).thenReturn(new ResourceResult());

        assertThat(controller.send(request, messages, model)).isEqualTo("forward:/mcedt/mcedt");

        assertThat(waiting()).isEmpty();
        assertThat(ActionUtils.getDetails(request)).isNull();
    }

    @Test
    void shouldKeepTheFiles_whenTheyCannotBeSent() throws Exception {
        when(service.upload(any())).thenThrow(new McedtNoticeException("FAKE reason"));

        assertThat(controller.send(request, messages, model)).isEqualTo("mcedt/uploads");

        assertThat(waiting()).hasSize(3);
        assertThat(((McedtUploadsViewModel) model.get("page")).uploads()).hasSize(3);
        assertThat(messages.errors()).singleElement().asString().contains("FAKE reason");
    }

    private List<String> waiting() {
        return ActionUtils.getUploadList(request.getSession()).stream().map(UploadData::getDescription).toList();
    }
}
