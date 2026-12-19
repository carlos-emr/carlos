package io.github.carlos_emr.carlos.appointment.search;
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

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicReference;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import java.security.MessageDigest;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AppointmentTypeTransfer;
import io.github.carlos_emr.carlos.webserv.rest.to.model.BookingProviderTransfer;
import io.github.carlos_emr.carlos.webserv.rest.to.model.BookingScheduleTemplateCodeTransfer;
import io.github.carlos_emr.carlos.webserv.rest.to.model.SearchConfigTo1;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;


public class SearchConfig {
    protected static Logger logger = MiscUtils.getLogger();

    private static final int GCM_IV_LENGTH_BYTES = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final int GCM_TAG_LENGTH_BYTES = GCM_TAG_LENGTH_BITS / 8;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private int daysToSearchAheadLimit = 10; //Number of days it searches before giving up. ie search for the next 60 days before giving up
    private int numberOfAppointmentOptionsToReturn = 10; //Number of appts that seems like it gives a reasonable choice.
    private final AtomicReference<SecretKey> secretKey = new AtomicReference<>();


    private List<AppointmentType> appointmentTypes = null;

    private Map<Character, Integer> appointmentCodeDurations = null;
    private Map<String, Provider> providers = null;
    private List<Provider> bookingProviders = null; //needed for www service delete me
    private String timezone = "America/Toronto";
    private int defaultAppointmentCount = 1;
    private List<FilterDefinition> filters = null;
    private String appointmentLocation = null;
    private String title;

    public Map<Provider, Character[]> getProvidersForAppointmentType(Integer demographicNo, Long appointmentTypeId, String providerNo) {

        Map<Provider, Character[]> map = new HashMap<Provider, Character[]>();
        Provider provider = providers.get(providerNo);
        Character[] codes = provider.appointmentTypes.get("" + appointmentTypeId);

        if (codes != null && codes.length > 0) {
            map.put(provider, codes);
        }

        for (Provider teamMember : provider.getTeamMembers()) {
            Character[] codes2 = teamMember.appointmentTypes.get("" + appointmentTypeId);
            if (codes2 != null && codes2.length > 0) {
                map.put(teamMember, codes2);
            }
        }
        return map;
    }

    //Delete me
    public void moveBooking2Provider() {
        if (bookingProviders != null) {
            for (Provider provider : bookingProviders) {
                providers.put(provider.getProviderNo(), provider);
            }
        }

    }

    public String getTitle() {
        return title;
    }

    public int getDaysToSearchAheadLimit() {
        return daysToSearchAheadLimit;
    }

    public void setDaysToSearchAheadLimit(int daysToSearchAheadLimit) {
        this.daysToSearchAheadLimit = daysToSearchAheadLimit;
    }

    public int getNumberOfAppointmentOptionsToReturn() {
        return numberOfAppointmentOptionsToReturn;
    }

    public void setNumberOfAppointmentOptionsToReturn(int numberOfAppointmentOptionsToReturn) {
        this.numberOfAppointmentOptionsToReturn = numberOfAppointmentOptionsToReturn;
    }


    public Integer getAppointmentDuration(String mrp, String provider, Long appointmentId, Character code) {
        Integer appointmentDuration = appointmentCodeDurations.get(code);
        if (mrp != null && mrp.equals(provider)) {
            appointmentDuration = getAppointmentDuration(provider, appointmentId, code);
        } else {
            if (providers.get(mrp) != null) {
                Provider p = providers.get(mrp);
                for (Provider teamMember : p.getTeamMembers()) {
                    if (provider.equals(teamMember.getProviderNo()) && teamMember.appointmentDurations.get(appointmentId) != null) {
                        appointmentDuration = teamMember.getAppointmentDurations().get(appointmentId);
                    }
                }
            }
        }
        return appointmentDuration;
    }

