package com.restaurant.controller;

import com.restaurant.dto.response.ApiResponse;
import com.restaurant.dto.response.PublicDish;
import com.restaurant.enums.MenuItemStatus;
import com.restaurant.repository.MenuItemRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class PublicMenuController {
    private final MenuItemRepository items;

    public PublicMenuController(MenuItemRepository items) {
        this.items = items;
    }

    @GetMapping("/api/public/menu")
    public ApiResponse<List<PublicDish>> menu() {
        return ApiResponse.ok(items.findPublicDishes(MenuItemStatus.AVAILABLE));
    }
}
