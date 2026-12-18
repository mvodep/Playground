package example.locking;

record IntervalRow(
        long id,
        long calendarId,
        long appointmentId,
        int startOffsetMinutes,
        int endOffsetMinutes,
        String resolution) {
}
