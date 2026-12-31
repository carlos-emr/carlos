/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.signature.action;

/**
 * What the signature pad sends with a drawing.
 *
 * @param requestId the capture that the drawing belongs to
 * @param module    the kind of form that is signed
 * @param patient   the number of the patient
 * @since 2026-12-31
 */
public record SignatureCaptureViewModel(String requestId, String module, int patient) {
}
