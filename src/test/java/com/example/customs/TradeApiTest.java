package com.example.customs;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 接口层冒烟测试：跑真实 Spring 上下文（H2 内存库，见 application-test.properties），
 * 覆盖"统计能出数 + 参数校验 + 线索闭环"三条最容易回归的路径。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TradeApiTest {

    @Autowired
    private MockMvc mvc;

    @Test
    @DisplayName("统计接口返回数字，空库也不能报错")
    void statsWorksOnEmptyDb() throws Exception {
        mvc.perform(get("/api/local/trade/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companies").isNumber())
                .andExpect(jsonPath("$.bols").isNumber());
    }

    @Test
    @DisplayName("空关键词查询返回 400，带统一错误体")
    void blankKeywordIsRejected() throws Exception {
        mvc.perform(get("/api/local/trade/search").param("q", "  "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请填写关键词或 HS 编码"))
                .andExpect(jsonPath("$.path").value("/api/local/trade/search"));
    }

    @Test
    @DisplayName("线索闭环：存线索 -> 改状态 -> 删除")
    void leadLifecycle() throws Exception {
        mvc.perform(post("/api/leads")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyKey\":\"company/walmart\",\"companyName\":\"Walmart\",\"countryCode\":\"US\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NEW"));

        mvc.perform(post("/api/leads")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyKey\":\"company/walmart\",\"companyName\":\"Walmart\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NEW"));

        mvc.perform(get("/api/leads/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));

        String body = mvc.perform(get("/api/leads"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].companyName").value("Walmart"))
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));

        mvc.perform(patch("/api/leads/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"REPLIED\",\"note\":\"已回复询价\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REPLIED"))
                .andExpect(jsonPath("$.note").value("已回复询价"));

        mvc.perform(delete("/api/leads/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(id));
    }

    @Test
    @DisplayName("非法状态被拦成 400，而不是写脏数据")
    void invalidLeadStatusRejected() throws Exception {
        mvc.perform(post("/api/leads")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyKey\":\"company/x\",\"status\":\"DONE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("批量采集名称为空时返回 400")
    void emptyBatchIsRejected() throws Exception {
        mvc.perform(post("/api/local/trade/seed/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"names\":[]}"))
                .andExpect(status().isBadRequest());
    }
}
