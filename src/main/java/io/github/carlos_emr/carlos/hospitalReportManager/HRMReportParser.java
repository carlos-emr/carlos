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
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.xml.bind.JAXBException;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import javax.xml.parsers.ParserConfigurationException;
import org.xml.sax.SAXException;

public class HRMReportParser {
    private HRMReportParser() {
    }

    public static String getAppropriateDateStringFromReport(HRMReport report) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static HRMReport parseReport(LoggedInInfo loggedInInfo, Integer hrmDocumentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static HRMReport parseReport(LoggedInInfo loggedInInfo, String hrmReportFileLocation) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static HRMReport parseReport(LoggedInInfo loggedInInfo, String hrmReportFileLocation, List<Throwable> errors) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static void requireMessageModel() throws IOException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static OmdCds unmarshal(InputStream input)
            throws IOException, SAXException, ParserConfigurationException, JAXBException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
