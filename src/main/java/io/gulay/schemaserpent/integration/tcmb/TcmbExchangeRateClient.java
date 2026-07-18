/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.integration.tcmb;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Slf4j
@Component
@RequiredArgsConstructor
public class TcmbExchangeRateClient {
    private final RestClient restClient;
    private final TcmbExchangeRateXmlParser parser;

    public TcmbExchangeRateBulletin fetchLatest() {
        log.info("Fetching latest TCMB exchange-rate bulletin");
        try {
            val xml = restClient.get()
                    .uri("")
                    .header(HttpHeaders.ACCEPT_ENCODING, "identity")
                    .retrieve()
                    .body(byte[].class);
            val bulletin = parser.parse(xml);
            log.info("TCMB exchange-rate bulletin fetched: rateDate={}, bulletin={}, currencies={}",
                    bulletin.rateDate(), bulletin.bulletinNumber(), bulletin.rates().size());
            return bulletin;
        } catch (RuntimeException exception) {
            log.error("TCMB exchange-rate bulletin fetch failed\n{}", asString(exception));
            throw new IllegalStateException("Cannot fetch latest TCMB exchange-rate bulletin", exception);
        }
    }
}
