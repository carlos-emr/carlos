/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.eform.util;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("EFormRenderApprovalService")
@Tag("unit")
@Tag("fast")
@Tag("eform")
class EFormRenderApprovalServiceUnitTest {

    @Test
    @DisplayName("should issue a one-time approval bound to session, user, patient, form, and operation")
    void shouldIssueOneTimeApproval_withExactRequestBindings() {
        EFormRenderApprovalService service = new EFormRenderApprovalService();
        MockHttpServletRequest request = requestWithSession();
        LoggedInInfo user = user("999998");
        EFormRenderCompletenessReport report =
                new EFormRenderCompletenessReport(2, 1, 0, 0, true, false, false, false);

        String token = service.issue(request, user, 42, "123",
                EFormRenderApprovalService.Operation.FAX, report);
        EFormRenderApproval approval = service.consume(request, user, 42, "123",
                EFormRenderApprovalService.Operation.FAX, token);

        assertThat(token).matches("[A-Za-z0-9_-]{40,}");
        assertThat(approval).isNotNull().hasToString("[eform-render-approval]");
        assertThat(approval.permits(42, "999998", report)).isTrue();
        assertThat(approval.permits(43, "999998", report)).isFalse();
        assertThat(approval.permits(42, "999997", report)).isFalse();
        assertThat(approval.permits(
                42, "999998", new EFormRenderCompletenessReport(3, 1, 0, 0, true, false, false, false))).isFalse();
        assertThat(service.consume(request, user, 42, "123",
                EFormRenderApprovalService.Operation.FAX, token)).isNull();
    }

    @Test
    @DisplayName("should consume and reject a ticket presented for a different operation")
    void shouldRejectAndConsumeTicket_forDifferentOperation() {
        EFormRenderApprovalService service = new EFormRenderApprovalService();
        MockHttpServletRequest request = requestWithSession();
        LoggedInInfo user = user("999998");
        EFormRenderCompletenessReport report =
                new EFormRenderCompletenessReport(1, 0, 0, 0, false, false, false, false);
        String token = service.issue(request, user, 42, "123",
                EFormRenderApprovalService.Operation.PREVIEW, report);

        assertThat(service.consume(request, user, 42, "123",
                EFormRenderApprovalService.Operation.FAX, token)).isNull();
        assertThat(service.consume(request, user, 42, "123",
                EFormRenderApprovalService.Operation.PREVIEW, token)).isNull();
    }

    @Test
    @DisplayName("should accumulate exact approvals for multiple eForms in one composite document")
    void shouldAccumulateExactApprovals_forCompositeDocument() {
        EFormRenderApprovalService service = new EFormRenderApprovalService();
        MockHttpServletRequest request = requestWithSession();
        LoggedInInfo user = user("999998");
        EFormRenderCompletenessReport firstReport =
                new EFormRenderCompletenessReport(1, 0, 0, 0, false, false, false, false);
        EFormRenderCompletenessReport secondReport =
                new EFormRenderCompletenessReport(0, 2, 0, 0, false, true, false, false);

        String firstToken = service.issue(request, user, 42, "123",
                EFormRenderApprovalService.Operation.FAX, firstReport, null, 101);
        EFormRenderApproval firstApproval = service.consume(request, user, 42, "123",
                EFormRenderApprovalService.Operation.FAX, firstToken);
        String secondToken = service.issue(request, user, 42, "123",
                EFormRenderApprovalService.Operation.FAX, secondReport, firstApproval, 102);
        EFormRenderApproval combined = service.consume(request, user, 42, "123",
                EFormRenderApprovalService.Operation.FAX, secondToken);

        assertThat(combined).isNotNull();
        assertThat(combined.permits(101, "999998", firstReport)).isTrue();
        assertThat(combined.permits(102, "999998", secondReport)).isTrue();
        assertThat(combined.permits(42, "999998", firstReport)).isFalse();
    }

