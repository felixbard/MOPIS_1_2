package ru.etu.mopis.audit;

import java.util.List;

import ru.etu.mopis.error.CommandOutcome;

/**
 * Одна запись журнала. Две разновидности — {@link CommandEntry} и {@link EventEntry}.
 *
 * <p>Общие методы позволяют единообразно читать журнал (в том числе из {@link MemoryLog}).
 * Поля, неприменимые к виду записи, равны {@code null}.</p>
 */
public sealed interface AuditEntry permits CommandEntry, EventEntry {

    EntryType entryType();

    /** Тип команды: {@code start}/{@code action} (только у записи команды). */
    default String commandType() {
        return null;
    }

    /** Пользователь (только у записи команды). */
    default String userId() {
        return null;
    }

    default String objectId() {
        return null;
    }

    default String actionId() {
        return null;
    }

    String stateBefore();

    String stateAfter();

    CommandOutcome result();

    String reason();

    List<String> emittedEventIds();
}
