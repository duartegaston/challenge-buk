package cl.buk.notifications.infrastructure.outbound.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "employee")
class EmployeeEntity {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private CompanyEntity company;

    @Column(name = "full_name", nullable = false, length = 160)
    private String fullName;

    @Column(length = 320)
    private String email;

    protected EmployeeEntity() {
    }

    UUID getId() {
        return id;
    }

    CompanyEntity getCompany() {
        return company;
    }

    String getFullName() {
        return fullName;
    }

    String getEmail() {
        return email;
    }
}
