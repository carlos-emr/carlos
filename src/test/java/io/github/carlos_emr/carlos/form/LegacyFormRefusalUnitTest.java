/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.ConcurrentModificationException;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("form")
class LegacyFormRefusalUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"/form/SaveForm", "/form/SaveFormAndClose", "/form/AutosaveForm"})
    void shouldMarkStaleEditorAndReopenHeader_forLegacySavePosts(String path) {
        var request = new MockHttpServletRequest("POST", "/carlos" + path);
        request.setContextPath("/carlos");
        request.setServletPath(path);
        var response = new MockHttpServletResponse();

        LegacyFormRefusal.reject(request, response, new StaleFormRevisionException());

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(response.getHeader("X-Native-Reopen")).isEqualTo("1");
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.nativeForm.staleEditor");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/form/SaveForm", "/form/SaveFormAndClose", "/form/AutosaveForm"})
    void shouldMarkStaleEditorAndReopenHeader_whenOnlyRequestUriIsPopulated(String path) {
        var request = new MockHttpServletRequest("POST", "/carlos" + path);
        request.setContextPath("/carlos");
        var response = new MockHttpServletResponse();

        LegacyFormRefusal.reject(request, response, new StaleFormRevisionException());

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(response.getHeader("X-Native-Reopen")).isEqualTo("1");
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.nativeForm.staleEditor");
    }

    @Test
    void shouldSendConflictWithoutReopenHeader_forNonSaveOrConcurrentModification() {
        var getRequest = new MockHttpServletRequest("GET", "/form/SaveForm");
        var getResponse = new MockHttpServletResponse();
        LegacyFormRefusal.reject(getRequest, getResponse, new StaleFormRevisionException());
        assertThat(getResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(getResponse.getHeader("X-Native-Reopen")).isNull();

        var printRequest = new MockHttpServletRequest("POST", "/form/SaveFormAndPrint");
        printRequest.setServletPath("/form/SaveFormAndPrint");
        var printResponse = new MockHttpServletResponse();
        LegacyFormRefusal.reject(printRequest, printResponse, new StaleFormRevisionException());
        assertThat(printResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(printResponse.getHeader("X-Native-Reopen")).isNull();

        var cmeRequest = new MockHttpServletRequest("POST", "/form/SaveForm");
        cmeRequest.setServletPath("/form/SaveForm");
        var cmeResponse = new MockHttpServletResponse();
        LegacyFormRefusal.reject(cmeRequest, cmeResponse, new ConcurrentModificationException());
        assertThat(cmeResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(cmeResponse.getHeader("X-Native-Reopen")).isNull();
    }

    @Test
    void shouldExplainThatThePrintedPageIsMissing_forAPrintWithoutThePackage() {
        var request = new MockHttpServletRequest("POST", "/form/createpdf");
        var response = new MockHttpServletResponse();
        LegacyFormRefusal.withoutPrintedPage(request, response);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNPROCESSABLE_CONTENT);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.refusal.formPrintedPageMissing");
        assertThat(response.getHeader("X-Native-Reopen")).isNull();
    }

    @Test
    void shouldMapStorageBadRequestIoAndUnexpectedFailures_toExpectedStatuses() {
        var storageRequest = new MockHttpServletRequest("POST", "/form/SaveForm");
        var storageResponse = new MockHttpServletResponse();
        LegacyFormRefusal.reject(storageRequest, storageResponse, new FormStorageUnavailableException());
        assertThat(storageResponse.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        assertThat(storageRequest.getAttribute("nativeFormStorageUnavailable")).isEqualTo(Boolean.TRUE);

        var badResponse = new MockHttpServletResponse();
        LegacyFormRefusal.reject(new MockHttpServletRequest(), badResponse, new IllegalArgumentException("bad"));
        assertThat(badResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

        var ioResponse = new MockHttpServletResponse();
        LegacyFormRefusal.reject(new MockHttpServletRequest(), ioResponse, new IOException("io"));
        assertThat(ioResponse.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);

        var unexpectedResponse = new MockHttpServletResponse();
        LegacyFormRefusal.reject(new MockHttpServletRequest(), unexpectedResponse, new IllegalStateException("oops"));
        assertThat(unexpectedResponse.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
    }
}
