/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.integration.tcmb;

import io.gulay.schemaserpent.config.TcmbExchangeRateProperties;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class TcmbExchangeRateClientTest {
    @Test
    void declaresOneUnambiguousConstructorForSpring() {
        val constructors = Arrays.asList(TcmbExchangeRateClient.class.getDeclaredConstructors());

        assertEquals(1, constructors.size());
        assertEquals(2, constructors.get(0).getParameterCount());
    }

    @Test
    void createsClientWithoutAnAutoConfiguredRestClientBuilder() {
        try (val context = new AnnotationConfigApplicationContext()) {
            val properties = new TcmbExchangeRateProperties(
                    URI.create("https://tcmb.test/today.xml"),
                    Duration.ofSeconds(2),
                    Duration.ofSeconds(5),
                    "Europe/Istanbul"
            );
            context.getBeanFactory().registerSingleton("tcmbExchangeRateProperties", properties);
            context.register(
                    TcmbRestClientConfiguration.class,
                    TcmbExchangeRateXmlParser.class,
                    TcmbExchangeRateClient.class
            );

            context.refresh();

            assertNotNull(context.getBean(TcmbExchangeRateClient.class));
            assertNotNull(context.getBean("tcmbRestClient", RestClient.class));
        }
    }

    @Test
    void fetchesAndParsesLatestBulletin() {
        val body = """
                <Tarih_Date Date="07/17/2026" Bulten_No="2026/131">
                  <Currency CurrencyCode="USD"><Unit>1</Unit><CurrencyName>US DOLLAR</CurrencyName>
                    <ForexBuying>46.9858</ForexBuying><ForexSelling>47.0705</ForexSelling>
                  </Currency>
                </Tarih_Date>
                """;
        val fixture = fixture();
        fixture.server.expect(once(), requestTo("https://tcmb.test/today.xml"))
                .andExpect(header("Accept-Encoding", "identity"))
                .andRespond(withSuccess(body, MediaType.APPLICATION_XML));

        val bulletin = fixture.client.fetchLatest();

        assertEquals(LocalDate.of(2026, 7, 17), bulletin.rateDate());
        assertEquals("USD", bulletin.rates().get(0).currencyCode());
        fixture.server.verify();
    }

    @Test
    void wrapsUnsuccessfulHttpResponse() {
        val fixture = fixture();
        fixture.server.expect(once(), requestTo("https://tcmb.test/today.xml"))
                .andRespond(withServerError());

        assertThrows(IllegalStateException.class, fixture.client::fetchLatest);
        fixture.server.verify();
    }

    private Fixture fixture() {
        val builder = RestClient.builder().baseUrl("https://tcmb.test/today.xml");
        val server = MockRestServiceServer.bindTo(builder).build();
        val client = new TcmbExchangeRateClient(builder.build(), new TcmbExchangeRateXmlParser());
        return new Fixture(client, server);
    }

    private record Fixture(TcmbExchangeRateClient client, MockRestServiceServer server) {
    }
}
