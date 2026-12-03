package com.example.customs.audit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 标在 Controller 的写操作方法上，切面自动落审计日志。 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audited {

    /** 动作，如 "创建客户" "群发邮件" "修改权限" */
    String action();

    /** 目标类型，如 customer / campaign / user */
    String targetType() default "";
}
