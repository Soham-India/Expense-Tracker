package com.soham.expensetracker.service;

import com.soham.expensetracker.entity.UserEntity;
import com.soham.expensetracker.exception.ResourceNotFoundException;
import com.soham.expensetracker.repository.UserLockRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Permanently removes a user account and all financial records in strict
 * topological dependency order to satisfy V1 RESTRICT and V3 composite
 * ownership constraints without leaving orphan rows (E11).
 */
@Service
@RequiredArgsConstructor
public class AccountLifecycleService {

    private final UserLockRepository userLockRepository;
    private final EntityManager entityManager;

    @Transactional
    public void deleteAccount(UUID userId) {
        UserEntity user = userLockRepository.lockById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        entityManager.flush();
        entityManager.clear();

        // Leaf obligations -> expenses -> groups/people -> recurring -> transactions -> accounts -> classification -> user
        deleteByUser("settlements", user.getId());
        deleteByUser("split_participants", user.getId());
        deleteByUser("split_expenses", user.getId());
        deleteByUser("group_members", user.getId());
        deleteByUser("split_groups", user.getId());
        deleteByUser("people", user.getId());
        deleteByUser("recurring_confirmations", user.getId());
        deleteByUser("recurring_entries", user.getId());
        deleteByUser("ideal_transactions", user.getId());
        deleteByUser("ideal_months", user.getId());
        deleteByUser("actual_transactions", user.getId());
        deleteByUser("accounts", user.getId());

        entityManager.createNativeQuery(
                        "DELETE FROM subcategories WHERE category_id IN (SELECT id FROM categories WHERE user_id = :userId)")
                .setParameter("userId", user.getId())
                .executeUpdate();

        deleteByUser("categories", user.getId());
        deleteByUser("idempotency_keys", user.getId());
        deleteByUser("password_reset_tokens", user.getId());

        entityManager.createNativeQuery("DELETE FROM users WHERE id = :userId")
                .setParameter("userId", user.getId())
                .executeUpdate();
    }

    private void deleteByUser(String table, UUID userId) {
        entityManager.createNativeQuery("DELETE FROM " + table + " WHERE user_id = :userId")
                .setParameter("userId", userId)
                .executeUpdate();
    }
}
