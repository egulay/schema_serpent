/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TcmbExchangeRateSchedulerTest {
    private final TcmbExchangeRateService service = mock(TcmbExchangeRateService.class);
    private final TcmbExchangeRateScheduler scheduler = new TcmbExchangeRateScheduler(service);

    @Test
    void bothSchedulesRefreshTheLatestBulletin() {
        when(service.refreshLatest()).thenReturn(LocalDate.of(2026, 7, 17));

        scheduler.refreshAfterMidnight();
        scheduler.refreshAfterPublication();

        verify(service, times(2)).refreshLatest();
    }

    @Test
    void isolatesRefreshFailuresFromTheScheduler() {
        when(service.refreshLatest()).thenThrow(new IllegalStateException("offline"));

        assertDoesNotThrow(scheduler::refreshAfterMidnight);
    }
}
