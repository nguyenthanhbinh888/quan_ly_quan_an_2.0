package com.restaurant.controller;

import com.restaurant.dto.request.LoginRequest;
import com.restaurant.dto.response.ApiResponse;
import com.restaurant.dto.response.LoginResponse;
import com.restaurant.dto.response.UserResponse;
import com.restaurant.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);
        return ResponseEntity.ok(ApiResponse.ok("Đăng nhập thành công", response));
    }

    public record PasswordChange(String currentPassword, String newPassword) {}

    @PostMapping("/change-password")
    public ApiResponse<Boolean> changePassword(@AuthenticationPrincipal UserDetails principal,
                                               @RequestBody PasswordChange input) {
        authService.changePassword(principal.getUsername(), input.currentPassword(), input.newPassword());
        return ApiResponse.ok(true);
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<UserResponse>> getCurrentUser(@AuthenticationPrincipal UserDetails userDetails) {
        UserResponse response = authService.getCurrentUser(userDetails.getUsername());
        return ResponseEntity.ok(ApiResponse.ok("Lấy thông tin tài khoản thành công", response));
    }
}
