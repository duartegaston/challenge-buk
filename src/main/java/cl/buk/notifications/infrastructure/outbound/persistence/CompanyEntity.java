package cl.buk.notifications.infrastructure.outbound.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "company")
class CompanyEntity {

    @Id
    private UUID id;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(name = "time_zone", nullable = false, length = 64)
    private String timeZone;

    protected CompanyEntity() {
    }

    UUID getId() {
        return id;
    }

    String getTimeZone() {
        return timeZone;
    }
}
