/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The posted controls for a form that writes ordinary phone and fax columns on one row. */
public final class PhoneColumnForm {
    private static final ObjectMapper JSON = new ObjectMapper();
    private record Column(String input, Consumer<String> setter, Supplier<String> stored) {}
    private record Joined(PhoneFormValue control, String column, String physicalShown) {}
    private record Delimited(String column, String input, String posted, String stored, List<String> entries) {
        String name(int position) { return input + "[" + (position + 1) + "]"; }
    }
    private final List<Delimited> lists = new ArrayList<>();
    private final List<Joined> joined = new ArrayList<>();
    private final List<PhoneFormValue> values = new ArrayList<>();
    private final Map<String, String> labels = new LinkedHashMap<>();
    private final Map<String, Column> columns = new LinkedHashMap<>();
    private final HttpServletRequest request;
    private final String table;
    private final String notesLabel;

    public PhoneColumnForm(HttpServletRequest request, String table, String notesLabelKey) {
        this.request = request;
        this.table = table;
        this.notesLabel = notesLabelKey == null ? null
                : LocaleUtils.getMessage(LocaleUtils.resolveBundleLocale(request), notesLabelKey);
    }

    public void add(String column, String input, String labelKey, String shown, Consumer<String> setter,
                    Supplier<String> stored) {
        String posted = request.getParameter(input);
        var field = PhoneFields.find(table, column).orElseThrow();
        values.add(new PhoneFormValue(field, input, posted != null, shown, posted, null, null, null, null, false));
        labels.put(input, labelKey);
        columns.put(column, new Column(input, setter, stored));
    }

    /** A work number and its separately persisted Ext box can be posted independently. */
    public void addWithExtension(String column, String input, String labelKey, String shown,
            Consumer<String> setter, Supplier<String> stored, String extColumn, String extInput,
            String extLabel, String extShown, Consumer<String> extSetter, Supplier<String> extStored) {
        String posted = request.getParameter(input);
        var field = PhoneFields.find(table, column).orElseThrow();
        values.add(new PhoneFormValue(field, input, posted != null, shown, posted, extInput,
                extShown, request.getParameter(extInput), null, false));
        labels.put(input, labelKey);
        labels.put(extInput, extLabel);
        columns.put(column, new Column(input, setter, stored));
        columns.put(extColumn, new Column(extInput, extSetter, extStored));
    }

    /** Two displayed controls share a single physical number column. */
    public void addJoined(String column, String input, String label, String shown, String extInput, String extLabel,
                          String extShown, String physicalShown, Consumer<String> setter, Supplier<String> stored) {
        String posted = request.getParameter(input);
        var value = new PhoneFormValue(PhoneFields.find(table, column).orElseThrow(), input, posted != null, shown,
                posted, extInput, extShown, request.getParameter(extInput), null, false);
        values.add(value);
        joined.add(new Joined(value, column, physicalShown));
        labels.put(input, label);
        labels.put(extInput, extLabel);
        columns.put(column, new Column(input, setter, stored));
    }

    /** Each vertical-bar-separated position is one control for validation and part of one physical original. */
    public void addList(String column, String input, String label, String stored, Consumer<String> setter,
                        Supplier<String> after) {
        String posted = request.getParameter(input);
        if (posted == null) return;
        var list = new Delimited(column, input, posted, stored, List.of(posted.split("\\|", -1)));
        lists.add(list);
        String[] previous = stored == null ? new String[0] : stored.split("\\|", -1);
        var field = PhoneFields.find(table, column).orElseThrow();
        for (int i = 0; i < list.entries().size(); i++) {
            String name = list.name(i);
            values.add(new PhoneFormValue(field, name, true, i < previous.length ? previous[i] : null,
                    list.entries().get(i), null, null, null, null, false));
            labels.put(name, label);
        }
        columns.put(column, new Column(input, setter, after));
    }

    public PhoneFormResult check() {
        PhoneFormResult checked = PhoneFormValidator.check(values, PhoneRoute.FORM, notesLabel);
        if (checked.refused() || (joined.isEmpty() && lists.isEmpty())) return checked;
        var changes = new LinkedHashMap<>(checked.toStore());
        var fixes = new ArrayList<>(checked.serverFixes());
        for (Joined pair : joined) {
            var value = pair.control();
            String name = value.inputName();
            String extName = value.extensionInputName();
            if (!changes.containsKey(name) && !changes.containsKey(extName)) continue;
            String base = changes.getOrDefault(name, value.shown());
            String ext = changes.getOrDefault(extName, value.extensionShown());
            boolean clearNumber = base == null || base.isBlank();
            if (clearNumber && changes.containsKey(extName) && !ext.isEmpty()) {
                return new PhoneFormResult(Map.of(), Map.of(extName, "phone.error.extensionNeedsNumber"),
                        Map.of(), null, List.of());
            }
            changes.remove(extName);
            // A cleared number clears its entire column. Otherwise validate the whole new value
            // too: an edited extension cannot make an unchanged legacy note into a phone number.
            String combined = clearNumber ? "" : join(base, ext);
            var whole = new PhoneFormValue(value.field(), name, true, pair.physicalShown(),
                    combined, null, null, null, null, false);
            var resolved = PhoneFormValidator.check(List.of(whole), PhoneRoute.FORM, notesLabel);
            if (resolved.refused()) return resolved;
            if (resolved.toStore().containsKey(name)) changes.put(name, resolved.toStore().get(name));
            else changes.remove(name);
            List<PhoneOriginalRow> parts = fixes.stream().filter(f -> f.field().equals(pair.column())).toList();
            fixes.removeAll(parts);
            var fix = parts.isEmpty() ? resolved.serverFixes().stream().findFirst().orElse(null) : parts.getFirst();
            if (fix != null) {
                String before = join(value.present() ? value.posted() : value.shown(),
                        value.extensionPosted() == null ? value.extensionShown() : value.extensionPosted());
                fixes.add(new PhoneOriginalRow(null, fix.route(), fix.kind(), table, pair.column(), null,
                        before, resolved.toStore().get(name), fix.fix(), fix.detailJson()));
            }
        }
        for (Delimited list : lists) combineList(list, changes, fixes);
        return new PhoneFormResult(changes, Map.of(), Map.of(), null, fixes);
    }

