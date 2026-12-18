package example.locking;

import java.util.List;

record CalendarSnapshot(
        long personId,
        long calendarId,
        String resolution,
        int version,
        long appointmentId,
        String appointmentResolution,
        List<IntervalRow> intervals) {

    CalendarSnapshot {
        intervals = List.copyOf(intervals);
    }

    void validateResolution() {
        if (!resolution.equals(appointmentResolution) || intervals.stream().anyMatch(interval -> !resolution.equals(interval.resolution()))) {
            throw new IllegalStateException("Calendar " + resolution + " conflicts with appointment "
                    + appointmentResolution + " and intervals " + intervals);
        }
    }
}