    //BUG:doesnot look at team me
    public Integer getAppointmentDuration(String provider, Long appointmentId, Character code) {
        Integer appointmentDuration = appointmentCodeDurations.get(code);
        if (providers.get(provider) != null && providers.get(provider).getAppointmentDurations() != null && providers.get(provider).getAppointmentDurations().get(appointmentId) != null) {
            appointmentDuration = providers.get(provider).getAppointmentDurations().get(appointmentId);
        }
        return appointmentDuration;
    }

    public Provider getProvider(String mrp, String providerNo) {
        if (mrp != null && providers.get(mrp) != null) {
            Provider p = providers.get(mrp);
            if (p.getProviderNo().equals(providerNo)) {
                return p;
            }
            //If the mrp isn't what is being requested, check their team
            for (Provider teamMember : p.getTeamMembers()) {
                if (teamMember.getProviderNo().equals(providerNo)) {
                    return teamMember;
                }
            }
        }
        return null;
    }

    public List<FilterDefinition> getFilter() {
        return filters;
    }


    public Integer getNumberOfMinutesAdvance() {
        if (filters != null) {
            for (FilterDefinition fd : filters) {
                if ("io.github.carlos_emr.carlos.appointment.search.filters.FutureApptFilter".equals(fd.getFilterClassName())) {
                    String str = fd.getParams().get("buffer");
                    try {
                        return Integer.parseInt(str);
                    } catch (Exception e) {
                        logger.error("buffer attribute should be an integer:" + str, e);
                    }
                }
            }
        }
        return null;
    }

    public void setNumberOfMinutesAdvance(Integer minutes) {
        if (filters != null) {
            for (FilterDefinition fd : filters) {
                if ("io.github.carlos_emr.carlos.appointment.search.filters.FutureApptFilter".equals(fd.getFilterClassName())) {
                    Map<String, String> params = new HashMap<String, String>();
                    params.put("buffer", "" + minutes);
                    fd.setParams(params);
                }
            }
        }
    }

    public Set<String> getProviderNo() {
        return providers.keySet();
    }

    public Character[] getOpenAccessCodes() {
        if (filters != null) {
            for (FilterDefinition fd : filters) {
                if ("io.github.carlos_emr.carlos.appointment.search.filters.OpenAccessFilter".equals(fd.getFilterClassName())) {
                    String str = fd.getParams().get("codes");
                    try {
                        Character[] retval = getCharArray(str);
                        Arrays.sort(retval);
                        return retval;
                    } catch (Exception e) {
                        logger.error("buffer attribute should be an integer:" + str, e);
                    }
                }
            }
        }
        return null;
    }

    public void setOpenAccessCodes(Character[] openAccessCodes) {
        if (filters != null) {
            for (FilterDefinition fd : filters) {
                if ("io.github.carlos_emr.carlos.appointment.search.filters.OpenAccessFilter".equals(fd.getFilterClassName())) {
                    Map<String, String> params = new HashMap<String, String>();
                    params.put("codes", StringUtils.join(openAccessCodes, ","));
                    fd.setParams(params);
                }
            }
        }
    }

    /////

