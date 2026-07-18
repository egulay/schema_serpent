/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion;

import lombok.val;
import org.apache.commons.csv.CSVFormat;
import org.apache.poi.hssf.eventusermodel.FormatTrackingHSSFListener;
import org.apache.poi.hssf.eventusermodel.HSSFEventFactory;
import org.apache.poi.hssf.eventusermodel.HSSFListener;
import org.apache.poi.hssf.eventusermodel.HSSFRequest;
import org.apache.poi.hssf.eventusermodel.MissingRecordAwareHSSFListener;
import org.apache.poi.hssf.eventusermodel.dummyrecord.LastCellOfRowDummyRecord;
import org.apache.poi.hssf.record.BOFRecord;
import org.apache.poi.hssf.record.BlankRecord;
import org.apache.poi.hssf.record.BoolErrRecord;
import org.apache.poi.hssf.record.BoundSheetRecord;
import org.apache.poi.hssf.record.FormulaRecord;
import org.apache.poi.hssf.record.LabelRecord;
import org.apache.poi.hssf.record.LabelSSTRecord;
import org.apache.poi.hssf.record.NumberRecord;
import org.apache.poi.hssf.record.RKRecord;
import org.apache.poi.hssf.record.Record;
import org.apache.poi.hssf.record.SSTRecord;
import org.apache.poi.hssf.record.StringRecord;
import org.apache.poi.openxml4j.exceptions.OpenXML4JException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.apache.poi.xssf.usermodel.XSSFComment;
import org.springframework.stereotype.Component;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.FileFormat;
import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.SourceRow;

@Component
public class StreamingTabularFileReader {

    public VendorPriceFilePreview preview(Path file, FileFormat format, int rowLimit, int maximumColumns)
            throws IOException {
        return switch (format) {
            case CSV -> delimitedPreview(file, format, ',', rowLimit, maximumColumns);
            case TSV -> delimitedPreview(file, format, '\t', rowLimit, maximumColumns);
            case XLSX -> excelPreview(file, format, rowLimit, maximumColumns, this::readXlsx);
            case XLS -> excelPreview(file, format, rowLimit, maximumColumns, this::readXls);
        };
    }

    public void readRows(
            Path file,
            VendorPriceFilePreview preview,
            long afterRowNumber,
            Consumer<SourceRow> consumer
    ) throws IOException {
        switch (preview.format()) {
            case CSV -> readDelimited(file, preview, afterRowNumber, consumer, ',');
            case TSV -> readDelimited(file, preview, afterRowNumber, consumer, '\t');
            case XLSX -> readXlsx(file, preview.sheetName(), raw -> emit(raw, preview, afterRowNumber, consumer));
            case XLS -> readXls(file, preview.sheetName(), raw -> emit(raw, preview, afterRowNumber, consumer));
        }
    }

    private VendorPriceFilePreview delimitedPreview(
            Path file,
            FileFormat format,
            char delimiter,
            int rowLimit,
            int maximumColumns
    ) throws IOException {
        val csvFormat = delimitedFormat(delimiter);
        try (val reader = Files.newBufferedReader(file, StandardCharsets.UTF_8);
             val parser = csvFormat.parse(reader)) {
            val headers = cleanHeaders(parser.getHeaderNames());
            validateHeaders(file, headers, maximumColumns);
            val rows = parser.stream()
                    .limit(rowLimit)
                    .map(record -> new SourceRow(
                            record.getRecordNumber() + 1,
                            values(IntStream.range(0, headers.size())
                                    .mapToObj(index -> index < record.size() ? record.get(index) : "")
                                    .toList(), headers.size())))
                    .toList();
            return new VendorPriceFilePreview(
                    file.getFileName().toString(), format, null, 1L, headers, rows);
        } catch (UncheckedIOException exception) {
            throw exception.getCause();
        }
    }

    private VendorPriceFilePreview excelPreview(
            Path file,
            FileFormat format,
            int rowLimit,
            int maximumColumns,
            ExcelReader reader
    ) throws IOException {
        val accumulator = new PreviewAccumulator(rowLimit, maximumColumns);
        val sheetName = reader.read(file, null, accumulator::accept);
        val header = accumulator.header();
        if (header == null) {
            throw new IllegalArgumentException("Workbook sheet is empty: " + file);
        }
        val headers = cleanHeaders(header.values());
        validateHeaders(file, headers, maximumColumns);
        val rows = accumulator.rows().stream()
                .map(row -> new SourceRow(row.rowNumber(), values(row.values(), headers.size())))
                .toList();
        return new VendorPriceFilePreview(
                file.getFileName().toString(), format, sheetName, header.rowNumber(), headers, rows);
    }

    private void readDelimited(
            Path file,
            VendorPriceFilePreview preview,
            long afterRowNumber,
            Consumer<SourceRow> consumer,
            char delimiter
    ) throws IOException {
        try (val reader = Files.newBufferedReader(file, StandardCharsets.UTF_8);
             val parser = delimitedFormat(delimiter).parse(reader)) {
            parser.stream()
                    .map(record -> new SourceRow(
                            record.getRecordNumber() + 1,
                            values(IntStream.range(0, preview.headers().size())
                                    .mapToObj(index -> index < record.size() ? record.get(index) : "")
                                    .toList(), preview.headers().size())))
                    .filter(row -> row.rowNumber() > afterRowNumber)
                    .forEach(consumer);
        } catch (UncheckedIOException exception) {
            throw exception.getCause();
        }
    }

