package example.locking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class StaleReadTest {
    private static TestDatabase database;
    private static PersonTransactions personTransactions;

    @BeforeAll
    static void startDatabase() throws SQLException {
        database = new TestDatabase();
        personTransactions = new PersonTransactions(database.sessionFactory());
    }

    @AfterAll
    static void closeDatabase() {
        if (database != null) {
            database.close();
        }
    }

    @Test
    void hourly_calendar_when_writer_splits_intervals_then_reader_sees_inconsistent_resolution()
            throws Exception {
        // given
        personTransactions.seedHourlyAppointment();
        List<IntervalRow> beforeRows = personTransactions.intervalRowsInDatabase();
        printIntervalTable("BEFORE", beforeRows);
        CountDownLatch readerLoadedOldState = new CountDownLatch(1);
        CountDownLatch writerCommitted = new CountDownLatch(1);
        AtomicInteger threadNumber = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(2, task -> {
            int roleNumber = threadNumber.incrementAndGet();
            String role = roleNumber == 1 ? "reader" : "writer";

            return new Thread(task, "stale-read-" + role);
        });

        try {
            Future<CalendarSnapshot> reader = executor.submit(() -> personTransactions.readAcrossWriterCommit(
                    readerLoadedOldState, writerCommitted));
            assertThat(readerLoadedOldState.await(30, TimeUnit.SECONDS)).isTrue();

            // when
            Future<CalendarSnapshot> writer = executor.submit(personTransactions::splitAppointmentAndCommit);
            CalendarSnapshot writerSnapshot;
            List<IntervalRow> afterRows;

            try {
                writerSnapshot = writer.get(30, TimeUnit.SECONDS);
                afterRows = personTransactions.intervalRowsInDatabase();
                printIntervalTable("AFTER", afterRows);
            } finally {
                writerCommitted.countDown();
            }

            CalendarSnapshot readerSnapshot = reader.get(30, TimeUnit.SECONDS);

            // then
            assertThat(beforeRows).containsExactly(new IntervalRow(21L, 10L, 11L, 0, 60, "PT60M"));
            assertThat(afterRows).containsExactly(
                    new IntervalRow(22L, 10L, 11L, 0, 15, "PT15M"),
                    new IntervalRow(23L, 10L, 11L, 15, 30, "PT15M"),
                    new IntervalRow(24L, 10L, 11L, 30, 45, "PT15M"),
                    new IntervalRow(25L, 10L, 11L, 45, 60, "PT15M"));
            assertThat(writerSnapshot.personId()).isEqualTo(1);
            assertThat(writerSnapshot.calendarId()).isEqualTo(10);
            assertThat(writerSnapshot.resolution()).isEqualTo("PT15M");
            assertThat(writerSnapshot.version()).isEqualTo(1);
            assertThat(writerSnapshot.appointmentId()).isEqualTo(11);
            assertThat(writerSnapshot.appointmentResolution()).isEqualTo("PT15M");
            assertThat(writerSnapshot.intervals()).containsExactlyElementsOf(afterRows);
            assertThatCode(writerSnapshot::validateResolution).doesNotThrowAnyException();
            assertThat(readerSnapshot.personId()).isEqualTo(1);
            assertThat(readerSnapshot.calendarId()).isEqualTo(10);
            assertThat(readerSnapshot.resolution()).isEqualTo("PT60M");
            assertThat(readerSnapshot.version()).isZero();
            assertThat(readerSnapshot.appointmentId()).isEqualTo(11);
            assertThat(readerSnapshot.appointmentResolution()).isEqualTo("PT60M");
            assertThat(readerSnapshot.intervals()).containsExactlyElementsOf(afterRows);
            Throwable validationFailure = catchThrowable(readerSnapshot::validateResolution);
            assertThat(validationFailure).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("PT60M").hasMessageContaining("PT15M");
            System.out.println("[READER VALIDATION] " + validationFailure.getMessage());
        } finally {
            executor.shutdownNow();
        }
    }

    private static void printIntervalTable(String phase, List<IntervalRow> rows) {
        System.out.printf("[DB %s] CalendarInterval table: %d row(s)%n", phase, rows.size());

        for (IntervalRow row : rows) {
            System.out.printf("  id=%d calendar_id=%d appointment_id=%d offsets=%d-%d resolution=%s%n",
                    row.id(), row.calendarId(), row.appointmentId(), row.startOffsetMinutes(),
                    row.endOffsetMinutes(), row.resolution());
        }
    }
}
