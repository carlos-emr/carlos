/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * The legacy eChart's navbar command of each ChartSpace block (#4349). On the legacy page every
 * left- and right-column box goes through one gate ({@code EctDisplayController.canReadModuleObject}):
 * the read of the security object {@code "_" + command} in lower case, so a clinic can hide a box
 * from a role by denying that object, whatever the box's own privileges. The shared block endpoint
 * applies the same gate, through the same code, to the same boxes. The history boxes are not
 * listed: their legacy box makes its own check ({@code "_" + issue code} on the notes), which
 * {@link CppNoteBlockLoader} makes through the same code.
 *
 * <p>The commands are the legacy actions' {@code getCmd()} values; a new block that has a legacy
 * box must be added here.</p>
 *
 * @since 2026-12-03
 */
public final class LegacyNavbarCommands {

    private static final Map<String, String> COMMANDS = Map.ofEntries(
            Map.entry(AllergyBlockLoader.BLOCK_ID, "allergies"),
            Map.entry(MedicationBlockLoader.BLOCK_ID, "Rx"),
            Map.entry(PreventionBlockLoader.BLOCK_ID, "preventions"),
            Map.entry(DocumentBlockLoader.BLOCK_ID, "docs"),
            Map.entry(LabBlockLoader.BLOCK_ID, "labs"),
            Map.entry(TicklerBlockLoader.BLOCK_ID, "tickler"),
            Map.entry(MeasurementBlockLoader.BLOCK_ID, "measurements"),
            Map.entry(ConsultationBlockLoader.BLOCK_ID, "consultation"),
            Map.entry(EconsultBlockLoader.BLOCK_ID, "eConsult"),
            Map.entry(FormBlockLoader.BLOCK_ID, "forms"),
            Map.entry(EFormBlockLoader.BLOCK_ID, "eforms"),
            Map.entry(MessengerBlockLoader.BLOCK_ID, "msgs"),
            Map.entry(DiseaseRegistryBlockLoader.BLOCK_ID, "Dx"),
            Map.entry(HealthCareTeamBlockLoader.BLOCK_ID, "contacts"),
            Map.entry(ChartSpaceIssueBlocks.UNRESOLVED, "unresolvedIssues"),
            Map.entry(ChartSpaceIssueBlocks.RESOLVED, "resolvedIssues"),
            Map.entry(DecisionSupportBlockLoader.BLOCK_ID, "Guidelines"),
            Map.entry(HrmBlockLoader.BLOCK_ID, "HRM"),
            Map.entry(FamilyDoctorBlockLoader.BLOCK_ID, "fDoc"));

    private static final ObjectMapper JSON = new ObjectMapper();

    private LegacyNavbarCommands() {
    }

    /**
     * The blocks by legacy command, as JSON, for the ChartSpace page (#4349): legacy popups say
     * which box changed by its command ({@code reloadNav('Rx')}), and the page reloads the block
     * with that command. Commands and block ids are fixed ASCII identifiers, never request data.
     *
     * @return a JSON object of command to block id, in command order
     */
    public static String blockIdsByCommandJson() {
        Map<String, String> byCommand = new TreeMap<>();
        COMMANDS.forEach((blockId, command) -> byCommand.put(command, blockId));
        try {
            return JSON.writeValueAsString(byCommand);
        } catch (JsonProcessingException e) {
            // A map of strings always serializes; this would be a programming error.
            throw new IllegalStateException("legacy navbar commands could not be written as JSON", e);
        }
    }

    /**
     * @param blockId a block id
     * @return the security object the legacy gate reads for the block ({@code _rx}, {@code _msgs}...),
     *         or empty for a block the legacy gate does not cover
     */
    public static Optional<String> gateObject(String blockId) {
        String command = blockId == null ? null : COMMANDS.get(blockId);
        // As the legacy gate: lower case, whatever the command's spelling. Commands are ASCII.
        return command == null ? Optional.empty() : Optional.of("_" + command.toLowerCase(Locale.ROOT));
    }

    /** @return every block id the legacy gate covers */
    static Set<String> blockIds() {
        return COMMANDS.keySet();
    }
}
