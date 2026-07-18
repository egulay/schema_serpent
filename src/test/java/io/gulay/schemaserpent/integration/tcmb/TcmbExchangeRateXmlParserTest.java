/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.integration.tcmb;

import lombok.val;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TcmbExchangeRateXmlParserTest {
    private final TcmbExchangeRateXmlParser parser = new TcmbExchangeRateXmlParser();

    @Test
    void parsesBulletinMetadataRatesUnitsAndOptionalValues() {
        val bulletin = parser.parse(xml("""
                <Tarih_Date Date="07/17/2026" Bulten_No="2026/131">
                  <Currency CurrencyCode="USD">
                    <Unit>1</Unit><CurrencyName>US DOLLAR</CurrencyName>
                    <ForexBuying>46.9858</ForexBuying><ForexSelling>47.0705</ForexSelling>
                    <BanknoteBuying>46.9529</BanknoteBuying><BanknoteSelling>47.1411</BanknoteSelling>
                  </Currency>
                  <Currency CurrencyCode="JPY">
                    <Unit>100</Unit><CurrencyName>JAPANESE YEN</CurrencyName>
                    <ForexBuying>28.8735</ForexBuying><ForexSelling>29.0647</ForexSelling>
                    <BanknoteBuying></BanknoteBuying><BanknoteSelling></BanknoteSelling>
                  </Currency>
                </Tarih_Date>
                """));

        assertEquals(LocalDate.of(2026, 7, 17), bulletin.rateDate());
        assertEquals("2026/131", bulletin.bulletinNumber());
        assertEquals(2, bulletin.rates().size());
        assertEquals(100, bulletin.rates().get(1).unit());
        assertEquals(new BigDecimal("29.0647"), bulletin.rates().get(1).forexSelling());
        assertNull(bulletin.rates().get(1).banknoteBuying());
    }

    @Test
    void rejectsEmptyInvalidAndCurrencyFreeResponses() {
        assertThrows(IllegalArgumentException.class, () -> parser.parse(null));
        assertThrows(IllegalArgumentException.class, () -> parser.parse(new byte[0]));
        assertThrows(IllegalArgumentException.class,
                () -> parser.parse(xml("<Tarih_Date Date=\"07/17/2026\"/>")));
        assertThrows(IllegalArgumentException.class,
                () -> parser.parse(xml("<Tarih_Date><Currency CurrencyCode=\"USD\"/></Tarih_Date>")));
    }

    @Test
    void rejectsDocumentTypeDeclarations() {
        val payload = """
                <?xml version="1.0"?>
                <!DOCTYPE data [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
                <Tarih_Date Date="07/17/2026">
                  <Currency CurrencyCode="USD"><Unit>1</Unit><CurrencyName>&xxe;</CurrencyName></Currency>
                </Tarih_Date>
                """;

        assertThrows(IllegalArgumentException.class, () -> parser.parse(xml(payload)));
    }

    private byte[] xml(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
