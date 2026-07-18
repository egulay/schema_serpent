/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.util;

import lombok.val;

import java.io.PrintWriter;
import java.io.StringWriter;

public final class StackTraceFormatter {

    private StackTraceFormatter() {
    }

    public static String asString(Throwable throwable) {
        if (throwable == null) {
            return "No exception was supplied";
        }
        val writer = new StringWriter();
        val printWriter = new PrintWriter(writer);
        throwable.printStackTrace(printWriter);
        printWriter.flush();
        return writer.toString();
    }
}
