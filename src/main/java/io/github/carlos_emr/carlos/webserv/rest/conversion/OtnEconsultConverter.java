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
package io.github.carlos_emr.carlos.webserv.rest.conversion;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.DocumentDescription;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.OtnEconsult;
import org.springframework.stereotype.Component;

@Component
public class OtnEconsultConverter extends AbstractConverter<Document, OtnEconsult> {

    @Override
    public Document getAsDomainObject(LoggedInInfo loggedInInfo, OtnEconsult t) throws ConversionException {
        Document document = new Document();

        // Stored HTML-encoded, as it always was. document.docdesc holds Document.DESCRIPTION_MAX_LENGTH
        // characters and the packaged database cut a longer value without an error, possibly inside
        // an entity. An unmodified API client keeps working: its description is shortened before
        // encoding to what fits, so no entity or surrogate pair is ever split.
        String description = SafeEncode.forHtml(t.getDocDescription());
        if (!Document.descriptionFits(description)) {
            description = DocumentDescription.fitEncoded(t.getDocDescription(), SafeEncode::forHtml);
            MiscUtils.getLogger().info("An OTN eConsult description was shortened to the {} characters document.docdesc holds",
                    Document.DESCRIPTION_MAX_LENGTH);
        }
        document.setDocdesc(description);
        document.setContentdatetime(t.getImportDate());
        document.setContenttype(t.getContentType());
        document.setDoccreator(loggedInInfo.getLoggedInProviderNo());
        document.setDocfilename(t.getFileName());
        document.setDoctype(OtnEconsult.getDoctype().getName());
        document.setUpdatedatetime(t.getImportDate());
        document.setBase64Binary(t.getContents());
        document.setResponsible(loggedInInfo.getLoggedInProviderNo());
        document.setObservationdate(t.getImportDate());

        // expected defaults. These can be adapted as needed.
        document.setStatus('A');
        document.setPublic1(0);
        document.setDocClass("");
        document.setDocSubClass("");
        document.setDocxml(importMetadata(t, loggedInInfo.getLoggedInProviderNo()));
        document.setSource("");
        document.setSourceFacility("");
        document.setProgramId(-1);
        document.setNumberofpages(0);
        document.setAppointmentNo(-1);

        return document;
    }

    /** Stable import metadata for exact retries. Keep patient identifiers and file contents out of the XML. */
    private static String importMetadata(OtnEconsult submission, String provider) {
        if (submission.getContents() == null || submission.getContents().length == 0) return "";
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            var fields = java.util.Arrays.asList(provider, submission.getDemographicNo(), submission.getConsultId(),
                    submission.getImportDate() == null ? null : submission.getImportDate().getTime(),
                    submission.getFileName(), submission.getContentType(), submission.getDocDescription());
            for (Object field : fields) {
                String value = field == null ? "-" : "+" + field;
                byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                digest.update(java.nio.ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
                digest.update(bytes);
            }
            String key = java.util.HexFormat.of().formatHex(digest.digest(submission.getContents()));
            return "<otn-import sha256=\"" + key + "\"/>";
        } catch (java.security.NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 is required for eConsult imports", unavailable);
        }
    }

    @Override
    public OtnEconsult getAsTransferObject(LoggedInInfo loggedInInfo, Document d) throws ConversionException {
        // Endpoint is not 2-way. Import only.
        return null;
    }

}
