-- ============================================================================
-- Smart Parking Lot Management System - Seed Script (60 Slots: 3 Floors x 20)
-- Note: The Java application also seeds these 60 slots via JDBC batch processing
-- (SlotSeederService). This SQL script provides an equivalent DB-side seed.
-- ============================================================================

USE smart_parking;

-- Slots 1-6 per floor   -> SMALL  (bike-friendly, 18 total)
-- Slots 7-14 per floor  -> MEDIUM (car-friendly, 24 total)
-- Slots 15-20 per floor -> LARGE  (SUV / fallback, 18 total)

INSERT IGNORE INTO parking_slot (floor_no, slot_no, slot_type, status, version)
WITH RECURSIVE floors AS (
    SELECT 1 AS floor_no
    UNION ALL
    SELECT floor_no + 1 FROM floors WHERE floor_no < 3
),
slots AS (
    SELECT 1 AS slot_no
    UNION ALL
    SELECT slot_no + 1 FROM slots WHERE slot_no < 20
)
SELECT
    f.floor_no,
    s.slot_no,
    CASE
        WHEN s.slot_no BETWEEN 1 AND 6 THEN 'SMALL'
        WHEN s.slot_no BETWEEN 7 AND 14 THEN 'MEDIUM'
        ELSE 'LARGE'
    END AS slot_type,
    'AVAILABLE' AS status,
    0 AS version
FROM floors f
CROSS JOIN slots s
ORDER BY f.floor_no, s.slot_no;
