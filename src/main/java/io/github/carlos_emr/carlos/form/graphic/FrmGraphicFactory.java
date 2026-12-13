/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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


package io.github.carlos_emr.carlos.form.graphic;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import java.util.List;
import java.util.Set;


/**
 * Creates pdf graphic class passed to it with reflection
 */
public class FrmGraphicFactory {

    /**
     * Whitelist of allowed {@link FrmPdfGraphic} implementation class names.
     *
     * <p>The class name originates from {@code __className} entries in form configuration
     * files. Only classes in this set may be instantiated via reflection to prevent
     * arbitrary class loading (CWE-470).</p>
     */
    private static final Set<String> ALLOWED_GRAPHIC_CLASSES = Set.of(
            "io.github.carlos_emr.carlos.form.graphic.FrmPdfGraphicAR",
            "io.github.carlos_emr.carlos.form.graphic.FrmPdfGraphicGrowthChart",
            "io.github.carlos_emr.carlos.form.graphic.FrmPdfGraphicRourke"
    );

    /** The package the graphic classes live in now. */
    private static final String GRAPHIC_PACKAGE = "io.github.carlos_emr.carlos.form.graphic.";

    /**
     * Packages the same classes had before CARLOS: OSCAR's, then OpenO's.
     *
     * <p>A graph layout file names its class in {@code __className}. The layouts CARLOS bundles were
     * renamed with the code, but an eForm's layouts are the clinic's own files in its eForm image
     * directory, written for the system the form came from: the OSCAR 19 Rourke Baby Record's growth
     * charts name {@code oscar.form.graphic.FrmPdfGraphicRourke}. Those files cannot be rewritten
     * from here, so a name in one of these packages is read as the same class in
     * {@link #GRAPHIC_PACKAGE}. The result still has to be in {@link #ALLOWED_GRAPHIC_CLASSES}.</p>
     */
    private static final List<String> LEGACY_GRAPHIC_PACKAGES = List.of(
            "oscar.form.graphic.",
            "ca.openosp.openo.form.graphic.");

    /**
     * Creates the graphic a layout file's {@code __className} names.
     *
     * @param name the class name from the layout file, in the current or a legacy package
     * @return a new instance, or {@code null} when the name is missing or is not one of the allowed
     *         graphic classes
     */
    public static FrmPdfGraphic create(String name) {
        String className = currentClassName(name);
        if (className == null || !ALLOWED_GRAPHIC_CLASSES.contains(className)) {
            MiscUtils.getLogger().warn("Rejected disallowed graphic class name: {}",
                    LogSafe.sanitize(name));
            return null;
        }
        FrmPdfGraphic pdfGraph = null;
        try {
            // FP for unsafe-reflection scanners (CodeQL java/unsafe-reflection, Semgrep
            // unsafe-reflection): className is guarded by the ALLOWED_GRAPHIC_CLASSES allowlist
            // above (3 fully-qualified FrmPdfGraphic subclass names); asSubclass constrains
            // to FrmPdfGraphic; no-arg constructor only. None of the three allowed classes
            // have side-effecting constructors.
            Class<? extends FrmPdfGraphic> classDefinition = Class.forName(className) // nosemgrep: unsafe-reflection -- allowlisted // lgtm[java/unsafe-reflection]
                    .asSubclass(FrmPdfGraphic.class);
            pdfGraph = classDefinition.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            MiscUtils.getLogger().debug("Error instantiating graphic class", e);
        }

        return pdfGraph;
    }

    /** Re-homes a name from a legacy package into the current one; any other name is returned as is. */
    private static String currentClassName(String name) {
        if (name != null) {
            for (String legacyPackage : LEGACY_GRAPHIC_PACKAGES) {
                if (name.startsWith(legacyPackage)) {
                    return GRAPHIC_PACKAGE + name.substring(legacyPackage.length());
                }
            }
        }
        return name;
    }

}
