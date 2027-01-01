/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

/**
 * Build identity displayed on the About dialog ({@code encounter/About.jsp}).
 *
 * @param buildDate build timestamp reported by {@code BuildInfo}
 * @param buildTag build tag or version reported by {@code BuildInfo}
 */
public record AboutViewModel(String buildDate, String buildTag) {
}
