package com.example.customs;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 纯函数单测：HS 编码解析。这段逻辑被播种和检索两处依赖，出错了会静默写坏索引字段。
 */
class HsParsingTest {

    @Test
    @DisplayName("多值 HS 串取第一个编码，并丢掉数量后缀")
    void firstHsTakesLeadingCode() {
        assertEquals("9405", LocalTradeService.firstHs("9405 x12, 9403 x5"));
        assertEquals("940360", LocalTradeService.firstHs("940360"));
        assertEquals("", LocalTradeService.firstHs(""));
        assertEquals("", LocalTradeService.firstHs(null));
    }

    @Test
    @DisplayName("超长编码截断到 12 位，避免写库超列长")
    void firstHsTruncatesTo12() {
        assertEquals(12, LocalTradeService.firstHs("9403601234567890").length());
    }
}
