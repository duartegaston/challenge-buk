-- Esquema base: los datos de empresa y empleado que en el monolito real ya existen
-- en otro modulo. La central los consume por el puerto RecipientResolver.

-- Tenant. time_zone define en que zona se corta el dia del cupo anti-spam:
-- cortar en UTC reiniciaria el cupo a las 21:00 en Chile, en mitad de la jornada.
CREATE TABLE company
(
    id         uuid         PRIMARY KEY,
    name       varchar(160) NOT NULL,
    time_zone  varchar(64)  NOT NULL DEFAULT 'UTC',
    created_at timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE employee
(
    id         uuid         PRIMARY KEY,
    company_id uuid         NOT NULL REFERENCES company (id),
    full_name  varchar(160) NOT NULL,
    -- Nullable a proposito: un empleado sin email es un caso real y la central
    -- tiene que registrar por que no pudo notificarlo, no explotar.
    email      varchar(320),
    birth_date date,
    active     boolean      NOT NULL DEFAULT true,
    created_at timestamptz  NOT NULL DEFAULT now()
);

-- El resolver de destinatarios siempre busca con la empresa en el alcance
CREATE INDEX ix_employee_company ON employee (company_id);

-- Datos de demo. En el monolito real esta tabla la puebla el modulo de personas;
-- aca los dejamos fijos para que la demo y los tests sean reproducibles.
INSERT INTO company (id, name, time_zone)
VALUES ('11111111-1111-1111-1111-111111111111', 'Buk Demo Chile', 'America/Santiago'),
       ('22222222-2222-2222-2222-222222222222', 'Buk Demo Mexico', 'America/Mexico_City');

INSERT INTO employee (id, company_id, full_name, email, birth_date)
VALUES ('aaaaaaaa-0000-0000-0000-000000000001', '11111111-1111-1111-1111-111111111111',
        'Camila Rojas', 'camila.rojas@example.com', '1992-12-02'),
       ('aaaaaaaa-0000-0000-0000-000000000002', '11111111-1111-1111-1111-111111111111',
        'Matias Fuentes', 'matias.fuentes@example.com', '1988-07-15'),
       -- Sin email: el caso borde que la central tiene que registrar como no notificable
       ('aaaaaaaa-0000-0000-0000-000000000003', '11111111-1111-1111-1111-111111111111',
        'Ignacio Soto', NULL, '1995-03-21'),
       ('bbbbbbbb-0000-0000-0000-000000000001', '22222222-2222-2222-2222-222222222222',
        'Lucia Herrera', 'lucia.herrera@example.com', '1990-12-02');
