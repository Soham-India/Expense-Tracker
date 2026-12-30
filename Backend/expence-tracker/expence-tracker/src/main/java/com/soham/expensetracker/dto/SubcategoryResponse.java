package com.soham.expensetracker.dto;

import java.util.UUID;

public record SubcategoryResponse(UUID id, String name, boolean hidden, int sortOrder, Long version) {

    public static SubcategoryResponse from(com.soham.expensetracker.entity.SubcategoryEntity entity) {
        return new SubcategoryResponse(
                entity.getId(), entity.getName(), entity.isHidden(), entity.getSortOrder(), entity.getVersion());
    }
}