    private CSVFormat delimitedFormat(char delimiter) {
        return CSVFormat.DEFAULT.builder()
                .setDelimiter(delimiter)
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .get();
    }

    private String readXlsx(Path file, String requestedSheet, Consumer<RawRow> consumer) throws IOException {
        try (val opcPackage = OPCPackage.open(file.toFile(), PackageAccess.READ)) {
            val reader = new XSSFReader(opcPackage);
            reader.setUseReadOnlySharedStringsTable(true);
            val styles = reader.getStylesTable();
            val sharedStrings = reader.getSharedStringsTable();
            val sheets = reader.getSheetIterator();
            while (sheets.hasNext()) {
                try (val sheet = sheets.next()) {
                    val sheetName = sheets.getSheetName();
                    if (requestedSheet == null || requestedSheet.equals(sheetName)) {
                        val handler = new XlsxSheetHandler(consumer);
                        val xmlReader = XMLHelper.newXMLReader();
                        xmlReader.setContentHandler(new XSSFSheetXMLHandler(
                                styles, sharedStrings, handler, new DataFormatter(Locale.ROOT), false));
                        try {
                            xmlReader.parse(new InputSource(sheet));
                        } catch (PreviewCompleteException ignored) {
                            return sheetName;
                        }
                        return sheetName;
                    }
                }
            }
            throw new IllegalArgumentException("Scenario worksheet no longer exists: " + requestedSheet);
        } catch (OpenXML4JException | SAXException | ParserConfigurationException exception) {
            throw new IOException("Cannot stream XLSX workbook " + file, exception);
        }
    }

    private String readXls(Path file, String requestedSheet, Consumer<RawRow> consumer) throws IOException {
        val listener = new XlsSheetListener(requestedSheet, consumer);
        val missingAware = new MissingRecordAwareHSSFListener(listener);
        val formatTracking = new FormatTrackingHSSFListener(missingAware, Locale.ROOT);
        listener.formatTracking(formatTracking);
        val request = new HSSFRequest();
        request.addListenerForAllRecords(formatTracking);
        try (val filesystem = new POIFSFileSystem(file.toFile(), true)) {
            try {
                new HSSFEventFactory().processWorkbookEvents(request, filesystem);
            } catch (PreviewCompleteException ignored) {
                return listener.selectedSheetName();
            }
        }
        if (listener.selectedSheetName() == null) {
            throw new IllegalArgumentException("Scenario worksheet no longer exists: " + requestedSheet);
        }
        return listener.selectedSheetName();
    }

    private void emit(
            RawRow raw,
            VendorPriceFilePreview preview,
            long afterRowNumber,
            Consumer<SourceRow> consumer
    ) {
        if (raw.rowNumber() > preview.headerRow() && raw.rowNumber() > afterRowNumber) {
            consumer.accept(new SourceRow(raw.rowNumber(), values(raw.values(), preview.headers().size())));
        }
    }

    private List<String> values(List<String> source, int size) {
        return IntStream.range(0, size)
                .mapToObj(index -> index < source.size() && source.get(index) != null
                        ? source.get(index).strip() : "")
                .toList();
    }

    private List<String> cleanHeaders(List<String> source) {
        return IntStream.range(0, source.size())
                .mapToObj(index -> {
                    var header = source.get(index) == null ? "" : source.get(index).strip();
                    if (index == 0 && header.startsWith("\uFEFF")) {
                        header = header.substring(1).strip();
                    }
                    return header;
                })
                .toList();
    }

    private void validateHeaders(Path file, List<String> headers, int maximumColumns) {
        if (headers.isEmpty() || headers.size() > maximumColumns
                || headers.stream().allMatch(String::isBlank)) {
            throw new IllegalArgumentException("File must contain a non-empty header row with at most "
                    + maximumColumns + " columns: " + file);
        }
    }

    private record RawRow(long rowNumber, List<String> values) {
    }

    @FunctionalInterface
    private interface ExcelReader {
        String read(Path file, String requestedSheet, Consumer<RawRow> consumer) throws IOException;
    }

    private static final class PreviewAccumulator {
        private final int rowLimit;
        private final int maximumColumns;
        private final List<RawRow> rows = new ArrayList<>();
        private RawRow header;

        private PreviewAccumulator(int rowLimit, int maximumColumns) {
            this.rowLimit = rowLimit;
            this.maximumColumns = maximumColumns;
        }

        private void accept(RawRow row) {
            if (row.values().size() > maximumColumns) {
                throw new IllegalArgumentException("Workbook contains more than " + maximumColumns + " columns");
            }
            if (header == null) {
                header = row;
            } else {
                rows.add(row);
                if (rows.size() == rowLimit) {
                    throw new PreviewCompleteException();
                }
            }
        }

