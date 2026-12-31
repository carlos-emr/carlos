/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.Assignment;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.Author;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.Outcome;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.Refusal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.integration.oneid.web.OneIdAdminPages.REMOTE_ADDR;
import static io.github.carlos_emr.carlos.integration.oneid.web.OneIdAdminPages.SECURITY_NO;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * The page on which an administrator assigns organisations (UAO) to clinicians: the right for each address, what the
 * forms hand to {@link OneIdUaoAssignmentService}, and what the page says of its answer. What a change does to the
 * tables and to the grants is in {@code OneIdUaoAssignmentServiceUnitTest} and {@link OneIdAdminUaoIntegrationTest}.
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID organisations of the clinicians: rights, methods and forms")
class OneIdAdminUaoControllerUnitTest {

    private static final String CONFIG = "_admin.oneid.config";
    private static final String ADDRESS = "/admin/oneId/uao";
    private static final String PAGE = "/WEB-INF/jsp/admin/oneid/uao.jsp";
    private static final Assignment ASSIGNMENT = new Assignment("999997", "fake-upi");
    private static final Author AUTHOR = new Author("fake-deployment", SECURITY_NO, REMOTE_ADDR);

    private final OneIdProfileRuntimeLoader runtimeLoader = mock(OneIdProfileRuntimeLoader.class);
    private final OneIdUaoAuthorityDao dao = mock(OneIdUaoAuthorityDao.class);
    private final OneIdUaoAssignmentService changes = mock(OneIdUaoAssignmentService.class);
    private final List<OneIdUaoAuthority> listed = List.of(new OneIdUaoAuthority());
    private final OneIdAdminPages pages = new OneIdAdminPages(OneIdAdminUaoController.class,
            _ -> new OneIdAdminUaoController(providerOf(runtimeLoader), providerOf(dao), providerOf(changes)));

