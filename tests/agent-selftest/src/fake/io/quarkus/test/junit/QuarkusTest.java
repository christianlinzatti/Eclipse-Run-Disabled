package io.quarkus.test.junit;

import java.lang.annotation.*;

/** Minimal stand-in for @QuarkusTest (only for the self test). */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface QuarkusTest {
}