    private void combineList(Delimited list, Map<String, String> changes, List<PhoneOriginalRow> fixes) {
        String[] old = list.stored() == null ? new String[0] : list.stored().split("\\|", -1);
        String[] after = new String[list.entries().size()];
        var positions = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < after.length; i++) {
            String key = list.name(i);
            positions.put(key, i + 1);
            after[i] = changes.containsKey(key) ? changes.remove(key) : i < old.length ? old[i] : "";
        }
        String stored = String.join("|", after);
        if (!stored.equals(java.util.Objects.toString(list.stored(), ""))) changes.put(list.input(), stored);
        List<PhoneOriginalRow> fragments = fixes.stream().filter(fix -> fix.field().equals(list.column())).toList();
        if (fragments.isEmpty()) return;
        var detail = JsonNodeFactory.instance.objectNode();
        var entries = detail.putArray("entries");
        for (PhoneOriginalRow fix : fragments) {
            try {
                String name = JSON.readTree(fix.detailJson()).required("inputName").asText();
                entries.addObject().put("entry", positions.get(name)).put("fix", fix.fix());
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Invalid clinic form fix detail", e);
            }
        }
        fixes.removeAll(fragments);
        var first = fragments.getFirst();
        fixes.add(new PhoneOriginalRow(null, first.route(), first.kind(), table, list.column(), null,
                list.posted(), stored, first.fix(), detail.toString()));
    }

    private static String join(String number, String ext) {
        return ext == null || ext.isBlank() ? number : java.util.Objects.toString(number, "") + " ext " + ext;
    }

    public String refuse(PhoneFormResult checked, HttpServletResponse response) {
        return PhoneFormErrors.refuse(request, response, checked, labels);
    }

    /** Carries field messages out of a transactional writer's refusal without exposing submitted text in an exception. */
    public final class Refused extends RuntimeException {
        private final PhoneFormResult result;
        private Refused(PhoneFormResult result) {
            super("Invalid contact value");
            this.result = result;
        }
        void publish(HttpServletResponse response) {
            refuse(result, response);
        }
    }

    public PhoneFormResult requireValid() {
        var result = check();
        if (result.refused()) throw new Refused(result);
        return result;
    }

    /**
     * Apply only checked changes. The row's native save supplies its primary key on insert.
     *
     * @param checked PhoneFormResult validated form result
     * @param writeRow Runnable that persists the target row
     * @param primaryKey Supplier returning the saved row primary key when server fixes must be archived
     * @param phoneOriginalDao PhoneOriginalDao used when server fixes must be archived
     * @param transactionManager PlatformTransactionManager wrapping the write and archive save when server fixes are present
     */
    public void save(PhoneFormResult checked, Runnable writeRow, Supplier<?> primaryKey,
                     PhoneOriginalDao phoneOriginalDao, PlatformTransactionManager transactionManager) {
        if (checked.refused()) throw new IllegalArgumentException("Refused phone form");
        Runnable save = () -> {
            columns.values().forEach(column -> {
                if (checked.toStore().containsKey(column.input())) {
                    column.setter().accept(checked.toStore().get(column.input()));
                }
            });
            writeRow.run();
            if (!checked.serverFixes().isEmpty()) {
                String key = Objects.requireNonNull(primaryKey.get(), "Missing saved row key").toString();
                var originals = new ArrayList<PhoneOriginalRow>();
                for (var fix : checked.serverFixes()) {
                    originals.add(new PhoneOriginalRow(null, fix.route(), fix.kind(), table, fix.field(), key,
                            fix.before(), columns.get(fix.field()).stored().get(), fix.fix(), fix.detailJson()));
                }
                Objects.requireNonNull(phoneOriginalDao, "PhoneOriginalDao is required").save(originals, key);
            }
        };
        if (checked.serverFixes().isEmpty()) {
            save.run();
        } else {
            new TransactionTemplate(Objects.requireNonNull(transactionManager, "PlatformTransactionManager is required"))
                    .executeWithoutResult(status -> save.run());
        }
    }
}
