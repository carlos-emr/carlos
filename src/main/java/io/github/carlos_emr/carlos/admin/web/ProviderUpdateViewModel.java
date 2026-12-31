/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.admin.service.ProviderNumberRefusal;

/**
 * What came of a change to the record of a provider.
 *
 * @param providerNo the number of the provider
 * @param refusal    why the change was not stored, or {@code null}
 * @since 2026-12-31
 */
public record ProviderUpdateViewModel(String providerNo, ProviderNumberRefusal refusal) {
}
