package com.example.customs;

import org.springframework.data.domain.Page;

import java.util.List;
import java.util.function.Function;

/**
 * 统一分页返回体：{items, total, page, size, totalPages}。
 * page 对外从 1 开始，和前端分页器一致；内部 Pageable 从 0 开始，转换在服务层做。
 */
public record PageResult<T>(List<T> items, long total, int page, int size, int totalPages) {

    public static <T> PageResult<T> of(Page<T> p, int page) {
        return new PageResult<>(p.getContent(), p.getTotalElements(), page, p.getSize(), p.getTotalPages());
    }

    public <R> PageResult<R> map(Function<? super T, ? extends R> mapper) {
        List<R> mapped = items.stream().<R>map(mapper).toList();
        return new PageResult<R>(mapped, total, page, size, totalPages);
    }
}
