/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Slf4j
@Component
@RequiredArgsConstructor
public class TcmbExchangeRateScheduler {
    private final TcmbExchangeRateService exchangeRateService;

    @Scheduled(
            cron = "${schema-serpent.tcmb.midnight-refresh-cron}",
            zone = "${schema-serpent.tcmb.time-zone}"
    )
    public void refreshAfterMidnight() {
        refresh("after-midnight");
    }

    @Scheduled(
            cron = "${schema-serpent.tcmb.afternoon-refresh-cron}",
            zone = "${schema-serpent.tcmb.time-zone}"
    )
    public void refreshAfterPublication() {
        refresh("after-publication");
    }

    private void refresh(String trigger) {
        log.info("Scheduled TCMB exchange-rate refresh started: trigger={}", trigger);
        try {
            val rateDate = exchangeRateService.refreshLatest();
            log.info("Scheduled TCMB exchange-rate refresh completed: trigger={}, rateDate={}", trigger, rateDate);
        } catch (RuntimeException exception) {
            log.error("Scheduled TCMB exchange-rate refresh failed: trigger={}; action=retaining stored rates "
                    + "and retrying at the next scheduled execution\n{}", trigger, asString(exception));
        }
    }
}
