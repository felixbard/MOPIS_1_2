package ru.etu.mopis.audit;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Журнал JSONL: один JSON-объект на строку. Файл открывается в режиме перезаписи
 * при старте приложения и пишется с {@code flush()} после каждой записи.
 *
 * <p>Записи двух видов: команда (первые семь полей прежнего формата, затем
 * {@code entry_type}, {@code command_id}, {@code emitted_events}) и событие
 * (начинается с {@code entry_type}).</p>
 */
public final class JsonLinesLog implements AuditLog, AutoCloseable {

    private final Path path;
    private final ObjectMapper mapper;
    private final Writer writer;

    public JsonLinesLog(Path path, ObjectMapper mapper) {
        this.path = path;
        this.mapper = mapper;
        try {
            Path parent = path.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            this.writer = new BufferedWriter(Files.newBufferedWriter(path, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING));
        } catch (IOException e) {
            throw new IllegalStateException("не удалось открыть журнал " + path, e);
        }
    }

    @Override
    public void write(AuditEntry entry) {
        try {
            String json;
            try (java.io.StringWriter buffer = new java.io.StringWriter()) {
                // ORDER_MAP_ENTRIES_BY_KEYS отключён: порядок полей задаётся кодом ниже.
                try (JsonGenerator generator = mapper.getFactory().createGenerator(buffer)) {
                    if (entry instanceof CommandEntry command) {
                        writeCommand(generator, command);
                    } else if (entry instanceof EventEntry event) {
                        writeEvent(generator, event);
                    } else {
                        throw new IllegalStateException("неизвестный вид записи журнала: " + entry);
                    }
                }
                json = buffer.toString();
            }
            writer.write(json);
            writer.write('\n');
            writer.flush();
        } catch (IOException e) {
            throw new IllegalStateException("не удалось записать запись журнала в " + path, e);
        }
    }

    private static void writeCommand(JsonGenerator generator, CommandEntry entry) throws IOException {
        generator.writeStartObject();

        generator.writeFieldName("command");
        generator.writeStartObject();
        generator.writeStringField("type", entry.commandType());
        generator.writeStringField("user", entry.userId());
        generator.writeStringField("object", entry.objectId());
        if ("action".equals(entry.commandType())) {
            generator.writeStringField("action", entry.actionId());
        }
        generator.writeEndObject();

        // Семь полей 3-1-1 сохранены по именам и порядку.
        generator.writeStringField("user", entry.userId());
        generator.writeStringField("object", entry.objectId());
        generator.writeStringField("state_before", entry.stateBefore());
        generator.writeStringField("state_after", entry.stateAfter());
        generator.writeStringField("result", entry.result() == null ? null : entry.result().wireName());
        generator.writeStringField("reason", entry.reason());

        // Новые поля добавлены в конец записи.
        generator.writeStringField("entry_type", EntryType.COMMAND.wireName());
        generator.writeStringField("command_id", entry.commandId());
        writeStringArray(generator, "emitted_events", entry.emittedEventIds());

        generator.writeEndObject();
    }

    private static void writeEvent(JsonGenerator generator, EventEntry entry) throws IOException {
        generator.writeStartObject();

        generator.writeStringField("entry_type", EntryType.EVENT.wireName());
        generator.writeStringField("event", entry.eventName());
        generator.writeStringField("event_id", entry.eventId());
        generator.writeStringField("command_id", entry.commandId());
        generator.writeStringField("caused_by_event", entry.causedByEventId());
        generator.writeStringField("source", entry.sourceObjectId());
        generator.writeStringField("recipient", entry.recipientObjectId());
        generator.writeStringField("state_before", entry.stateBefore());
        generator.writeStringField("state_after", entry.stateAfter());
        generator.writeStringField("result", entry.result() == null ? null : entry.result().wireName());
        generator.writeStringField("reason", entry.reason());
        writeStringArray(generator, "emitted_events", entry.emittedEventIds());

        generator.writeEndObject();
    }

    private static void writeStringArray(JsonGenerator generator, String field, Iterable<String> values)
            throws IOException {
        generator.writeFieldName(field);
        generator.writeStartArray();
        if (values != null) {
            for (String value : values) {
                generator.writeString(value);
            }
        }
        generator.writeEndArray();
    }

    public Path path() {
        return path;
    }

    @Override
    public void close() {
        try {
            writer.close();
        } catch (IOException ignored) {
            // Закрытие журнала не должно влиять на результат команд.
        }
    }
}
