package com.smartparking.concurrency;

import com.smartparking.model.ParkingSlot;
import com.smartparking.model.SlotStatus;

import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Coordinates Java-side fine-grained locking (per-slot, per-floor, per-registration)
 * and thread-safe {@link AtomicInteger} availability counters.
 * <p>
 * Always locks in a consistent hierarchical order (registration -> floor -> ascending slotId)
 * to eliminate Java-side deadlocks.
 */
public class SlotLockManager {

    private final ConcurrentHashMap<Integer, ReentrantLock> slotLocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, ReentrantLock> floorLocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ReentrantLock> registrationLocks = new ConcurrentHashMap<>();

    private final AtomicInteger totalAvailableSlots = new AtomicInteger(0);
    private final ConcurrentHashMap<Integer, AtomicInteger> floorAvailableCounts = new ConcurrentHashMap<>();

    public ReentrantLock getSlotLock(int slotId) {
        return slotLocks.computeIfAbsent(slotId, id -> new ReentrantLock(true));
    }

    public ReentrantLock getFloorLock(int floorNo) {
        return floorLocks.computeIfAbsent(floorNo, f -> new ReentrantLock(true));
    }

    public ReentrantLock getRegistrationLock(String registrationNumber) {
        return registrationLocks.computeIfAbsent(registrationNumber, r -> new ReentrantLock(true));
    }

    /**
     * Locks two slots in ascending {@code slotId} order to prevent lock-inversion deadlocks.
     */
    public void withOrderedSlotLocks(int slotIdA, int slotIdB, Runnable action) {
        if (slotIdA == slotIdB) {
            ReentrantLock lock = getSlotLock(slotIdA);
            lock.lock();
            try {
                action.run();
            } finally {
                lock.unlock();
            }
            return;
        }
        int first = Math.min(slotIdA, slotIdB);
        int second = Math.max(slotIdA, slotIdB);
        ReentrantLock firstLock = getSlotLock(first);
        ReentrantLock secondLock = getSlotLock(second);
        firstLock.lock();
        try {
            secondLock.lock();
            try {
                action.run();
            } finally {
                secondLock.unlock();
            }
        } finally {
            firstLock.unlock();
        }
    }

    /**
     * Synchronizes atomic availability counters from an authoritative DB snapshot.
     */
    public void syncCountersFromSlots(Collection<ParkingSlot> slots) {
        floorAvailableCounts.clear();
        int totalAvailable = 0;
        for (ParkingSlot slot : slots) {
            floorAvailableCounts.computeIfAbsent(slot.getFloorNo(), f -> new AtomicInteger(0));
            if (slot.getStatus() == SlotStatus.AVAILABLE) {
                totalAvailable++;
                floorAvailableCounts.get(slot.getFloorNo()).incrementAndGet();
            }
        }
        totalAvailableSlots.set(totalAvailable);
    }

    public void onSlotOccupied(int floorNo) {
        totalAvailableSlots.updateAndGet(c -> Math.max(0, c - 1));
        floorAvailableCounts.computeIfAbsent(floorNo, f -> new AtomicInteger(0))
                .updateAndGet(c -> Math.max(0, c - 1));
    }

    public void onSlotReleased(int floorNo) {
        totalAvailableSlots.incrementAndGet();
        floorAvailableCounts.computeIfAbsent(floorNo, f -> new AtomicInteger(0))
                .incrementAndGet();
    }

    public int getAvailableCount() {
        return totalAvailableSlots.get();
    }

    public int getFloorAvailableCount(int floorNo) {
        AtomicInteger counter = floorAvailableCounts.get(floorNo);
        return counter != null ? counter.get() : 0;
    }
}
