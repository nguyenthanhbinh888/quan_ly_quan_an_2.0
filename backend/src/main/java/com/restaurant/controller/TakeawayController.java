package com.restaurant.controller;

import com.restaurant.dto.response.ApiResponse;
import com.restaurant.entity.OrderEntity;
import com.restaurant.entity.OrderItemEntity;
import com.restaurant.enums.*;
import com.restaurant.exception.BadRequestException;
import com.restaurant.exception.ConflictException;
import com.restaurant.exception.ResourceNotFoundException;
import com.restaurant.repository.MenuItemRepository;
import com.restaurant.repository.OrderRepository;
import com.restaurant.repository.UserRepository;
import com.restaurant.repository.DiningTableRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.Locale;

@RestController
public class TakeawayController {
    private final JdbcTemplate db;
    private final OrderRepository orders;
    private final MenuItemRepository menu;
    private final UserRepository users;

    private final DiningTableRepository tables;

    public TakeawayController(JdbcTemplate db, OrderRepository orders, MenuItemRepository menu, UserRepository users, DiningTableRepository tables) {
        this.tables = tables;
        this.db = db;
        this.orders = orders;
        this.menu = menu;
        this.users = users;
    }

    private static final String STATUS = """
            CASE WHEN g.rejection IS NOT NULL THEN 'REJECTED'
                 WHEN o.status='PENDING' AND g.tracking_code IS NULL THEN 'SEATED'
                 ELSE COALESCE(o.status,'PENDING') END AS stage
            """;

    @GetMapping("/api/public/takeaway")
    public ApiResponse<Map<String,Object>> track(@RequestParam String code) {
        var rows = db.queryForList("SELECT " + STATUS + """
                FROM guest_requests g LEFT JOIN orders o ON g.order_id=o.id
                WHERE g.tracking_code=?
                """, code.trim().toUpperCase(Locale.ROOT));
        if (rows.isEmpty()) throw new ResourceNotFoundException("Không tìm thấy mã đơn");
        return ApiResponse.ok(rows.getFirst());
    }

    @PreAuthorize("hasAnyRole('ADMIN','STAFF')")
    @GetMapping("/api/takeaway")
    public ApiResponse<List<Map<String,Object>>> board() {
        return ApiResponse.ok(db.queryForList("""
                SELECT g.id,g.customer_name,g.contact,g.details,g.created_at,g.pickup_at,g.order_id,
                       COALESCE(g.rejection,o.cancel_reason) AS reason,
                       IF(g.tracking_code IS NULL,'DINE_IN','PICKUP') AS service,t.name AS table_name,
                       COALESCE(o.final_amount,(SELECT SUM(quantity*unit_price) FROM guest_request_items WHERE request_id=g.id)) AS total,
                """ + STATUS + """
                FROM guest_requests g LEFT JOIN orders o ON g.order_id=o.id
                LEFT JOIN dining_tables t ON t.id=o.table_id
                WHERE g.kind='ORDER'
                AND (o.status IN ('PENDING','PREPARING','READY') OR (g.order_id IS NULL AND g.rejection IS NULL)
                     OR g.id IN (SELECT id FROM (SELECT id FROM guest_requests WHERE kind='ORDER'
                                ORDER BY id DESC LIMIT 100) recent))
                ORDER BY g.id DESC
                """));
    }

    public enum Action { ACCEPT, READY, REJECT, CANCEL }
    public record Change(@NotNull Action action, @Size(max=255) String reason, @Positive Long tableId) {}
    private record Request(String code, Long orderId, String rejection) {}

    @PreAuthorize("hasAnyRole('ADMIN','STAFF')")
    @Transactional
    @PostMapping("/api/takeaway/{id}")
    public ApiResponse<Boolean> change(@PathVariable long id, @Valid @RequestBody Change input, Principal principal) {
        var request = db.query("""
                SELECT tracking_code,order_id,rejection FROM guest_requests
                WHERE id=? AND kind='ORDER' FOR UPDATE
                """, (rs, i) -> new Request(rs.getString(1),rs.getObject(2,Long.class),rs.getString(3)), id)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn"));
        var reason = input.reason() == null ? "" : input.reason().trim();
        if ((input.action() == Action.REJECT || input.action() == Action.CANCEL) && reason.isBlank())
            throw new BadRequestException("Cần nhập lý do");
        if (request.rejection() != null) throw conflict();
        if (request.orderId() == null) {
            if (input.action() == Action.REJECT) {
                db.update("UPDATE guest_requests SET rejection=? WHERE id=?", reason, id);
            } else if (input.action() == Action.ACCEPT) {
                if ((request.code() == null) != (input.tableId() != null))
                    throw new BadRequestException("Chỉ đơn tại bàn mới cần chọn bàn trống.");
                var order = createOrder(id, principal.getName(), input.tableId());
                db.update("UPDATE guest_requests SET order_id=? WHERE id=?", order.getId(), id);
            } else throw conflict();
        } else {
            if (request.code() == null) throw conflict(); // POS owns seated orders.
            var order = orders.findForUpdate(request.orderId()).orElseThrow(TakeawayController::conflict);
            if (input.action() == Action.READY && order.getStatus() == OrderStatus.PREPARING) {
                order.setStatus(OrderStatus.READY);
            } else if (input.action() == Action.CANCEL &&
                    (order.getStatus() == OrderStatus.PREPARING || order.getStatus() == OrderStatus.READY)) {
                order.setStatus(OrderStatus.CANCELLED);
                order.setCancelReason(reason);
                order.getItems().forEach(line -> line.setStatus(OrderItemStatus.CANCELLED));
            } else throw conflict();
        }
        return ApiResponse.ok(true);
    }

