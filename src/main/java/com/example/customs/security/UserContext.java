package com.example.customs.security;

/**
 * 请求级用户上下文。用 ThreadLocal 是因为权限判断发生在拦截器、业务在 Service、
 * 脱敏在出参组装处，三层都要用同一个用户，显式传参会把签名污染得很脏。
 * 必须在请求结束时 clear，否则线程池复用会串号。
 */
public final class UserContext {

    private static final ThreadLocal<CurrentUser> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(CurrentUser user) {
        HOLDER.set(user);
    }

    public static CurrentUser get() {
        return HOLDER.get();
    }

    /** 定时任务等无请求场景返回 null，调用方按"系统身份"处理 */
    public static CurrentUser require() {
        CurrentUser u = HOLDER.get();
        if (u == null) throw new IllegalStateException("当前线程没有登录用户上下文");
        return u;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
