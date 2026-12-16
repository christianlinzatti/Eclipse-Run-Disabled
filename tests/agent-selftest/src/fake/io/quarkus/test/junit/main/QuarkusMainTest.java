package io.quarkus.test.junit.main;

import java.lang.annotation.*;

/** Minimal stand-in for @QuarkusMainTest (only for the self test). */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface QuarkusMainTest {
}
