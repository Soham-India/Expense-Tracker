package com.soham.expensetracker.repository;

import com.soham.expensetracker.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<UserEntity, UUID> {

    Optional<UserEntity> findByEmail(String email);

    Optional<UserEntity> findByGoogleSub(String googleSub);

    @Query("select u.tokenVersion from UserEntity u where u.id = :id")
    Optional<Integer> findTokenVersionById(@Param("id") UUID id);

    @Query("select u.timezone from UserEntity u where u.id = :id")
    Optional<String> findTimezoneById(@Param("id") UUID id);

    boolean existsByEmail(String email);
}
