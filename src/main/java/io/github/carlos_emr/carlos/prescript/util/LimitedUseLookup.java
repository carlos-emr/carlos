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

package io.github.carlos_emr.carlos.prescript.util;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.Iterator;
import java.util.List;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlTreeParser;
import io.github.carlos_emr.carlos.commn.dao.ResourceStorageDao;
import io.github.carlos_emr.carlos.commn.model.ResourceStorage;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;

import io.github.carlos_emr.CarlosProperties;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;


/**
 * Parses xml file, creating DosingRecomendation Objects storing them in a hashtable with the ATC code as the key
 *
 * @author jay
 */
public class LimitedUseLookup {

    private static Logger log = MiscUtils.getLogger();

    static Hashtable<String, ArrayList<LimitedUseCode>> luLookup = new Hashtable<String, ArrayList<LimitedUseCode>>();
    static boolean loaded = false;

    /**
     * Creates a new instance of RenalDosingFactory
     */
    protected LimitedUseLookup() {
    }

    static public ArrayList<LimitedUseCode> getLUInfoForDin(String din) {
        loadLULookupInformation();
        if (din == null) {
            return null;
        }
        return luLookup.get(din);
    }

    static public LimitedUseCode makeLUNote(XmlElement e) {
        LimitedUseCode lu = new LimitedUseCode();
        lu.setSeq(getVal(e, "seq"));
        lu.setUseId(getVal(e, "reasonForUseId"));
        lu.setType(getVal(e, "type"));
        lu.setTxt(e.getText());
        return lu;
    }

    static public String getVal(XmlElement e, String name) {
        if (e.getAttribute(name) != null) {
            return e.getAttribute(name).getValue();
        }
        return "";
    }

    static public void reLoadLookupInformation() {
        loaded = false;
        loadLULookupInformation();
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    static private void loadLULookupInformation() {
        log.debug("current LU lookup size " + luLookup.size());
        if (!loaded) {
            LimitedUseLookup rdf = new LimitedUseLookup();
            InputStream is = null;
            ResourceStorageDao resourceStorageDao = SpringUtils.getBean(ResourceStorageDao.class);
            try {

                String fileName = CarlosProperties.getInstance().getProperty("odb_formulary_file");
                if (fileName != null && !fileName.isEmpty()) {
                    is = new BufferedInputStream(new FileInputStream(PathValidationUtils.resolveTrustedPath(new File(fileName))));
                    log.info("loading odb file from property");

                } else {
                    ResourceStorage resourceStorage = resourceStorageDao.findActive(ResourceStorage.LU_CODES);
                    if (resourceStorage != null) {
                        is = new ByteArrayInputStream(resourceStorage.getFileContents());
                        log.info("loading odb file from resource storage id" + resourceStorage.getId());
                    } else {
                        String dosing = "oscar/oscarRx/data_extract_20250730.xml";
                        log.info("loading odb file from internal resource " + dosing);
                        is = rdf.getClass().getClassLoader().getResourceAsStream(dosing);
                    }
                }

                XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
                XmlDocument doc = parser.parse(is);
                XmlElement root = doc.getRootElement();
                XmlElement formulary = root.getChild("formulary");
                @SuppressWarnings("unchecked")
                Iterator<XmlElement> items = formulary.getDescendants("pcgGroup").iterator();

                while (items.hasNext()) {
                    XmlElement pcgGroup = items.next();
                    @SuppressWarnings("unchecked")
                    List<XmlElement> lccNoteList = pcgGroup.getChildren("lccNote");

                    if (lccNoteList.size() > 0) {
                        ArrayList<LimitedUseCode> luList = new ArrayList<LimitedUseCode>();
                        for (XmlElement lccNo : lccNoteList) {
                            luList.add(makeLUNote(lccNo));
                        }

                        @SuppressWarnings("unchecked")
                        Iterator<XmlElement> drugs = pcgGroup.getDescendants("drug").iterator();
                        while (drugs.hasNext()) {
                            XmlElement drug = drugs.next();
                            String din = drug.getAttribute("id").getValue();
                            luLookup.put(din, luList);
                        }
                    }
                }

                loaded = true;
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
            } finally {
                if (is != null) {
                    try {
                        is.close();
                    } catch (IOException e) {
                        MiscUtils.getLogger().error("Error", e);
                    }
                }
            }
        }

    }
}
