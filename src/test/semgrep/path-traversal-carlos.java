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
 * https://github.com/carlos-emr/carlos
 */
// Semgrep rule fixtures; intentionally unsafe cases are never compiled or executed.
import java.io.File;
import java.io.FileInputStream;
import jakarta.servlet.http.HttpServletRequest;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import static io.github.carlos_emr.carlos.utility.PathValidationUtils.validateExistingDocumentPath;

class DocumentPathValidationCases {
    Object validatedDocument(HttpServletRequest request) throws Exception {
        File file = PathValidationUtils.validateExistingDocumentPath(request.getParameter("path"));
        // ok: carlos.httpservlet-path-traversal
        return new FileInputStream(file);
    }

    Object qualifiedDocument(HttpServletRequest request) throws Exception {
        File file = io.github.carlos_emr.carlos.utility.PathValidationUtils.validateExistingDocumentPath(request.getParameter("path"));
        // ok: carlos.httpservlet-path-traversal
        return new FileInputStream(file);
    }

    Object staticDocument(HttpServletRequest request) throws Exception {
        File file = validateExistingDocumentPath(request.getParameter("path"));
        // ok: carlos.httpservlet-path-traversal
        return new FileInputStream(file);
    }

    Object rawRequest(HttpServletRequest request) throws Exception {
        // ruleid: carlos.httpservlet-path-traversal
        return new FileInputStream(request.getParameter("path"));
    }

    Object canonicalizationOnly(HttpServletRequest request) throws Exception {
        // Canonicalization alone is not containment. Keep this deliberately unsafe
        // case local to the fixture: calling the production helper makes CodeQL
        // trace this test-only request parameter into production source code.
        // ruleid: carlos.httpservlet-path-traversal
        File file = new File(request.getParameter("path")).getCanonicalFile();
        // ruleid: carlos.httpservlet-path-traversal
        return new FileInputStream(file);
    }

    Object sharedTempOnly(HttpServletRequest request) throws Exception {
        // ruleid: carlos.httpservlet-path-traversal
        File input = new File(request.getParameter("path"));
        File file = PathValidationUtils.validateUpload(input);
        // ruleid: carlos.httpservlet-path-traversal
        return new FileInputStream(file);
    }
}
