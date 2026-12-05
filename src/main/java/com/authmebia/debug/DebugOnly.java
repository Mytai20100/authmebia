package com.authmebia.debug;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks code that exists only for the {@code /bia debug} preview commands.
 *
 * <p>Debug-only entry points must never be wired into the real login,
 * registration or recovery flow: several of them use fixed inputs (a dummy
 * email, the code {@code 123456}) that would silently accept anything if they
 * ever became reachable from a live connection. The annotation documents that
 * contract at the call site so a later change cannot miss it.</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.TYPE})
public @interface DebugOnly {
}