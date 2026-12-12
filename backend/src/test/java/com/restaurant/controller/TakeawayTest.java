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