    public static Document toDocument(SearchConfig clinic) throws Exception {

        Document doc = XmlUtils.newDocument("clinic");
        //doc.getDocumentElement().setAttribute("name",clinic.getName());

        XmlUtils.appendChildToRoot(doc, "defaultAppointmentCount", Integer.toString(clinic.getDefaultAppointmentCount()));

        XmlUtils.appendChildToRoot(doc, "timezone", clinic.getTimezone());
        XmlUtils.appendChildToRoot(doc, "title", clinic.getTitle());


        XmlUtils.appendChildToRoot(doc, "daysToSearchAheadLimit", "" + clinic.daysToSearchAheadLimit);
        XmlUtils.appendChildToRoot(doc, "numberOfAppointmentOptionsToReturn", "" + clinic.numberOfAppointmentOptionsToReturn);
        addChildIfNotNull(doc, "appointment_location", clinic.appointmentLocation);


        if (clinic.getAppointmentTypes() != null) {
            for (AppointmentType aType : clinic.getAppointmentTypes()) {
                Element appointmentType = doc.createElement("appointment_type");
                appointmentType.setAttribute("id", "" + aType.getId());
                appointmentType.setAttribute("name", aType.getName());
                appointmentType.setAttribute("mappingOscarApptType", "" + aType.getMappingOscarApptType());
                doc.getFirstChild().appendChild(appointmentType);
            }
        }

        if (clinic.appointmentCodeDurations != null) {
            for (Map.Entry<Character, Integer> ent : clinic.appointmentCodeDurations.entrySet()) {
                Element appointmentCode = doc.createElement("appointment_code");
                appointmentCode.setAttribute("code", "" + ent.getKey());
                appointmentCode.setAttribute("duration", "" + ent.getValue());
                doc.getFirstChild().appendChild(appointmentCode);
            }
        }

        if (clinic.getFilter() != null && clinic.getFilter().size() > 0) {
            Element filters = doc.createElement("filters");
            for (FilterDefinition fd : clinic.filters) {
                Element filter = doc.createElement("filter");
                filter.setTextContent(fd.getFilterClassName());
                for (Map.Entry<String, String> fdParams : fd.getParams().entrySet()) {
                    filter.setAttribute(fdParams.getKey(), fdParams.getValue());
                }
                filters.appendChild(filter);
            }
            doc.getFirstChild().appendChild(filters);
        }

        if (clinic.providers != null) {
            for (Map.Entry<String, Provider> ent : clinic.providers.entrySet()) {
                Element allowedProvider = doc.createElement("allowedProvider");
                allowedProvider.setAttribute("providerNo", ent.getKey());
                Provider p = ent.getValue();
                for (Map.Entry<String, Character[]> apptTypeEnt : p.appointmentTypes.entrySet()) {
                    Element allowedAppt = doc.createElement("allowed_appointment");
                    allowedAppt.setAttribute("id", apptTypeEnt.getKey());
                    allowedAppt.setAttribute("appointment_codes", StringUtils.join(apptTypeEnt.getValue(), ","));
                    Integer duration = p.getAppointmentDurations().get(Long.parseLong(apptTypeEnt.getKey()));
                    if (duration != null) {
                        allowedAppt.setAttribute("duration", "" + duration);
                    }
                    allowedProvider.appendChild(allowedAppt);

                }

                for (FilterDefinition fd : p.filters) {
                    Element filter = doc.createElement("filter");
                    filter.setTextContent(fd.getFilterClassName());
                    for (Map.Entry<String, String> fdParams : fd.getParams().entrySet()) {
                        filter.setAttribute(fdParams.getKey(), fdParams.getValue());
                    }
                    allowedProvider.appendChild(filter);
                }

                if (p.getTeamMembers() != null && p.getTeamMembers().size() > 0) {
                    Element team = doc.createElement("team");
                    for (Provider m : p.getTeamMembers()) {
                        Element teamProvider = doc.createElement("member");
                        teamProvider.setAttribute("providerNo", m.getProviderNo());
                        allowedAppt(doc, teamProvider, m.appointmentTypes.entrySet(), m.appointmentDurations);
                        team.appendChild(teamProvider);
                    }
                    allowedProvider.appendChild(team);
                }

                doc.getFirstChild().appendChild(allowedProvider);
            }
        }

        return doc;
    }


