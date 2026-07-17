package io.gulay.schemaserpent.util;

import lombok.val;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StackTraceFormatterTest {

    @Test
    void handlesNullThrowable() {
        assertEquals("No exception was supplied", StackTraceFormatter.asString(null));
    }

    @Test
    void includesExceptionTypeMessageAndCause() {
        val exception = new IllegalStateException("outer", new IllegalArgumentException("inner"));
        val formatted = StackTraceFormatter.asString(exception);

        assertTrue(formatted.contains("java.lang.IllegalStateException: outer"));
        assertTrue(formatted.contains("Caused by: java.lang.IllegalArgumentException: inner"));
        assertTrue(formatted.contains("StackTraceFormatterTest"));
    }
}
