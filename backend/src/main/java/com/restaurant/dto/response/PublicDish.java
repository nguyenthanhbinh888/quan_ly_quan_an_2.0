package com.restaurant.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record PublicDish(Long id, String name, String categoryName, String description,
                         BigDecimal price, String imageUrl, List<String> ingredients) {
    public PublicDish(Long id, String name, String categoryName, String description,
                      BigDecimal price, String imageUrl, String ingredientLines) {
        this(id, name, categoryName, description, price, imageUrl,
                ingredientLines == null ? List.of() : ingredientLines.lines().toList());
    }
}
