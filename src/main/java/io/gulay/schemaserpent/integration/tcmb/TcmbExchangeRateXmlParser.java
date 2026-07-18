/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.integration.tcmb;

import lombok.val;
import org.springframework.stereotype.Component;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.stream.IntStream;

@Component
public class TcmbExchangeRateXmlParser {
    private static final DateTimeFormatter BULLETIN_DATE = DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.ROOT);

    public TcmbExchangeRateBulletin parse(byte[] xml) {
        if (xml == null || xml.length == 0) {
            throw new IllegalArgumentException("TCMB exchange-rate response must not be empty");
        }
        try (val input = new ByteArrayInputStream(xml)) {
            val factory = secureDocumentBuilderFactory();
            val builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler());
            val document = builder.parse(input);
            val root = document.getDocumentElement();
            val rateDate = LocalDate.parse(requiredAttribute(root, "Date"), BULLETIN_DATE);
            val bulletinNumber = optionalAttribute(root, "Bulten_No");
            val currencyNodes = root.getElementsByTagName("Currency");
            val rates = IntStream.range(0, currencyNodes.getLength())
                    .mapToObj(currencyNodes::item)
                    .filter(Element.class::isInstance)
                    .map(Element.class::cast)
                    .map(this::rate)
                    .toList();
            if (rates.isEmpty()) {
                throw new IllegalArgumentException("TCMB exchange-rate response contains no currencies");
            }
            return new TcmbExchangeRateBulletin(rateDate, bulletinNumber, rates);
        } catch (IOException | ParserConfigurationException | SAXException | RuntimeException exception) {
            throw new IllegalArgumentException("Cannot parse TCMB exchange-rate response", exception);
        }
    }

    private TcmbExchangeRate rate(Element element) {
        val code = requiredAttribute(element, "CurrencyCode").toUpperCase(Locale.ROOT);
        val name = requiredText(element, "CurrencyName");
        val unit = Integer.parseInt(requiredText(element, "Unit"));
        if (unit < 1) {
            throw new IllegalArgumentException("TCMB currency unit must be positive for " + code);
        }
        return new TcmbExchangeRate(
                code,
                name,
                unit,
                decimal(element, "ForexBuying"),
                decimal(element, "ForexSelling"),
                decimal(element, "BanknoteBuying"),
                decimal(element, "BanknoteSelling")
        );
    }

    private DocumentBuilderFactory secureDocumentBuilderFactory() throws ParserConfigurationException {
        val factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        return factory;
    }

    private BigDecimal decimal(Element element, String name) {
        val value = optionalText(element, name);
        return value == null ? null : new BigDecimal(value);
    }

    private String requiredAttribute(Element element, String name) {
        val value = optionalAttribute(element, name);
        if (value == null) {
            throw new IllegalArgumentException("Missing TCMB XML attribute: " + name);
        }
        return value;
    }

    private String optionalAttribute(Element element, String name) {
        val value = element.getAttribute(name).strip();
        return value.isEmpty() ? null : value;
    }

    private String requiredText(Element element, String name) {
        val value = optionalText(element, name);
        if (value == null) {
            throw new IllegalArgumentException("Missing TCMB XML element: " + name);
        }
        return value;
    }

    private String optionalText(Element element, String name) {
        val nodes = element.getElementsByTagName(name);
        if (nodes.getLength() == 0 || nodes.item(0).getTextContent() == null) {
            return null;
        }
        val value = nodes.item(0).getTextContent().strip();
        return value.isEmpty() ? null : value;
    }
}
