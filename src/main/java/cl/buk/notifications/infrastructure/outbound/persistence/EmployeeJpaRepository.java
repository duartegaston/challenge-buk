package cl.buk.notifications.infrastructure.outbound.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

interface EmployeeJpaRepository extends JpaRepository<EmployeeEntity, UUID> {
}
