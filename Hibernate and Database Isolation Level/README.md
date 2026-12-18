# PT60M to PT15M split: a mixed committed read

This independent example mirrors the timing problem in `controlling/docs/locking.md` without using
its domain names. A `Person` owns a `Calendar` with resolution and optimistic version; the calendar
has two lazy Hibernate bags: `Appointment` and `CalendarInterval`. An interval belongs to the
appointment and covers a range of minute offsets **relative to its start**, not a wall-clock time.

The separate SQL table `CalendarInterval` makes the split visible: initially it contains one row
covering offsets 0-60 at `PT60M`. The writer updates the calendar and appointment to `PT15M`, removes
the old interval, inserts four 15-minute intervals covering the same hour, and commits everything in
one transaction. The test queries the physical table before and after the commit and asserts its exact
rows (including that the old row was removed).

## Run

Requires Java 21+, Docker Desktop, and Maven (or the controlling repository's Maven wrapper).

```powershell
$env:DOCKER_HOST = 'npipe:////./pipe/docker_engine'
& C:\Source\APG\controlling\mvnw.cmd -f C:\Source\APG\lock\pom.xml test
```

Testcontainers starts SQL Server 2019 and enables `READ_COMMITTED_SNAPSHOT`. Hibernate's SQL output
shows separate `SELECT`s for the calendar, appointment, and intervals. The `threadId` changes per run;
the thread names indicate who does the reading and writing.

## Conflicting transactions

Both workers use separate `READ COMMITTED` transactions. The test thread controls their order with
latches; the reader's transaction remains open while the writer commits.

| Phase | Reader transaction (`stale-read-reader`) | Writer transaction (`stale-read-writer`) | Committed database state |
|---|---|---|---|
| Seed | Not started. | Not started. | Calendar `PT60M`, appointment `PT60M`, interval `21` covering `0-60` at `PT60M`. |
| Load old data | `SELECT` calendar and appointment: both `PT60M`, calendar version `0`. Pauses before loading intervals. | Not started. | Still `PT60M`; one interval row. |
| Split (uncommitted) | Still paused, holding the old calendar and appointment in its Hibernate session. | Updates calendar and appointment to `PT15M`; replaces interval `21` with intervals `22-25`, each 15 minutes. | Still `PT60M`; the writer's changes are not yet visible. |
| Writer commits | Still paused in the same transaction. | Commits the calendar, appointment, and interval changes together; calendar version becomes `1`. | Entirely `PT15M`; four interval rows `0-15`, `15-30`, `30-45`, `45-60`. |
| Reader resumes | Loads the intervals in a new SQL statement: four `PT15M` rows. Its previously loaded calendar and appointment remain `PT60M`, version `0`. | Finished. | Entirely `PT15M`; no mixed state was ever committed. |
| Validate | The test checks the assembled read and gets a resolution mismatch (`PT60M` vs `PT15M`). No optimistic write check runs. | Finished. | A fresh read sees only `PT15M` and passes validation. |

## Expected output

```text
[DB BEFORE] CalendarInterval table: 1 row(s)
  id=21 calendar_id=10 appointment_id=11 offsets=0-60 resolution=PT60M
[READER PAUSED] threadName=stale-read-reader calendar={id=10,resolution=PT60M,version=0} appointment={id=11,resolution=PT60M} intervals=<not loaded>
[WRITER AFTER COMMIT] threadName=stale-read-writer payload=CalendarSnapshot[...resolution=PT15M, version=1, ... appointmentResolution=PT15M, intervals=[...PT15M...]]
[DB AFTER] CalendarInterval table: 4 row(s)
  id=22 calendar_id=10 appointment_id=11 offsets=0-15 resolution=PT15M
  id=23 calendar_id=10 appointment_id=11 offsets=15-30 resolution=PT15M
  id=24 calendar_id=10 appointment_id=11 offsets=30-45 resolution=PT15M
  id=25 calendar_id=10 appointment_id=11 offsets=45-60 resolution=PT15M
[READER RESULT] threadName=stale-read-reader payload=CalendarSnapshot[...resolution=PT60M, version=0, ... appointmentResolution=PT60M, intervals=[...PT15M...]]
[READER VALIDATION] Calendar PT60M conflicts with appointment PT60M and intervals [...PT15M...]
```

The reader starts a `READ COMMITTED` transaction and loads the calendar and appointment first. It
waits while the writer commits. Only then does it fetch the still-unloaded interval bag. With RCSI,
the later statement sees all four *committed* `PT15M` rows, while Hibernate still holds the old
`PT60M` calendar and appointment. The reader's assembled snapshot never existed in the database and
fails resolution validation; a fresh read of the committed state passes. No dirty read occurs and the
read-only reader never performs an optimistic-lock version check. This demo reproduces the documented
mechanism, not proof that this precise interleaving occurred in production.
