# Configure ChartSpace

[Design and data flow](design.md) · [Widget developer guide](widgets.md) · [All eChart preferences](../echart-display-preferences.md)

## Open a chart or edit a layout

In **Preferences → eChart**, set **Open Charts in ChartSpace (Preview)** to **Yes** to use ChartSpace at the usual chart entry point. The default is **No**. Choose **Open legacy eChart** to return to the same encounter. A message launch, note attachment or split chart can still open the legacy page.

Use **+** in a box heading to add an item for the current patient. The button appears when your account can use that editor. **Forms** and **Measurements** offer a choice of form or measurement group. History boxes open the chart’s note editor. Boxes such as Labs and HRM Documents have no add action. The sample layout editor never offers patient actions.

Choose how far your changes should reach **before** opening the editor.

| Goal | Where to start | When changes take effect |
| --- | --- | --- |
| Try a change in one chart | **Edit layout** in that chart | Changes appear in the originating window after a server check. Look for **this chart only, not saved**. Use **Discard changes** to revert or **Save for every chart** to make the preview your personal layout. |
| Personalize every chart | **Preferences → eChart → ChartSpace layout editor** | The editor saves your changes as you work. Wait for **Layout saved**. **Done** finishes editing. |
| Set a clinic default | As an administrator, open the editor and choose **Save as clinic default** | Confirm the change. Providers with their own layout or preset keep it. Editing in Preferences can also change your own layout. |

Both editors show an invented patient. Use **No data**, **Some data** and **Lots of data** to see how empty and crowded charts behave. The sample choice does not select a real patient. The editor requires preference write access. Saving or resetting a clinic default requires administrator write access.

Adding or changing a widget can require a reload. A temporary preview belongs to the current patient and window. Do not rely on it surviving a patient change or the end of a session.

**Save your note before switching charts or reloading.** When you choose **Open legacy eChart** or **Reload the chart**, the editor asks before discarding unsaved text, an observation date change or changes to selected issues. Choose **Cancel** to keep editing. If a save is awaiting confirmation or incoming text is pending, wait for it to finish and try again.

## Which layout wins

The first usable choice in this list wins. A custom layout is a complete snapshot. A change to a lower priority default does not merge into it.

1. Your custom layout in `chartspace_layout`.
2. Your **ChartSpace Layout** preset in Preferences, stored in the `chartspace_layout` user property.
3. The clinic's custom layout in the `chartspace_layout` table.
4. The clinic preset in **Administration → eChart → eChart Display Settings**, stored as `chartspace_default_layout`.
5. The built-in **Family practice** layout.

The presets are **Family practice**, **Eye care** and **Cardiology**. Available measurements vary by clinic. Saving a **different** preset choice in Preferences removes your custom layout. Saving the same preference keeps it. Switching presets inside the Preferences editor replaces your customization even if the chosen preset was its starting point.

To follow the clinic again, use **Reset my layout** in the Preferences editor if you have a customization and select **Clinic default** in Preferences. Reset removes the custom layout and leaves the preset choice in place. **Reset clinic default** removes only the clinic customization. Your own unsaved changes are kept. From a chart, the chart and the editor keep any preview until you choose **Save** or **Discard**. **Discard** then returns to your saved layout, which is the new clinic default if you have no layout of your own. Check the result with a provider who follows the clinic.

## Arrange the page

1. Drag a box by its heading, or move a chip out of **More boxes**. The gear menu also offers a column and **Up** and **Down** controls. Place up to 12 boxes above the notes.
2. Choose **Shows**. **Shown** (`auto`) normally puts empty boxes in **More boxes**. Boxes with an add action stay visible so you can enter the first item. **Always shown** (`always`) keeps the box visible when empty. **In More boxes** (`tuck`) stores it in the drawer. **Off** (`off`) hides it when empty and makes it available in the drawer when it has data. Visibility is a display choice. It does not change access permissions.
3. Leave **Rows to show** blank to fit the window, enter 1–30 or select **No limit**. Set the heading colour, bold and text size. **Reset this box** restores that box's display settings.
4. Under **Page sizes**, side widths range from 10–40% each. The notes retain at least 30% of the width. Set 0–60 rows above the notes and 1–4 boxes across. Zero rows closes that area. Turning off a side column retains its order and makes boxes available in **More boxes**. Resize handles also respond to arrow keys and Delete restores the preset dimension.
5. Use **Add to header** for patient fields, controls or links. Drag or use arrow keys to arrange up to three rows. Items appear once, with one spacer allowed per row. Keep **name**, **date of birth** and **Edit layout**. Keep **Open legacy eChart** and **Search** handy if you use them.
6. **Expand ChartSpace Boxes on Hover** in Preferences controls automatic expansion separately from the layout. The row count button and keyboard focus also open a box.

