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


package io.github.carlos_emr.carlos.utility;

import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import org.xml.sax.SAXException;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlNamespace;

import io.github.carlos_emr.CarlosProperties;

/**
 * @author jaygallagher
 */
public class OntarioMD {


    static public boolean hasIncomingRequestor() {
        return CarlosProperties.getInstance().hasProperty("ONTARIO_MD_INCOMINGREQUESTOR");
    }

    static public String getIncomingRequestor() {
        return CarlosProperties.getInstance().getProperty("ONTARIO_MD_INCOMINGREQUESTOR");
    }

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);
    private static final URI LOGIN = URI.create("https://www.ontariomd.ca/services/OMDAutomatedAuthentication");

    public Hashtable<String, String> loginToOntarioMD(String username, String password, String incomingRequestor) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()
                || incomingRequestor == null || incomingRequestor.isBlank()) {
            return null;
        }
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER).build()) {
            return authenticate(client, username, password, incomingRequestor);
        }
    }

    static String envelope(String username, String password, String requestor) {
        XmlNamespace soap = XmlNamespace.of("soap", "http://schemas.xmlsoap.org/soap/envelope/");
        XmlElement session = new XmlElement("getSession", "ns1", "urn:OMDAutomatedAuthentication")
                .addContent(new XmlElement("username").setText(username))
                .addContent(new XmlElement("password").setText(password))
                .addContent(new XmlElement("incomingRequestor").setText(requestor));
        XmlElement root = new XmlElement("Envelope", soap).addContent(new XmlElement("Body", soap).addContent(session));
        return new XmlDocument(root).toXml(XmlFormat.raw());
    }

    static Hashtable<String, String> authenticate(HttpClient client, String username, String password, String requestor) {
        try {
            HttpRequest request = HttpRequest.newBuilder(LOGIN)
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "text/xml; charset=utf-8")
                    .header("SOAPAction", "\"\"")
                    .POST(HttpRequest.BodyPublishers.ofString(envelope(username, password, requestor)))
                    .build();
            HttpResponse<byte[]> response = client.send(request,
                    HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), 65536));
            if (response.statusCode() != 200 || response.body() == null || response.body().length == 0) return null;
            XmlElement root = XmlUtils.createSecureXmlTreeParser().parse(new ByteArrayInputStream(response.body())).getRootElement();
            Hashtable<String, String> result = new Hashtable<>();
            for (String key : List.of("returnCode", "ptLoginToken", "jsessionID")) {
                var values = root.getDescendants(key);
                if (!values.isEmpty()) {
                    String value = values.getFirst().getValue();
                    if (!value.isBlank()) result.put(key, value);
                }
            }
            String code = result.get("returnCode");
            if ("-1".equals(code) || "-2".equals(code)) return result;
            return code != null && result.size() == 3 ? result : null;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | SAXException | IllegalArgumentException failure) {
            MiscUtils.getLogger().warn("OntarioMD authentication unavailable ({})", failure.getClass().getSimpleName());
        }
        return null;
    }

    /**
     * Builds the OntarioMD disease keyword catalogue in display insertion order.
     *
     * @return Map&lt;String, String&gt; a new mutable map of keywords to display labels,
     *         preserving the insertion order of the catalogue
     */
    public Map<String, String> getDiseaseList() {
        Map<String, String> map = new LinkedHashMap<>();
     /*
      Disease Community Keyword 
      */
        map.put("Acne", "Acne");
        map.put("AcuteBronchitis", "Acute Bronchitis");
        map.put("AddictionMedicine", "Addiction Medicine");
        map.put("Allergy", "Allergy");
        map.put("AlzheimersDisease", "Alzheimer's Disease");
        map.put("Andropause", "Andropause");
        map.put("AnxietyDisorders", "Anxiety Disorders");
        map.put("Appendicitis", "Appendicitis");
        map.put("Asthma", "Asthma");
        map.put("AtrialFibrillation", "Atrial Fibrillation");
        map.put("AvianFlu", "Avian Flu");
        map.put("BenignProstaticHyperplasia", "Benign Prostatic Hyperplasia");
        map.put("BipolarDisorder", "Bipolar Disorder");
        map.put("BreastCancer", "Breast Cancer");
        map.put("CHF", "CHF");
        map.put("COPD", "COPD");
        map.put("CVA", "CVA (Stroke)");

        map.put("Cholecystitis", "Cholecystitis");
        map.put("ChronicPain", "Chronic Pain");
        map.put("ColonCancer", "Colon Cancer");
        map.put("Contraception", "Contraception");
        map.put("CoronaryArteryDisease", "Coronary Artery Disease");
        map.put("Depression", "Depression");
        map.put("Diabetes", "Diabetes");
        map.put("Dyslipidemia", "Dyslipidemia");
        map.put("EatingDisorders", "Eating Disorders");
        map.put("ErectileDysfunction", "Erectile Dysfunction");
        map.put("GERD", "GERD");
        map.put("HIVandAIDS", "HIV and AIDS");
        map.put("Headache", "Headache");
        map.put("Hepatitis", "Hepatitis");
        map.put("Herpes", "Herpes");
        map.put("Hypertension", "Hypertension");
        map.put("Infertility", "Infertility");
        map.put("InflammatoryBowelDisease", "Inflammatory Bowel Disease");
        map.put("Influenza", "Influenza");
        map.put("IrritableBowelSyndrome", "Irritable Bowel Syndrome");
        map.put("LungCancer", "Lung Cancer");
        map.put("Menopause", "Menopause");
        map.put("Obesity", "Obesity");
        map.put("Osteoporosis", "Osteoporosis");
        map.put("OvarianCancer", "Ovarian Cancer");
        map.put("PalliativeCare", "Palliative Care");
        map.put("ParkinsonsDisease", "Parkinson's Disease");
        map.put("ProstateCancer", "Prostate Cancer");
        map.put("Psoriasis", "Psoriasis");
        map.put("RheumatoidArthritis", "Rheumatoid Arthritis/Autoimmune");
        map.put("SARS", "SARS");
        map.put("STIs", "STIs");
        map.put("Schizophrenia", "Schizophrenia");
        map.put("Sinusitis", "Sinusitis");
        map.put("SmokingCessation", "Smoking Cessation");
        map.put("ThyroidDisorders", "Thyroid Disorders");
        map.put("UrinaryIncontinence", "Urinary Incontinence");
        map.put("WestNileVirus", "West Nile Virus");
        return map;
    }

}
