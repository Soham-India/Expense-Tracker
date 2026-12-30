package com.soham.expensetracker.util;

import com.soham.expensetracker.exception.ConflictException;

import java.util.Objects;

/**
 * Verifies client-supplied optimistic locking version tokens against the
 * current persisted entity version (E5).
 */
public final class EntityVersionCheck {

    private EntityVersionCheck() {
    }

    public static void requireMatching(Long expectedVersion, Long currentVersion, String resourceName) {
        if (expectedVersion != null && !Objects.equals(expectedVersion, currentVersion)) {
            throw new ConflictException(
                    resourceName + " was modified by another request. Reload and try again.");
        }
    }
}
