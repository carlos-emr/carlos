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

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;

import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlTreeParser;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;

/**
 * Parses xml file, creating DosingRecomendation Objects storing them in a hashtable with the ATC code as the key
 *
 * @author jay
 */
public class RenalDosingFactory {

    static Hashtable<String, DosingRecomendation> currentDosingInformation = new Hashtable<String, DosingRecomendation>();

    static boolean loaded = false;


    /**
     * Creates a new instance of RenalDosingFactory
     */
    protected RenalDosingFactory() {
    }

    static public DosingRecomendation getDosingInformation(String atc) {
        loadDosingInformation();
        return currentDosingInformation.get(atc);
    }


    static private synchronized void loadDosingInformation() {
        MiscUtils.getLogger().debug("current dosing size " + currentDosingInformation.size());
        if (!loaded) {
            String dosing = "oscar/oscarRx/RenalDosing.xml";
            RenalDosingFactory rdf = new RenalDosingFactory();
            currentDosingInformation.clear();
            try (InputStream is = rdf.getClass().getClassLoader().getResourceAsStream(dosing)) {
                XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
                XmlDocument doc = parser.parse(is);
                XmlElement root = doc.getRootElement();


                /*
                 <medication name="metformin" atccode="A10BA02">
                    <dose clcrrange="&gt;50">give 50% of dose</dose>
                    <dose clcrrange="10-50">give 25% of dose</dose>
                    <dose clcrrange="&lt;10">AVOID</dose>
                    <moreinfo>
                        Normal dose: 500-850 mg BID

                        When CLcr< 50 mL/min:  Monitor blood glucose BID to QID with any medication change until stable.
                    </moreinfo>
                </medication>
                    */

                @SuppressWarnings("unchecked")
                List<XmlElement> meas = root.getChildren("medication");
                for (int j = 0; j < meas.size(); j++) {
                    XmlElement e = meas.get(j);
                    String atccode = e.getAttributeValue("atccode");
                    String name = e.getAttributeValue("name");

                    DosingRecomendation rec = new DosingRecomendation();
                    rec.setAtccode(atccode);
                    rec.setName(name);
                    @SuppressWarnings("unchecked")
                    List<XmlElement> doses = e.getChildren("dose");
                    ArrayList<Hashtable<String, String>> recDoses = new ArrayList<Hashtable<String, String>>();
                    for (int d = 0; d < doses.size(); d++) {
                        XmlElement dose = doses.get(d);
                        MiscUtils.getLogger().debug(dose.getName());
                        Hashtable<String, String> h = new Hashtable<String, String>();
                        String clcrrange = dose.getAttributeValue("clcrrange");
                        String recommendation = dose.getText();

                        MiscUtils.getLogger().debug("clcrrange " + clcrrange + " recommendation " + recommendation);

                        if (recommendation == null) {
                            recommendation = "";
                        }
                        if (clcrrange == null) {
                            clcrrange = "";
                        }

                        h.put("clcrrange", clcrrange);
                        h.put("recommendation", recommendation);
                        recDoses.add(h);
                    }
                    rec.setDose(recDoses);

                    @SuppressWarnings("unchecked")
                    List<XmlElement> moreinformation = e.getChildren("moreinfo");
                    StringBuilder sb = new StringBuilder();
                    for (int m = 0; m < moreinformation.size(); m++) {
                        XmlElement info = moreinformation.get(m);
                        sb.append(info.getText());
                    }
                    rec.setMoreinfo(sb.toString());
                    MiscUtils.getLogger().debug(rec.toString());
                    currentDosingInformation.put(rec.getAtccode(), rec);

                }

            } catch (Exception e) {
                currentDosingInformation.clear();
                MiscUtils.getLogger().error("Unable to load renal dosing guidance", e);
                throw new IllegalStateException("Renal dosing guidance unavailable", e);
            }
            loaded = true;
        }

    }


}