    public static SearchConfig fromDocument(Document doc) throws Exception {
        SearchConfig returnClinic = new SearchConfig();

        Node rootNode = doc.getFirstChild();
        //returnClinic.name = XmlUtils.getAttributeValue(rootNode, "name");
        returnClinic.timezone = XmlUtils.getChildNodeTextContents(rootNode, "timezone");
        returnClinic.appointmentLocation = XmlUtils.getChildNodeTextContents(rootNode, "appointment_location");
        returnClinic.title = XmlUtils.getChildNodeTextContents(rootNode, "title");

        String daysToSearchAheadLimitStr = XmlUtils.getChildNodeTextContents(rootNode, "daysToSearchAheadLimit");
        if (daysToSearchAheadLimitStr != null) {
            try {
                returnClinic.daysToSearchAheadLimit = Integer.parseInt(daysToSearchAheadLimitStr);
            } catch (Exception daysToSearchAheadLimitException) {
                logger.error("Error parsing daysToSearchAheadLimit" + daysToSearchAheadLimitStr, daysToSearchAheadLimitException);
            }
        }

        String numberOfAppointmentOptionsToReturnStr = XmlUtils.getChildNodeTextContents(rootNode, "numberOfAppointmentOptionsToReturn");
        if (numberOfAppointmentOptionsToReturnStr != null) {
            try {
                returnClinic.numberOfAppointmentOptionsToReturn = Integer.parseInt(numberOfAppointmentOptionsToReturnStr);
            } catch (Exception numberOfAppointmentOptionsToReturnException) {
                logger.error("Error parsing numberOfAppointmentOptionsToReturn" + numberOfAppointmentOptionsToReturnStr, numberOfAppointmentOptionsToReturnException);
            }
        }


        String defaultAppointmentCount = XmlUtils.getChildNodeTextContents(rootNode, "defaultAppointmentCount");
        if (defaultAppointmentCount != null) {
            try {
                returnClinic.defaultAppointmentCount = Integer.parseInt(defaultAppointmentCount);
            } catch (Exception defaultAppointmentCountException) {
                logger.error("Error parsing defaultAppointmentCount " + defaultAppointmentCount, defaultAppointmentCountException);
            }
        }


        returnClinic.appointmentTypes = new ArrayList<AppointmentType>();
        List<Node> apptNodes = XmlUtils.getChildNodes(rootNode, "appointment_type");
        for (Node apptNode : apptNodes) {
            returnClinic.appointmentTypes.add(AppointmentType.fromXml2(apptNode));
        }


        Node filterNode = XmlUtils.getChildNode(rootNode, "filters");
        if (filterNode != null) {
            returnClinic.filters = Provider.getFilterArray(filterNode);
        }

        returnClinic.appointmentCodeDurations = new HashMap<Character, Integer>();
        List<Node> apptCodeNodes = XmlUtils.getChildNodes(rootNode, "appointment_code");
        for (Node apptCodeNode : apptCodeNodes) {
            Integer duration = Integer.parseInt(XmlUtils.getAttributeValue(apptCodeNode, "duration"));
            String s = XmlUtils.getAttributeValue(apptCodeNode, "code");
            s = StringUtils.trimToNull(s);
            if (s != null && s.length() > 0) {
                returnClinic.appointmentCodeDurations.put(s.charAt(0), duration);
                String openAccessStr = XmlUtils.getAttributeValue(apptCodeNode, "openaccess");
                if (openAccessStr != null && "true".equals(openAccessStr)) {
                    getCharArray(openAccessStr);
                }
            }
        }

        returnClinic.providers = new HashMap<String, Provider>();
        List<Node> providerNodes = XmlUtils.getChildNodes(rootNode, "allowedProvider");
        for (Node providerNode : providerNodes) {
            Provider provider = Provider.fromXml(providerNode);
            returnClinic.providers.put(provider.getProviderNo(), provider);
        }

        return returnClinic;
    }

    private static Character[] getCharArray(String toSplit) {
        String[] splitStr = toSplit.split(",");
        Character[] retval = new Character[splitStr.length];
        int i = 0;
        for (String c : splitStr) {
            retval[i] = c.charAt(0);
            i++;
        }
        return retval;
    }

