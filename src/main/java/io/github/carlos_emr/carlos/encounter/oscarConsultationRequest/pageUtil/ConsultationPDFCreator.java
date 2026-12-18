/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 minimal Tier B ABI stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.io.OutputStream;
import java.util.Set;
import org.openpdf.text.DocumentException;

public class ConsultationPDFCreator {
    public enum Omission {
        LOGO,
        SIGNATURE
    }

    public ConsultationPDFCreator(ConsultationLetterDto letter, OutputStream os) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public ConsultationPDFCreator(HttpServletRequest request, OutputStream os) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Set<Omission> printLetter() throws DocumentException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void printPdf(LoggedInInfo loggedInInfo) throws DocumentException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
