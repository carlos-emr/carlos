# Stored times of day

CARLOS stores a time of day, such as the start of a visit or the time of a specialist appointment, in
a `TIME` column without a date and without a time zone. It must be the time that the clock in the
clinic shows.

## Records saved with an earlier build

Earlier builds stored some of these times one hour early. The date and all other content are right.
An update of CARLOS does not change records that are already stored, because CARLOS cannot tell a wrong
time from a time that staff corrected later. Check the records below by hand.

| Record | What was stored |
|---|---|
| Specialist appointment on a consultation request, typed in CARLOS or received by eReferral | One hour early at the first save, and one more hour early at every later update of the request, even if nobody changed the time |
| Visit added or changed by another program (REST, SOAP, PHS/STAR hospital messages) | One hour early. The answer to a REST or SOAP request gave the right time, so the other program could not notice. A SOAP program that reads a visit and sends its time back with a change took off one more hour each time |
| Saved time of an eForm or an internal message | One hour early. Between midnight and 1:00 the time became 23:00 to 23:59 of the same date |

Visits that staff booked or moved on the schedule in CARLOS are not affected.

Whether a time is affected depends on the date to which it belongs: the date of the appointment or
visit, and for eForms and messages the date on which they were saved.

- **Ontario, Quebec and the Atlantic provinces:** dates in daylight saving time.
- **British Columbia, Alberta and Manitoba:** dates in daylight saving time. From 8 March 2026 all
  dates can be affected, winter included: the time zone data in current Java versions (2026f) no
  longer has a change back to standard time for these provinces.
- **Saskatchewan:** not affected.

## Queries that list the records to check

The queries only read. Run them in `sudo mariadb carlos`, or with the name of your database. Set
`@since` to the day on which the clinic started to use CARLOS: records that were imported and never
saved again are right.

```sql
SET @since = '2026-01-01';
```

Specialist appointments. Compare each one with the confirmation from the specialist, not with the
letter that CARLOS printed, and correct the time on the consultation request:

```sql
SELECT requestId, demographicNo, appointmentDate, appointmentTime, lastUpdateDate
FROM consultationRequests
WHERE appointmentTime IS NOT NULL
  AND lastUpdateDate >= @since
  AND appointmentDate >= DATE_ADD(CONCAT(YEAR(appointmentDate), '-03-08'),
        INTERVAL 6 - WEEKDAY(CONCAT(YEAR(appointmentDate), '-03-08')) DAY)
  AND appointmentDate < DATE_ADD(CONCAT(YEAR(appointmentDate), '-11-01'),
        INTERVAL 6 - WEEKDAY(CONCAT(YEAR(appointmentDate), '-11-01')) DAY)
ORDER BY appointmentDate, appointmentTime;
```

Visits that another program added through REST or SOAP. Compare them with the booking in that program.
The column `account` is the provider number under which the visit was added. A visit that staff added
can be in the list too, and its time is right:

```sql
SELECT DISTINCT a.appointment_no, a.provider_no, a.demographic_no, a.appointment_date,
       a.start_time, a.end_time, l.provider_no AS account, l.dateTime AS added
FROM log l
JOIN appointment a
  ON a.appointment_no = CAST(REGEXP_SUBSTR(l.data, '[0-9]+') AS UNSIGNED)
WHERE l.action IN ('AppointmentManager.saveAppointment', 'AppointmentManager.addAppointment')
  AND l.dateTime >= @since
  AND a.appointment_date >= DATE_ADD(CONCAT(YEAR(a.appointment_date), '-03-08'),
        INTERVAL 6 - WEEKDAY(CONCAT(YEAR(a.appointment_date), '-03-08')) DAY)
  AND a.appointment_date < DATE_ADD(CONCAT(YEAR(a.appointment_date), '-11-01'),
        INTERVAL 6 - WEEKDAY(CONCAT(YEAR(a.appointment_date), '-11-01')) DAY)
ORDER BY a.appointment_date, a.start_time;
```

Visits that were changed after they were booked. The log has the same entry for a change by staff and for
a change by another program, so this query lists both. Check only the rows whose `account` is a provider
number that the other program uses. If that number is known, add `AND l.provider_no = '...'` to the
conditions:

```sql
SELECT a.appointment_no, a.provider_no, a.demographic_no, a.appointment_date,
       a.start_time, a.end_time, l.provider_no AS account, COUNT(*) AS changes,
       MAX(l.dateTime) AS last_change
FROM log l
JOIN appointment a
  ON a.appointment_no = CAST(REGEXP_SUBSTR(l.data, '[0-9]+') AS UNSIGNED)
WHERE l.action = 'AppointmentManager.updateAppointment'
  AND l.dateTime >= @since
  AND a.appointment_date >= DATE_ADD(CONCAT(YEAR(a.appointment_date), '-03-08'),
        INTERVAL 6 - WEEKDAY(CONCAT(YEAR(a.appointment_date), '-03-08')) DAY)
  AND a.appointment_date < DATE_ADD(CONCAT(YEAR(a.appointment_date), '-11-01'),
        INTERVAL 6 - WEEKDAY(CONCAT(YEAR(a.appointment_date), '-11-01')) DAY)
GROUP BY a.appointment_no, a.provider_no, a.demographic_no, a.appointment_date,
         a.start_time, a.end_time, l.provider_no
ORDER BY a.appointment_date, a.start_time;
```

The two conditions on the date of each query select the dates from the second Sunday of March up to the
first Sunday of November. In British Columbia, Alberta and Manitoba, run each query a second time with
the one condition `a.appointment_date >= '2026-03-08'` (`appointmentDate` in the first query) in their
place.

The log has no such entry for visits from PHS/STAR hospital messages. A clinic that receives them
should compare its coming visits with the hospital's list. The time in an eForm or an internal message
only tells when it was saved, so there is normally nothing to correct.

## For developers

- Give every value of a `@Temporal(TemporalType.TIME)` field to `TimeOfDay.of(Date)` in the setter and
  in a field initialiser. Do the same with every query parameter that is compared with such a field.
- Without it Hibernate takes the clock time from the milliseconds with the zone's offset of
  1 January 1970, not with the offset of the value's own date.
- After a call of the setter, the getter returns a `java.sql.Time` on 1 January 1970, as it does for a
  record that was read from the database. Take the date from the date field next to it.
- `WallClockTimeIntegrationTest` finds every such field by itself, so a new one is tested without a
  change to the test.