        private RawRow header() {
            return header;
        }

        private List<RawRow> rows() {
            return List.copyOf(rows);
        }
    }

    private static final class XlsxSheetHandler implements XSSFSheetXMLHandler.SheetContentsHandler {
        private final Consumer<RawRow> consumer;
        private List<String> values;

        private XlsxSheetHandler(Consumer<RawRow> consumer) {
            this.consumer = consumer;
        }

        @Override
        public void startRow(int rowNumber) {
            values = new ArrayList<>();
        }

        @Override
        public void endRow(int rowNumber) {
            if (values.stream().anyMatch(value -> !value.isBlank())) {
                consumer.accept(new RawRow(rowNumber + 1L, List.copyOf(values)));
            }
        }

        @Override
        public void cell(String cellReference, String formattedValue, XSSFComment comment) {
            val column = new CellReference(cellReference).getCol();
            while (values.size() <= column) {
                values.add("");
            }
            values.set(column, formattedValue == null ? "" : formattedValue.strip());
        }
    }

    private static final class XlsSheetListener implements HSSFListener {
        private final String requestedSheet;
        private final Consumer<RawRow> consumer;
        private final List<BoundSheetRecord> sheets = new ArrayList<>();
        private final List<String> values = new ArrayList<>();
        private FormatTrackingHSSFListener formatter;
        private SSTRecord sharedStrings;
        private int currentSheet = -1;
        private boolean selected;
        private String selectedSheetName;
        private int pendingFormulaRow = -1;
        private int pendingFormulaColumn = -1;

        private XlsSheetListener(String requestedSheet, Consumer<RawRow> consumer) {
            this.requestedSheet = requestedSheet;
            this.consumer = consumer;
        }

        private void formatTracking(FormatTrackingHSSFListener formatter) {
            this.formatter = formatter;
        }

        @Override
        public void processRecord(Record record) {
            if (record instanceof BoundSheetRecord boundSheet) {
                sheets.add(boundSheet);
            } else if (record instanceof SSTRecord sstRecord) {
                sharedStrings = sstRecord;
            } else if (record instanceof BOFRecord bofRecord && bofRecord.getType() == BOFRecord.TYPE_WORKSHEET) {
                currentSheet++;
                val name = currentSheet < sheets.size() ? sheets.get(currentSheet).getSheetname() : null;
                selected = requestedSheet == null ? currentSheet == 0 : requestedSheet.equals(name);
                if (selected) {
                    selectedSheetName = name;
                }
            } else if (selected) {
                processSelectedRecord(record);
            }
        }

        private void processSelectedRecord(Record record) {
            if (record instanceof LastCellOfRowDummyRecord lastCell) {
                if (values.stream().anyMatch(value -> !value.isBlank())) {
                    consumer.accept(new RawRow(lastCell.getRow() + 1L, List.copyOf(values)));
                }
                values.clear();
                return;
            }
            if (record instanceof StringRecord stringRecord && pendingFormulaRow >= 0) {
                set(pendingFormulaColumn, stringRecord.getString());
                pendingFormulaRow = -1;
                pendingFormulaColumn = -1;
                return;
            }
            if (record instanceof LabelSSTRecord labelSst && sharedStrings != null) {
                set(labelSst.getColumn(), sharedStrings.getString(labelSst.getSSTIndex()).toString());
            } else if (record instanceof LabelRecord label) {
                set(label.getColumn(), label.getValue());
            } else if (record instanceof NumberRecord number) {
                set(number.getColumn(), formatter.formatNumberDateCell(number));
            } else if (record instanceof RKRecord number) {
                set(number.getColumn(), formatter.formatNumberDateCell(number));
            } else if (record instanceof BoolErrRecord booleanOrError) {
                set(booleanOrError.getColumn(), booleanOrError.isBoolean()
                        ? Boolean.toString(booleanOrError.getBooleanValue())
                        : Byte.toString(booleanOrError.getErrorValue()));
            } else if (record instanceof FormulaRecord formula) {
                formula(formula);
            } else if (record instanceof BlankRecord blank) {
                set(blank.getColumn(), "");
            }
        }

        private void formula(FormulaRecord formula) {
            if (formula.hasCachedResultString()) {
                pendingFormulaRow = formula.getRow();
                pendingFormulaColumn = formula.getColumn();
                return;
            }
            val value = switch (formula.getCachedResultTypeEnum()) {
                case BOOLEAN -> Boolean.toString(formula.getCachedBooleanValue());
                case ERROR -> Byte.toString((byte) formula.getCachedErrorValue());
                case BLANK, _NONE -> "";
                case NUMERIC -> formatter.formatNumberDateCell(formula);
                case STRING, FORMULA -> "";
            };
            set(formula.getColumn(), value);
        }

        private void set(int column, String value) {
            while (values.size() <= column) {
                values.add("");
            }
            values.set(column, value == null ? "" : value.strip());
        }

        private String selectedSheetName() {
            return selectedSheetName;
        }
    }

    private static final class PreviewCompleteException extends RuntimeException {
    }
}