    @Test
    @DisplayName("should refuse to issue an approval for a complete render")
    void shouldRefuseApproval_forCompleteRender() {
        EFormRenderApprovalService service = new EFormRenderApprovalService();

        assertThatThrownBy(() -> service.issue(
                requestWithSession(), user("999998"), 42, "123",
                EFormRenderApprovalService.Operation.PREVIEW,
                EFormRenderCompletenessReport.complete()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /**
     * The six checks {@code consume} makes, one test each.
     *
     * <p>They share a single compound condition and a single {@code return null}, so before these
     * existed only two of the six were covered — replay and wrong operation. The demographic check
     * is the one that stops a ticket minted for one patient being spent on another's document, and
     * it had no test at all.</p>
     */
    @org.junit.jupiter.api.Nested
    @DisplayName("consume rejects a ticket that does not match")
    class ConsumeBindings {

        private final EFormRenderApprovalService service = new EFormRenderApprovalService();
        private final MockHttpServletRequest request = requestWithSession();
        private final LoggedInInfo user = user("999998");
        private String token;

        @org.junit.jupiter.api.BeforeEach
        void issueTicket() {
            token = service.issue(request, user, 42, "123",
                    EFormRenderApprovalService.Operation.DOWNLOAD, incompleteReport());
        }

        @Test
        @DisplayName("should reject a ticket presented for a different patient")
        void shouldReject_forDifferentDemographic() {
            // Cross-patient reuse: the highest-risk single line in the service.
            assertThat(service.consume(request, user, 42, "456",
                    EFormRenderApprovalService.Operation.DOWNLOAD, token)).isNull();
        }

        @Test
        @DisplayName("should reject a ticket presented from a different session")
        void shouldReject_fromDifferentSession() {
            MockHttpServletRequest otherBrowser = requestWithSession();

            assertThat(service.consume(otherBrowser, user, 42, "123",
                    EFormRenderApprovalService.Operation.DOWNLOAD, token)).isNull();
        }

        @Test
        @DisplayName("should reject a ticket presented by a different provider")
        void shouldReject_forDifferentProvider() {
            assertThat(service.consume(request, user("999997"), 42, "123",
                    EFormRenderApprovalService.Operation.DOWNLOAD, token)).isNull();
        }

        @Test
        @DisplayName("should reject a ticket presented for a different eForm")
        void shouldReject_forDifferentFdid() {
            assertThat(service.consume(request, user, 43, "123",
                    EFormRenderApprovalService.Operation.DOWNLOAD, token)).isNull();
        }

        @Test
        @DisplayName("should reject a ticket presented for a different operation")
        void shouldReject_forDifferentOperation() {
            assertThat(service.consume(request, user, 42, "123",
                    EFormRenderApprovalService.Operation.FAX, token)).isNull();
        }

        @Test
        @DisplayName("should reject a ticket after its two-minute lifetime")
        void shouldReject_afterTicketLifetime() {
            // The approval page is a list of clinical omissions meant to be read, so exceeding the
            // TTL is an ordinary outcome rather than an attack.
            //
            // This asserts the CONTRACT (an expired ticket is refused), not one mechanism. Expiry is
            // enforced twice — Caffeine's expireAfterWrite eviction and the explicit isAfter(...)
            // comparison in consume — and both read the injected clock, so the cache drops the entry
            // first and consume sees a null pending. Verified by mutation: deleting the explicit
            // comparison leaves this green. It is kept as defence in depth, because the two would
            // diverge the moment the cache's eviction policy or ticker changed, and the failure mode
            // of losing it silently is an approval that outlives its stated lifetime.
            java.time.Instant start = java.time.Instant.parse("2026-07-27T10:00:00Z");
            java.util.concurrent.atomic.AtomicReference<java.time.Instant> now =
                    new java.util.concurrent.atomic.AtomicReference<>(start);
            EFormRenderApprovalService clocked =
                    new EFormRenderApprovalService(movableClock(now));
            String issued = clocked.issue(request, user, 42, "123",
                    EFormRenderApprovalService.Operation.DOWNLOAD, incompleteReport());

            now.set(start.plusSeconds(119));
            assertThat(clocked.consume(request, user, 42, "123",
                    EFormRenderApprovalService.Operation.DOWNLOAD, issued))
                    .describedAs("still inside the two-minute window").isNotNull();

            String second = clocked.issue(request, user, 42, "123",
                    EFormRenderApprovalService.Operation.DOWNLOAD, incompleteReport());
            now.set(now.get().plusSeconds(121));
            assertThat(clocked.consume(request, user, 42, "123",
                    EFormRenderApprovalService.Operation.DOWNLOAD, second)).isNull();
        }

        @Test
        @DisplayName("should refuse to inherit digests from another provider's approval")
        void shouldRefuseInheritingDigests_fromAnotherProvider() {
            EFormRenderApproval mine = service.consume(request, user, 42, "123",
                    EFormRenderApprovalService.Operation.DOWNLOAD, token);

            assertThatThrownBy(() -> service.issue(request, user("999997"), 43, "123",
                    EFormRenderApprovalService.Operation.DOWNLOAD, incompleteReport(), mine, 43))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("different provider");
        }

        @Test
        @DisplayName("should refuse to inherit digests approved for another patient or operation")
        void shouldRefuseInheritingDigests_fromAnotherScope() {
            // A composite flow that previewed a document and then reused that approval to seed a fax
            // ticket would otherwise promote PREVIEW-approved omissions into a FAX: the clinician
            // consented to look at an incomplete document, not to send one.
            EFormRenderApproval forDownload = service.consume(request, user, 42, "123",
                    EFormRenderApprovalService.Operation.DOWNLOAD, token);

            assertThatThrownBy(() -> service.issue(request, user, 43, "123",
                    EFormRenderApprovalService.Operation.FAX, incompleteReport(), forDownload, 43))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("different patient or operation");
            assertThatThrownBy(() -> service.issue(request, user, 43, "456",
                    EFormRenderApprovalService.Operation.DOWNLOAD, incompleteReport(), forDownload, 43))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("different patient or operation");
        }
    }


    @Test
    @DisplayName("should claim, cancel, and expire staged fax previews without leaking files")
    void shouldManageStagedFaxPreviewLifecycle_withoutLeakingFiles() throws java.io.IOException {
        java.time.Instant start = java.time.Instant.parse("2026-07-28T10:00:00Z");
        java.util.concurrent.atomic.AtomicReference<java.time.Instant> now =
                new java.util.concurrent.atomic.AtomicReference<>(start);
        EFormRenderApprovalService service = new EFormRenderApprovalService(movableClock(now));
        MockHttpServletRequest request = requestWithSession();
        LoggedInInfo user = user("999998");
        java.nio.file.Path root = java.nio.file.Path.of(
                System.getProperty("java.io.tmpdir"), "carlos-temp");
        java.nio.file.Files.createDirectories(root);
        java.nio.file.Path testRoot = java.nio.file.Files.createTempDirectory(root, "staged-fax-test-");
        try {
            // Created inside the guarded try: if a later createTempFile throws, the finally below
            // still reclaims testRoot and everything already created under it via a recursive
            // sweep, instead of leaking a partially-populated directory into the shared
            // carlos-temp root (the earlier version created these before the try, so only the
            // finally's fixed, individually-named deletes ever ran — none of them for a failure
            // that happened before all four names were assigned).
            java.nio.file.Path claimed = java.nio.file.Files.createTempFile(testRoot, "claimed-", ".pdf");
            java.nio.file.Path cancelled = java.nio.file.Files.createTempFile(testRoot, "cancelled-", ".pdf");
            java.nio.file.Path expired = java.nio.file.Files.createTempFile(testRoot, "expired-", ".pdf");
            java.nio.file.Path abandoned = java.nio.file.Files.createTempFile(testRoot, "abandoned-", ".pdf");

            java.util.Map<Integer, EFormRenderCompletenessReport> reports = new java.util.HashMap<>();
            reports.put(42, incompleteReport());
            reports.put(43, null);
            String claimToken = service.issueStagedFaxPreview(request, user, 42, "123",
                    reports, 1, claimed);
            now.set(start.plus(java.time.Duration.ofMinutes(9)));
            EFormRenderApprovalService.StagedFaxPreview staged =
                    service.consumeStagedFaxPreview(request, user, 42, "123", claimToken);
            assertThat(staged).isNotNull();
            assertThat(staged.advisoryIssueCount()).isEqualTo(1);
            assertThat(java.nio.file.Files.exists(claimed))
                    .describedAs("the claimed PDF remains available for the fax pipeline")
                    .isTrue();

            String cancelledToken = service.issueStagedFaxPreview(request, user, 42, "123",
                    java.util.Map.of(42, incompleteReport()), 0, cancelled);
            assertThat(service.cancelStagedFaxPreview(
                    request, user, 42, "123", cancelledToken)).isTrue();
            assertThat(java.nio.file.Files.exists(cancelled)).isFalse();
            assertThat(service.consumeStagedFaxPreview(
                    request, user, 42, "123", cancelledToken)).isNull();

            String expiredToken = service.issueStagedFaxPreview(request, user, 42, "123",
                    java.util.Map.of(42, incompleteReport()), 0, expired);
            now.set(start.plus(java.time.Duration.ofMinutes(20)));
            assertThat(service.consumeStagedFaxPreview(
                    request, user, 42, "123", expiredToken)).isNull();
            assertThat(java.nio.file.Files.exists(expired)).isFalse();

            String abandonedToken = service.issueStagedFaxPreview(request, user, 42, "123",
                    java.util.Map.of(42, incompleteReport()), 0, abandoned);
            service.invalidateStagedFaxPreviewsForSession(request.getSession().getId());
            assertThat(java.nio.file.Files.exists(abandoned)).isFalse();
            assertThat(service.consumeStagedFaxPreview(
                    request, user, 42, "123", abandonedToken)).isNull();
        } finally {
            deleteRecursivelyQuietly(testRoot);
        }
    }

    @Test
    @DisplayName("should log and keep the file when a staged fax preview's cleanup delete fails, instead of silently losing track of it")
    void shouldHandleCleanupFailure_withoutSilentlyLosingStagedFaxPreview() throws java.io.IOException {
        EFormRenderApprovalService service = new EFormRenderApprovalService();
        MockHttpServletRequest request = requestWithSession();
        LoggedInInfo user = user("999998");
        java.nio.file.Path root = java.nio.file.Path.of(
                System.getProperty("java.io.tmpdir"), "carlos-temp");
        java.nio.file.Files.createDirectories(root);
        java.nio.file.Path testRoot =
                java.nio.file.Files.createTempDirectory(root, "staged-fax-cleanup-fail-test-");
        try {
            java.nio.file.Path staged = java.nio.file.Files.createTempFile(testRoot, "undeletable-", ".pdf");
            String token = service.issueStagedFaxPreview(request, user, 42, "123",
                    java.util.Map.of(42, incompleteReport()), 0, staged);

            // Simulate a transient cleanup failure: swap the staged file for a non-empty directory
            // at the same path, so Files.deleteIfExists throws DirectoryNotEmptyException
            // regardless of process privileges (a permission-based simulation would be a no-op for
            // a root process, which the devcontainer commonly runs as).
            java.nio.file.Files.delete(staged);
            java.nio.file.Files.createDirectory(staged);
            java.nio.file.Files.createFile(staged.resolve("locked"));

            try (io.github.carlos_emr.carlos.test.logging.LogCapture logs =
                    io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(EFormRenderApprovalService.class)) {
                // Cancelling drives the same deleteUnlessClaimed() path the cache's removal
                // listener (expiry/eviction/session invalidation) uses.
                assertThat(service.cancelStagedFaxPreview(request, user, 42, "123", token)).isTrue();

                assertThat(java.nio.file.Files.exists(staged))
                        .describedAs("a failed cleanup delete must not be silently treated as success")
                        .isTrue();
                assertThat(logs.messages())
                        .anyMatch(message -> message.contains("Unable to delete unclaimed staged fax preview PDF"));
            }
        } finally {
            deleteRecursivelyQuietly(testRoot);
        }
    }

    @Test
    @DisplayName("should permanently refuse to claim a staged fax preview once revoked, even when its cleanup delete fails")
    void shouldRefuseClaim_afterRevocationEvenWhenCleanupDeleteFails() throws java.io.IOException {
        EFormRenderApprovalService service = new EFormRenderApprovalService();
        MockHttpServletRequest request = requestWithSession();
        LoggedInInfo user = user("999998");
        java.nio.file.Path root = java.nio.file.Path.of(
                System.getProperty("java.io.tmpdir"), "carlos-temp");
        java.nio.file.Files.createDirectories(root);
        java.nio.file.Path testRoot =
                java.nio.file.Files.createTempDirectory(root, "staged-fax-revoke-race-test-");
        try {
            java.nio.file.Path staged = java.nio.file.Files.createTempFile(testRoot, "undeletable-", ".pdf");
            String token = service.issueStagedFaxPreview(request, user, 42, "123",
                    java.util.Map.of(42, incompleteReport()), 0, staged);

            // Capture the same StagedFaxPreview object reference a concurrent
            // consumeStagedFaxPreview() call would have captured from the cache before
            // cancellation removes the entry -- this is exactly the race a caller can win against
            // a concurrent revocation.
            EFormRenderApprovalService.StagedFaxPreview racingReference =
                    service.peekStagedFaxPreviewForTest(token);
            assertThat(racingReference).isNotNull();

            // Force the revocation's cleanup delete to fail (same technique as the test above).
            java.nio.file.Files.delete(staged);
            java.nio.file.Files.createDirectory(staged);
            java.nio.file.Files.createFile(staged.resolve("locked"));

            assertThat(service.cancelStagedFaxPreview(request, user, 42, "123", token)).isTrue();

            // The revocation must be permanent even though its cleanup delete failed: a caller
            // racing the cancellation with the same object reference must never be able to claim
            // it and hand a revoked approval's PDF to the fax pipeline.
            assertThat(racingReference.claim())
                    .describedAs("a revoked staged fax preview must never become claimable again, "
                            + "regardless of whether its cleanup delete succeeded")
                    .isNull();
        } finally {
            deleteRecursivelyQuietly(testRoot);
        }
    }

    private static EFormRenderCompletenessReport incompleteReport() {
        return new EFormRenderCompletenessReport(2, 1, 0, 0, true, false, false, false);
    }

    /**
     * Best-effort recursive cleanup for a test-owned temp directory. Tolerant of a directory that
     * was only partially populated (an earlier setup step threw) or already removed, so it is safe
     * to call unconditionally from a {@code finally} block.
     */
    private static void deleteRecursivelyQuietly(java.nio.file.Path root) {
        if (root == null || !java.nio.file.Files.exists(root)) {
            return;
        }
        try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(root)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try {
                    java.nio.file.Files.deleteIfExists(path);
                } catch (java.io.IOException ignored) {
                    // Best-effort test cleanup; leaving a stray temp file here does not affect
                    // test correctness.
                }
            });
        } catch (java.io.IOException ignored) {
            // Best-effort test cleanup.
        }
    }

    /** A clock whose instant the test moves, so the TTL can be crossed without waiting. */
    private static java.time.Clock movableClock(
            java.util.concurrent.atomic.AtomicReference<java.time.Instant> now) {
        return new java.time.Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return java.time.ZoneOffset.UTC;
            }

            @Override
            public java.time.Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public java.time.Instant instant() {
                return now.get();
            }
        };
    }

    private static MockHttpServletRequest requestWithSession() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession();
        return request;
    }

    private static LoggedInInfo user(String providerNo) {
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn(providerNo);
        return user;
    }
}