    private static void allowedAppt(Document doc, Element elementToAppend, Set<Map.Entry<String, Character[]>> allowedApptSet, Map<Long, Integer> extDurations) {
        for (Map.Entry<String, Character[]> apptTypeEnt : allowedApptSet) {
            Element allowedAppt = doc.createElement("allowed_appointment");
            allowedAppt.setAttribute("id", apptTypeEnt.getKey());
            allowedAppt.setAttribute("appointment_codes", StringUtils.join(apptTypeEnt.getValue(), ","));
            Integer duration = extDurations.get(Long.parseLong(apptTypeEnt.getKey()));
            if (duration != null) {
                allowedAppt.setAttribute("duration", "" + duration);
            }
            elementToAppend.appendChild(allowedAppt);
        }
    }

    private static void addChildIfNotNull(Document doc, String nodeName, String textValue) {
        if (textValue != null) {
            XmlUtils.appendChildToRoot(doc, nodeName, textValue);
        }
    }
    /////


    public static SearchConfig fromTransfer(SearchConfigTo1 clinicTransfer, SearchConfig oldClinic) {
        logger.debug("clinicTransfer:" + clinicTransfer);
        SearchConfig returnClinic = new SearchConfig();
        returnClinic.timezone = clinicTransfer.getTimezone();
        returnClinic.daysToSearchAheadLimit = clinicTransfer.getDaysToSearchAheadLimit();
        returnClinic.numberOfAppointmentOptionsToReturn = clinicTransfer.getNumberOfAppointmentOptionsToReturn();
        returnClinic.appointmentLocation = clinicTransfer.getAppointmentLocation();
        returnClinic.filters = new ArrayList<FilterDefinition>();
        returnClinic.defaultAppointmentCount = clinicTransfer.getDefaultAppointmentCount();
        returnClinic.title = clinicTransfer.getTitle();

        if (clinicTransfer.getNumberOfMinutesAdvance() != null && clinicTransfer.getNumberOfMinutesAdvance() > 0) {
            FilterDefinition fd = new FilterDefinition();
            fd.setFilterClassName("io.github.carlos_emr.carlos.appointment.search.filters.FutureApptFilter");
            Map<String, String> params = new HashMap<String, String>();
            params.put("buffer", "" + clinicTransfer.getNumberOfMinutesAdvance());
            fd.setParams(params);
            returnClinic.filters.add(fd);
        }

        try {
            List<AppointmentTypeTransfer> bookingAppointmentTypes = clinicTransfer.getBookingAppointmentTypes();
            returnClinic.appointmentTypes = new ArrayList<AppointmentType>();
            for (AppointmentTypeTransfer apptNode : bookingAppointmentTypes) {
                logger.debug("adding appt type");
                returnClinic.appointmentTypes.add(AppointmentType.fromAppointmentTypeTransfer(apptNode));
            }
        } catch (Exception e) {
            logger.error("error processing appointmentTypes");
            returnClinic.appointmentTypes = oldClinic.appointmentTypes;
        }

        returnClinic.providers = new HashMap<String, Provider>();
        List<BookingProviderTransfer> bookingProviders = clinicTransfer.getBookingProviders();
        for (BookingProviderTransfer bp : bookingProviders) {
            Provider provider = Provider.fromProvider(bp);
            returnClinic.providers.put(provider.getProviderNo(), provider);
        }

        returnClinic.appointmentCodeDurations = clinicTransfer.getAppointmentCodeDurations();
        List<BookingScheduleTemplateCodeTransfer> bookingCodeList = clinicTransfer.getApptCodes();
		/* Check if this is not needed... it seems the above codes receives the hashmap instead of creating it.
		  if(bookingCodeList != null) {
			returnClinic.appointmentCodeDurations = new HashMap<Character,Integer>();
			List<Character> openAccessList = new ArrayList<Character>();
			for(BookingScheduleTemplateCodeTransfer code:bookingCodeList){
				if(code.isOnlineBooking()){
					logger.info("Adding Code"+code.getCode()+ " with dur "+code.getDuration());
					returnClinic.appointmentCodeDurations.put(code.getCode(), Integer.parseInt(code.getDuration()));
				}else{
					logger.info("Not Adding Code"+code.getCode() );
					
				}
				if(code.isOpenAccess()){
					openAccessList.add(code.getCode());
				}
			}
			
			if(openAccessList.size() > 0){
				FilterDefinition fd = new FilterDefinition();
				fd.setFilterClassName("io.github.carlos_emr.carlos.appointment.search.filters.OpenAccessFilter");
				returnClinic.filters.add(fd);
			}
			returnClinic.setOpenAccessCodes(openAccessList.toArray(new Character[openAccessList.size()]));
		} else {
			logger.debug("booking code List size is null just going with what was there ");
			returnClinic.appointmentCodeDurations = oldClinic.appointmentCodeDurations;
		}
		*/

        if (clinicTransfer.getOpenAccessList() != null && clinicTransfer.getOpenAccessList().size() > 0) {
            FilterDefinition fd = new FilterDefinition();
            fd.setFilterClassName("io.github.carlos_emr.carlos.appointment.search.filters.OpenAccessFilter");
            returnClinic.filters.add(fd);
            returnClinic.setOpenAccessCodes(clinicTransfer.getOpenAccessList().toArray(new Character[clinicTransfer.getOpenAccessList().size()]));
        }


        FilterDefinition fdExistingApp = new FilterDefinition();
        fdExistingApp.setFilterClassName("io.github.carlos_emr.carlos.appointment.search.filters.ExistingAppointmentFilter");
        returnClinic.filters.add(fdExistingApp);

        FilterDefinition fdMultiUnit = new FilterDefinition();
        fdMultiUnit.setFilterClassName("io.github.carlos_emr.carlos.appointment.search.filters.MultiUnitFilter");
        returnClinic.filters.add(fdMultiUnit);


        return returnClinic;
    }


