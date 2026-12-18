package example.locking.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "Appointment")
public class Appointment {
    @Id
    private Long id;

    @Column(nullable = false, length = 8)
    private String resolution;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "calendar_id", nullable = false)
    private Calendar calendar;

    public Appointment() {
    }

    public Appointment(Long id, String resolution) {
        this.id = id;
        this.resolution = resolution;
    }

    public Long getId() {
        return id;
    }

    public String getResolution() {
        return resolution;
    }

    public void setResolution(String resolution) {
        this.resolution = resolution;
    }

    void setCalendar(Calendar calendar) {
        this.calendar = calendar;
    }
}
