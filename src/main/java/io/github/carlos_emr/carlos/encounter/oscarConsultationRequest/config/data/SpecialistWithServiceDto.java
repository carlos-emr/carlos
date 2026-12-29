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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * DTO representing a specialist with all services they belong to.
 * Used by the consultation form autocomplete to allow searching across all specialties.
 *
 * @since 2026-03-29
 */
public class SpecialistWithServiceDto {
    private Integer specId;
    private String name;
    private String phone;
    private String fax;
    private String address;
    private String annotation;
    private List<Integer> serviceIds;
    private List<String> serviceNames;

    public SpecialistWithServiceDto(Integer specId, String name, String phone,
                                    String fax, String address, String annotation,
                                    List<Integer> serviceIds, List<String> serviceNames) {
        this.specId = specId;
        this.name = name;
        this.phone = phone;
        this.fax = fax;
        this.address = address;
        this.annotation = annotation;
        this.serviceIds = serviceIds == null ? null : new ArrayList<>(serviceIds);
        this.serviceNames = serviceNames == null ? null : new ArrayList<>(serviceNames);
    }

    public Integer getSpecId() { return specId; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
    public String getFax() { return fax; }
    public String getAddress() { return address; }
    public String getAnnotation() { return annotation; }
    public List<Integer> getServiceIds() { return serviceIds == null ? null : Collections.unmodifiableList(serviceIds); }
    public List<String> getServiceNames() { return serviceNames == null ? null : Collections.unmodifiableList(serviceNames); }

    /**
     * Appends a service association to this specialist's service lists.
     * Used when grouping specialists across multiple services.
     *
     * @param serviceId   the service ID to add
     * @param serviceName the service name to add
     * @since 2026-04-02
     */
    public void addService(Integer serviceId, String serviceName) {
        if (this.serviceIds == null) this.serviceIds = new ArrayList<>();
        if (this.serviceNames == null) this.serviceNames = new ArrayList<>();
        this.serviceIds.add(serviceId);
        this.serviceNames.add(serviceName);
    }
}