    public List<AppointmentType> getAppointmentTypes() {
        return appointmentTypes;
    }


    public void setAppointmentTypes(List<AppointmentType> appointmentTypes) {
        this.appointmentTypes = appointmentTypes;
    }


    public Map<Character, Integer> getAppointmentCodeDurations() {
        return appointmentCodeDurations;
    }


    public void setAppointmentCodeDurations(Map<Character, Integer> appointmentCodeDurations) {
        this.appointmentCodeDurations = appointmentCodeDurations;
    }


    public Map<String, Provider> getProviders() {
        return providers;
    }


    public void setProviders(Map<String, Provider> providers) {
        this.providers = providers;
    }


    public String getTimezone() {
        return timezone;
    }


    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }


    public int getDefaultAppointmentCount() {
        return defaultAppointmentCount;
    }


    public void setDefaultAppointmentCount(int defaultAppointmentCount) {
        this.defaultAppointmentCount = defaultAppointmentCount;
    }


    public List<FilterDefinition> getFilters() {
        return filters;
    }


    public void setFilters(List<FilterDefinition> filters) {
        this.filters = filters;
    }


    public String getAppointmentLocation() {
        return appointmentLocation;
    }


    public void setAppointmentLocation(String appointmentLocation) {
        this.appointmentLocation = appointmentLocation;
    }


    public List<Provider> getBookingProviders() {
        return bookingProviders;
    }


    public void setBookingProviders(List<Provider> bookingProviders) {
        this.bookingProviders = bookingProviders;
    }

    /**
     * Build an isolated booking snapshot. The persisted XML remains readable by the
     * schedule editor. Deriving a separate token key binds offers to the provider
     * and exact configuration without storing keys or changing the XML format.
     *
     * @param providerNo authenticated provider making the booking request
     * @param xml stored appointment search configuration
     * @param encodedKey deployment AES key, Base64 encoded
     * @return validated configuration ready for issuing and opening booking offers
     * @throws Exception if the key or configuration is absent or unusable
     */
    public static SearchConfig forBooking(String providerNo, byte[] xml, String encodedKey) throws Exception {
        if (providerNo == null || providerNo.isBlank() || xml == null || xml.length == 0 || encodedKey == null) {
            throw new IllegalArgumentException("Missing booking configuration");
        }
        byte[] key = Base64.getDecoder().decode(encodedKey.trim());
        if (key.length != 16 && key.length != 24 && key.length != 32) {
            throw new IllegalArgumentException("Invalid booking key length");
        }
        Mac derivation = Mac.getInstance("HmacSHA256");
        derivation.init(new SecretKeySpec(key, "HmacSHA256"));
        derivation.update("carlos/booking/v1/".getBytes(StandardCharsets.UTF_8));
        derivation.update(providerNo.getBytes(StandardCharsets.UTF_8));
        byte[] derived = derivation.doFinal(MessageDigest.getInstance("SHA-256").digest(xml));
        SearchConfig result = fromDocument(XmlUtils.toDocument(xml));
        result.validateBooking();
        result.secretKey.set(new SecretKeySpec(derived, "AES"));
        return result;
    }

    private void validateBooking() {
        if (timezone == null || timezone.isBlank() || daysToSearchAheadLimit <= 0
                || numberOfAppointmentOptionsToReturn <= 0 || defaultAppointmentCount <= 0
                || appointmentTypes.isEmpty() || providers.isEmpty() || appointmentCodeDurations.isEmpty()
                || appointmentCodeDurations.values().stream().anyMatch(minutes -> minutes <= 0)) {
            throw new IllegalArgumentException("Incomplete appointment search configuration");
        }
        java.time.ZoneId.of(timezone);
        for (Provider provider : providers.values()) {
            validateProvider(provider);
            provider.getTeamMembers().forEach(this::validateProvider);
        }
    }

    private void validateProvider(Provider provider) {
        if (provider.getProviderNo() == null || provider.getProviderNo().isBlank()) {
            throw new IllegalArgumentException("Missing booking provider");
        }
        if (provider.getAppointmentDurations().values().stream().anyMatch(minutes -> minutes == null || minutes <= 0)) {
            throw new IllegalArgumentException("Invalid provider duration");
        }
        for (var entry : provider.getAppointmentTypes().entrySet()) {
            if (getAppointmentType(Long.valueOf(entry.getKey())) == null || entry.getValue().length == 0) {
                throw new IllegalArgumentException("Invalid appointment type");
            }
            for (Character code : entry.getValue()) {
                if (!appointmentCodeDurations.containsKey(code)) {
                    throw new IllegalArgumentException("Unknown appointment code");
                }
            }
        }
    }

    public void genSecKey() throws Exception {
        KeyGenerator keyGenerator = KeyGenerator.getInstance("AES");
        keyGenerator.init(256);

        secretKey.set(keyGenerator.generateKey());
    }

    /**
     * Uses the key derived for this provider and configuration.
     *
     * @param toEncrypt the booking data
     * @return Base64-encoded authenticated ciphertext
     * @throws IllegalStateException if no booking key is available
     * @throws Exception if the input or cryptographic operation is invalid
     */
    public String encrypt(String toEncrypt) throws Exception {
        SecretKey key = secretKey.get();
        if (key == null) throw new IllegalStateException("Booking key unavailable");
        byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
        SECURE_RANDOM.nextBytes(iv);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
        byte[] ciphertext = cipher.doFinal(toEncrypt.getBytes(StandardCharsets.UTF_8));

        ByteBuffer out = ByteBuffer.allocate(iv.length + ciphertext.length).put(iv).put(ciphertext);
        return new String(java.util.Base64.getEncoder().encode(out.array()), StandardCharsets.UTF_8);
    }

    /**
     * Uses the key derived for this provider and configuration.
     *
     * @param toDecrypt the encrypted offer
     * @return the authenticated booking data
     * @throws IllegalStateException if no booking key is available
     * @throws Exception if the input or cryptographic operation is invalid
     */
    public String decrypt(String toDecrypt) throws Exception {
        SecretKey key = secretKey.get();
        if (key == null) throw new IllegalStateException("Booking key unavailable");
        byte[] raw = Base64.getDecoder().decode(toDecrypt);
        if (raw.length < GCM_IV_LENGTH_BYTES + GCM_TAG_LENGTH_BYTES) {
            throw new IllegalArgumentException("Ciphertext too short: expected at least "
                    + (GCM_IV_LENGTH_BYTES + GCM_TAG_LENGTH_BYTES) + " bytes, got " + raw.length);
        }
        ByteBuffer in = ByteBuffer.wrap(raw);
        byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
        in.get(iv);
        byte[] ciphertext = new byte[in.remaining()];
        in.get(ciphertext);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
        return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
    }

    public BookingType getBookingType(AppointmentType appointmentType, String providerNo) {
        BookingType bookingType = new BookingType();

        bookingType.setName(appointmentType.getName());
        String combinedString = appointmentType.getId() + ":" + providerNo;
        try {
            bookingType.setId(encrypt(combinedString));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to issue booking type", e);
        }
        return bookingType;
    }

    public Long getAppointmentTypeId(String encryptedStr) {
        try {
            String combinedString = decrypt(encryptedStr);
            String[] combined = combinedString.split(":");
            return Long.parseLong(combined[0]);
        } catch (Exception e) {
            logger.warn("Unable to read booking type");
        }
        return null;
    }

    public String encrypt(TimeSlot toEncyrpt) throws Exception {

        SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMddHHmmssZ");
        formatter.setTimeZone(toEncyrpt.getAvailableApptTime().getTimeZone());
        String combinedString = formatter.format(toEncyrpt.getAvailableApptTime().getTime()) + ":" + toEncyrpt.getProviderNo() + ":" + toEncyrpt.getAppointmentType() + ":" + toEncyrpt.getCode() + ":" + toEncyrpt.getAvailableApptTime().getTimeZone().getID() + ":" + toEncyrpt.getDemographicNo();
        if (toEncyrpt.getDurationMinutes() != null) {
            combinedString += ":minutes=" + toEncyrpt.getDurationMinutes();
        }
        return encrypt(combinedString);
    }

    public TimeSlot decryptTimeSlot(String toDecrypt) throws Exception {
        TimeSlot timeslot = new TimeSlot();

        String combinedString = decrypt(toDecrypt);
        String[] combined = combinedString.split(":");

        DateFormat formatter = new SimpleDateFormat("yyyyMMddHHmmssZ");
        Date date = formatter.parse(combined[0]);
        Calendar cal = new GregorianCalendar();
        cal.setTime(date);
        // Legacy offers do not bind a duration. Require a fresh search for those.
        int patientIndex = combined.length - 1;
        if (combined[patientIndex].startsWith("minutes=")) {
            timeslot.setDurationMinutes(Integer.valueOf(combined[patientIndex].substring("minutes=".length())));
            patientIndex--;
        }
        // A fixed-offset zone ID (for example GMT-04:00) can itself contain a colon.
        String zone = String.join(":", java.util.Arrays.copyOfRange(combined, 4, patientIndex));
        cal.setTimeZone(TimeZone.getTimeZone(zone));

        String providerId = combined[1];
        Long appointmentTypeId = Long.parseLong(combined[2]);

        timeslot.setAvailableApptTime(cal);
        timeslot.setProviderNo(providerId);
        timeslot.setAppointmentType(appointmentTypeId);
        if (combined[3].length() > 0) {
            Character code = combined[3].charAt(0);
            timeslot.setCode(code);
        }
        timeslot.setDemographicNo(Integer.valueOf(combined[patientIndex]));
        return timeslot;
    }

    public AppointmentType getAppointmentType(Long appointmentTypeId) {
        for (AppointmentType appointmentType : appointmentTypes) {
            if (appointmentType.getId() == appointmentTypeId.longValue()) {
                return appointmentType;
            }
        }
        return null;
    }

}
