-- HIV and syphilis require Public Health Ontario requisitions (#7516).
-- Match the shipped presets in V1.0.2 by both identity and content to spare clinic edits.
UPDATE frm_labreq_preset
SET status = 0
WHERE status = 1 AND (preset_id, lab_type, prop_name, prop_value) IN (
    (16, 'AnteNatal', 'o_otherTests2', 'VDRL'),
    (17, 'AnteNatal', 'o_otherTests3', 'HIV'),
    (102, 'Fulstdf', 'o_otherTests1', 'hiv-ab'),
    (104, 'Fulstdf', 'o_otherTests3', 'VDRL'),
    (112, 'Fulstdm', 'o_otherTests1', 'hiv-ab'),
    (114, 'Fulstdm', 'o_otherTests3', 'vdrl'),
    (125, 'Gstdm', 'o_otherTests1', 'hiv-ab'),
    (126, 'Gstdm', 'o_otherTests2', 'vdrl'),
    (134, 'HIV', 'o_otherTests1', 'hiv-ab')
);

UPDATE encounterForm
SET hidden = 1
WHERE (form_name, form_value) IN (
    ('LabReq07 HIV', '../form/formlabreq07.jsp?labType=HIV&demographic_no='),
    ('LabReq10 HIV', '../form/formlabreq10.jsp?labType=HIV&demographic_no=')
) AND NOT EXISTS (
    SELECT 1 FROM frm_labreq_preset WHERE lab_type = 'HIV' AND status = 1
);