    @BeforeEach
    void setUp() {
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn("fake-deployment");
        when(runtimeLoader.getTrustRoots()).thenReturn(roots);
        when(dao.findAllOrdered()).thenReturn(listed);
        when(changes.save(any(), anyString(), anyBoolean(), any())).thenReturn(new Outcome("REF-3", null, null));
        when(changes.deactivate(any(), any())).thenReturn(new Outcome("REF-4", null, null));
        pages.grantOnly(CONFIG, "w");
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private static Map<String, String> form(String providerNo, String upi, String name) {
        Map<String, String> form = new HashMap<>();
        form.put("providerNo", providerNo);
        form.put("uaoUpi", upi);
        form.put("friendlyName", name);
        form.values().removeIf(value -> value == null);
        return form;
    }

    /** Sends a form; both operations answer with the page and its list. */
    private void submit(String operation, Map<String, String> form) throws Exception {
        assertThat(pages.post(ADDRESS + operation, form).getForwardedUrl()).isEqualTo(PAGE);
        assertThat(pages.response.getStatus()).isEqualTo(200);
        assertThat(pages.shown("oneIdUaoList")).isSameAs(listed);
    }

    @ParameterizedTest(name = "a {0} is served with only the read right granted")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should list the organisations with only the read right")
    void shouldListWithOnlyTheReadRight_forALink(String method) throws Exception {
        pages.grantOnly(CONFIG, "r");

        pages.send(method, ADDRESS, form("999997", "fake-upi", "FAKE Clinic"));

        assertThat(pages.response.getForwardedUrl()).isEqualTo(PAGE);
        verify(pages.rights).hasPrivilege(any(), eq(CONFIG), eq("r"), isNull());
        assertThat(pages.shown("oneIdUaoList")).isSameAs(listed);
        assertThat(pages.response.getHeader("Cache-Control")).contains("no-store");
        verifyNoInteractions(changes);
    }

    @ParameterizedTest(name = "{0} {1} needs {2}")
    @CsvSource({"GET,'',r", "POST,Save,w", "POST,Deactivate,w"})
    @DisplayName("should refuse whoever has every right but the one of the address")
    void shouldRefuse_withoutTheRightOfTheAddress(String method, String operation, String right) throws Exception {
        pages.grantEverythingBut(CONFIG, right);

        pages.send(method, ADDRESS + operation, form("999997", "fake-upi", "FAKE Clinic"));

        assertThat(pages.response.getStatus()).isEqualTo(403);
        verifyNoInteractions(dao, changes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Save", "Deactivate"})
    @DisplayName("should ask for the write right, and not the read right, when something is changed")
    void shouldAskForWrite_whenSomethingIsChanged(String operation) throws Exception {
        submit(operation, form("999997", "fake-upi", "FAKE Clinic"));

        verify(pages.rights).hasPrivilege(any(), eq(CONFIG), eq("w"), isNull());
        verify(pages.rights, never()).hasPrivilege(any(), anyString(), eq("r"), isNull());
    }

    @ParameterizedTest(name = "{0} {1} is answered 405")
    @CsvSource({"PUT,''", "DELETE,''", "PATCH,''", "POST,''", "GET,Save", "HEAD,Save", "GET,Deactivate",
            "HEAD,Deactivate"})
    @DisplayName("should answer 405 when the page is posted to or a change is asked for by a link")
    void shouldAnswer405_forAnyOtherMethod(String method, String operation) throws Exception {
        pages.send(method, ADDRESS + operation, form("999997", "fake-upi", "FAKE Clinic"));

        assertThat(pages.response.getStatus()).isEqualTo(405);
        verifyNoInteractions(dao, changes);
    }

    @ParameterizedTest
    @CsvSource({"GET,save", "HEAD,deactivate"})
    @DisplayName("should refuse a link to the page that names an operation")
    void shouldRefuseTheLink_whenItNamesAnOperation(String method, String operation) throws Exception {
        pages.grantOnly(CONFIG, "r");

        pages.send(method, ADDRESS, Map.of("operation", operation));

        assertThat(pages.response.getStatus()).isEqualTo(400);
        verifyNoInteractions(dao, changes);
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"GET,''", "POST,Save", "POST,Deactivate"})
    @DisplayName("should answer 404 and touch nothing when the clinic is not in Ontario")
    void shouldAnswerNotFound_whenTheClinicIsNotInOntario(String method, String operation) throws Exception {
        pages.inProvince("BC");

        pages.send(method, ADDRESS + operation, form("999997", "fake-upi", "FAKE Clinic"));

        assertThat(pages.response.getStatus()).isEqualTo(404);
        verifyNoInteractions(runtimeLoader, dao, changes);
    }

    @ParameterizedTest(name = "{0} of providerNo=\"{1}\" uaoUpi=\"{2}\" name=\"{3}\" is refused")
    @CsvSource(value = {"Save,NULL,fake-upi,FAKE Clinic", "Save,'',fake-upi,FAKE Clinic", "Save,'  ',fake-upi,FAKE Clinic",
            "Save,999997,NULL,FAKE Clinic", "Save,999997,'',FAKE Clinic", "Save,999997,'  ',FAKE Clinic",
            "Save,999997,fake-upi,NULL", "Save,999997,fake-upi,''", "Save,999997,fake-upi,'   '",
            "Deactivate,NULL,fake-upi,NULL", "Deactivate,' ',fake-upi,NULL", "Deactivate,999997,NULL,NULL",
            "Deactivate,999997,' ',NULL"}, nullValues = "NULL")
    @DisplayName("should refuse with the required-fields message when a value is missing or blank")
    void shouldRefuseWithTheRequiredMessage_whenAValueIsMissingOrBlank(String operation, String providerNo, String upi,
            String name) throws Exception {
        submit(operation, form(providerNo, upi, name));

        assertThat(pages.shown("oneIdUaoError"))
                .isEqualTo("Provider number, UAO UPI, and friendly name are required.");
        assertThat(pages.shown("oneIdUaoSuccess")).isNull();
        verifyNoInteractions(changes);
    }

    @ParameterizedTest(name = "defaultAuthority=\"{0}\" gives {1}")
    @CsvSource(value = {"true,true", "TRUE,true", "false,false", "NULL,false"}, nullValues = "NULL")
    @DisplayName("should save the trimmed values, the default only when it is ticked, and who did it")
    void shouldSaveTheTrimmedValues_forTheAdministrator(String ticked, boolean expected) throws Exception {
        Map<String, String> form = form(" 999997 ", " fake-upi ", " FAKE Clinic ");
        if (ticked != null) {
            form.put("defaultAuthority", ticked);
        }

        submit("Save", form);

        verify(changes).save(ASSIGNMENT, "FAKE Clinic", expected, AUTHOR);
        assertThat(pages.shown("oneIdUaoSuccess")).isEqualTo(Boolean.TRUE);
        assertThat(pages.shown("oneIdSupportRef")).isEqualTo("REF-3");
        assertThat(pages.shown("oneIdUaoError")).isNull();
        assertThat(pages.shown("oneIdUaoErrorKey")).isNull();
    }

    @Test
    @DisplayName("should deactivate the trimmed pair, which needs no friendly name")
    void shouldDeactivateTheTrimmedPair_forTheAdministrator() throws Exception {
        submit("Deactivate", form(" 999997 ", " fake-upi ", null));

        verify(changes).deactivate(ASSIGNMENT, AUTHOR);
        assertThat(pages.shown("oneIdUaoSuccess")).isEqualTo(Boolean.TRUE);
        assertThat(pages.shown("oneIdSupportRef")).isEqualTo("REF-4");
    }

    @Test
    @DisplayName("should list the organisations after the change, not before it")
    void shouldListTheOrganisations_afterTheChange() throws Exception {
        submit("Save", form("999997", "fake-upi", "FAKE Clinic"));

        InOrder order = inOrder(changes, dao);
        order.verify(changes).save(any(), anyString(), anyBoolean(), any());
        order.verify(dao).findAllOrdered();
    }

    @ParameterizedTest(name = "{0} is told as {1}")
    @CsvSource({"PROVIDER_UNKNOWN,oneid.admin.uao.error.providerUnknown",
            "UAO_UPI_TOO_LONG,oneid.admin.uao.error.uaoUpiTooLong",
            "FRIENDLY_NAME_TOO_LONG,oneid.admin.uao.error.friendlyNameTooLong",
            "ASSIGNMENT_NOT_FOUND,oneid.admin.uao.error.assignmentNotFound"})
    @DisplayName("should say why a change was refused")
    void shouldTellTheReason_whenTheChangeIsRefused(Refusal refusal, String key) throws Exception {
        when(changes.save(any(), anyString(), anyBoolean(), any())).thenReturn(new Outcome(null, refusal, null));
        when(changes.deactivate(any(), any())).thenReturn(new Outcome(null, refusal, null));

        for (String operation : List.of("Save", "Deactivate")) {
            submit(operation, form("999997", "fake-upi", "FAKE Clinic"));

            assertThat(pages.shown("oneIdUaoErrorKey")).isEqualTo(key);
            assertThat(pages.shown("oneIdUaoSuccess")).isNull();
        }
    }

    @Test
    @DisplayName("should name the entry that has the organisation in the other notation")
    void shouldNameTheExistingEntry_whenTheOrganisationIsThereInTheOtherNotation() throws Exception {
        when(changes.save(any(), anyString(), anyBoolean(), any()))
                .thenReturn(new Outcome(null, Refusal.IN_OTHER_NOTATION, "100000000001"));

        submit("Save", form("999997", "2.16.840.1.113883.3.239.9:100000000001", "FAKE Clinic"));

        assertThat(pages.shown("oneIdUaoError")).isEqualTo("This provider already has this organization, entered as "
                + "100000000001. Update or deactivate that entry instead.");
        assertThat(pages.shown("oneIdUaoSuccess")).isNull();
    }
}
