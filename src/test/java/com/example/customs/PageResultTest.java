package com.example.customs;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 分页返回体的转换单测：page 对外从 1 开始，map 不能丢分页元信息。
 */
class PageResultTest {

    @Test
    @DisplayName("of() 把 Spring Page 转成对外结构，页码保持 1 基")
    void ofKeepsPagingMeta() {
        Page<String> page = new PageImpl<>(List.of("a", "b"), PageRequest.of(1, 2), 12);
        PageResult<String> result = PageResult.of(page, 2);

        assertEquals(List.of("a", "b"), result.items());
        assertEquals(12, result.total());
        assertEquals(2, result.page());
        assertEquals(2, result.size());
        assertEquals(6, result.totalPages());
    }

    @Test
    @DisplayName("map() 只换元素类型，分页元信息原样带过去")
    void mapOnlyConvertsItems() {
        PageResult<String> source = new PageResult<>(List.of("x", "y"), 40, 3, 20, 2);
        PageResult<Integer> mapped = source.map(String::length);

        assertEquals(List.of(1, 1), mapped.items());
        assertEquals(40, mapped.total());
        assertEquals(3, mapped.page());
        assertEquals(2, mapped.totalPages());
    }

    @Test
    @DisplayName("空页也能正常序列化，前端不用特判 null")
    void emptyPage() {
        PageResult<String> empty = PageResult.of(new PageImpl<>(List.<String>of()), 1);
        assertTrue(empty.items().isEmpty());
        assertEquals(0, empty.total());
    }
}
