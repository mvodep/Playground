package example.locking;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import example.locking.entity.Appointment;
import example.locking.entity.Calendar;
import example.locking.entity.CalendarInterval;
import example.locking.entity.Person;
import org.hibernate.Hibernate;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;

final class PersonTransactions {
    private static final String HOURLY = "PT60M";
    private static final String QUARTER_HOURLY = "PT15M";
    private static final long PERSON_ID = 1L;
    private static final long CALENDAR_ID = 10L;
    private static final long APPOINTMENT_ID = 11L;

    private final SessionFactory sessionFactory;

    PersonTransactions(SessionFactory sessionFactory) {
        this.sessionFactory = sessionFactory;
    }

    void seedHourlyAppointment() {
        try (Session session = sessionFactory.openSession()) {
            Transaction transaction = session.beginTransaction();
            Person person = new Person(PERSON_ID);
            Calendar calendar = new Calendar(CALENDAR_ID, HOURLY);
            Appointment appointment = new Appointment(APPOINTMENT_ID, HOURLY);
            calendar.addAppointment(appointment);
            calendar.addInterval(new CalendarInterval(21L, 0, 60, HOURLY, appointment));
            person.addCalendar(calendar);
            session.persist(person);
            transaction.commit();
        }
    }

    CalendarSnapshot readAcrossWriterCommit(
            CountDownLatch readerLoadedOldState, CountDownLatch writerCommitted) {
        try (Session session = sessionFactory.openSession()) {
            Transaction transaction = session.beginTransaction();
            Person person = session.get(Person.class, PERSON_ID);
            Calendar calendar = person.getCalendars().getFirst();
            Appointment appointment = calendar.getAppointments().getFirst();
            Thread thread = Thread.currentThread();
            System.out.printf(
                    "[READER PAUSED] threadId=%d threadName=%s person=%d calendar={id=%d,resolution=%s,version=%d}"
                            + " appointment={id=%d,resolution=%s} intervals=<not loaded>%n",
                    thread.threadId(), thread.getName(), person.getId(), calendar.getId(),
                    calendar.getResolution(), calendar.getVersion(), appointment.getId(),
                    appointment.getResolution());
            readerLoadedOldState.countDown();
            await(writerCommitted);
            CalendarSnapshot snapshot = snapshot(person.getId(), calendar);
            transaction.commit();
            logSnapshot("READER RESULT", snapshot);

            return snapshot;
        }
    }

    CalendarSnapshot splitAppointmentAndCommit() {
        try (Session session = sessionFactory.openSession()) {
            Transaction transaction = session.beginTransaction();
            Person person = session.get(Person.class, PERSON_ID);
            Calendar calendar = person.getCalendars().getFirst();
            Appointment appointment = calendar.getAppointments().getFirst();
            Hibernate.initialize(calendar.getIntervals());
            calendar.setResolution(QUARTER_HOURLY);
            appointment.setResolution(QUARTER_HOURLY);
            calendar.replaceIntervals(List.of(
                    new CalendarInterval(22L, 0, 15, QUARTER_HOURLY, appointment),
                    new CalendarInterval(23L, 15, 30, QUARTER_HOURLY, appointment),
                    new CalendarInterval(24L, 30, 45, QUARTER_HOURLY, appointment),
                    new CalendarInterval(25L, 45, 60, QUARTER_HOURLY, appointment)));
            logSnapshot("WRITER BEFORE COMMIT", snapshot(person.getId(), calendar));
            transaction.commit();
        }

        CalendarSnapshot committed = readFreshState();
        logSnapshot("WRITER AFTER COMMIT", committed);

        return committed;
    }

    CalendarSnapshot readFreshState() {
        try (Session session = sessionFactory.openSession()) {
            Transaction transaction = session.beginTransaction();
            Person person = session.get(Person.class, PERSON_ID);
            CalendarSnapshot result = snapshot(person.getId(), person.getCalendars().getFirst());
            transaction.commit();

            return result;
        }
    }

    List<IntervalRow> intervalRowsInDatabase() {
        try (Session session = sessionFactory.openSession()) {
            return session.doReturningWork(connection -> {
                String sql = "SELECT id, calendar_id, appointment_id, start_offset_minutes, "
                        + "end_offset_minutes, resolution FROM CalendarInterval "
                        + "WHERE calendar_id = ? ORDER BY start_offset_minutes";
                List<IntervalRow> rows = new ArrayList<>();

                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setLong(1, CALENDAR_ID);

                    try (ResultSet result = statement.executeQuery()) {
                        while (result.next()) {
                            rows.add(new IntervalRow(result.getLong(1), result.getLong(2),
                                    result.getLong(3), result.getInt(4), result.getInt(5),
                                    result.getString(6)));
                        }
                    }
                }

                return List.copyOf(rows);
            });
        }
    }

    private static CalendarSnapshot snapshot(long personId, Calendar calendar) {
        Appointment appointment = calendar.getAppointments().getFirst();
        List<IntervalRow> intervals = new ArrayList<>();

        for (CalendarInterval interval : calendar.getIntervals()) {
            intervals.add(new IntervalRow(interval.getId(), calendar.getId(),
                    interval.getAppointmentId(), interval.getStartOffsetMinutes(),
                    interval.getEndOffsetMinutes(), interval.getResolution()));
        }

        intervals.sort(Comparator.comparingInt(IntervalRow::startOffsetMinutes));

        return new CalendarSnapshot(personId, calendar.getId(), calendar.getResolution(),
                calendar.getVersion(), appointment.getId(), appointment.getResolution(), intervals);
    }

    private static void logSnapshot(String stage, CalendarSnapshot snapshot) {
        Thread thread = Thread.currentThread();
        System.out.printf("[%s] threadId=%d threadName=%s payload=%s%n",
                stage, thread.threadId(), thread.getName(), snapshot);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Writer did not commit in time");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for writer", exception);
        }
    }
}
