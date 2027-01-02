/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.fax.action;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The addresses of {@link FaxController} as a browser finds them: HTTP methods, rights and values that cannot be read. */
@DisplayName("FaxController addresses")
@Tag("unit")
@Tag("fax")
class FaxControllerMethodGateUnitTest extends CarlosUnitTestBase {

    private static final String PREPARE = "/fax/PrepareFax";
    private static final String QUEUE = "/fax/QueueFax";
    private static final String CANCEL = "/fax/CancelFax";
    private static final String CANCEL_STAGED = "/fax/CancelStagedEFormFax";
    private static final String PREVIEW = "/fax/PreviewFax";
    private static final String PREVIEW_PAGE = "/fax/PreviewFaxPage";
    private static final String PAGE_COUNT = "/fax/FaxPageCount";

    private FaxManager faxes;
    private DocumentAttachmentManager attachments;
    private EFormRenderApprovalService approvals;
    private SecurityInfoManager rights;

    @BeforeEach
    void registerCollaborators() {
        faxes = createAndRegisterMock(FaxManager.class);
        attachments = createAndRegisterMock(DocumentAttachmentManager.class);
        approvals = createAndRegisterMock(EFormRenderApprovalService.class);
        rights = createAndRegisterMock(SecurityInfoManager.class);
    }

    private void grant(String level) {
        when(rights.hasPrivilege(any(), eq("_fax"), eq(level), isNull())).thenReturn(true);
    }

    /** Sends values that can be read, except for those that are named: name, value, name, value ... */
    private static MockHttpServletResponse send(String method, String address, String... fields) throws Exception {
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(FaxController.class)) {
            MockHttpServletRequest request = pages.signedIn(method, address);
            request.setParameter("transactionType", "EFORM");
            request.setParameter("transactionId", "42");
            request.setParameter("demographicNo", "123");
            request.setParameter("faxFilePath", "FAKE.pdf");
            request.setParameter("pageNumber", "1");
            for (int i = 0; i < fields.length; i += 2) {
                request.setParameter(fields[i], fields[i + 1]);
            }
            return pages.send(request);
        }
    }

    static Stream<Arguments> refusedMethods() {
        return Stream.concat(
                Stream.of(PREPARE, QUEUE, CANCEL, CANCEL_STAGED).flatMap(address ->
                        Stream.of("GET", "HEAD", "PUT", "PATCH", "DELETE", "TRACE", "post", "PoSt", "PO\u017fT")
                                .map(method -> Arguments.of(address, method, "POST"))),
                Stream.of(PREVIEW, PREVIEW_PAGE, PAGE_COUNT).flatMap(address ->
                        Stream.of("POST", "PUT", "DELETE").map(method -> Arguments.of(address, method, "GET,HEAD"))));
    }

    @ParameterizedTest(name = "{1} {0} is refused with 405")
    @MethodSource("refusedMethods")
    void shouldSend405_onEveryOtherMethod(String address, String method, String allowed) throws Exception {
        MockHttpServletResponse response = send(method, address);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow").replace(" ", "").split(",")).containsExactlyInAnyOrder(allowed.split(","));
        verifyNoInteractions(faxes, attachments, approvals, rights);
    }

    @ParameterizedTest
    @ValueSource(strings = {PREPARE, QUEUE, CANCEL, CANCEL_STAGED})
    void shouldChangeNothing_onOptions(String address) throws Exception {
        send("OPTIONS", address);

        verifyNoInteractions(faxes, attachments, approvals);
    }

    @ParameterizedTest
    @CsvSource({"POST," + PREPARE, "POST," + QUEUE, "POST," + CANCEL, "POST," + CANCEL_STAGED, "GET," + PREVIEW,
            "GET," + PREVIEW_PAGE, "GET," + PAGE_COUNT})
    void shouldRefuseUser_withoutTheRight(String method, String address) throws Exception {
        if (QUEUE.equals(address)) {
            grant("r");
        }

        assertThat(send(method, address).getStatus()).isEqualTo(403);
        verifyNoInteractions(faxes, attachments, approvals);
    }

    @ParameterizedTest
    @CsvSource({PREPARE + ",transactionType,NOTHING", PREPARE + ",transactionType,''", PREPARE + ",transactionId,x",
            PREPARE + ",transactionId,''", PREPARE + ",demographicNo,x", QUEUE + ",transactionType,NOTHING",
            QUEUE + ",transactionId,x", QUEUE + ",demographicNo,x", CANCEL + ",transactionType,preview",
            CANCEL + ",transactionId,x", CANCEL_STAGED + ",transactionId,x", CANCEL_STAGED + ",demographicNo,x"})
    @DisplayName("should refuse a kind that does not exist and a number that cannot be read")
    void shouldSend400_forUnreadableValue(String address, String field, String value) throws Exception {
        grant("r");
        grant("w");
        when(faxes.getFaxGatewayAccounts(any())).thenReturn(List.of(new FaxConfig()));

        assertThat(send("POST", address, field, value).getStatus()).isEqualTo(400);
        verifyNoInteractions(faxes, attachments, approvals);
    }

    @ParameterizedTest
    @ValueSource(strings = {"x", ""})
    void shouldSend400_forUnreadablePageNumber(String page) throws Exception {
        grant("r");

        assertThat(send("GET", PREVIEW_PAGE, "pageNumber", page).getStatus()).isEqualTo(400);
        verifyNoInteractions(faxes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONSULTATION", "FORM", "RX"})
    @DisplayName("should not prepare a kind that is faxed from its own pages or not at all")
    void shouldSend400_forKindWithOtherPages(String kind) throws Exception {
        grant("r");
        when(faxes.getFaxGatewayAccounts(any())).thenReturn(List.of(new FaxConfig()));

        assertThat(send("POST", PREPARE, "transactionType", kind).getStatus()).isEqualTo(400);
        verifyNoInteractions(attachments, approvals);
    }

    @ParameterizedTest
    @ValueSource(strings = {PREPARE, QUEUE, CANCEL})
    void shouldSayWhy_whenNothingCanBeFaxed(String address) throws Exception {
        grant("r");
        grant("w");
        when(rights.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(true);

        MockHttpServletResponse response = send("POST", address, "recipientFaxNumber", "6045550101");

        if (PREPARE.equals(address)) {
            assertThat(response.getStatus()).as("no account").isEqualTo(503);
            assertThat(response.getForwardedUrl()).endsWith("/documentManager/faxNotAvailable.jsp");
        } else {
            assertThat(response.getStatus()).as("not prepared in this session").isEqualTo(403);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldNotAnswer_atTheOldAddress(String method) throws Exception {
        assertThat(send(method, "/fax/faxAction", "method", "queue").getStatus()).isEqualTo(404);
    }
}
