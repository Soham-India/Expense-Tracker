package com.soham.expensetracker.dto;

import com.soham.expensetracker.entity.PersonEntity;

import java.util.UUID;

public record PersonResponse(UUID id, String name, String contactInfo, boolean self, boolean archived, Long version) {

    public static PersonResponse from(PersonEntity entity) {
        return new PersonResponse(entity.getId(), entity.getName(), entity.getContactInfo(),
                entity.isSelf(), entity.isArchived(), entity.getVersion());
    }
}
