/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.login;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import java.util.Set;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.app.mvc.BarePage;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.io.FilenameUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

/**
 * The clinic's own pictures of the sign-in page. {@code /loginResource/clinicLogo.png} is the file {@code login/clinicLogo.png}
 * in the folder for documents.
 *
 * <p>Anybody can ask for them, so only plain pictures are sent: an SVG can carry script, and a browser may take other formats for
 * something else.</p>
 */
@Controller
public class LoginResourceController {

    private static final Set<String> PICTURES = Set.of(
            "image/png", "image/jpeg", "image/gif", "image/webp", "image/x-icon", "image/vnd.microsoft.icon");

    /** A picture without data: other web sites and messages of the clinic may show it too. */
    @BarePage
    @GetMapping("/loginResource/**")
    @PublicPage
    public void send(HttpServletRequest request, HttpServletResponse response) throws IOException {
        File picture = picture(ContainerRequestPath.of(request));
        String type = request.getServletContext().getMimeType(picture.getName());
        // Asked before the file: nobody learns which other files are there.
        if (type == null || !PICTURES.contains(type.toLowerCase(Locale.ROOT))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!picture.exists()) {
            // The sign-in page then shows its own picture.
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        }
        if (!picture.isFile()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentType(type);
        response.setContentLengthLong(picture.length());
        Files.copy(picture.toPath(), response.getOutputStream());
    }

    // FindSecBugs PATH_TRAVERSAL_IN: the folder is a setting of the server, and PathValidationUtils keeps the name inside it.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
            justification = "the folder is a setting of the server, and PathValidationUtils keeps the name inside it")
    private static File picture(String address) {
        String name = FilenameUtils.getName(address);
        if (name.isEmpty() || name.contains("..")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        try {
            return PathValidationUtils.validatePath(name,
                    new File(CarlosProperties.getInstance().getProperty("BASE_DOCUMENT_DIR"), "login"));
        } catch (SecurityException refused) {
            MiscUtils.getLogger().warn("Refused the name of a picture of the sign-in page");
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }
}
