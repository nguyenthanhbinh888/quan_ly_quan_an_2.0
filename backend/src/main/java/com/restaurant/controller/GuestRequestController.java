package com.restaurant.controller;

import com.restaurant.dto.response.ApiResponse;
import com.restaurant.enums.MenuItemStatus;
import com.restaurant.repository.MenuItemRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import com.restaurant.exception.BadRequestException;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
public class GuestRequestController {
    public enum Kind { ORDER, BOOKING, EVENT, CONTACT }
    public record Line(@NotNull @Positive Long dishId, @NotNull @Min(1) @Max(99) Integer quantity, BigDecimal price) {}
    private record Snapshot(long id, String name, int quantity, BigDecimal price) {}
    public record Submission(@NotNull Kind kind, @NotBlank @Size(max=100) String name,
            @NotBlank @Size(max=160) String contact, @Size(max=1000) String note,
            Long dishId, @Min(1) @Max(99) Integer quantity, @Size(max=20) String pickup,
            @Future LocalDateTime arrival, @Min(1) @Max(200) Integer guests,
            @Size(min=1,max=50) List<@Valid @NotNull Line> items, LocalDateTime pickupAt) {}

    private final JdbcTemplate db;
    private final MenuItemRepository items;
    public GuestRequestController(JdbcTemplate db, MenuItemRepository items) {
        this.db = db;
        this.items = items;
    }

    @Transactional
    @PostMapping("/api/public/requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<?> submit(@Valid @RequestBody Submission input) {
        if (input.kind() != Kind.CONTACT && !input.contact().matches("(?:0|\\+84)(?:[35789][0-9]{8}|2[0-9]{9})"))
            throw new BadRequestException("Vui lòng nhập số điện thoại Việt Nam hợp lệ, bắt đầu bằng 0 hoặc +84.");
        if (input.kind() == Kind.ORDER) return submitOrder(input);
        String details = switch (input.kind()) {
            case ORDER -> throw invalid();
            case BOOKING, EVENT -> {
                if (input.arrival() == null || input.guests() == null) throw invalid();
                yield input.arrival().toString().replace('T', ' ') + " · " + input.guests() + " khách";
            }
            case CONTACT -> {
                if (input.note() == null || input.note().isBlank()) throw invalid();
                yield "";
            }
        };
        db.update("INSERT INTO guest_requests(kind, customer_name, contact, details) VALUES (?,?,?,?)",
                input.kind().name(), input.name().trim(), input.contact().trim(),
                (details + "\n" + (input.note() == null ? "" : input.note().trim())).trim());
        return ApiResponse.ok(true);
    }

    private ApiResponse<?> submitOrder(Submission input) {
        boolean pickup = "PICKUP".equals(input.pickup());
        if (!pickup && !"DINE_IN".equals(input.pickup())) throw invalid();
        var time = input.pickupAt();
        if (time != null && (!pickup || !time.isAfter(LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")))
                || time.toLocalTime().isBefore(LocalTime.of(11,0))
                || time.toLocalTime().isAfter(LocalTime.of(21,30))))
            throw new BadRequestException("Chọn giờ nhận trong tương lai từ 11:00 đến 21:30.");
        var cart = input.items();
        if (cart == null) {
            if (input.dishId() == null || input.quantity() == null) throw invalid();
            cart = List.of(new Line(input.dishId(),input.quantity(),null));
        }
        if (cart.stream().map(Line::dishId).distinct().count() != cart.size()) throw invalid();
        var lines = cart.stream().map(line -> {
            var dish = items.findById(line.dishId()).filter(m -> !m.getIsDeleted() &&
                    m.getStatus() == MenuItemStatus.AVAILABLE && m.getCategory().getActive() &&
                    !m.getCategory().getIsDeleted()).orElseThrow(GuestRequestController::invalid);
            if (line.price() != null && line.price().compareTo(dish.getPrice()) != 0)
                throw new BadRequestException("Giá món đã thay đổi. Vui lòng tải lại thực đơn.");
            return new Snapshot(dish.getId(),dish.getName(),line.quantity(),dish.getPrice());
        }).toList();
        var total = BigDecimal.ZERO;
        var details = new StringBuilder();
        for (var line : lines) {
            total = total.add(line.price().multiply(BigDecimal.valueOf(line.quantity())));
            details.append(line.quantity()).append(" × ").append(line.name()).append(" · ")
                    .append(line.price().stripTrailingZeros().toPlainString()).append(" ₫/phần\n");
        }
        if (total.compareTo(new BigDecimal("9999999999.99")) > 0) throw invalid();
        if (!pickup) details.append("Tại bàn\n");
        if (input.note() != null && !input.note().isBlank()) details.append("Ghi chú: ").append(input.note().trim());
        String code = pickup ? "MV-" + UUID.randomUUID().toString().replace("-", "").substring(0,16).toUpperCase() : null;
        db.update("INSERT INTO guest_requests(kind,customer_name,contact,details,tracking_code,pickup_at) VALUES ('ORDER',?,?,?,?,?)",
                input.name().trim(), input.contact().trim(), details.toString().trim(), code, time);
        // The insert and this lookup share the same transaction and connection.
        var id = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        for (var line : lines) {
            db.update("INSERT INTO guest_request_items(request_id,menu_item_id,item_name,quantity,unit_price) VALUES (?,?,?,?,?)",
                    id,line.id(),line.name(),line.quantity(),line.price());
        }
        if (!pickup) return ApiResponse.ok(Map.of("total",total,"id",id));
        return ApiResponse.ok(Map.of("code",code,"total",total,"id",id));
    }

    private static BadRequestException invalid() {
        return new BadRequestException("Yêu cầu không hợp lệ hoặc món đã ngừng bán.");
    }

    @GetMapping("/api/guest-requests")
    public ApiResponse<List<Map<String,Object>>> recent() {
        return ApiResponse.ok(db.queryForList("SELECT id,kind,customer_name,contact,details,created_at FROM guest_requests WHERE kind <> 'ORDER' ORDER BY id DESC LIMIT 100"));
    }
}
