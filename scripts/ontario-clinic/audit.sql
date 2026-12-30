-- SPDX-FileCopyrightText: 2026 CARLOS Contributors
-- SPDX-License-Identifier: AGPL-3.0-or-later
-- Pipe the headerless output to audit.py. All checks are read-only.
SELECT 'chart', d.demographic_no, d.first_name, d.last_name,
       CONCAT_WS('-',d.year_of_birth,d.month_of_birth,d.date_of_birth), d.date_joined,
       d.province, d.email, d.hin, p.last_name,
       (SELECT COUNT(*) FROM appointment a WHERE a.demographic_no=d.demographic_no),
       (SELECT COUNT(*) FROM preventions v WHERE v.demographic_no=d.demographic_no),
       (SELECT COUNT(*) FROM allergies a WHERE a.demographic_no=d.demographic_no),
       (SELECT COUNT(*) FROM casemgmt_issue i JOIN casemgmt_issue_notes x ON x.id=i.id
         JOIN casemgmt_note n ON n.note_id=x.note_id AND n.demographic_no=i.demographic_no
         WHERE i.demographic_no=d.demographic_no AND i.issue_id IN (66,67,70))
FROM demographic d LEFT JOIN provider p ON p.provider_no=d.provider_no ORDER BY d.demographic_no;

SELECT 'visit',a.demographic_no,a.appointment_date,a.start_time,a.provider_no,
       n.demographic_no,DATE(n.observation_date),n.provider_no,n.signed,n.reporter_caisi_role,n.note
FROM appointment a LEFT JOIN casemgmt_note n ON n.demographic_no=a.demographic_no AND n.appointmentNo=a.appointment_no;
SELECT 'history',n.demographic_no,DATE(n.observation_date),n.note
FROM casemgmt_issue i JOIN casemgmt_issue_notes l ON i.id=l.id
JOIN casemgmt_note n ON n.note_id=l.note_id AND n.demographic_no=i.demographic_no WHERE i.issue_id=67;
SELECT 'medication',demographic_no,rx_date,end_date,customName FROM drugs;
SELECT 'prevention',demographic_no,DATE(prevention_date),prevention_type FROM preventions;
SELECT 'contact',demographicNo,contactId,role,DATE(created) FROM DemographicContact;
SELECT 'document',IF(t.doctype IS NULL,NULL,l.module_id),d.docfilename,d.observationdate,d.receivedDate,DATE(d.reviewdatetime),d.doctype
FROM document d LEFT JOIN ctl_document l ON l.document_no=d.document_no AND l.module='demographic'
LEFT JOIN ctl_doctype t ON t.module=l.module AND t.doctype=d.doctype AND t.status='A';
SELECT 'consult',c.demographicNo,c.referalDate,c.appointmentDate,c.appointmentTime,c.specId,c.followUpDate,
       e.demographic_no,e.form_date,LOCATE(c.reason,e.form_data),s.specType,
       e.form_name,x.attach_date,c.reason,v.var_value,
       e.form_provider=c.providerNo AND x.provider_no=c.providerNo AND t.form_name=e.form_name
         AND LOCATE(BINARY CONCAT(d.first_name,' ',d.last_name),BINARY e.form_data)>0
         AND LOCATE(s.lName,e.form_data)>0 AND LOCATE(c.currentMeds,e.form_data)>0
         AND LOCATE(c.allergies,e.form_data)>0 AND LOCATE(c.referalDate,e.form_data)>0
         AND LOCATE(BINARY p.last_name,BINARY e.form_data)>0
         AND c.allergies=IF(al.DESCRIPTION='Penicillin',CONCAT(al.DESCRIPTION,' (',LOWER(al.reaction),')'),al.DESCRIPTION)
         AND c.currentMeds=CASE WHEN c.demographicNo=2 THEN 'Vitamin D 400 IU daily'
                                WHEN rx.drugid IS NULL THEN 'None' ELSE CONCAT(rx.customName,' daily') END
         AND c.status='4' AND ss.serviceId=c.serviceId
FROM consultationRequests c LEFT JOIN eform_data e ON e.fdid=c.fdid
LEFT JOIN professionalSpecialists s ON s.specId=c.specId
LEFT JOIN serviceSpecialists ss ON ss.specId=s.specId AND ss.serviceId=c.serviceId
LEFT JOIN provider p ON p.provider_no=c.providerNo
LEFT JOIN demographic d ON d.demographic_no=c.demographicNo
LEFT JOIN allergies al ON al.demographic_no=d.demographic_no AND al.archived=0
LEFT JOIN drugs rx ON rx.demographic_no=d.demographic_no AND rx.archived=0
LEFT JOIN eform t ON e.fid=t.fid AND t.status=1
LEFT JOIN eform_values v ON v.fdid=e.fdid AND v.demographic_no=e.demographic_no
  AND v.fid=e.fid AND v.var_name=IF(t.form_name='Rich Text Letter','Letter','reason')
LEFT JOIN consultdocs x ON x.requestId=c.requestId AND x.document_no=e.fdid
  AND x.doctype='E' AND x.deleted IS NULL;
SELECT 'enclosure',e.demographic_no,x.attach_date,d.docfilename,e.form_date,DATE(d.reviewdatetime),l.module_id
FROM EFormDocs x JOIN eform_data e ON e.fdid=x.fdid
JOIN document d ON d.document_no=x.document_no
JOIN ctl_document l ON l.document_no=d.document_no AND l.module='demographic'
WHERE x.doctype='D' AND x.deleted IS NULL;
SELECT 'lab',r.demographic_no,DATE(i.obr_date),i.discipline,m.dataField,x.message,DATE(p.timestamp)
FROM hl7TextMessage x LEFT JOIN hl7TextInfo i ON i.lab_no=x.lab_id
LEFT JOIN patientLabRouting r ON r.lab_no=x.lab_id AND r.lab_type='HL7'
LEFT JOIN providerLabRouting p ON p.lab_no=x.lab_id AND p.lab_type='HL7'
LEFT JOIN measurements m ON m.demographicNo=r.demographic_no AND m.type=i.discipline
AND DATE(m.dateObserved)=DATE(i.obr_date);
