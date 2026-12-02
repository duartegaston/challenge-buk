package cl.buk.notifications.infrastructure.outbound.persistence;

import cl.buk.notifications.domain.catalog.Recipient;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.port.RecipientResolver;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneId;
import java.util.Optional;

@Repository
class JpaRecipientResolver implements RecipientResolver {

    private final EmployeeJpaRepository employees;

    JpaRecipientResolver(EmployeeJpaRepository employees) {
        this.employees = employees;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Recipient> find(RecipientId id) {
        return employees.findById(id.value()).map(this::toRecipient);
    }

    private Recipient toRecipient(EmployeeEntity employee) {
        CompanyEntity company = employee.getCompany();
        return new Recipient(
                RecipientId.of(employee.getId()),
                company.getId(),
                employee.getFullName(),
                employee.getEmail(),
                ZoneId.of(company.getTimeZone()));
    }
}
