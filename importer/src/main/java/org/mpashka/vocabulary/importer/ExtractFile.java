package org.mpashka.vocabulary.importer;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;

/**
 * Файл выписки из выгрузки викисловаря: {@code <pages>} из {@code <page>} с {@code <title>},
 * {@code <ns>} и {@code <text>} — тот же формат, что читает {@link WiktionaryPages}.
 */
// @tag:wiktionary
final class ExtractFile implements AutoCloseable {

    private final OutputStream out;
    private final XMLStreamWriter xml;
    private long written;

    ExtractFile(Path path, Path dump) throws IOException, XMLStreamException {
        out = new GZIPOutputStream(Files.newOutputStream(path), 1 << 16);
        xml = XMLOutputFactory.newFactory().createXMLStreamWriter(out, "UTF-8");
        xml.writeStartDocument("UTF-8", "1.0");
        xml.writeStartElement("pages");
        xml.writeAttribute("source", dump.getFileName().toString());
    }

    /** Пишет страницу с выписанной частью её текста. */
    void write(WiktionaryPages.Page page, String text) throws XMLStreamException {
        xml.writeStartElement("page");
        writeElement("title", page.title());
        writeElement("ns", page.namespace());
        writeElement("text", text);
        xml.writeEndElement();
        written++;
    }

    long written() {
        return written;
    }

    private void writeElement(String name, String value) throws XMLStreamException {
        xml.writeStartElement(name);
        xml.writeCharacters(value);
        xml.writeEndElement();
    }

    @Override
    public void close() throws IOException, XMLStreamException {
        xml.writeEndElement();
        xml.writeEndDocument();
        xml.close();
        out.close();
    }
}
