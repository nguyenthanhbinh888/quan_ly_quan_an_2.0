package com.restaurant.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurant.security.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TakeawayTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JwtTokenProvider tokens;
    @Autowired jakarta.persistence.EntityManager entityManager;
    @Autowired com.restaurant.service.DashboardService dashboard;
    @Autowired org.springframework.jdbc.core.JdbcTemplate db;

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false,true})
    void dineInLifecycle(boolean legacy) throws Exception {
        var auth = "Bearer " + tokens.generateToken("staff01","STAFF");
        var menu = json.readTree(mvc.perform(get("/api/public/menu")).andReturn().getResponse().getContentAsByteArray()).get("data");
        var body = """
                {"kind":"ORDER","name":"Test","contact":"+84900000000","pickup":"DINE_IN","note":"Không cay",
                 "items":[{"dishId":%d,"quantity":2},{"dishId":%d,"quantity":1}]}
                """.formatted(menu.get(0).get("id").asLong(),menu.get(1).get("id").asLong());
        mvc.perform(post("/api/public/requests").contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("+84900000000","0900000000Aa!"))).andExpect(status().isBadRequest());
        var result = mvc.perform(post("/api/public/requests").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn();
        var data = json.readTree(result.getResponse().getContentAsByteArray()).get("data");
        long id = data.get("id").asLong();
        if (legacy) db.update("DELETE FROM guest_request_items WHERE request_id=?",id);
        var route = "/api/takeaway/" + id;
        var table = db.queryForObject("SELECT id FROM dining_tables WHERE status='EMPTY' LIMIT 1",Long.class);
        mvc.perform(get("/api/takeaway").header("Authorization",auth))
                .andExpect(jsonPath("$.data[0].service").value("DINE_IN")).andExpect(jsonPath("$.data[0].stage").value("PENDING"));
        mvc.perform(post(route).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"ACCEPT\"}")).andExpect(status().isBadRequest());
        String accept = "{\"action\":\"ACCEPT\",\"tableId\":"+table+"}";
        mvc.perform(post(route).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(accept))
                .andExpect(status().isOk());
        entityManager.flush();
        mvc.perform(post(route).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(accept))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/takeaway").header("Authorization",auth)).andExpect(jsonPath("$.data[0].stage").value("SEATED"));
        var pos = mvc.perform(get("/api/orders/active-by-table/"+table).header("Authorization",auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.note").value("Không cay"))
                .andExpect(jsonPath("$.data.finalAmount").value(data.get("total").asDouble())).andReturn();
        var order = json.readTree(pos.getResponse().getContentAsByteArray()).get("data").get("id");
        var other = mvc.perform(post("/api/public/requests").contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
        var second = "/api/takeaway/"+json.readTree(other.getResponse().getContentAsByteArray()).at("/data/id");
        mvc.perform(post(second).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(accept))
                .andExpect(status().isConflict());
        mvc.perform(post(second).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"REJECT\",\"reason\":\"Hết bàn\"}")).andExpect(status().isOk());
        mvc.perform(post("/api/payments").header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"CASH\",\"orderId\":"+order+",\"amountPaid\":"+data.get("total")+"}"))
                .andExpect(status().isCreated());
        entityManager.flush();
        org.junit.jupiter.api.Assertions.assertEquals("EMPTY",db.queryForObject("SELECT status FROM dining_tables WHERE id=?",String.class,table));
        mvc.perform(get("/api/takeaway").header("Authorization",auth)).andExpect(jsonPath("$.data[0].stage").value("REJECTED"))
                .andExpect(jsonPath("$.data[1].stage").value("PAID"));
    }

    @Test
    void rejectAndCancelWithoutPayment() throws Exception {
        var auth = "Bearer " + tokens.generateToken("staff01", "STAFF");
        var menu = json.readTree(mvc.perform(get("/api/public/menu")).andReturn().getResponse().getContentAsByteArray()).get("data");
        var body = """
                {"kind":"ORDER","name":"Test","contact":"0900000000","pickup":"PICKUP",
                "dishId":%d,"quantity":1,"pickupAt":"%sT18:30"}
                """.formatted(menu.get(0).get("id").asLong(),java.time.LocalDate.now().plusDays(2));
        for (var action : new String[]{"REJECT","CANCEL"}) {
            var submitted = mvc.perform(post("/api/public/requests").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isCreated()).andReturn();
            var data = json.readTree(submitted.getResponse().getContentAsByteArray()).get("data");
            var route = "/api/takeaway/" + data.get("id").asLong();
            if (action.equals("CANCEL")) {
                mvc.perform(post(route).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"ACCEPT\"}")).andExpect(status().isOk());
            }
            mvc.perform(post(route).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"action\":\""+action+"\"}")).andExpect(status().isBadRequest());
            mvc.perform(post(route).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"action\":\""+action+"\",\"reason\":\"Test reason\"}")).andExpect(status().isOk());
            entityManager.flush();
            mvc.perform(get("/api/public/takeaway?code="+data.get("code").asText()))
                    .andExpect(jsonPath("$.data.stage").value(action.equals("CANCEL") ? "CANCELLED" : "REJECTED"))
                    .andExpect(jsonPath("$.data.reason").doesNotExist());
            mvc.perform(get("/api/takeaway").header("Authorization",auth))
                    .andExpect(jsonPath("$.data[0].reason").value("Test reason"));
        }
    }

    @Test
    void pickupLifecycle() throws Exception {
        var today = java.time.LocalDate.now();
        var before = dashboard.getRevenueAnalytics(today,today).getFirst().getTakeawayRevenue();
        var auth = "Bearer " + tokens.generateToken("staff01", "STAFF");
        var menu = json.readTree(mvc.perform(get("/api/public/menu")).andReturn().getResponse().getContentAsByteArray()).get("data");
        var body = """
                {"kind":"ORDER","name":"Test","contact":"0900000000","pickup":"PICKUP",
                "items":[{"dishId":%d,"quantity":2},{"dishId":%d,"quantity":1}]}
                """.formatted(menu.get(0).get("id").asLong(),menu.get(1).get("id").asLong());
        var total = menu.get(0).get("price").decimalValue().multiply(java.math.BigDecimal.TWO)
                .add(menu.get(1).get("price").decimalValue());
        var result = mvc.perform(post("/api/public/requests").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.total").value(total.doubleValue()))
                .andReturn();
        var data = json.readTree(result.getResponse().getContentAsByteArray()).get("data");
        var route = "/api/takeaway/" + data.get("id").asLong();
        var lookup = "/api/public/takeaway?code=" + data.get("code").asText();
        mvc.perform(get(lookup)).andExpect(jsonPath("$.data.stage").value("PENDING"))
                .andExpect(jsonPath("$.data.contact").doesNotExist());
        var accept = post(route).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"ACCEPT\"}");
        mvc.perform(accept).andExpect(status().isOk());
        mvc.perform(accept).andExpect(status().isConflict());
        var board = mvc.perform(get("/api/takeaway").header("Authorization",auth)).andExpect(status().isOk()).andReturn();
        var row = json.readTree(board.getResponse().getContentAsByteArray()).get("data").get(0);
        var pay = post("/api/payments").header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"CASH\",\"orderId\":" + row.get("order_id") + ",\"amountPaid\":" + total + "}");
        mvc.perform(pay).andExpect(status().isBadRequest());
        mvc.perform(post(route).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"READY\"}"))
                .andExpect(status().isOk());
        mvc.perform(pay).andExpect(status().isCreated()).andExpect(jsonPath("$.data.tableId").doesNotExist())
                .andExpect(jsonPath("$.data.finalAmount").value(total.doubleValue()));
        mvc.perform(pay).andExpect(status().isConflict());
        mvc.perform(get(lookup)).andExpect(jsonPath("$.data.stage").value("PAID"));
        var after = dashboard.getRevenueAnalytics(today,today).getFirst().getTakeawayRevenue();
        org.junit.jupiter.api.Assertions.assertEquals(0, after.subtract(before).compareTo(total));
    }
}
