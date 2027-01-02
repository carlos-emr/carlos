/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.provider.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * The picture with which a provider signs consultations, prescriptions and eForms.
 *
 * <p>It is the file {@code consult_sig_<provider number>.png} in the image directory of the eForms, always a PNG file,
 * together with a preference that names it. The pages look for the file.</p>
 *
 * @since 2026-12-31
 */
@Service
public class ProviderSignatureStampService {

    /** The longest file that is taken as a picture. */
    public static final int MAX_BYTES = 512 * 1024;
    private static final int MAX_WIDTH = 1000;
    private static final int MAX_HEIGHT = 400;

    private final UserPropertyDAO preferences;

    public ProviderSignatureStampService(UserPropertyDAO preferences) {
        this.preferences = preferences;
    }

    /**
     * Replaces the picture of a provider.
     *
     * @param content a picture in one of the formats that Java reads
     * @return {@code false} if the content is no picture or has too many pixels; nothing is changed then
     * @throws IOException if the picture cannot be converted or the file cannot be written; nothing is changed then
     */
    @Transactional(rollbackFor = IOException.class)
    public boolean store(String providerNo, byte[] content) throws IOException {
        BufferedImage picture = read(content);
        if (picture == null) {
            return false;
        }
        // Written in memory first, so that a picture that cannot be converted leaves the old file whole.
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        if (!ImageIO.write(picture, "png", png)) {
            throw new IOException("Java has no writer for this kind of picture");
        }
        preferences.saveProp(providerNo, UserProperty.PROVIDER_CONSULT_SIGNATURE, fileName(providerNo));
        Files.write(file(providerNo).toPath(), png.toByteArray());
        return true;
    }

    /**
     * Removes the picture of a provider. Without a picture nothing happens.
     *
     * @throws IOException if the file cannot be removed; the preference stays then
     */
    @Transactional(rollbackFor = IOException.class)
    public void delete(String providerNo) throws IOException {
        UserProperty preference = preferences.getProp(providerNo, UserProperty.PROVIDER_CONSULT_SIGNATURE);
        if (preference != null) {
            preferences.delete(preference);
        }
        Files.deleteIfExists(file(providerNo).toPath());
    }

    /** Asks for the size in pixels before it decodes the picture: a small file can hold a very large one. */
    private static BufferedImage read(byte[] content) {
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream);
                return reader.getWidth(0) > MAX_WIDTH || reader.getHeight(0) > MAX_HEIGHT ? null : reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException damaged) {
            // The readers of Java also answer a damaged file with exceptions such as IndexOutOfBoundsException.
            MiscUtils.getLogger().warn("A signature picture could not be read: {}", LogSafe.exceptionTrace(damaged));
            return null;
        }
    }

    private static String fileName(String providerNo) {
        return UserProperty.CONSULT_SIGNATURE_PREFIX + providerNo + ".png";
    }

    // FindSecBugs PATH_TRAVERSAL_IN: the directory comes from the configuration, and validatePath checks the name.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "the directory comes from the configuration, and validatePath checks the name")
    private static File file(String providerNo) throws IOException {
        File directory = new File(CarlosProperties.getInstance().getEformImageDirectory());
        Files.createDirectories(directory.toPath());
        return PathValidationUtils.validatePath(fileName(providerNo), directory);
    }
}
