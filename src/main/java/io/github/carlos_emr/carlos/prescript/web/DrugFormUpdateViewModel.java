/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import java.util.List;

/**
 * Immutable view model for {@code updateForm.jsp} under both {@code /rx} and {@code /carlosrx}.
 *
 * @param drugId stringified drug identifier
 * @param drugForm currently stored drug form value
 * @param drugFormVersion optimistic-locking row version string
 * @param updated whether the POSTed form change succeeded
 * @param conflict whether the POSTed form change hit a version conflict
 * @param rejectedDrugForm rejected user submission shown on conflict
 * @param formAction application-relative POST action path
 * @param reloadUrl application-relative GET URL reloading the latest stored form
 * @param formOptions ordered list of selectable drug forms
 * @since 2027-01-01
 */
public record DrugFormUpdateViewModel(
        String drugId,
        String drugForm,
        String drugFormVersion,
        boolean updated,
        boolean conflict,
        String rejectedDrugForm,
        String formAction,
        String reloadUrl,
        List<String> formOptions) {

    /** Canonical selectable drug form values preserved in exact legacy order. */
    public static final List<String> DEFAULT_OPTIONS = List.of(
            "Aerosol metered-dose",
            "Aerosol with propellants",
            "Bar chewable",
            "Bead",
            "Biscuit",
            "Bolus",
            "Capsule",
            "Cartridge",
            "Capsule delayed release",
            "Cement",
            "Cord",
            "Cream",
            "Douche",
            "Drops",
            "Dressing",
            "Capsule enteric-coated",
            "Tablet enteric coated",
            "Elixir",
            "Emulsion",
            "Enema",
            "Tablet effervescent",
            "Floss",
            "Gas",
            "Granule for suspension delayed release",
            "Granule effervescent",
            "Gel",
            "Gel controlled release",
            "Globules",
            "Granules",
            "Graft",
            "Gum chewable",
            "Implant",
            "Insert",
            "Insert extended release",
            "Jam",
            "Kit",
            "Leaf",
            "Liposome",
            "Liquid",
            "Lotion",
            "Lozenge",
            "Mouthwash gargle",
            "Ointment",
            "Ovules",
            "Pad",
            "Patch",
            "Powder enteric coated",
            "Powder effervescent",
            "Pencil",
            "Piece chewable",
            "Plaster",
            "Metered dose pump",
            "Drug premix",
            "Pellet (oral)",
            "Powder",
            "Powder sustained release",
            "Powder for suspension sustained release",
            "Paste",
            "Powder for suspension",
            "Powder for solution",
            "Ring slow release",
            "Suspension delayed release",
            "Shampoo",
            "Spray metered dose",
            "Solution",
            "Soap bar",
            "Sprinkle capsule",
            "Sponge",
            "Spray",
            "Suppository sustained release",
            "Sustained release capsule",
            "Disc sustained release",
            "Syrup sustained release",
            "Sustained release tablet",
            "Stick",
            "Strip",
            "Suppository",
            "Suspension",
            "Suture",
            "Swab",
            "Syrup",
            "Tablet",
            "Tablet chewable",
            "Tablet dispersible",
            "Tablet delayed release",
            "Tablet rapid dissolve",
            "Tablet sublingual",
            "Tape",
            "Teat dilator",
            "Tea herbal",
            "Toothpaste",
            "Unassigned",
            "Wafer",
            "Wipe");

    public DrugFormUpdateViewModel {
        formOptions = formOptions == null ? DEFAULT_OPTIONS : List.copyOf(formOptions);
    }
}
