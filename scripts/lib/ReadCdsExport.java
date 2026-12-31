/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.ZipInputStream;
import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.SchemaFactory;
import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.enums.EncryptionMethod;

/**
 * Reads one synthetic password delivery from Playwright. Only the authenticated inner
 * archive goes to the caller's pipe. Never include the password or patient data in errors.
 */
final class ReadCdsExport {
    public static void main(String[] args) {
        try {
            byte[] payload = decrypt(args[0]);
            validate(payload, new File(args[1]));
            System.out.write(payload);
        } catch (Exception failure) {
            System.err.println("The CDS delivery could not be authenticated or validated.");
            System.exit(1);
        }
    }

    private static byte[] decrypt(String path) throws IOException {
        char[] secret = new String(System.in.readNBytes(33), StandardCharsets.US_ASCII).toCharArray();
        try (var archive = new ZipFile(path, secret)) {
            var header = archive.getFileHeader("cds-export.zip");
            if (secret.length != 32 || header == null || archive.getFileHeaders().size() != 1
                    || header.getEncryptionMethod() != EncryptionMethod.AES) {
                throw new IOException();
            }
            try (var input = archive.getInputStream(header)) {
                return input.readAllBytes();
            }
        } finally {
            Arrays.fill(secret, '\0');
        }
    }

    private static void validate(byte[] payload, File schema) throws Exception {
        var factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        // The trusted schema imports the sibling data types schema.
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "file");
        var validator = factory.newSchema(schema).newValidator();
        validator.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        validator.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        int count = 0;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(payload))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (entry.getName().endsWith(".xml")) {
                    validator.validate(new StreamSource(new ByteArrayInputStream(zip.readAllBytes())));
                    count++;
                }
            }
        }
        if (count != 1) throw new IOException();
    }
}
