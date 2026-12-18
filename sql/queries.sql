-- ============================================================================
-- Smart Parking Lot Management System - SQL Challenges & Analytics Queries
-- ============================================================================

USE smart_parking;

-- 1. Currently parked vehicles
SELECT
    pr.ticket_code,
    v.registration_number,
    v.vehicle_type,
    ps.floor_no,
    ps.slot_no,
    ps.slot_type,
    pr.entry_time,
    TIMESTAMPDIFF(MINUTE, pr.entry_time, NOW()) AS minutes_parked
FROM parking_record pr
JOIN vehicle v ON pr.vehicle_id = v.vehicle_id
JOIN parking_slot ps ON pr.slot_id = ps.slot_id
WHERE pr.is_active = TRUE
ORDER BY pr.entry_time ASC;

-- 2. Vehicle type with highest revenue
SELECT
    v.vehicle_type,
    COALESCE(SUM(p.amount), 0.00) AS total_revenue,
    COUNT(p.payment_id) AS completed_trips
FROM vehicle v
JOIN parking_record pr ON v.vehicle_id = pr.vehicle_id
JOIN payment p ON pr.record_id = p.record_id
WHERE p.payment_status = 'SUCCESS'
GROUP BY v.vehicle_type
ORDER BY total_revenue DESC
LIMIT 1;

-- 3. Total daily revenue (today and per-day breakdown)
SELECT
    DATE(p.paid_at) AS revenue_date,
    COALESCE(SUM(p.amount), 0.00) AS daily_revenue,
    COUNT(p.payment_id) AS payment_count
FROM payment p
WHERE p.payment_status = 'SUCCESS'
GROUP BY DATE(p.paid_at)
ORDER BY revenue_date DESC;

-- 4. Most frequently parked vehicle
SELECT
    v.registration_number,
    v.vehicle_type,
    COUNT(pr.record_id) AS total_visits
FROM vehicle v
JOIN parking_record pr ON v.vehicle_id = pr.vehicle_id
GROUP BY v.vehicle_id, v.registration_number, v.vehicle_type
ORDER BY total_visits DESC, v.registration_number ASC
LIMIT 1;

-- 5. Slots never used
SELECT
    ps.slot_id,
    ps.floor_no,
    ps.slot_no,
    ps.slot_type,
    ps.status
FROM parking_slot ps
LEFT JOIN parking_record pr ON ps.slot_id = pr.slot_id
WHERE pr.record_id IS NULL
ORDER BY ps.floor_no ASC, ps.slot_no ASC;

-- 6. Average parking duration (in minutes, for completed exits)
SELECT
    ROUND(AVG(TIMESTAMPDIFF(SECOND, pr.entry_time, pr.exit_time) / 60.0), 2) AS avg_duration_minutes,
    COUNT(*) AS completed_sessions
FROM parking_record pr
WHERE pr.is_active = FALSE
  AND pr.exit_time IS NOT NULL;

-- 7. Top 5 customers (vehicles) by total charges
SELECT
    v.registration_number,
    v.vehicle_type,
    COALESCE(v.owner_name, 'N/A') AS owner_name,
    COUNT(p.payment_id) AS paid_sessions,
    COALESCE(SUM(p.amount), 0.00) AS total_charges
FROM vehicle v
JOIN parking_record pr ON v.vehicle_id = pr.vehicle_id
JOIN payment p ON pr.record_id = p.record_id
WHERE p.payment_status = 'SUCCESS'
GROUP BY v.vehicle_id, v.registration_number, v.vehicle_type, v.owner_name
ORDER BY total_charges DESC, paid_sessions DESC
LIMIT 5;

-- Bonus Admin Report A: Peak hour analysis (entries by hour of day)
SELECT
    HOUR(pr.entry_time) AS hour_of_day,
    COUNT(*) AS entry_count
FROM parking_record pr
GROUP BY HOUR(pr.entry_time)
ORDER BY entry_count DESC, hour_of_day ASC;

-- Bonus Admin Report B: Revenue by vehicle type (all types)
SELECT
    v.vehicle_type,
    COUNT(p.payment_id) AS paid_sessions,
    COALESCE(SUM(p.amount), 0.00) AS total_revenue
FROM vehicle v
JOIN parking_record pr ON v.vehicle_id = pr.vehicle_id
JOIN payment p ON pr.record_id = p.record_id
WHERE p.payment_status = 'SUCCESS'
GROUP BY v.vehicle_type
ORDER BY total_revenue DESC;
