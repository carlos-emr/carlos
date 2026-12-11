/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import java.io.IOException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Future chart implementations must authorize the user for the requested patient before retrieval. */
public interface ClinicalSummaryArtifactProvider {
    ClinicalSummaryArtifact load(LoggedInInfo user, ClinicalSummaryRequest request) throws IOException;
}
