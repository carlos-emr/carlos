/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.actions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@Tag("fast")
class AddGroupControllerUnitTest extends CarlosUnitTestBase {
    private EFormGroupDao groups;

    @BeforeEach
    void allowGroupAdministration() {
        authorizeEndpoint("w", "_admin.eform");
        groups = createAndRegisterMock(EFormGroupDao.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "FAKE-1234567890123456",
            "\u00a0", "\u2007", "\u202f", "\ufeff", "\u001c", "\u0085", " \t\u00a0\u202f\u2007 "})
    void shouldRefuseAnUnusableName_beforeWritingTheGroupMarker(String name) throws Exception {
        try (var pages = PageServletFixture.withRegisteredMocks(AddGroupController.class)) {
            var request = pages.signedIn("POST", "/eform/addGroup");
            if (name != null) {
                request.setParameter("groupName", name);
            }

            var response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getRedirectedUrl()).isNull();
            verifyNoInteractions(groups);
        }
    }

    @Test
    void shouldKeepNonbreakingSpacesInTheIdentifier_whenTheNameContainsText() throws Exception {
        try (var pages = PageServletFixture.withRegisteredMocks(AddGroupController.class)) {
            var request = pages.signedIn("POST", "/eform/addGroup");
            String name = "\u00a0FAKE\u00a0group\u202f";
            request.setParameter("groupName", name);

            var response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(302);
            assertThat(response.getRedirectedUrl()).isEqualTo(
                    "/carlos/eform/efmmanageformgroups?group_view=%C2%A0FAKE%C2%A0group%E2%80%AF");
            verify(groups).addActiveFormIfMissing(name, 0);
        }
    }

    @Test
    void shouldCreateAndReopenTheGroup_whenItsNameFitsExactly() throws Exception {
        try (var pages = PageServletFixture.withRegisteredMocks(AddGroupController.class)) {
            var request = pages.signedIn("POST", "/eform/addGroup");
            String name = "FAKE-123456789012345";
            request.setParameter("groupName", name);

            var response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(302);
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/eform/efmmanageformgroups?group_view=" + name);
            verify(groups).addActiveFormIfMissing(name, 0);
        }
    }
}
