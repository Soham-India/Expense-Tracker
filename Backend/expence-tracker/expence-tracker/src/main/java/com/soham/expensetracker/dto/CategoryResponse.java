package com.soham.expensetracker.dto;

import com.soham.expensetracker.entity.CategoryScope;

import java.util.List;
import java.util.UUID;

public record CategoryResponse(
        UUID id,
        String name,
        CategoryScope scope,
        boolean hidden,
        int sortOrder,
        List<SubcategoryResponse> subcategories,
        Long version) {
}
