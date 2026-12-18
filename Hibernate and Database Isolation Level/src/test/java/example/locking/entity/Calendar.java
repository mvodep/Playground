package example.locking.entity;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "PersonCalendar")
public class Calendar {
    @Id
    private Long id;

    @Column(nullable = false, length = 8)
    private String resolution;

    @Version
    private int version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "person_id", nullable = false)
    private Person person;

    @OneToMany(mappedBy = "calendar", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private List<Appointment> appointments = new ArrayList<>();

    @OneToMany(mappedBy = "calendar", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<CalendarInterval> intervals = new ArrayList<>();

    public Calendar() {
    }

    public Calendar(Long id, String resolution) {
        this.id = id;
        this.resolution = resolution;
    }

    public Long getId() {
        return id;
    }

    public String getResolution() {
        return resolution;
    }

    public int getVersion() {
        return version;
    }

    public List<Appointment> getAppointments() {
        return appointments;
    }

    public List<CalendarInterval> getIntervals() {
        return intervals;
    }

    public void setResolution(String resolution) {
        this.resolution = resolution;
    }

    public void addAppointment(Appointment appointment) {
        appointment.setCalendar(this);
        appointments.add(appointment);
    }

    public void addInterval(CalendarInterval interval) {
        interval.setCalendar(this);
        intervals.add(interval);
    }

    public void replaceIntervals(List<CalendarInterval> replacements) {
        intervals.clear();

        for (CalendarInterval replacement : replacements) {
            addInterval(replacement);
        }
    }

    void setPerson(Person person) {
        this.person = person;
    }
}