    private OrderEntity createOrder(long id, String username, Long tableId) {
        var order = new OrderEntity();
        boolean dineIn = tableId != null;
        if (dineIn) {
            var table = tables.findForUpdate(tableId).orElseThrow(TakeawayController::conflict);
            if (table.getStatus() != TableStatus.EMPTY || orders.existsByTableIdAndStatus(tableId, OrderStatus.PENDING))
                throw new ConflictException("Bàn không còn trống. Vui lòng chọn lại.");
            var details = db.queryForObject("SELECT details FROM guest_requests WHERE id=?", String.class, id);
            if (db.queryForObject("SELECT COUNT(*) FROM guest_request_items WHERE request_id=?", Integer.class, id) == 0)
                restoreLegacyItems(id, details);
            String marker = "\nGhi chú: ";
            int note = details.indexOf(marker);
            if (note >= 0) {
                String text = details.substring(note + marker.length());
                order.setNote(text.substring(0, Math.min(text.length(), 255)));
            }
            table.setStatus(TableStatus.OCCUPIED);
            order.setTable(table);
        }
        order.setCreatedByUser(users.findByUsername(username).orElseThrow(TakeawayController::conflict));
        order.setOrderCode((dineIn ? "TB-" : "MV-") + id);
        order.setOrderType(dineIn ? OrderType.DINE_IN : OrderType.TAKEAWAY);
        order.setStatus(dineIn ? OrderStatus.PENDING : OrderStatus.PREPARING);
        var lines = db.query("SELECT * FROM guest_request_items WHERE request_id=?", (rs, index) -> {
            var line = new OrderItemEntity();
            var dish = menu.findById(rs.getLong("menu_item_id")).filter(m -> !m.getIsDeleted()
                    && m.getStatus() == MenuItemStatus.AVAILABLE && m.getCategory().getActive()
                    && !m.getCategory().getIsDeleted()).orElseThrow(() -> new ConflictException("Món không còn bán"));
            line.setMenuItem(dish);
            line.setItemName(rs.getString("item_name"));
            line.setPriceAtOrder(rs.getBigDecimal("unit_price"));
            line.setQuantity(rs.getInt("quantity"));
            line.setSubtotal(line.getPriceAtOrder().multiply(BigDecimal.valueOf(line.getQuantity())));
            line.setStatus(dineIn ? OrderItemStatus.PENDING : OrderItemStatus.COOKING);
            return line;
        }, id);
        if (lines.isEmpty()) throw conflict();
        lines.forEach(order::addItem);
        var total = lines.stream().map(OrderItemEntity::getSubtotal).reduce(BigDecimal.ZERO,BigDecimal::add);
        order.setSubtotalAmount(total);
        order.setFinalAmount(total);
        return orders.saveAndFlush(order);
    }

    // Only restore an exact, complete legacy cart. Never interpret customer notes as items.
    private void restoreLegacyItems(long id, String details) {
        var format = java.util.regex.Pattern.compile("([1-9][0-9]?) × (.+) · ([0-9]+(?:[.][0-9]{1,2})?) ₫/phần");
        var invalid = new ConflictException("Không thể đối chiếu đơn cũ. Hãy kiểm tra món và giá tại POS.");
        var seen = new java.util.HashSet<Long>();
        for (String text : details.lines().toList()) {
            if (text.equals("Tại bàn") && !seen.isEmpty()) return;
            var match = format.matcher(text);
            if (!match.matches()) throw invalid;
            var price = new BigDecimal(match.group(3));
            var ids = db.queryForList("SELECT id FROM menu_items WHERE CAST(name AS BINARY)=CAST(? AS BINARY) AND price=?",
                    Long.class, match.group(2), price);
            if (ids.size() != 1 || !seen.add(ids.getFirst())) throw invalid;
            db.update("INSERT INTO guest_request_items(request_id,menu_item_id,item_name,quantity,unit_price) VALUES (?,?,?,?,?)",
                    id, ids.getFirst(), match.group(2), Integer.parseInt(match.group(1)), price);
        }
        throw invalid;
    }

    private static ConflictException conflict() {
        return new ConflictException("Trạng thái đơn đã thay đổi. Vui lòng làm mới.");
    }
}