## Add and configure a widget

Choose **Add a widget**, select a type and column, search available choices, select the data and give it a short title. Choose **Add widget**. Verify the heading and the selected source together. For a different data source, remove the widget and add one with the new selection. Removing the box leaves the underlying clinical record intact.

| Widget | What to choose | Example |
| --- | --- | --- |
| Latest result | One clinic measurement type | Select ECG if offered. Add a second widget for ECHO to keep both results visible. |
| Findings | Up to 20 measurement types | Group related measurements under one heading. |
| Links | Up to 40 active eForms | Make a short list of forms your clinic uses. Access checks still apply when used. |
| Photo | No additional settings, one per layout | Shows a patient photo. Filing needs document write permission. After an uncertain upload check Documents before another attempt. |
| Ocean | No additional settings, one per layout | Requires `cme_js=ocean`, the clinic's **Show Ocean** setting and the provider's **Display OCEAN UI** for live display. The template never loads the external toolbar. |

## Copy and import layouts

Open **Layout as text** and **Copy** before making a replacement. Keep patient information out of titles. Share configuration only. Codes and eForm IDs are local to the clinic, so verify what they mean at the destination.

To import, paste a complete layout and select **Use this layout**. From Preferences this replaces your personal layout after validation. From a chart this applies to the temporary preview until you save. Review the resulting positions, header and widgets. Publishing a clinic default is a separate action. A box this server does not have is left out, but a widget whose settings this clinic cannot use (an eForm that is not active here, a measurement type it does not have) makes the whole layout refused rather than trimmed. Remove that widget from the text, or change its settings, and paste it again.

The following version 2 example has no clinic-specific dependencies. It places a Photo widget beside Allergies and leaves Labs visible even when empty. Unlisted registered boxes go to **More boxes**. Start from your exported layout if you want to keep your other placements.

```json
{
  "version": 2,
  "preset": "familyPractice",
  "top": ["medicalHistory", "concerns"],
  "left": ["labs", "documents"],
  "right": ["w1", "allergies"],
  "widgets": {
    "w1": { "type": "photos", "title": "Photo", "settings": {} }
  },
  "boxes": {
    "labs": { "mode": "always", "rows": 6, "color": "#874e95", "bold": true }
  },
  "sizes": { "left": 24, "right": 22, "topRows": 10, "topColumns": 2 },
  "header": [
    ["name", "age", "dob", "editLayout", "spacer", "search", "legacyChart"],
    ["layoutName", "phone", "city"]
  ]
}
```

## Recover a layout

| Symptom | What to check |
| --- | --- |
| My change disappeared | Check the **this chart only** indicator, provider preset and clinic precedence. Reopen the saved layout before editing in another window. |
| Some settings are unavailable | A saved version, widget type or clinic choice may be missing. A partial view or export can omit the missing parts. Preserve the original stored layout. Ask the administrator to check the deployment, widget modules and clinic choices. Reopen after recovery. |
| Use this layout or save failed | Check version 2, required header items, unique widget IDs and clinic choices. The server refuses a save that would silently discard stored widget settings in that scope. Only reset or switch presets if you intend to discard the original. |
| A box cannot load or has changed | Check the connection and permissions. Save the current note before reloading. A failure gives no assurance that the patient has no results. |
| Clinic default appears unchanged | Check the provider's override first. A successful clinic save returns the provider's effective layout, which can remain unchanged. |
