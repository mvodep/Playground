package example.locking.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "CalendarInterval")
public class CalendarInterval {
    @Id
    private Long id;

    @Column(name = "start_offset_minutes", nullable = false)
    private int startOffsetMinutes;

    @Column(name = "end_offset_minutes", nullable = false)
    private int endOffsetMinutes;

    @Column(nullable = false, length = 8)
    private String resolution;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "calendar_id", nullable = false)
    private Calendar calendar;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "appointment_id", nullable = false)
    private Appointment appointment;

    public CalendarInterval() {
    }

    public CalendarInterval(Long id, int startOffsetMinutes, int endOffsetMinutes,
            String resolution, Appointment appointment) {
        this.id = id;
        this.startOffsetMinutes = startOffsetMinutes;
        this.endOffsetMinutes = endOffsetMinutes;
        this.resolution = resolution;
        this.appointment = appointment;
    }

    public Long getId() {
        return id;
    }

    public int getStartOffsetMinutes() {
        return startOffsetMinutes;
    }

    public int getEndOffsetMinutes() {
        return endOffsetMinutes;
    }

    public String getResolution() {
        return resolution;
    }

    public Long getAppointmentId() {
        return appointment.getId();
    }

    void setCalendar(Calendar calendar) {
        this.calendar = calendar;
    }
}
