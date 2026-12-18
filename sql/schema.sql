-- ============================================================================
-- Smart Parking Lot Management System - Database Schema (MySQL 8, InnoDB)
-- ============================================================================

CREATE DATABASE IF NOT EXISTS smart_parking
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE smart_parking;

-- Drop in reverse dependency order for clean re-initialization
DROP TABLE IF EXISTS audit_log;
DROP TABLE IF EXISTS payment;
DROP TABLE IF EXISTS parking_record;
DROP TABLE IF EXISTS parking_slot;
DROP TABLE IF EXISTS vehicle;

-- 1. Registered Vehicles
CREATE TABLE vehicle (
    vehicle_id          INT AUTO_INCREMENT PRIMARY KEY,
    registration_number VARCHAR(20) NOT NULL,
    vehicle_type        ENUM('BIKE', 'CAR', 'SUV') NOT NULL,
    owner_name          VARCHAR(100) NULL,
    created_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT uq_vehicle_reg UNIQUE (registration_number),
    CONSTRAINT chk_vehicle_reg_upper CHECK (registration_number = UPPER(registration_number))
) ENGINE=InnoDB;

CREATE INDEX idx_vehicle_type ON vehicle (vehicle_type);

-- 2. Parking Slots (3 floors x 20 slots = 60 slots)
CREATE TABLE parking_slot (
    slot_id    INT AUTO_INCREMENT PRIMARY KEY,
    floor_no   INT NOT NULL,
    slot_no    INT NOT NULL,
    slot_type  ENUM('SMALL', 'MEDIUM', 'LARGE') NOT NULL,
    status     ENUM('AVAILABLE', 'OCCUPIED', 'MAINTENANCE') NOT NULL DEFAULT 'AVAILABLE',
    version    INT NOT NULL DEFAULT 0,
    CONSTRAINT uq_floor_slot UNIQUE (floor_no, slot_no),
    CONSTRAINT chk_floor_range CHECK (floor_no BETWEEN 1 AND 3),
    CONSTRAINT chk_slot_range CHECK (slot_no BETWEEN 1 AND 20),
    CONSTRAINT chk_version_non_neg CHECK (version >= 0)
) ENGINE=InnoDB;

-- Composite index optimized for FOR UPDATE SKIP LOCKED slot allocation
CREATE INDEX idx_slot_alloc ON parking_slot (status, slot_type, floor_no, slot_no);

-- 3. Parking Records (entry/exit lifecycle)
-- Generated columns active_vehicle_id and active_slot_id are NULL once exited,
-- allowing unlimited historical records while strictly enforcing at DB level:
--   (a) a vehicle can have AT MOST ONE active parking session
--   (b) a slot can hold AT MOST ONE active vehicle
CREATE TABLE parking_record (
    record_id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    ticket_code       VARCHAR(36) NOT NULL,
    vehicle_id        INT NOT NULL,
    slot_id           INT NOT NULL,
    entry_time        DATETIME(3) NOT NULL,
    exit_time         DATETIME(3) NULL,
    billed_hours      INT NULL,
    fee_amount        DECIMAL(10, 2) NULL,
    is_active         BOOLEAN NOT NULL DEFAULT TRUE,
    active_vehicle_id INT GENERATED ALWAYS AS (CASE WHEN is_active = TRUE THEN vehicle_id ELSE NULL END) STORED,
    active_slot_id    INT GENERATED ALWAYS AS (CASE WHEN is_active = TRUE THEN slot_id ELSE NULL END) STORED,
    CONSTRAINT uq_record_ticket UNIQUE (ticket_code),
    CONSTRAINT uq_active_vehicle UNIQUE (active_vehicle_id),
    CONSTRAINT uq_active_slot UNIQUE (active_slot_id),
    CONSTRAINT fk_record_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicle (vehicle_id) ON DELETE RESTRICT,
    CONSTRAINT fk_record_slot FOREIGN KEY (slot_id) REFERENCES parking_slot (slot_id) ON DELETE RESTRICT,
    CONSTRAINT chk_billed_hours CHECK (billed_hours IS NULL OR billed_hours >= 1),
    CONSTRAINT chk_fee_amount CHECK (fee_amount IS NULL OR fee_amount >= 0),
    CONSTRAINT chk_exit_after_entry CHECK (exit_time IS NULL OR exit_time >= entry_time)
) ENGINE=InnoDB;

CREATE INDEX idx_record_active ON parking_record (is_active, entry_time);
CREATE INDEX idx_record_vehicle_entry ON parking_record (vehicle_id, entry_time);
CREATE INDEX idx_record_exit_time ON parking_record (exit_time);

-- 4. Payments (1-to-1 with completed parking_record)
CREATE TABLE payment (
    payment_id      BIGINT AUTO_INCREMENT PRIMARY KEY,
    record_id       BIGINT NOT NULL,
    amount          DECIMAL(10, 2) NOT NULL,
    payment_mode    ENUM('CASH', 'UPI', 'CARD') NOT NULL,
    payment_status  ENUM('PENDING', 'SUCCESS', 'FAILED') NOT NULL,
    transaction_ref VARCHAR(64) NOT NULL,
    paid_at         DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT uq_payment_record UNIQUE (record_id),
    CONSTRAINT uq_payment_tx_ref UNIQUE (transaction_ref),
    CONSTRAINT fk_payment_record FOREIGN KEY (record_id) REFERENCES parking_record (record_id) ON DELETE RESTRICT,
    CONSTRAINT chk_payment_amount CHECK (amount >= 0)
) ENGINE=InnoDB;

CREATE INDEX idx_payment_status_paid_at ON payment (payment_status, paid_at);
CREATE INDEX idx_payment_mode ON payment (payment_mode);

-- 5. Audit Log (traceability for entry, exit, failures, admin actions)
CREATE TABLE audit_log (
    log_id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_type          VARCHAR(40) NOT NULL,
    registration_number VARCHAR(20) NULL,
    slot_label          VARCHAR(20) NULL,
    details             VARCHAR(255) NULL,
    created_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB;

CREATE INDEX idx_audit_reg ON audit_log (registration_number);
CREATE INDEX idx_audit_created_at ON audit_log (created_at);
