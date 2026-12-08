CREATE TABLE roles (
    id SERIAL CONSTRAINT roles_pkey PRIMARY KEY,
    name VARCHAR(255) NOT NULL CONSTRAINT roles_name_key UNIQUE
);

INSERT INTO roles (id, name) VALUES
    (1, 'ROLE_ADMIN'),
    (2, 'DOCTOR'),
    (3, 'RECEPTIONIST');
SELECT setval(pg_get_serial_sequence('roles', 'id'), 3);

CREATE TABLE users (
    id BIGSERIAL CONSTRAINT users_pkey PRIMARY KEY,
    role_id INTEGER NOT NULL,
    email VARCHAR(255) NOT NULL CONSTRAINT users_email_key UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(255) NOT NULL,
    specialization VARCHAR(100),
    created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_users_role FOREIGN KEY (role_id) REFERENCES roles(id) ON DELETE RESTRICT
);

CREATE TABLE patients (
    id BIGSERIAL CONSTRAINT patients_pkey PRIMARY KEY,
    national_id VARCHAR(50) NOT NULL CONSTRAINT patients_national_id_key UNIQUE,
    full_name VARCHAR(255) NOT NULL,
    date_of_birth DATE NOT NULL,
    phone_number VARCHAR(255) NOT NULL,
    allergies TEXT,
    created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_patient_dob CHECK (date_of_birth < CURRENT_DATE)
);

CREATE TABLE doctor_schedules (
    id BIGSERIAL CONSTRAINT doctor_schedules_pkey PRIMARY KEY,
    doctor_id BIGINT NOT NULL,
    day_of_week VARCHAR(15) NOT NULL,
    start_time TIME WITHOUT TIME ZONE NOT NULL,
    end_time TIME WITHOUT TIME ZONE NOT NULL,
    CONSTRAINT fk_schedules_doctor FOREIGN KEY (doctor_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT chk_day_of_week CHECK (day_of_week IN
        ('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY')),
    CONSTRAINT chk_shift_time CHECK (end_time > start_time)
);

CREATE TABLE appointments (
    id BIGSERIAL CONSTRAINT appointments_pkey PRIMARY KEY,
    patient_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    appointment_time TIMESTAMPTZ NOT NULL,
    duration_minutes INTEGER NOT NULL DEFAULT 30,
    status VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED',
    created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_appointments_patient FOREIGN KEY (patient_id) REFERENCES patients(id) ON DELETE RESTRICT,
    CONSTRAINT fk_appointments_doctor FOREIGN KEY (doctor_id) REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_positive_duration CHECK (duration_minutes > 0),
    CONSTRAINT chk_appointment_status CHECK (status IN ('SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'))
);

CREATE TABLE medical_notes (
    id BIGSERIAL CONSTRAINT medical_notes_pkey PRIMARY KEY,
    appointment_id BIGINT NOT NULL CONSTRAINT medical_notes_appointment_id_key UNIQUE,
    diagnosis TEXT NOT NULL,
    prescription TEXT,
    created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_notes_appointment FOREIGN KEY (appointment_id) REFERENCES appointments(id) ON DELETE CASCADE
);

CREATE INDEX idx_doctor_schedules_doctor_day ON doctor_schedules (doctor_id, day_of_week);
CREATE INDEX idx_appointments_doctor_time ON appointments (doctor_id, appointment_time, status);
CREATE INDEX idx_appointments_patient ON appointments (patient_id);
